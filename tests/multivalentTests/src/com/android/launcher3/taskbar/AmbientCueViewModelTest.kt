/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.launcher3.taskbar

import android.app.ActivityTaskManager
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.platform.test.annotations.RequiresFlagsEnabled
import android.platform.test.flag.junit.DeviceFlagsValueProvider
import android.service.personalcontext.RenderToken
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.DisplayInsight
import android.service.personalcontext.insight.PublishedContextInsight
import android.service.personalcontext.insight.interaction.InsightEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.cuebar.data.ActionModel
import com.android.cuebar.data.AmbientCueActions
import com.android.cuebar.data.CueBarPrefs
import com.android.cuebar.data.IconModel
import com.android.cuebar.data.TaskbarSessionInfo
import com.android.cuebar.domain.interactor.AmbientCueInteractor
import com.android.cuebar.logger.AceLoggingContext
import com.android.cuebar.logger.AmbientCueAceLogger
import com.android.cuebar.logger.AmbientCueLogger
import com.android.cuebar.ui.viewmodel.AmbientCueViewModel
import com.android.cuebar.ui.viewmodel.PillStyleViewModel
import com.android.launcher3.Flags
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.MutableListenableStream
import com.android.systemui.shared.Flags.FLAG_ENABLE_SAGE
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.mock
import org.mockito.Mockito.never
import org.mockito.Mockito.times
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when`
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.anyOrNull

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class AmbientCueViewModelTest {

    @get:Rule(order = 0) val checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule()

    @Mock private lateinit var mockInteractor: AmbientCueInteractor
    @Mock private lateinit var mockCueBarPrefs: CueBarPrefs
    @Mock private lateinit var mockTaskbarSessionInfo: TaskbarSessionInfo
    @Mock private lateinit var mockAmbientCueLogger: AmbientCueLogger
    @Mock private lateinit var mockAmbientCueAceLogger: AmbientCueAceLogger
    @Mock private lateinit var mockIconModel: IconModel
    @Mock private lateinit var mockDrawable: Drawable

    private val testScheduler = TestCoroutineScheduler()
    private val testDispatcher = UnconfinedTestDispatcher(testScheduler)
    private val testScope = TestScope(testDispatcher)

    // Mock Executors
    private val uiExecutor: Executor = Executor { it.run() }

    // Real ListenableRefs to be returned by the mock Interactor
    private val actionsRef =
        MutableListenableRef<AmbientCueActions>(AmbientCueActions(emptyList(), null))
    private val isOccludedRef = MutableListenableRef(false)
    private val isDeactivatedRef = MutableListenableRef(false)
    private val isAmbientCueEnabledRef = MutableListenableRef(true)
    private val isGestureNavRef = MutableListenableRef(true)
    private val isTaskBarVisibleRef = MutableListenableRef(true)
    private val recentsButtonPositionRef = MutableListenableRef<Rect?>(null)
    private val globallyFocusedTaskIdRef = MutableListenableRef(TASK_ID)
    private val isImeVisibleRef = MutableListenableRef(false)
    private val frontTaskPackageNameRef = MutableListenableRef("com.example")
    private val isTestModeRef = MutableListenableRef(false)
    private val ambientCueTimeoutMsRef = MutableListenableRef(30000)
    private val sessionChangesStream = MutableListenableStream<Unit>()

    private lateinit var viewModel: AmbientCueViewModel

    @Before
    fun setup() {
        MockitoAnnotations.openMocks(this)
        Dispatchers.setMain(testDispatcher)

        `when`(mockIconModel.small).thenReturn(mockDrawable)
        `when`(mockIconModel.large).thenReturn(mockDrawable)
        `when`(mockIconModel.iconId).thenReturn("iconId")

        // Stub the property getters on mockInteractor to return real MutableListenableRefs
        `when`(mockInteractor.actions).thenReturn(actionsRef)
        `when`(mockInteractor.isOccludedBySystemUi).thenReturn(isOccludedRef)
        `when`(mockInteractor.isDeactivated).thenReturn(isDeactivatedRef)
        `when`(mockInteractor.isAmbientCueEnabled).thenReturn(isAmbientCueEnabledRef)
        `when`(mockInteractor.isGestureNav).thenReturn(isGestureNavRef)
        `when`(mockInteractor.isTaskBarVisible).thenReturn(isTaskBarVisibleRef)
        `when`(mockInteractor.recentsButtonPosition).thenReturn(recentsButtonPositionRef)
        `when`(mockInteractor.globallyFocusedTaskId).thenReturn(globallyFocusedTaskIdRef)
        `when`(mockInteractor.isImeVisible).thenReturn(isImeVisibleRef)
        `when`(mockInteractor.frontTaskPackageName).thenReturn(frontTaskPackageNameRef)
        `when`(mockInteractor.isTestMode).thenReturn(isTestModeRef)
        `when`(mockInteractor.ambientCueTimeoutMs).thenReturn(ambientCueTimeoutMsRef)

        // Mock CueBarPrefs for onboarding
        `when`(mockCueBarPrefs.firstTimeShownAt).thenReturn(-1L)
        `when`(mockCueBarPrefs.longPressSeen).thenReturn(true)
        `when`(mockCueBarPrefs.changes).thenReturn(MutableListenableStream())

        // Stub TaskbarSessionInfo properties to answer from real references
        `when`(mockTaskbarSessionInfo.isOccludedBySystemUi).thenAnswer { isOccludedRef.value }
        `when`(mockTaskbarSessionInfo.isAmbientCueEnabled).thenAnswer {
            isAmbientCueEnabledRef.value
        }
        `when`(mockTaskbarSessionInfo.isGestureNav).thenAnswer { isGestureNavRef.value }
        `when`(mockTaskbarSessionInfo.isTaskBarVisible).thenAnswer { isTaskBarVisibleRef.value }
        `when`(mockTaskbarSessionInfo.recentsButtonPosition).thenAnswer {
            recentsButtonPositionRef.value
        }
        `when`(mockTaskbarSessionInfo.globallyFocusedTaskId).thenAnswer {
            globallyFocusedTaskIdRef.value
        }
        `when`(mockTaskbarSessionInfo.isImeVisible).thenAnswer { isImeVisibleRef.value }
        `when`(mockTaskbarSessionInfo.frontTaskPackageName).thenAnswer {
            frontTaskPackageNameRef.value
        }
        `when`(mockTaskbarSessionInfo.ambientCueTimeoutMs).thenAnswer {
            ambientCueTimeoutMsRef.value.toLong()
        }
        `when`(mockTaskbarSessionInfo.changes).thenReturn(sessionChangesStream)
    }

    private fun setupViewModel(isDesktopFormFactor: Boolean = false) {
        viewModel =
            AmbientCueViewModel(
                mockInteractor,
                mockCueBarPrefs,
                mockTaskbarSessionInfo,
                mockAmbientCueLogger,
                mockAmbientCueAceLogger,
                isDesktopFormFactor,
                testScope,
                uiExecutor,
            )
        // Activate View Model
        viewModel.activate()
    }

    // Helper functions to update the refs and manually trigger recalculation
    private fun updateActions(actions: List<ActionModel>) {
        actionsRef.dispatchValue(AmbientCueActions(actions, null))
    }

    private fun updateImeVisible(isVisible: Boolean) {
        isImeVisibleRef.dispatchValue(isVisible)
        sessionChangesStream.dispatchValue(Unit)
    }

    private fun updateOccluded(isOccluded: Boolean) {
        isOccludedRef.dispatchValue(isOccluded)
        sessionChangesStream.dispatchValue(Unit)
    }

    private fun updateDeactivated(isDeactivated: Boolean) {
        isDeactivatedRef.dispatchValue(isDeactivated)
    }

    private fun updateGloballyFocusedTaskId(taskId: Int) {
        globallyFocusedTaskIdRef.dispatchValue(taskId)
        sessionChangesStream.dispatchValue(Unit)
    }

    private fun createMockAction(
        label: String = ACTION,
        taskId: Int = TASK_ID,
        isEnabledWithIme: Boolean = false,
        attribution: String? = null,
        actionType: String = "ma",
        oneTapEnabled: Boolean = false,
        oneTapDelayMs: Long = 0L,
        onPerformAction: () -> Unit = {},
        onPerformSecondaryAction: () -> Unit = {},
        onLiveDataRequested: ((String) -> Unit)? = null,
        index: Int? = null,
    ): ActionModel {
        return ActionModel(
            icon = mockIconModel,
            label = label,
            onPerformAction = onPerformAction,
            onPerformSecondaryAction = onPerformSecondaryAction,
            onLiveDataRequested = onLiveDataRequested,
            taskId = taskId,
            actionType = actionType,
            isEnabledWithImeVisible = isEnabledWithIme,
            attribution = attribution,
            oneTapEnabled = oneTapEnabled,
            oneTapDelayMs = oneTapDelayMs,
            index = index,
        )
    }

    @Test
    fun init_defaultState_isVisibleFalse() = runTest {
        setupViewModel()
        assertThat(viewModel.isVisible).isFalse()
        assertThat(viewModel.actions).isEmpty()
        assertThat(viewModel.targetTaskId).isEqualTo(ActivityTaskManager.INVALID_TASK_ID)
    }

    @Test
    fun onUnfilteredActionsChange_nonEmpty_updatesStateAndBecomesVisible() = runTest {
        setupViewModel()
        val testActions = listOf(createMockAction("Action 1"))

        updateActions(testActions)

        assertThat(viewModel.targetTaskId).isEqualTo(TASK_ID)
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("Action 1")
        assertThat(viewModel.isVisible).isTrue()
        verify(mockAmbientCueLogger).setAmbientCueDisplayStatus(1, 0)
    }

    @Test
    fun onUnfilteredActionsChange_mapsOnLiveDataRequested() = runTest {
        setupViewModel()
        var onLiveDataRequestedCalledWith: String? = null
        val action =
            createMockAction(
                actionType = "richcard",
                onLiveDataRequested = { onLiveDataRequestedCalledWith = it },
            )

        updateActions(listOf(action))

        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].onLiveDataRequested).isNotNull()
        viewModel.actions[0].onLiveDataRequested!!.invoke(TEST_HINT)
        assertThat(onLiveDataRequestedCalledWith).isEqualTo(TEST_HINT)
    }

    @Test
    fun onUnfilteredActionsChange_mapsOnLiveDataRequested_deduplicatesSameHintId() = runTest {
        setupViewModel()
        var invocationCount = 0
        val action =
            createMockAction(actionType = "richcard", onLiveDataRequested = { invocationCount++ })

        updateActions(listOf(action))

        val mappedCallback = viewModel.actions[0].onLiveDataRequested
        assertThat(mappedCallback).isNotNull()

        // First request for "test_hint" passes through
        mappedCallback!!.invoke(TEST_HINT)
        assertThat(invocationCount).isEqualTo(1)

        // Second request for "test_hint" is deduplicated
        mappedCallback.invoke(TEST_HINT)
        assertThat(invocationCount).isEqualTo(1)

        // Request for new hint passes through
        mappedCallback.invoke("new_hint")
        assertThat(invocationCount).isEqualTo(2)
    }

    @Test
    fun onUnfilteredActionsChange_empty_debouncesAndHides() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction("Action 1")))
        assertThat(viewModel.isVisible).isTrue()

        updateActions(emptyList())
        assertThat(viewModel.isVisible).isTrue() // Should not hide immediately

        testScheduler.advanceTimeBy(AmbientCueViewModel.ACTIONS_DEBOUNCE_MS + 50)

        assertThat(viewModel.actions).isEmpty()
        assertThat(viewModel.isVisible).isFalse()
        assertThat(viewModel.targetTaskId).isEqualTo(ActivityTaskManager.INVALID_TASK_ID)
    }

    @Test
    fun onUnfilteredActionsChange_nonEmptyAfterDebounce_cancelsDebounce() = runTest {
        setupViewModel()
        updateActions(emptyList())
        testScheduler.advanceTimeBy(AmbientCueViewModel.ACTIONS_DEBOUNCE_MS / 2)
        updateActions(listOf(createMockAction("Action 2")))

        testScheduler.advanceTimeBy(AmbientCueViewModel.ACTIONS_DEBOUNCE_MS)

        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("Action 2")
        assertThat(viewModel.isVisible).isTrue()
    }

    @Test
    fun imeVisible_filtersActions_visibilityCorrect() = runTest {
        setupViewModel()
        val actionIme = createMockAction("IME OK", isEnabledWithIme = true)
        val actionNoIme = createMockAction("IME Blocked", isEnabledWithIme = false)
        updateActions(listOf(actionIme, actionNoIme))

        updateImeVisible(false)
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.actions).hasSize(2)

        updateImeVisible(true)
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("IME OK")

        updateImeVisible(false)
        testScheduler.advanceUntilIdle()
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.actions).hasSize(2)
    }

    @Test
    fun imeVisible_filtersAllActions_becomesInvisible() = runTest {
        setupViewModel()
        val actionNoIme1 = createMockAction("IME Blocked 1", isEnabledWithIme = false)
        val actionNoIme2 = createMockAction("IME Blocked 2", isEnabledWithIme = false)
        updateActions(listOf(actionNoIme1, actionNoIme2))

        updateImeVisible(false)
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.actions).hasSize(2)

        updateImeVisible(true)
        assertThat(viewModel.actions).isEmpty()
        assertThat(viewModel.isVisible).isFalse()
    }

    @Test
    fun isOccluded_becomesInvisible() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        assertThat(viewModel.isVisible).isTrue()

        updateOccluded(true)
        assertThat(viewModel.isVisible).isFalse()

        updateOccluded(false)
        assertThat(viewModel.isVisible).isTrue()
    }

    @Test
    fun isDeactivated_becomesInvisible() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        assertThat(viewModel.isVisible).isTrue()

        updateDeactivated(true)

        assertThat(viewModel.isVisible).isFalse()
    }

    @Test
    fun close_setsDeactivated_becomesInvisible() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        viewModel.close()

        verify(mockInteractor).setDeactivated(true)
        verify(mockInteractor).reportCloseEvent(anyOrNull())
        updateDeactivated(true)

        assertThat(viewModel.isVisible).isFalse()
        verify(mockAmbientCueLogger).setClickedCloseButtonStatus()
    }

    @Test
    fun timeout_setsDeactivated() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        assertThat(viewModel.isVisible).isTrue()

        val timeout = ambientCueTimeoutMsRef.value.toLong()
        testScheduler.advanceTimeBy(timeout + 100)

        verify(mockInteractor).setDeactivated(true)
    }

    @Test
    fun taskChange_updatesVisibility() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        updateGloballyFocusedTaskId(TASK_ID)
        assertThat(viewModel.isVisible).isTrue()

        updateGloballyFocusedTaskId(OTHER_TASK_ID)
        assertThat(viewModel.isVisible).isFalse()
        verify(mockAmbientCueLogger).setLoseFocusMillis()

        updateGloballyFocusedTaskId(TASK_ID)
        assertThat(viewModel.isVisible).isTrue()
    }

    @Test
    fun taskChange_whenExpanded_becomesInvisibleAndCollapses() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        updateGloballyFocusedTaskId(TASK_ID)
        viewModel.expand()
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.isExpanded).isTrue()

        // Change task, making it invisible
        updateGloballyFocusedTaskId(OTHER_TASK_ID)

        assertThat(viewModel.isVisible).isFalse()
        assertThat(viewModel.isExpanded).isFalse() // Should collapse
    }

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_ENABLE_CUE_BAR_DESKTOP_FORM_FACTOR)
    fun desktopFormFactor_usesDesktopLayout() = runTest {
        setupViewModel(isDesktopFormFactor = true)

        updateActions(listOf(createMockAction()))
        updateGloballyFocusedTaskId(TASK_ID)

        assertThat(viewModel.pillStyle).isEqualTo(PillStyleViewModel.DesktopPillStyle)
    }

    @Test
    fun onLongClick_richCardAction_invokesOnPerformLongClick() = runTest {
        setupViewModel()
        var longClicked = false
        val richCardAction =
            createMockAction(
                label = "Rich Card",
                actionType = "richcard",
                onPerformSecondaryAction = { longClicked = true },
            )
        updateActions(listOf(richCardAction))

        viewModel.onPillLongClick()
        testScheduler.advanceUntilIdle()

        assertThat(longClicked).isTrue()
    }

    @Test
    fun onPillLongClick_singleOneTapAction_invokesSecondaryAction() = runTest {
        setupViewModel()
        var secondaryActionPerformed = false
        val action =
            createMockAction(
                label = "Action",
                oneTapEnabled = true,
                onPerformSecondaryAction = { secondaryActionPerformed = true },
            )
        updateActions(listOf(action))

        viewModel.onPillLongClick()
        testScheduler.advanceUntilIdle()

        assertThat(secondaryActionPerformed).isTrue()
    }

    @Test
    fun onPillLongClick_multipleActionsWithOneTap_fallsBackToRichCard() = runTest {
        setupViewModel()
        var oneTapSecondaryActionPerformed = false
        var richCardSecondaryActionPerformed = false
        val oneTapAction =
            createMockAction(
                label = "Action",
                oneTapEnabled = true,
                onPerformSecondaryAction = { oneTapSecondaryActionPerformed = true },
            )
        val richCardAction =
            createMockAction(
                label = "Rich Card",
                actionType = "richcard",
                onPerformSecondaryAction = { richCardSecondaryActionPerformed = true },
            )
        updateActions(listOf(oneTapAction, richCardAction))

        viewModel.onPillLongClick()
        testScheduler.advanceUntilIdle()

        // Verifies that it does not invoke the one-tap action's secondary action when there are
        // multiple actions
        assertThat(oneTapSecondaryActionPerformed).isFalse()
        // Verifies that it falls back to the rich card's secondary action
        assertThat(richCardSecondaryActionPerformed).isTrue()
    }

    @Test
    fun onPillClicked_oneTapEnabledAndSingleAction_invokesOnPerformActionWithDelay() = runTest {
        setupViewModel()
        var actionPerformed = false
        val action =
            createMockAction(
                onPerformAction = { actionPerformed = true },
                oneTapEnabled = true,
                oneTapDelayMs = 100L,
            )
        updateActions(listOf(action))

        viewModel.onPillClicked(oneTapEnabled = true)

        // Before delay, action not performed
        assertThat(actionPerformed).isFalse()
        assertThat(viewModel.isExpanded).isFalse()

        testScheduler.advanceTimeBy(100L)
        testScheduler.advanceUntilIdle()

        assertThat(actionPerformed).isTrue()
        assertThat(viewModel.isExpanded).isFalse() // Should not expand
    }

    @Test
    fun onPillClicked_richCardActionPresent_invokesOnTriggerAndExpands() = runTest {
        setupViewModel()
        var triggerPerformed = false
        val richCardAction =
            createMockAction(
                label = "Rich Card",
                actionType = "richcard",
                onPerformAction = { triggerPerformed = true }, // onTrigger calls onPerformAction
                oneTapDelayMs = 200L,
            )
        updateActions(listOf(richCardAction))

        viewModel.onPillClicked(oneTapEnabled = false)

        assertThat(viewModel.isExpanded).isTrue()

        testScheduler.advanceUntilIdle()

        assertThat(triggerPerformed).isTrue()
    }

    @Test
    fun onPillClicked_cancelClick_cancelsAction() = runTest {
        setupViewModel()
        var actionPerformed = false
        val action =
            createMockAction(
                onPerformAction = { actionPerformed = true },
                oneTapEnabled = true,
                oneTapDelayMs = 100L,
            )
        updateActions(listOf(action))

        viewModel.onPillClicked(oneTapEnabled = true)
        viewModel.cancelClick()

        testScheduler.advanceTimeBy(100L)
        testScheduler.advanceUntilIdle()

        assertThat(actionPerformed).isFalse()
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_SAGE)
    fun onUnfilteredActionsChange_whenExpanded_postponesUpdate() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction("Action 1")))
        viewModel.expand()

        updateActions(listOf(createMockAction("Action 2")))

        // Should still show Action 1
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("Action 1")
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_SAGE)
    fun onCollapseAnimationCompleted_withPendingActions_updatesActions() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction("Action 1")))
        viewModel.expand()
        updateActions(listOf(createMockAction("Action 2")))

        viewModel.collapse()
        viewModel.onCollapseAnimationCompleted()

        testScheduler.advanceTimeBy(AmbientCueViewModel.PENDING_ACTIONS_DELAY_MS + 100)
        testScheduler.advanceUntilIdle()

        // Should now show Action 2
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("Action 2")
    }

    @Test
    @RequiresFlagsEnabled(FLAG_ENABLE_SAGE)
    fun close_clearsPendingActions() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction("Action 1")))
        viewModel.expand()
        updateActions(listOf(createMockAction("Action 2")))

        viewModel.close()
        viewModel.onCollapseAnimationCompleted()

        // Should NOT have updated to Action 2 because it was cleared
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].label).isEqualTo("Action 1")
    }

    @Test
    fun close_resetsExpandedState() = runTest {
        setupViewModel()
        updateActions(listOf(createMockAction()))
        viewModel.expand()
        assertThat(viewModel.isExpanded).isTrue()

        viewModel.close()

        assertThat(viewModel.isExpanded).isFalse()
    }

    @Test
    fun onPillClicked_defaultBehavior_expands() = runTest {
        setupViewModel()
        val action = createMockAction()
        updateActions(listOf(action))

        viewModel.onPillClicked(oneTapEnabled = false)

        assertThat(viewModel.isExpanded).isTrue()
    }

    @Test
    fun onInsightEgressed_keepsTransparent_andHidesOnInvalidation() = runTest {
        setupViewModel()

        // Setup active logging context
        val mockPublishedInsight = mock(PublishedContextInsight::class.java)
        val mockRenderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(mockPublishedInsight, mockRenderToken)
        val activeActions = AmbientCueActions(listOf(createMockAction()), loggingContext)

        // Dispatch active actions (starts session)
        actionsRef.dispatchValue(activeActions)
        updateGloballyFocusedTaskId(TASK_ID)
        viewModel.expand() // Start expanded
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.isExpanded).isTrue()

        val mockInsight = mock(DisplayInsight::class.java)
        viewModel.onInsightEgressed(mockInsight)

        // 1. Verify it enters fading state but does NOT hide or collapse yet
        assertThat(viewModel.isFadingForEgress).isTrue()
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.isExpanded).isTrue()

        // Advance virtual time until all egress delays complete and paste is triggered
        testScheduler.advanceUntilIdle()
        verify(mockInteractor).onInsightEgressed(mockInsight, loggingContext)
        verify(mockInteractor, never()).setDeactivated(true) // No deactivation called

        // 2. Simulate system invalidation (empty actions with cached context) arriving
        actionsRef.dispatchValue(AmbientCueActions(emptyList(), loggingContext))
        testScheduler.advanceTimeBy(AmbientCueViewModel.ACTIONS_DEBOUNCE_MS + 50)

        // 3. Verify it finally hides and collapses, and resets fading state
        assertThat(viewModel.isVisible).isFalse()
        assertThat(viewModel.isExpanded).isFalse()
        // Verify fading state stays true while hidden to keep exit slide invisible
        assertThat(viewModel.isFadingForEgress).isTrue()

        // 4. Verify it reports the EVENT_HIDE event using the preserved loggingContext
        verify(mockAmbientCueAceLogger)
            .reportInsightEvent(InsightEvent.EVENT_HIDE, mockPublishedInsight, mockRenderToken)

        // 5. Verify isFadingForEgress is reset to false when a new insight arrives (and becomes
        // visible again)
        actionsRef.dispatchValue(activeActions)
        assertThat(viewModel.isVisible).isTrue()
        assertThat(viewModel.isFadingForEgress).isFalse()
    }

    @Test
    fun onInsightEgressed_whenNotEgressable_doesNotFadeOrCallInteractor() = runTest {
        setupViewModel()

        val mockInsight = mock(ContextInsight::class.java)

        viewModel.onInsightEgressed(mockInsight)

        // Verifies it does NOT set fading to true, meaning it logs to Log.w and exits
        assertThat(viewModel.isFadingForEgress).isFalse()
        // verify interactor is NEVER called
        verify(mockInteractor, never()).onInsightEgressed(anyOrNull(), anyOrNull())
    }

    @Test
    fun onUnfilteredActionsChange_withActionIndices_reportsShowEventsWithChildIndices() = runTest {
        // Given an active logging context and actions with specific child indices
        setupViewModel()
        val mockPublishedInsight = mock(PublishedContextInsight::class.java)
        val mockRenderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(mockPublishedInsight, mockRenderToken)
        val firstAction = createMockAction(label = "Action 1", index = 0)
        val secondAction = createMockAction(label = "Action 2", index = 1)
        val actionsBundle = AmbientCueActions(listOf(firstAction, secondAction), loggingContext)

        // When actions are dispatched and cue becomes visible
        actionsRef.dispatchValue(actionsBundle)

        // Then EVENT_SHOW is reported for each unique child index
        verify(mockAmbientCueAceLogger)
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 0)
        verify(mockAmbientCueAceLogger)
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 1)
    }

    @Test
    fun recalculateStates_repeatedUpdates_deduplicatesShowEventsForLoggedIndices() = runTest {
        // Given actions with index 0 have already been logged for EVENT_SHOW
        setupViewModel()
        val mockPublishedInsight = mock(PublishedContextInsight::class.java)
        val mockRenderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(mockPublishedInsight, mockRenderToken)
        val action = createMockAction(label = "Action 1", index = 0)
        val actionsBundle = AmbientCueActions(listOf(action), loggingContext)
        actionsRef.dispatchValue(actionsBundle)

        // When session state changes trigger recalculation without changing actions
        sessionChangesStream.dispatchValue(Unit)

        // Then EVENT_SHOW is only reported once for index 0
        verify(mockAmbientCueAceLogger, times(1))
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 0)
    }

    @Test
    fun onUnfilteredActionsChange_newActionsDispatched_logsShowEventsForAllVisibleActions() = runTest {
        // Given an initial action with index 0 was logged
        setupViewModel()
        val mockPublishedInsight = mock(PublishedContextInsight::class.java)
        val mockRenderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(mockPublishedInsight, mockRenderToken)
        val initialAction = createMockAction(label = "Action 1", index = 0)
        actionsRef.dispatchValue(AmbientCueActions(listOf(initialAction), loggingContext))

        // When a new list of actions containing index 0 and index 1 is dispatched
        val secondAction = createMockAction(label = "Action 2", index = 1)
        actionsRef.dispatchValue(
            AmbientCueActions(listOf(initialAction, secondAction), loggingContext)
        )

        // Then EVENT_SHOW is logged for all actions in the new dispatch
        verify(mockAmbientCueAceLogger, times(2))
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 0)
        verify(mockAmbientCueAceLogger, times(1))
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 1)
    }

    @Test
    fun onUnfilteredActionsChange_mapsIndexToActionViewModel() = runTest {
        // Given an ActionModel configured with a specific index
        setupViewModel()
        val testAction = createMockAction(label = "Action", index = 42)

        // When the action is dispatched
        updateActions(listOf(testAction))

        // Then the resulting ActionViewModel retains the index
        assertThat(viewModel.actions).hasSize(1)
        assertThat(viewModel.actions[0].index).isEqualTo(42)
    }

    @Test
    fun taskChange_endsSessionAndStartsNewSession_resetsLoggedIndices() = runTest {
        // Given an initial session that logged EVENT_SHOW for index 0
        setupViewModel()
        val mockPublishedInsight = mock(PublishedContextInsight::class.java)
        val mockRenderToken = mock(RenderToken::class.java)
        val loggingContext = AceLoggingContext(mockPublishedInsight, mockRenderToken)
        val action = createMockAction(label = "Action 1", index = 0)
        val actionsBundle = AmbientCueActions(listOf(action), loggingContext)
        actionsRef.dispatchValue(actionsBundle)
        updateGloballyFocusedTaskId(TASK_ID)

        // When focus moves away ending the session, and returns starting a new session
        updateGloballyFocusedTaskId(OTHER_TASK_ID)
        updateGloballyFocusedTaskId(TASK_ID)

        // Then EVENT_SHOW is reported again for index 0 in the new session
        verify(mockAmbientCueAceLogger, times(2))
            .reportInsightEvent(InsightEvent.EVENT_SHOW, mockPublishedInsight, mockRenderToken, 0)
    }

    companion object {
        private const val TASK_ID = 123
        private const val OTHER_TASK_ID = 456
        private const val ACTION = "Action"
        private const val TEST_HINT = "test_hint"
    }
}
