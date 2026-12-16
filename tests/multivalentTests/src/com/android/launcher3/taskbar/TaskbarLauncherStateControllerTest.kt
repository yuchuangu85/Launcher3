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

package com.android.launcher3.taskbar

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Flags
import com.android.launcher3.Hotseat
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherInteractor
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherUiState
import com.android.launcher3.SplitScreenUiState
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.bubbles.stashing.BubbleStashController
import com.android.launcher3.taskbar.bubbles.stashing.BubbleStashController.BubbleLauncherState
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.DESKTOP_TASKBAR
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.TRANSIENT
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.TestUtil
import com.android.quickstep.HomeVisibilityState
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_AWAKE
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_WAKEFULNESS_TRANSITION
import com.android.systemui.shared.system.QuickStepContract.SystemUiStateFlags
import com.android.wm.shell.Flags.FLAG_BUBBLES_FIX_LAUNCHER_HOME
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarLauncherStateControllerTest {
    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val animatorTestRule = TaskbarAnimatorTestRule(this)
    @get:Rule(order = 3) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 4) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val bubbleControllers by taskbarUnitTestRule.delegate { it.bubbleControllers }
    private val taskbarStashController by taskbarUnitTestRule.delegate { it.taskbarStashController }

    private val bubbleBarViewController by lazy {
        bubbleControllers.orElseThrow().bubbleBarViewController
    }
    private val bubbleBarStashController by lazy {
        bubbleControllers.orElseThrow().bubbleStashController
    }
    private val taskbarLauncherStateController = TaskbarLauncherStateController()

    @Test
    @TaskbarMode(TRANSIENT)
    fun updateStateForSysuiFlags_singleTapPowerButton_stashTaskAndBubbleBarOnAnimationEnd() {
        initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        runOnTaskbarUiThreadSync {
            bubbleBarStashController.showBubbleBar(expandBubbles = true)
            animatorTestRule.advanceTimeBy(BubbleStashController.BAR_STASH_DURATION)
        }

        assertThat(bubbleBarStashController.isStashed).isFalse()
        assertThat(bubbleBarViewController.isExpanded).isTrue()

        runOnTaskbarUiThreadSync {
            // simulate the device going to sleep
            taskbarLauncherStateController.updateStateForSysuiFlags(
                SYSUI_STATE_WAKEFULNESS_TRANSITION and SYSUI_STATE_AWAKE.inv()
            )
            // Stash the taskbar.
            animatorTestRule.advanceTimeBy(taskbarStashController.stashDuration)
            // Stash the bubble bar.
            animatorTestRule.advanceTimeBy(BubbleStashController.BAR_STASH_DURATION)
        }

        assertThat(bubbleBarStashController.isStashed).isTrue()
        assertThat(bubbleBarViewController.isExpanded).isFalse()
    }

    @Test
    fun updateStateForSysuiFlags_doubleTapPowerButton_doesNotStashTaskAndBubbleBarOnAnimationEnd() {
        initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        runOnTaskbarUiThreadSync {
            bubbleBarStashController.showBubbleBar(expandBubbles = true)
            animatorTestRule.advanceTimeBy(BubbleStashController.BAR_STASH_DURATION)
        }

        assertThat(bubbleBarStashController.isStashed).isFalse()
        assertThat(bubbleBarViewController.isExpanded).isTrue()

        runOnTaskbarUiThreadSync {
            // simulate double tap
            taskbarLauncherStateController.updateStateForSysuiFlags(
                SYSUI_STATE_WAKEFULNESS_TRANSITION and SYSUI_STATE_AWAKE.inv()
            )
            taskbarLauncherStateController.updateStateForSysuiFlags(
                SYSUI_STATE_WAKEFULNESS_TRANSITION or SYSUI_STATE_AWAKE
            )
            animatorTestRule.advanceTimeBy(taskbarStashController.stashDuration)
        }

        assertThat(bubbleBarStashController.isStashed).isFalse()
        assertThat(bubbleBarViewController.isExpanded).isTrue()
    }

    @Test
    fun stateTransitionToQuickSwitchFromHome_isInAppBecomesTrue() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        runOnTaskbarUiThreadSync {
            // Ensure we are in a known state where the launcher is visible
            taskbarLauncherStateController.updateStateForFlag(
                TaskbarLauncherStateController.FLAG_ACTIVE,
                true,
            )
            taskbarLauncherStateController.applyState()
        }

        runOnTaskbarUiThreadSync {
            stateListener.onStateTransitionStart(LauncherState.QUICK_SWITCH_FROM_HOME)
            stateListener.onStateTransitionComplete(LauncherState.QUICK_SWITCH_FROM_HOME)
        }

        runOnTaskbarUiThreadSync {
            taskbarLauncherStateController.updateStateForFlag(
                TaskbarLauncherStateController.FLAG_ACTIVE,
                false,
            )
            taskbarLauncherStateController.applyState()
        }

        assertThat(taskbarStashController.isInApp).isTrue()
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testCancelGestureTransition_doesNotCloseSlideInViewImmediately() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController

        // 1. Simulate swipe-up transition to ALL_APPS starting
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.ALL_APPS) }
        assertThat(allAppsController.isOpen).isTrue()

        // 2. Simulate transition to NORMAL starts (gesture cancelled)
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.NORMAL) }

        // 3. Advance animator time to let any scheduled close animations execute
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(250L) }

        // 4. Verify overlay is still open (driven by progress, not closed by close animation)
        assertThat(allAppsController.isOpen).isTrue()

        // 5. Simulate transition completed to NORMAL
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionComplete(LauncherState.NORMAL) }

        // 6. Verify overlay is now fully closed
        assertThat(allAppsController.isOpen).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testCancelAtomicTransitionToAllApps_closesSlideInViewOnTransitionComplete() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController

        // 1. Non-gesture atomic transition to ALL_APPS starts
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.ALL_APPS) }
        assertThat(allAppsController.isOpen).isTrue()

        // 2. Atomic transition is cancelled mid-flight by transitioning back to NORMAL
        runOnTaskbarUiThreadSync {
            stateListener.onStateTransitionStart(LauncherState.NORMAL)
            stateListener.onStateTransitionComplete(LauncherState.NORMAL)
        }

        // 3. Verify overlay is fully closed and not stuck on screen
        assertThat(allAppsController.isOpen).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testNonAnimatedOpen_opensSlideInViewImmediately() {
        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController

        // 1. Open without animation (e.g. on orientation change re-open)
        runOnTaskbarUiThreadSync {
            allAppsController.show(/* animate= */ false, /* showKeyboard= */ false)
        }

        // 2. Verify overlay is open
        assertThat(allAppsController.isOpen).isTrue()
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testCancelGestureTransition_closesOverlayOnTransitionComplete() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController

        // 1. Gesture transition to ALL_APPS starts
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.ALL_APPS) }
        assertThat(allAppsController.isOpen).isTrue()

        // 2. Transition back to NORMAL starts (gesture cancelled)
        runOnTaskbarUiThreadSync {
            stateListener.onStateTransitionStart(LauncherState.NORMAL)
            stateListener.onStateTransitionComplete(LauncherState.NORMAL)
        }

        // 3. Verify overlay closes cleanly on transition completion
        assertThat(allAppsController.isOpen).isFalse()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testStateTransitionToAllApps_allAppsSurface_focusesSearchEditText() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController
        val overlayController =
            taskbarUnitTestRule.activityContext.controllers.taskbarOverlayController

        // 1. Transition to ALL_APPS starts
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.ALL_APPS) }
        assertThat(allAppsController.isOpen).isTrue()

        // 2. Advance animator time for attachment and open animation
        runOnTaskbarUiThreadSync {
            animatorTestRule.advanceTimeBy(overlayController.openDuration.toLong())
        }

        // 3. Verify search edit text received focus
        val hasFocus = TestUtil.getOnTaskbarUiThread {
            overlayController.requestWindow().appsView?.searchUiManager?.editText?.hasFocus()
        }
        assertThat(hasFocus).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testStateTransitionToAllApps_allAppsSurface_transientTaskbar_doesNotFocusSearchEditText() {
        val launcherInteractor = initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE)

        val listenerCaptor = argumentCaptor<StateManager.StateListener<LauncherState>>()
        verify(launcherInteractor).addStateListener(listenerCaptor.capture(), any())
        val stateListener = listenerCaptor.firstValue

        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController
        val overlayController =
            taskbarUnitTestRule.activityContext.controllers.taskbarOverlayController

        // 1. Transition to ALL_APPS starts
        runOnTaskbarUiThreadSync { stateListener.onStateTransitionStart(LauncherState.ALL_APPS) }
        assertThat(allAppsController.isOpen).isTrue()

        // 2. Advance animator time for attachment and open animation
        runOnTaskbarUiThreadSync {
            animatorTestRule.advanceTimeBy(overlayController.openDuration.toLong())
        }

        // 3. Verify search edit text did not receive focus
        val hasFocus = TestUtil.getOnTaskbarUiThread {
            overlayController.requestWindow().appsView?.searchUiManager?.editText?.hasFocus()
        }
        assertThat(hasFocus).isFalse()
    }

    @Test
    @EnableFlags(FLAG_BUBBLES_FIX_LAUNCHER_HOME)
    fun homeVisibilityState_flagEnabled_isHomeVisibleTrue_bubbleStateIsHome() {
        initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE, isHomeVisible = true)

        assertThat(bubbleBarStashController.launcherState).isEqualTo(BubbleLauncherState.HOME)
    }

    @Test
    @EnableFlags(FLAG_BUBBLES_FIX_LAUNCHER_HOME)
    fun homeVisibilityState_flagEnabled_isHomeVisibleFalse_bubbleStateIsInApp() {
        initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE, isHomeVisible = false)

        assertThat(bubbleBarStashController.launcherState).isEqualTo(BubbleLauncherState.IN_APP)
    }

    @Test
    @DisableFlags(FLAG_BUBBLES_FIX_LAUNCHER_HOME)
    fun homeVisibilityState_flagDisabled_launcherNotActive_bubbleStateIsInApp() {
        // Without the flag, if FLAG_ACTIVE is false, bubble state is IN_APP even if isHomeVisible
        // is true
        initForWakeTransitionWithBubbles(SYSUI_STATE_AWAKE, isHomeVisible = true)

        assertThat(bubbleBarStashController.launcherState).isEqualTo(BubbleLauncherState.IN_APP)
    }

    /** Initializes the controller for a wake transition with a transit taskbar and bubbles. */
    private fun initForWakeTransitionWithBubbles(
        @SystemUiStateFlags sysUiStateFlags: Long,
        isHomeVisible: Boolean = false,
    ): LauncherInteractor {
        val launcherStateManager =
            mock<StateManager<LauncherState, Launcher>> {
                on { state } doReturn LauncherState.NORMAL
            }
        val dp = taskbarUnitTestRule.activityContext.deviceProfile
        val mockedSplitScreenUiState =
            mock<SplitScreenUiState> { on { isSplitSelectActive } doReturn false }
        val mockedLauncherUiState =
            mock<LauncherUiState> {
                on { deviceProfileRef } doReturn MutableListenableRef(dp)
                on { splitScreenUiState } doReturn mockedSplitScreenUiState
                on { launcherState } doReturn LauncherState.NORMAL
                on { taskbarAlignmentChannelAlphaRef } doReturn MutableListenableRef(0f)
            }
        val mockView = mock<android.view.View>()
        val mockProperty = mock<android.util.FloatProperty<android.view.View>>()
        val factory =
            com.android.launcher3.util.MultiPropertyFactory(
                mockView,
                mockProperty,
                1,
                { a, b -> a + b },
            )
        val realMultiProperty = factory.get(0)
        val mockHotseat =
            mock<Hotseat> { on { getIconsTranslationX(any()) } doReturn realMultiProperty }
        val quickstepLauncher =
            mock<QuickstepLauncher> {
                on { deviceProfile } doReturn dp
                on { hotseat } doReturn mockHotseat
                on { stateManager } doReturn launcherStateManager
                on { launcherUiState } doReturn mockedLauncherUiState
            }
        val mockHomeVisibilityState =
            mock<HomeVisibilityState> { on { this.isHomeVisible } doReturn isHomeVisible }
        val launcherInteractor =
            spy(LauncherInteractor(quickstepLauncher, mock())) {
                doReturn(dp).whenever(mock).getDeviceProfile()
                doReturn(mockHomeVisibilityState).whenever(mock).homeVisibilityState
            }
        val controllers = taskbarUnitTestRule.activityContext.controllers
        runOnTaskbarUiThreadSync {
            taskbarLauncherStateController.init(
                controllers,
                launcherInteractor,
                mockedLauncherUiState,
                sysUiStateFlags,
                getTaskbarUiThread(),
            )
            taskbarStashController.toggleTaskbarStash() // Un-stashing the taskbar.
            bubbleBarViewController.setHiddenForBubbles(false) // Show the bubble bar.
        }
        return launcherInteractor
    }
}
