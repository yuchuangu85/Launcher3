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

package com.android.quickstep.cuebar.data.repository

import android.app.ActivityManager.RunningTaskInfo
import android.app.ActivityOptions
import android.app.ActivityTaskManager
import android.app.BroadcastOptions
import android.app.PendingIntent
import android.app.appfunctions.AppFunctionException
import android.app.appfunctions.AppFunctionManager
import android.app.appfunctions.ExecuteAppFunctionRequest
import android.app.appfunctions.ExecuteAppFunctionResponse
import android.app.assist.ActivityId
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.os.CancellationSignal
import android.os.OutcomeReceiver
import android.provider.Settings
import android.service.personalcontext.Flags.enablePersonalContextAppFunctionsSupport
import android.service.personalcontext.RenderToken
import android.service.personalcontext.hint.AutofillInlineRequestHint
import android.service.personalcontext.hint.BundleHint
import android.service.personalcontext.hint.ContentCaptureConversationEvent.ConversationExitEvent
import android.service.personalcontext.hint.ContentCaptureConversationEvent.ConversationUpdateEvent
import android.service.personalcontext.hint.ContentCaptureConversationHint
import android.service.personalcontext.hint.ContextHint
import android.service.personalcontext.hint.PublishedContextHint
import android.service.personalcontext.insight.ActionableInsight
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.HintInvalidationInsight
import android.service.personalcontext.insight.InsightActionDetails
import android.service.personalcontext.insight.InsightCollection
import android.service.personalcontext.insight.InsightDisplayDetails
import android.service.personalcontext.insight.PublishedContextInsight
import android.service.personalcontext.insight.interaction.InsightEvent
import android.util.Log
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import com.android.cuebar.data.ActionModel
import com.android.cuebar.data.AmbientCueActions
import com.android.cuebar.data.AmbientCueRepository
import com.android.cuebar.data.IconModel
import com.android.cuebar.logger.AceLoggingContext
import com.android.cuebar.logger.AmbientCueAceLogger
import com.android.cuebar.logger.AmbientCueLogger
import com.android.launcher3.R
import com.android.launcher3.concurrent.annotations.Background
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.toPrototypeHint
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.isPrototypeInsight
import com.android.personalcontext.ace.common.FlatIndexUtils.flatIndexOf
import com.android.personalcontext.ace.common.wrappers.wrap
import com.android.personalcontext.ace.client.prototype.PrototypeInsightUtils.toPrototypeInsight
import com.android.personalcontext.ace.client.prototype.clientaction.ClientActionInsight
import com.android.personalcontext.ace.client.prototype.clientaction.params.showcards.ShowCardsParams
import com.android.personalcontext.ace.client.prototype.clientaction.params.textpaste.TextPasteParams
import com.android.personalcontext.ace.client.prototype.theme.ThemeHint
import com.android.personalcontext.ace.client.prototype.theme.ThemeType
import com.android.quickstep.FocusState
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.cuebar.data.CueBarInsightProvider
import com.android.systemui.shared.Flags.enableSage
import com.android.systemui.shared.system.ActivityManagerWrapper
import dagger.assisted.AssistedInject
import java.io.PrintWriter
import java.lang.ref.WeakReference
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Executor
import javax.crypto.spec.SecretKeySpec
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.contract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AmbientCueRepositoryImpl
@AssistedInject
constructor(
    taskbarActivityContext: TaskbarActivityContext,
    private val ambientCueLogger: AmbientCueLogger,
    private val ambientCueAceLogger: AmbientCueAceLogger,
    @Background private val bgExecutor: Executor,
    @Ui private val uiExecutor: Executor,
    private val cueBarInsightProvider: CueBarInsightProvider,
    private val liveDataIntentCreator: LiveDataIntentCreator,
) : AmbientCueRepository {

    // Repository should not hold strong ref to TaskbarActivityContext to avoid leak.
    private val appContext = taskbarActivityContext.applicationContext
    private val weakTaskbarActivityContext = WeakReference(taskbarActivityContext)

    private val backgroundScope = CoroutineScope(bgExecutor.asCoroutineDispatcher())
    private val autofillManager: AutofillManager? =
        taskbarActivityContext.getSystemService(AutofillManager::class.java)

    private val _actions = MutableListenableRef(AmbientCueActions(emptyList(), null))
    override val actions: MutableListenableRef<AmbientCueActions> = _actions

    override val isDeactivated = MutableListenableRef(false)

    // These need to be updated from outside, e.g., by CuebarController
    override val isTaskBarVisible = MutableListenableRef(true)
    override val isGestureNav = MutableListenableRef(taskbarActivityContext.isGestureNav)
    override val recentsButtonPosition = MutableListenableRef<Rect?>(null)

    private val _isTestMode = MutableListenableRef(false)
    override val isTestMode: ListenableRef<Boolean> = _isTestMode

    // IME and Occlusion are hard to track from Launcher for other apps.
    private val _isImeVisible = MutableListenableRef(false)
    override val isImeVisible: MutableListenableRef<Boolean> = _isImeVisible

    private val _isOccludedBySystemUi = MutableListenableRef(false)
    override val isOccludedBySystemUi: MutableListenableRef<Boolean> = _isOccludedBySystemUi

    private val _isAmbientCueEnabled = MutableListenableRef(isAmbientCueSettingEnabled())
    override val isAmbientCueEnabled: ListenableRef<Boolean> = _isAmbientCueEnabled

    private val _ambientCueTimeoutMs = MutableListenableRef(getAmbientCueTimeoutMs())
    override val ambientCueTimeoutMs: ListenableRef<Int> = _ambientCueTimeoutMs

    private val _globallyFocusedTaskId = MutableListenableRef(INVALID_TASK_ID)
    override val globallyFocusedTaskId: ListenableRef<Int> = _globallyFocusedTaskId

    private val _frontTaskPackageName = MutableListenableRef("")
    override val frontTaskPackageName: ListenableRef<String> = _frontTaskPackageName

    private var debounceTaskJob: Job? = null

    // The hint ID of the current displayed hint. Used to determine if a
    // HintInvalidationInsight is for the current hint.
    private var currentHintId: UUID? = null

    // The timestamp of the current hint is generated. If an insight has an original
    // hint with a timestamp earlier than this, it should be ignored.
    private var currentHintGenerationTimestamp: Instant? = null

    /** Cached [ActivityId] from the active conversation context, used for autofill. */
    private var currentActivityId: ActivityId? = null
    /** Cached [AutofillId] from the active conversation context, used for autofill. */
    private var currentAutofillId: AutofillId? = null

    private val focusListener = AmbientCueFocusListener(WeakReference(this), bgExecutor)

    private var cueBarInsightListenerCleanup: AutoCloseable? = null

    init {
        isDeactivated.forEach(uiExecutor) { deactivated ->
            if (deactivated) {
                cueBarInsightProvider.clearCache()
            }
        }
        backgroundScope.launch {
            val taskInfo = ActivityManagerWrapper.getInstance().runningTask
            if (taskInfo != null) {
                withContext(uiExecutor.asCoroutineDispatcher()) {
                    if (_globallyFocusedTaskId.value == INVALID_TASK_ID) {
                        _globallyFocusedTaskId.dispatchValue(taskInfo.taskId)
                        _frontTaskPackageName.dispatchValue(
                            taskInfo.baseIntent?.component?.packageName ?: ""
                        )
                    }
                }
            }
        }
    }

    private fun launchPendingIntent(pendingIntent: PendingIntent) {
        val options = BroadcastOptions.makeBasic()
        options.isInteractive = true
        options.pendingIntentBackgroundActivityStartMode =
            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
        try {
            pendingIntent.send(options.toBundle())
        } catch (e: PendingIntent.CanceledException) {
            Log.e(TAG, "pending intent of $pendingIntent was canceled", e)
        }
    }

    /**
     * The [RunningTaskInfo] for the task that is currently in the foreground. Updated whenever a
     * new task moves to the front. Used to derive the package name for logging and for CueBar to
     * display itself when the user is actually looking at the target app by checking
     * globallyFocusedTaskId == targetTaskId in the viewmodel.
     */
    internal fun onTaskMovedToFront(runningTaskInfo: RunningTaskInfo) {
        debounceTaskJob?.cancel()
        debounceTaskJob =
            backgroundScope.launch {
                delay(DEBOUNCE_DELAY_MS)
                withContext(uiExecutor.asCoroutineDispatcher()) {
                    _globallyFocusedTaskId.dispatchValue(runningTaskInfo.taskId)
                    _frontTaskPackageName.dispatchValue(
                        runningTaskInfo.baseIntent?.component?.packageName ?: ""
                    )
                    debounceTaskJob = null
                }
            }
    }

    override fun updateActions(actionsBundle: AmbientCueActions) {
        Log.d(TAG, "updateActions: DISPATCHING: $actionsBundle")
        _actions.dispatchValue(actionsBundle)
    }

    private fun clearActions(loggingContext: AceLoggingContext?) {
        updateActions(AmbientCueActions(emptyList(), loggingContext))
    }

    private fun isAmbientCueSettingEnabled(): Boolean {
        val settingKey = appContext.resources.getString(R.string.ambientcue_setting_key)
        if (settingKey.isEmpty()) {
            Log.w(TAG, "settingKey not found, default to enabled")
            return true
        }
        return try {
            Settings.Secure.getInt(appContext.contentResolver, settingKey) == OPTED_IN
        } catch (e: Settings.SettingNotFoundException) {
            Log.w(TAG, "$settingKey not found, default to enabled")
            true
        }
    }

    private fun getAmbientCueTimeoutMs(): Int {
        return try {
            val timeout =
                Settings.Secure.getInt(
                    appContext.contentResolver,
                    Settings.Secure.ACCESSIBILITY_INTERACTIVE_UI_TIMEOUT_MS,
                )
            if (timeout == 0) AMBIENT_CUE_DEFAULT_TIMEOUT_MS else timeout
        } catch (e: Settings.SettingNotFoundException) {
            AMBIENT_CUE_DEFAULT_TIMEOUT_MS
        }
    }

    override fun dump(pw: PrintWriter, prefix: String) {
        pw.println("$prefix AmbientCueRepositoryImpl:")
        pw.println("$prefix isDeactivated: ${isDeactivated.value}")
        pw.println("$prefix isImeVisible: ${isImeVisible.value}")
        pw.println("$prefix isOccludedBySystemUi: ${isOccludedBySystemUi.value}")
        pw.println("$prefix isTaskBarVisible: ${isTaskBarVisible.value}")
        pw.println("$prefix isGestureNav: ${isGestureNav.value}")
        pw.println("$prefix actions: ${actions.value.actions.size} actions")
        pw.println("$prefix isAmbientCueEnabled: ${isAmbientCueEnabled.value}")
        pw.println("$prefix ambientCueTimeoutMs: ${ambientCueTimeoutMs.value}")
        pw.println("$prefix globallyFocusedTaskId: ${globallyFocusedTaskId.value}")
        pw.println("$prefix debounceTaskJob active: ${debounceTaskJob?.isActive == true}")
        pw.println("$prefix frontTaskPackageName: ${frontTaskPackageName.value}")
    }

    @OptIn(ExperimentalContracts::class)
    private fun ContextInsight.isIterableInsightCollection(): Boolean {
        contract { returns(true) implies (this@isIterableInsightCollection is InsightCollection) }
        return this is InsightCollection && !this.isPrototypeInsight<ClientActionInsight>()
    }

    private fun ContextInsight.flatten(): List<ContextInsight> {
        return if (this.isIterableInsightCollection()) {
            this.insights.flatMap { it.flatten() }
        } else {
            listOf(this)
        }
    }

    @VisibleForTesting
    fun onInsightReceived(insight: PublishedContextInsight, token: RenderToken) {
        val rawInsight = insight.getInsight()
        if (Log.isLoggable(TAG, Log.VERBOSE)) {
            Log.v(TAG, "onInsightReceived raw insight: $rawInsight")
        }
        if (!insightEligibleForCueBar(rawInsight)) {
            if (Log.isLoggable(TAG, Log.VERBOSE)) {
                Log.v(TAG, "insight ineligible for cue bar: $rawInsight")
            }
            return
        }

        val loggingContext = AceLoggingContext(insight, token)
        val actions = mapInsightToActions(loggingContext, rawInsight)

        val eligibleHint =
            rawInsight
                .flatten()
                .flatMap { it.originHints }
                .map { it.contextHint }
                .firstOrNull { hintEligibleForCueBar(it) }

        eligibleHint?.let { hint ->
            currentHintGenerationTimestamp =
                when (hint) {
                    is ContentCaptureConversationHint ->
                        hint.conversationEvent
                            .also { event ->
                                if (event is ConversationUpdateEvent) {
                                    currentActivityId = event.conversationData?.activityId
                                    currentAutofillId = event.conversationData?.inputBoxAutofillId
                                } else if (event is ConversationExitEvent) {
                                    currentActivityId = null
                                    currentAutofillId = null
                                    isDeactivated.dispatchValue(true)
                                }
                            }
                            .clientEventTimestamp
                    is BundleHint ->
                        hint.dataBundle.getLong(TIMESTAMP_MILLIS_KEY).let {
                            Instant.ofEpochMilli(it)
                        }
                    else -> null
                }
        }

        if (actions.isNotEmpty()) {
            // Update the current hint ID if the action is non-empty.
            eligibleHint?.let { currentHintId = it.hintId }
            isDeactivated.dispatchValue(false)
        } else {
            Log.i(TAG, "No actions, clear cuebar")
        }
        updateActions(AmbientCueActions(actions, loggingContext))
    }

    private fun hintEligibleForCueBar(contextHint: ContextHint): Boolean {
        return when (contextHint) {
            is BundleHint -> isValidBundleHint(contextHint)
            is ContentCaptureConversationHint -> isValidConversationHint(contextHint)
            else -> false
        }
    }

    private fun isValidConversationHint(contextHint: ContentCaptureConversationHint): Boolean {
        val event = contextHint.conversationEvent
        val isValidEvent = event is ConversationUpdateEvent || event is ConversationExitEvent

        val generationTimestamp = currentHintGenerationTimestamp
        val isValidTimestamp =
            generationTimestamp == null || event.clientEventTimestamp >= generationTimestamp
        if (!isValidTimestamp) {
            Log.i(
                TAG,
                "invalid timestamp for conversation hint: ${event.clientEventTimestamp} < $generationTimestamp",
            )
        }

        return isValidEvent && isValidTimestamp
    }

    private fun isValidBundleHint(contextHint: BundleHint): Boolean {
        if (!contextHint.dataBundle.getBoolean(RENDER_IN_CUE_BAR, false)) {
            return false
        }

        val generationTimestamp = currentHintGenerationTimestamp
        val currentHintTimestamp = contextHint.dataBundle.getLong(TIMESTAMP_MILLIS_KEY)
        val isValidTimestamp =
            generationTimestamp == null ||
                currentHintTimestamp == 0L ||
                currentHintTimestamp >= generationTimestamp.toEpochMilli()
        if (!isValidTimestamp) {
            Log.i(
                TAG,
                "invalid timestamp for bundle hint: ${currentHintTimestamp} < $generationTimestamp",
            )
        }
        return isValidTimestamp
    }

    private fun insightEligibleForCueBar(insight: ContextInsight): Boolean {
        if (insight.isIterableInsightCollection()) {
            return insight.insights.any { insightEligibleForCueBar(it) }
        }

        if (insight.originHints.any { it.contextHint is AutofillInlineRequestHint }) {
            // Always ignore the insight together with AutofillInlineRequestHint.
            return false
        }

        if (insight is HintInvalidationInsight) {
            Log.d(
                TAG,
                "cuebar HintInvalidationInsight: $insight, " + "currentHintId: $currentHintId",
            )
            return insight.invalidatedHintId == currentHintId
        }

        return insight.originHints.any { hintEligibleForCueBar(it.contextHint) }
    }

    @VisibleForTesting
    fun mapInsightToActions(
        loggingContext: AceLoggingContext,
        insight: ContextInsight,
    ): List<ActionModel> {
        Log.d(TAG, "cuebar eligible insight: $insight")
        if (insight.isIterableInsightCollection()) {
            return insight.insights.flatMap { mapInsightToActions(loggingContext, it) }
        }
        val hintToMap =
            insight.originHints.firstOrNull { hintEligibleForCueBar(it.contextHint) }
                ?: return emptyList()
        return mapContextInsightToAction(loggingContext, insight, hintToMap.contextHint)
    }

    @VisibleForTesting
    fun mapContextInsightToAction(
        loggingContext: AceLoggingContext,
        insight: ContextInsight,
        contextHint: ContextHint,
    ): List<ActionModel> {
        // Keep check here in case this method is called independently like in tests.
        if (insight.isIterableInsightCollection()) {
            return insight.insights.flatMap { child ->
                mapContextInsightToAction(loggingContext, child, contextHint)
            }
        }

        val display =
            when {
                insight is ActionableInsight -> insight.displayDetails
                insight is DisplayInsight -> insight.details
                insight.isPrototypeInsight<ClientActionInsight>() ->
                    insight.toPrototypeInsight<ClientActionInsight>()!!.insightDisplayDetails
                else -> return emptyList()
            }
        val actionType: String
        var activityId =
            if (contextHint is ContentCaptureConversationHint) {
                val conversationEvent = contextHint.conversationEvent
                (conversationEvent as? ConversationUpdateEvent)?.conversationData?.activityId
            } else if (contextHint is BundleHint) {
                contextHint.dataBundle.getParcelable<ActivityId>(EXTRA_ACTIVITY_ID)
            } else {
                null
            }
        val isEnabledWithImeVisible =
            insight.originHints
                .mapNotNull { it.contextHint as? BundleHint }
                .firstOrNull { it.hintTypeName == IME_VISIBILITY_HINT_TYPE }
                ?.dataBundle
                ?.getBoolean(EXTRA_ENABLED_WITH_IME_VISIBLE, false) ?: false
        val attributionDialogPendingIntent: PendingIntent? =
            insight.originHints
                .mapNotNull { it.contextHint as? BundleHint }
                .firstOrNull { it.hintTypeName == ATTRIBUTION_INTENT_HINT_TYPE }
                ?.dataBundle
                ?.getParcelable(EXTRA_ATTRIBUTION_DIALOG_PENDING_INTENT)
        val oneTapEnabled =
            insight.originHints
                .mapNotNull { it.contextHint as? BundleHint }
                .firstOrNull { it.hintTypeName == ONE_TAP_HINT_TYPE }
                ?.dataBundle
                ?.getBoolean(EXTRA_ONE_TAP_ENABLED, false) ?: false
        val onPerformAction: () -> Unit
        var onLiveDataRequested: ((String) -> Unit)? = null
        val title = display.title.toString()
        var clientSessionId: String? = null
        var cardIds: List<String> = emptyList()
        when {
            insight is ActionableInsight -> {
                actionType = MA_ACTION_TYPE_NAME
                val action = insight.actionDetails
                val actionPendingIntent = action.pendingIntent
                // TODO(b/485706132): Update due to switchover to PendingIntent

                onPerformAction = {
                    reportInsightEvent(InsightEvent.EVENT_USER_TAP, insight, loggingContext)
                    when {
                        // 1. Remote Action Send
                        action.hasActionType(InsightActionDetails.ACTION_TYPE_REMOTE_ACTION) -> {
                            action.remoteAction?.actionIntent?.let { launchPendingIntent(it) }
                        }
                        // 2. Start Activity Intent
                        action.hasActionType(InsightActionDetails.ACTION_TYPE_PENDING_INTENT) -> {
                            actionPendingIntent?.let { launchPendingIntent(it) }
                        }
                        // 3. App Function Action
                        enablePersonalContextAppFunctionsSupport() &&
                            action.hasActionType(InsightActionDetails.ACTION_TYPE_APP_FUNCTION) -> {
                            action.remoteAppFunctionAction?.request?.let { request ->
                                executeAppFunctionAction(request)
                            }
                        }
                    }
                    ambientCueLogger.setFulfilledWithMaStatus()
                }
            }
            insight is DisplayInsight -> {
                actionType = MR_ACTION_TYPE_NAME
                val autofillId =
                    if (contextHint is ContentCaptureConversationHint) {
                        val conversationEvent = contextHint.conversationEvent
                        (conversationEvent as? ConversationUpdateEvent)
                            ?.conversationData
                            ?.inputBoxAutofillId
                    } else {
                        null
                    }
                onPerformAction = {
                    reportInsightEvent(InsightEvent.EVENT_USER_TAP, insight, loggingContext)
                    val token = activityId?.token
                    if (token != null && autofillId != null) {
                        autofillManager?.autofillRemoteApp(
                            autofillId,
                            title,
                            token,
                            activityId.taskId,
                        )
                    }
                    Log.d(TAG, "DisplayInsight ActionModel performed. Logging MR status.")
                    ambientCueLogger.setFulfilledWithMrStatus()
                }
            }
            enableSage() && insight.isPrototypeInsight<ClientActionInsight>() -> {
                val showCardParams =
                    try {
                        (insight.toPrototypeInsight<ClientActionInsight>()?.clientActionParams
                            as? ShowCardsParams)
                    } catch (e: RuntimeException) {
                        Log.e(TAG, "Failed to parse ClientActionInsight", e)
                        null
                    }
                if (
                    showCardParams == null ||
                        showCardParams.clientSessionId.isNullOrEmpty() ||
                        showCardParams.selectedCardIds.isNullOrEmpty()
                ) {
                    Log.w(TAG, "ClientActionInsight is missing clientSessionId or cardIds")
                    return emptyList()
                }
                clientSessionId = showCardParams.clientSessionId
                cardIds = showCardParams.selectedCardIds
                val liveDataQueryBundle = showCardParams.liveDataQueryBundle
                if (liveDataQueryBundle == null) {
                    Log.i(TAG, "Optional liveDataQueryBundle is null in ClientActionInsight")
                }
                actionType = CARD_ACTION_TYPE_NAME
                onPerformAction = {
                    reportInsightEvent(InsightEvent.EVENT_USER_TAP, insight, loggingContext)
                }
                if (liveDataQueryBundle != null) {
                    onLiveDataRequested = { hintId ->
                        liveDataIntentCreator
                            .createLiveDataIntent(liveDataQueryBundle, hintId)
                            ?.let { intent ->
                                Log.i(TAG, "ClientActionInsight ActionModel onLiveDataRequested.")
                                try {
                                    val options =
                                        BroadcastOptions.makeBasic().apply {
                                            setShareIdentityEnabled(true)
                                        }
                                    weakTaskbarActivityContext
                                        .get()
                                        ?.sendBroadcast(intent, null, options.toBundle())
                                } catch (e: Exception) {
                                    Log.e(TAG, "Failed to launch; broadcast failed", e)
                                }
                            } ?: Log.w(TAG, "Failed to create Live Data Intent")
                    }
                }
            }
            else -> {
                // Safe return if a new unhandled insight appears.
                return emptyList()
            }
        }

        val themeHint =
            insight.originHints
                .map { it.contextHint }
                .mapNotNull { it.toPrototypeHint<ThemeHint>() }
                .firstOrNull { it.type == ThemeType.SHOW_BRANDED_ICON }
        val showBrandedIcon = (themeHint?.data ?: false) && insight is DisplayInsight

        val attribution = display.subtitle?.toString()
        val contentDescription = display.contentDescription
        val providedDrawable =
            try {
                display.icon?.loadDrawable(weakTaskbarActivityContext.get())
            } catch (e: Exception) {
                Log.e(TAG, "Resource loading failed for ID: ${display.icon?.resId}", e)
                null
            }
        val iconDrawable =
            providedDrawable
                ?: if (showBrandedIcon) {
                    val context = weakTaskbarActivityContext.get()!!
                    val drawable = context.getDrawable(R.drawable.ic_branded_spark)!!
                    val colors =
                        intArrayOf(
                            context.getColor(android.R.color.system_primary_fixed),
                            context.getColor(android.R.color.system_accent1_500),
                        )
                    applyGradientToDrawable(context, drawable, colors)
                } else {
                    weakTaskbarActivityContext.get()?.getDrawable(R.drawable.ic_paste_spark)!!
                }
        return listOf(
            ActionModel(
                icon =
                    IconModel(
                        small = iconDrawable.mutate(),
                        large = iconDrawable.mutate(),
                        iconId = display.icon?.resPackage + "#" + display.icon?.resId,
                    ),
                label = title,
                attribution = attribution,
                onPerformAction = onPerformAction,
                onPerformSecondaryAction = {
                    Log.i(TAG, "AmbientCueRepositoryImpl: onPerformSecondaryAction")
                    reportInsightEvent(InsightEvent.EVENT_USER_LONG_PRESS, insight, loggingContext)
                    val pendingIntent = attributionDialogPendingIntent
                    if (pendingIntent != null) {
                        Log.i(TAG, "Performing secondary action: $pendingIntent")
                        launchPendingIntent(pendingIntent)
                    }
                },
                taskId = activityId?.taskId ?: INVALID_TASK_ID,
                actionType = actionType,
                index =
                    runCatching { loggingContext.publishedInsight.wrap().flatIndexOf(insight) }
                        .getOrNull()
                        ?.takeIf { it >= 0 },
                oneTapEnabled = oneTapEnabled,
                oneTapDelayMs = DEFAULT_ONE_TAP_DELAY_MS,
                isEnabledWithImeVisible = isEnabledWithImeVisible,
                clientSessionId = clientSessionId,
                cardIds = cardIds,
                onLiveDataRequested = onLiveDataRequested,
                contentDescription = contentDescription,
            )
        )
    }

    override fun reportCloseEvent(loggingContext: AceLoggingContext?) {
        if (loggingContext != null) {
            ambientCueAceLogger.reportInsightEvent(
                InsightEvent.EVENT_USER_DISMISS,
                loggingContext.publishedInsight,
                loggingContext.token,
            )
        }
    }

    /**
     * Handles egressed insights from Delegated UI hosted for Rich Cards.
     *
     * @param insight The [ContextInsight] that was egressed.
     */
    override fun onInsightEgressed(insight: ContextInsight, loggingContext: AceLoggingContext?) {
        val textToPaste =
            when {
                insight is DisplayInsight -> insight.details.title.toString()
                insight.isPrototypeInsight<ClientActionInsight>() -> {
                    val clientActionInsight = insight.toPrototypeInsight<ClientActionInsight>()
                    val params = clientActionInsight?.clientActionParams
                    if (params !is TextPasteParams) {
                        Log.w(
                            TAG,
                            "Cannot perform autofill: clientActionParams is not TextPasteParams",
                        )
                        return
                    }
                    params.text
                }
                else -> {
                    Log.w(TAG, "Received unknown egressed Insight: ${insight.javaClass.simpleName}")
                    return
                }
            }

        if (textToPaste.isEmpty()) {
            Log.w(TAG, "Cannot perform autofill: text to paste is empty")
            return
        }

        val activityToken = currentActivityId?.token
        val taskId = currentActivityId?.taskId
        val autofillId = currentAutofillId

        if (activityToken == null || taskId == null || autofillId == null) {
            Log.w(
                TAG,
                "Cannot perform autofill: Missing cached autofill parameters. " +
                    "activityToken=$activityToken, taskId=$taskId, autofillId=$autofillId",
            )
            return
        }

        // Immediately update to an empty actions list hide the CueBar upon text pasted in the
        // message text field.
        clearActions(loggingContext)
        autofillManager?.autofillRemoteApp(autofillId, textToPaste, activityToken, taskId)
            ?: Log.w(TAG, "Cannot perform autofill: autofillManager is null")
    }

    override fun connectToAce() {
        if (!isAmbientCueEnabled.value) {
            Log.d(TAG, "Ace listener register skipped: Ambient Cue setting is disabled.")
            return
        }
        Log.d(TAG, "connectToAce: connecting TO ACE and registering")
        cueBarInsightListenerCleanup?.close()
        cueBarInsightListenerCleanup =
            cueBarInsightProvider.state.forEach(uiExecutor) { insight ->
                if (insight != null) {
                    onInsightReceived(insight.contextInsight, insight.token)
                }
            }
        SystemUiProxy.INSTANCE[appContext].focusState.addListener(focusListener)
    }

    private fun reportInsightEvent(
        event: Int,
        childInsight: ContextInsight,
        loggingContext: AceLoggingContext,
    ) {
        ambientCueAceLogger.reportInsightEvent(
            event,
            loggingContext.publishedInsight,
            loggingContext.token,
            childInsight,
        )
    }

    override fun disconnectFromAce() {
        cueBarInsightListenerCleanup?.close()
        cueBarInsightListenerCleanup = null
        backgroundScope.cancel()
        SystemUiProxy.INSTANCE[appContext].focusState.removeListener(focusListener)
    }

    fun injectTestInsightForCueBar() {
        // In test, the listeners are not registered upon start up.
        SystemUiProxy.INSTANCE[appContext].focusState.addListener(focusListener)
        val testTitle = "Test Title"
        val testSubtitle = "Test Subtitle"
        val testContentDescription = "Test Content Description"
        _isTestMode.dispatchValue(true)
        val displayDetails =
            InsightDisplayDetails.Builder(testTitle)
                .setSubtitle(testSubtitle)
                .setContentDescription(testContentDescription)
                .build()
        val mockInsightBuilder = DisplayInsight.Builder(displayDetails)

        val bundle = Bundle().apply { putBoolean(RENDER_IN_CUE_BAR, true) }
        val hint = BundleHint.Builder().setDataBundle(bundle).build()

        val signedHint =
            PublishedContextHint.Builder(hint, SecretKeySpec(ByteArray(16), "HmacSHA256")).build()
        val mockInsight = mockInsightBuilder.addOriginHint(signedHint).build()
        val publishedInsight = PublishedContextInsight(mockInsight, UUID.randomUUID())
        val token = RenderToken(UUID.randomUUID(), "test_tag")
        cueBarInsightProvider.onInsightReceived(publishedInsight, token)
    }

    private fun executeAppFunctionAction(request: ExecuteAppFunctionRequest) {
        val appFunctionManager = appContext.getSystemService(AppFunctionManager::class.java)
        appFunctionManager?.executeAppFunction(
            request,
            uiExecutor,
            CancellationSignal(),
            object : OutcomeReceiver<ExecuteAppFunctionResponse, AppFunctionException> {
                override fun onResult(result: ExecuteAppFunctionResponse) {
                    Log.d(TAG, "AppFunction execution complete.")
                }

                override fun onError(e: AppFunctionException) {
                    Log.e(TAG, "Error in executing AppFunction", e)
                }
            },
        )
    }

    companion object {
        // In-coming intent extras from the intelligent service.
        @VisibleForTesting const val EXTRA_ACTIVITY_ID = "activityId"
        @VisibleForTesting const val EXTRA_AUTOFILL_ID = "autofillId"
        @VisibleForTesting
        const val EXTRA_ATTRIBUTION_DIALOG_PENDING_INTENT = "attributionDialogPendingIntent"
        @VisibleForTesting const val EXTRA_ACTION_TYPE = "actionType"
        private const val ONE_TAP_HINT_TYPE = "oneTapHint"
        private const val EXTRA_ONE_TAP_ENABLED = "oneTapEnabled"
        private const val DEFAULT_ONE_TAP_DELAY_MS = 200L
        @VisibleForTesting const val EXTRA_ENABLED_WITH_IME_VISIBLE = "enabledWithImeVisible"
        const val RENDER_IN_CUE_BAR = "renderInCueBar"
        const val TIMESTAMP_MILLIS_KEY = "timestampMillis"

        // Key to identify the specific BundleHint for IME visibility
        @VisibleForTesting const val IME_VISIBILITY_HINT_TYPE = "imeVisibilityHint"

        // Timeout to hide cuebar if it wasn't interacted with
        private const val TAG = "AmbientCueRepository"
        private const val DEBUG = false
        private const val INVALID_TASK_ID = ActivityTaskManager.INVALID_TASK_ID
        @VisibleForTesting const val OPTED_IN = 0x10
        const val DEBOUNCE_DELAY_MS = 100L
        private const val AMBIENT_CUE_DEFAULT_TIMEOUT_MS = 30_000
        @VisibleForTesting const val MA_ACTION_TYPE_NAME = "ma"
        @VisibleForTesting const val MR_ACTION_TYPE_NAME = "mr"
        @VisibleForTesting const val CARD_ACTION_TYPE_NAME = "richcard"

        private const val ATTRIBUTION_INTENT_HINT_TYPE = "attributionIntentHint"

        @VisibleForTesting
        @JvmStatic
        fun applyGradientToDrawable(
            context: Context,
            drawable: Drawable,
            colors: IntArray,
        ): Drawable {
            if (colors.size < 2) {
                return drawable
            }
            val width = drawable.intrinsicWidth
            val height = drawable.intrinsicHeight
            if (width <= 0 || height <= 0) {
                return drawable
            }

            val bitmap = createBitmap(width, height)
            val canvas = Canvas(bitmap)

            val mutated = drawable.mutate()
            mutated.setTint(Color.WHITE)
            mutated.setBounds(0, 0, width, height)
            mutated.draw(canvas)

            val paint =
                Paint().apply {
                    shader =
                        LinearGradient(
                            0f,
                            0f,
                            width.toFloat(),
                            height.toFloat(),
                            colors,
                            null,
                            Shader.TileMode.CLAMP,
                        )
                    xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
                }

            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

            return bitmap.toDrawable(context.resources)
        }
    }
}

private class AmbientCueFocusListener(
    private val repositoryRef: WeakReference<AmbientCueRepositoryImpl>,
    private val bgExecutor: Executor,
) : FocusState.FocusChangeListener {

    override fun onFocusedTaskChanged(focusedTaskInfo: RunningTaskInfo) {
        val repository = repositoryRef.get() ?: return
        // Defer to background executor to handle any non-UI work since TaskStackChangeListener
        // can be called on a Binder thread. This then dispatches to the UI executor inside the
        // repository.
        bgExecutor.execute { repository.onTaskMovedToFront(focusedTaskInfo) }
    }
}
