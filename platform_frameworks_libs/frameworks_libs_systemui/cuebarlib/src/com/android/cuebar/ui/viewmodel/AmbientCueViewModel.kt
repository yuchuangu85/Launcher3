/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.cuebar.ui.viewmodel

import android.app.ActivityTaskManager
import android.os.SystemClock
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.interaction.InsightEvent
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.toComposeRect
import com.android.cuebar.data.ActionModel
import com.android.cuebar.data.AmbientCueActions
import com.android.cuebar.data.CueBarPrefs
import com.android.cuebar.data.TaskbarSessionInfo
import com.android.cuebar.domain.interactor.AmbientCueInteractor
import com.android.cuebar.logger.AceLoggingContext
import com.android.cuebar.logger.AmbientCueAceLogger
import com.android.cuebar.logger.AmbientCueLogger
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.isPrototypeInsight
import com.android.personalcontext.ace.client.prototype.clientaction.ClientActionInsight
import com.android.systemui.shared.Flags.cueBarAceMigration
import com.android.systemui.shared.Flags.enableSage
import java.io.PrintWriter
import java.util.concurrent.Executor
import javax.inject.Inject
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AmbientCueViewModel
@Inject
constructor(
    private val ambientCueInteractor: AmbientCueInteractor,
    private val cueBarPrefs: CueBarPrefs,
    private val taskbarSessionInfo: TaskbarSessionInfo,
    private val ambientCueLogger: AmbientCueLogger,
    private val ambientCueAceLogger: AmbientCueAceLogger,
    val isDesktopFormFactor: Boolean,
    private val scope: CoroutineScope,
    private val uiExecutor: Executor,
) {
    var isVisible: Boolean by mutableStateOf(false)
        private set

    var isExpanded: Boolean by mutableStateOf(false)
        private set

    var showFirstTimeEducation: Boolean by mutableStateOf(false)
        private set

    var showLongPressEducation: Boolean by mutableStateOf(false)
        private set

    var pillStyle: PillStyleViewModel by mutableStateOf(PillStyleViewModel.Uninitialized)
        private set

    /** Indicates if the cuebar is currently fading out due to an egress (paste) event. */
    var isFadingForEgress: Boolean by mutableStateOf(false)
        private set

    // Hold the IME-filtered actions for the UI
    var actions: List<ActionViewModel> by mutableStateOf(emptyList())
        private set

    var targetTaskId: Int by mutableIntStateOf(INVALID_TASK_ID)
        private set

    var isImeVisible: Boolean by mutableStateOf(false)
        private set

    var onVisibilityChanged: (Boolean) -> Unit = {}

    // Helper to find the rich card in the list of actions
    private val richCardAction: ActionViewModel?
        get() = actions.find { it.actionType == ActionType.RICH_CARD }

    // Internally hold the latest incoming actions
    private var currentUnfilteredActions: List<ActionModel> = emptyList()

    private var pendingUnfilteredActions: AmbientCueActions? = null

    // Caches the [AceLoggingContext] associated with the currently active
    // [currentUnfilteredActions].
    private var currentSessionContext: AceLoggingContext? = null

    // Caches the last ContextHint.hintId that we've requested live data for
    private var lastRequestedHintId: String? = null

    private var isSessionStarted = false
    private val loggedInsightIndices = mutableSetOf<Int?>()

    private val listeners = mutableListOf<AutoCloseable>()
    private var deactivateCueBarJob: Job? = null
    private var actionUpdateJob: Job? = null
    private var pendingClickJob: Job? = null
    private var imeDebounceJob: Job? = null

    private var lastUnfilteredActions: List<ActionModel>? = null
    private var lastImeVisible: Boolean? = null

    init {
        if (cueBarAceMigration()) {
            registerListeners()
        }
    }

    fun expand() {
        if (!isExpanded) {
            isExpanded = true
            disableFirstTimeHint()
        }
    }

    fun collapse() {
        if (isExpanded) {
            isExpanded = false
            disableLongPressHint()
        }
    }

    fun onCollapseAnimationCompleted() {
        pendingUnfilteredActions?.let { pending ->
            if (pending.actions.isNotEmpty()) {
                scope.launch {
                    delay(PENDING_ACTIONS_DELAY_MS)
                    pendingUnfilteredActions?.let { latestPending ->
                        if (latestPending.actions.isNotEmpty()) {
                            onUnfilteredActionsChange(latestPending)
                            pendingUnfilteredActions = null
                        }
                    }
                }
            }
        }
    }

    /**
     * Closes the ambient cue, treating it as a user-initiated close action. This deactivates the
     * cue, collapses it, suppresses future first-time education hints, and logs the close event.
     */
    fun close() {
        isSessionStarted = false
        ambientCueInteractor.reportCloseEvent(currentSessionContext)
        hide()
        disableFirstTimeHint()
        ambientCueLogger.setClickedCloseButtonStatus()
        currentSessionContext = null
    }

    /**
     * Hides the ambient cue internally without treating it as a user close action. This deactivates
     * the cue and collapses it, but does not log a close event or affect onboarding hints.
     */
    private fun hide() {
        ambientCueInteractor.setDeactivated(true)
        isExpanded = false
        pendingUnfilteredActions = null
    }

    fun onInsightEgressed(insight: ContextInsight) {
        val loggingContext = currentSessionContext

        if (insight !is DisplayInsight && !insight.isPrototypeInsight<ClientActionInsight>()) {
            Log.w(TAG, "Received unknown egressed insight")
            return
        }
        // Trigger fade out of AmbientCueContainer
        isFadingForEgress = true
        scope.launch {
            delay(INSIGHT_EGRESS_DELAY_MS)
            withContext(uiExecutor.asCoroutineDispatcher()) {
                ambientCueInteractor.onInsightEgressed(insight, loggingContext)
            }
        }
    }

    fun onPillLongClick() {
        pendingClickJob?.cancel()
        val oneTapAction = actions.firstOrNull { it.oneTapEnabled }
        if (actions.size == 1 && oneTapAction != null) {
            pendingClickJob = scope.launch {
                withContext(uiExecutor.asCoroutineDispatcher()) {
                    oneTapAction.onPerformSecondaryAction()
                }
            }
        } else {
            richCardAction?.onPerformSecondaryAction?.let { secondaryAction ->
                pendingClickJob = scope.launch {
                    withContext(uiExecutor.asCoroutineDispatcher()) { secondaryAction() }
                }
            }
        }
    }

    fun onPillClicked(oneTapEnabled: Boolean = false) {
        pendingClickJob?.cancel()
        val currentRichCardAction = richCardAction
        when {
            oneTapEnabled && actions.size == 1 && actions[0].oneTapEnabled -> {
                pendingClickJob = scope.launch {
                    delay(actions[0].oneTapDelayMs)
                    withContext(uiExecutor.asCoroutineDispatcher()) { actions[0].onPerformAction() }
                }
            }
            currentRichCardAction != null -> {
                pendingClickJob = scope.launch {
                    withContext(uiExecutor.asCoroutineDispatcher()) {
                        currentRichCardAction.onPerformAction()
                    }
                }
                expand()
            }
            else -> expand()
        }
    }

    fun cancelClick() {
        pendingClickJob?.cancel()
    }

    private fun registerListeners() {
        listeners.add(
            taskbarSessionInfo.changes.forEach(uiExecutor) { onTaskbarSessionInfoChanged() }
        )
        listeners.add(cueBarPrefs.changes.forEach(uiExecutor) { recalculateStates() })
        listeners.add(
            ambientCueInteractor.isDeactivated.forEach(uiExecutor) { recalculateStates() }
        )
        // Handles actions separately for debouncing empty lists and updating the internal state.
        listeners.add(ambientCueInteractor.actions.forEach(uiExecutor, ::onUnfilteredActionsChange))
    }

    // Keep track of delayed IME hide transitions to avoid visual flickering
    private fun onTaskbarSessionInfoChanged() {
        val incomingImeVisible = taskbarSessionInfo.isImeVisible

        imeDebounceJob?.cancel()

        // Debounce keyboard dismissal when there are active actions.
        // Expansions and empty states are applied instantly.
        if (
            incomingImeVisible ||
                currentUnfilteredActions.isEmpty() ||
                isImeVisible == incomingImeVisible
        ) {
            isImeVisible = incomingImeVisible
        } else {
            // Debounce the IME hide transition to absorb transient signals (e.g., true -> false ->
            // true).
            imeDebounceJob = scope.launch {
                delay(150)
                withContext(uiExecutor.asCoroutineDispatcher()) {
                    isImeVisible = false
                    recalculateStates()
                }
            }
        }

        // Guarantee immediate propagation for all other TaskbarSessionInfo properties
        recalculateStates()
    }

    private fun recalculateStates() {
        if (!cueBarAceMigration()) {
            return
        }
        val oldVisibility = isVisible
        val globallyFocusedTaskId = taskbarSessionInfo.globallyFocusedTaskId
        val isTestMode = ambientCueInteractor.isTestMode.value
        val hasActions = currentUnfilteredActions.isNotEmpty()
        val isAmbientCueEnabled = taskbarSessionInfo.isAmbientCueEnabled
        val isNotDeactivated = !ambientCueInteractor.isDeactivated.value
        val isTaskFocused = globallyFocusedTaskId == targetTaskId
        val isRootAttached =
            isTestMode || (hasActions && isAmbientCueEnabled && isNotDeactivated && isTaskFocused)

        Log.d(
            TAG,
            "recalculateStates: isRootAttached=$isRootAttached " +
                "(isTestMode=$isTestMode, hasActions=$hasActions, " +
                "isAmbientCueEnabled=$isAmbientCueEnabled, isNotDeactivated=$isNotDeactivated, " +
                "isTaskFocused=$isTaskFocused [focusedId=$globallyFocusedTaskId, targetId=$targetTaskId])",
        )

        if (isRootAttached && !isSessionStarted) {
            isSessionStarted = true
            loggedInsightIndices.clear()
            var maCount = 0
            var mrCount = 0
            val packageName = taskbarSessionInfo.frontTaskPackageName ?: ""
            currentUnfilteredActions.forEach { action ->
                when (action.actionType) {
                    "ma" -> maCount++
                    "mr" -> mrCount++
                    else -> {}
                }
            }
            ambientCueLogger.setPackageName(packageName)
            ambientCueLogger.setAmbientCueDisplayStatus(maCount, mrCount)
        } else if (!isRootAttached && isSessionStarted) {
            if (globallyFocusedTaskId != targetTaskId) {
                ambientCueLogger.setLoseFocusMillis()
            }
            ambientCueLogger.flushAmbientCueEventReported()
            ambientCueLogger.clear()
            isSessionStarted = false
            currentSessionContext?.let { ctx ->
                ambientCueAceLogger.reportInsightEvent(
                    InsightEvent.EVENT_HIDE,
                    ctx.publishedInsight,
                    ctx.token,
                )
            }
        }
        val isGestureNav = taskbarSessionInfo.isGestureNav
        val isTaskBarVisible = taskbarSessionInfo.isTaskBarVisible
        pillStyle =
            when {
                isDesktopFormFactor -> PillStyleViewModel.DesktopPillStyle
                isGestureNav && !isTaskBarVisible -> PillStyleViewModel.NavBarPillStyle
                else -> {
                    val position =
                        if (isGestureNav) null else taskbarSessionInfo.recentsButtonPosition
                    PillStyleViewModel.ShortPillStyle(position?.toComposeRect())
                }
            }
        // Handle timeout activation
        if (isRootAttached) {
            if (isExpanded) {
                cancelDeactivation()
            } else {
                scope.launch { delayAndDeactivateCueBar() }
            }
        } else {
            cancelDeactivation()
        }

        val firstTimeShown = cueBarPrefs.firstTimeShownAt
        showFirstTimeEducation = firstTimeShown == -1L

        val shouldShowLongPress = cueBarPrefs.longPressSeen
        val firstTimeSeenAtMs =
            (if (firstTimeShown == -1L) SystemClock.elapsedRealtime() else firstTimeShown)
                .milliseconds
        showLongPressEducation =
            firstTimeSeenAtMs + ONBOARDING_DELAY < System.currentTimeMillis().milliseconds &&
                shouldShowLongPress

        updateActionViewModelList()

        isVisible =
            isRootAttached && !taskbarSessionInfo.isOccludedBySystemUi && actions.isNotEmpty()

        if (isVisible) {
            currentSessionContext?.let { ctx ->
                actions.forEach { action ->
                    // Log each visible child insight once per session; unindexed actions (index ==
                    // null)
                    // default to flatIndex 0 and deduplicate on null to log exactly once.
                    if (loggedInsightIndices.add(action.index)) {
                        ambientCueAceLogger.reportInsightEvent(
                            InsightEvent.EVENT_SHOW,
                            ctx.publishedInsight,
                            ctx.token,
                            action.index ?: 0,
                        )
                    }
                }
            }
        }

        if (!isVisible && isExpanded) {
            collapse()
        }

        if (oldVisibility != isVisible) {
            if (isVisible) {
                isFadingForEgress = false
            }
            onVisibilityChanged(isVisible)
        }
    }

    /**
     * Callback function invoked when the unfiltered [AmbientCueActions] bundle changes in the
     * [AmbientCueInteractor].
     *
     * This function updates the internal [currentUnfilteredActions] state and caches the associated
     * [AceLoggingContext] in [currentSessionContext] to guarantee robust session-level logging. To
     * prevent UI flickering, it debounces updates if the incoming actions list is empty. Non-empty
     * lists trigger an immediate state update and recalculation.
     *
     * @param actionsBundle The new [AmbientCueActions] bundle containing the actions list and
     *   logging context.
     */
    fun onUnfilteredActionsChange(actionsBundle: AmbientCueActions) {
        val newActions = actionsBundle.actions
        Log.d(TAG, "onUnfilteredActionsChange: $actionsBundle")

        if (enableSage() && isExpanded && !isFadingForEgress) {
            Log.d(TAG, "Ignoring new actions while expanded")
            pendingUnfilteredActions = actionsBundle
            return
        }

        val updateState = {
            val isSameActionSet = areActionSignaturesEqual(currentUnfilteredActions, newActions)
            currentUnfilteredActions = newActions
            currentSessionContext = actionsBundle.loggingContext
            if (!isSameActionSet) {
                loggedInsightIndices.clear()
            }
            targetTaskId =
                if (currentUnfilteredActions.isNotEmpty()) {
                    currentUnfilteredActions[0].taskId
                } else {
                    INVALID_TASK_ID
                }
            recalculateStates()
        }

        // Cancel any pending debounced (empty) action job
        actionUpdateJob?.cancel()
        if (newActions.isEmpty()) {
            // If the list is empty, DEBOUNCE it.
            // We only launch a coroutine if we need to delay.
            actionUpdateJob = scope.launch { // Use BG scope for delay
                delay(ACTIONS_DEBOUNCE_MS)
                withContext(uiExecutor.asCoroutineDispatcher()) {
                    Log.d(TAG, "Debounced empty action: updating state")
                    updateState()
                }
            }
        } else {
            // If the list is NOT empty, update state IMMEDIATELY.
            // No coroutine needed, we are already on the main thread.
            updateState()
        }
    }

    /**
     * Updates the [actions] list, which is used by the UI.
     *
     * This method filters the [currentUnfilteredActions] based on IME visibility (Input Method
     * Editor, i.e., the on-screen keyboard). Actions not enabled with IME visible are removed when
     * the IME is shown.
     */
    private fun updateActionViewModelList() {
        if (lastUnfilteredActions === currentUnfilteredActions && lastImeVisible == isImeVisible) {
            return
        }
        lastUnfilteredActions = currentUnfilteredActions
        lastImeVisible = isImeVisible

        val filteredActions =
            if (isImeVisible) {
                currentUnfilteredActions.filter { it.isEnabledWithImeVisible }
            } else {
                currentUnfilteredActions
            }

        actions =
            filteredActions
                .map { action ->
                    ActionViewModel(
                        icon =
                            IconViewModel(
                                large = action.icon.large,
                                small = action.icon.small,
                                iconId = action.icon.iconId,
                                repeatCount = 0,
                            ),
                        label = action.label,
                        attribution = action.attribution,
                        onPerformAction = { action.onPerformAction() },
                        onPerformSecondaryAction = {
                            action.onPerformSecondaryAction()
                            hide()
                            cueBarPrefs.longPressSeen = false
                        },
                        onLiveDataRequested = { hintId ->
                            if (hintId != lastRequestedHintId) {
                                lastRequestedHintId = hintId
                                action.onLiveDataRequested?.invoke(hintId)
                            }
                        },
                        actionType =
                            when (action.actionType) {
                                "ma" -> ActionType.MA
                                "mr" -> ActionType.MR
                                "richcard" -> ActionType.RICH_CARD
                                else -> ActionType.Unknown
                            },
                        oneTapEnabled = action.oneTapEnabled,
                        oneTapDelayMs = action.oneTapDelayMs,
                        clientSessionId = action.clientSessionId,
                        cardIds = action.cardIds,
                        contentDescription = action.contentDescription,
                        index = action.index,
                    )
                }
                .toList()
    }

    fun cancelDeactivation() {
        deactivateCueBarJob?.cancel()
    }

    suspend fun delayAndDeactivateCueBar() {
        deactivateCueBarJob?.cancel()
        deactivateCueBarJob = scope.launch {
            delay(taskbarSessionInfo.ambientCueTimeoutMs.milliseconds)
            ambientCueInteractor.setDeactivated(true)
            Log.i(TAG, "Cuebar deactivated due to timeout")
            ambientCueLogger.setReachedTimeoutStatus()
        }
    }

    fun activate() {
        // Initial calculation when the viewmodel becomes active
        recalculateStates()
    }

    fun deactivate() {
        listeners.forEach { it.close() }
        listeners.clear()
        cancelDeactivation()
        actionUpdateJob?.cancel()
        onVisibilityChanged = {}
    }

    fun disableFirstTimeHint() {
        if (showFirstTimeEducation) {
            Log.i(TAG, "Suppressing first time tooltip")
            cueBarPrefs.firstTimeShownAt = SystemClock.elapsedRealtime()
            // Trigger a recalculation to update the education state immediately
            recalculateStates()
        }
    }

    private fun disableLongPressHint() {
        if (showLongPressEducation) {
            Log.i(TAG, "Suppressing long press tooltip")
            cueBarPrefs.longPressSeen = false
            // Trigger a recalculation to update the education state immediately
            recalculateStates()
        }
    }

    // Returns true if both action lists have identical items based on identity and display
    // signatures.
    private fun areActionSignaturesEqual(
        oldActions: List<ActionModel>,
        newActions: List<ActionModel>,
    ): Boolean {
        if (oldActions.size != newActions.size) {
            return false
        }
        return oldActions.zip(newActions).all { (oldAction, newAction) ->
            oldAction.clientSessionId == newAction.clientSessionId &&
                oldAction.actionType == newAction.actionType &&
                oldAction.index == newAction.index &&
                oldAction.label == newAction.label
        }
    }

    fun dump(pw: PrintWriter, prefix: String) {
        pw.println("$prefix AmbientCueViewModel:")
        pw.println("$prefix   isVisible: $isVisible")
        pw.println("$prefix   isExpanded: $isExpanded")
        pw.println("$prefix   pillStyle: ${pillStyle::class.simpleName}")
        pw.println("$prefix   actions: ${actions.size} actions")
        pw.println("$prefix   deactivateCueBarJob: $deactivateCueBarJob")
        pw.println("$prefix  targetTaskId: $targetTaskId")
        pw.println(
            "$prefix  frontTaskPackageName(source): ${taskbarSessionInfo.frontTaskPackageName}"
        )
        pw.println("$prefix  isSessionStarted: $isSessionStarted")
        pw.println("$prefix   isImeVisible(source): ${taskbarSessionInfo.isImeVisible}")
        pw.println("$prefix   isOccluded(source): ${taskbarSessionInfo.isOccludedBySystemUi}")
    }

    interface Factory {
        fun create(): AmbientCueViewModel
    }

    companion object {
        private const val PREF_KEY_FIRST_TIME_SHOWN_AT = "pref_ambient_cue_first_time_shown_at"
        private const val PREF_KEY_LONG_PRESS_SEEN = "pref_ambient_cue_long_press_seen"
        private const val TAG = "LauncherAmbientCueVM"
        private val ONBOARDING_DELAY = 7.days
        @VisibleForTesting const val ACTIONS_DEBOUNCE_MS = 300L
        @VisibleForTesting const val PENDING_ACTIONS_DELAY_MS = 2000L
        @VisibleForTesting const val INSIGHT_EGRESS_DELAY_MS = 200L
        private const val INVALID_TASK_ID = ActivityTaskManager.INVALID_TASK_ID
    }
}
