/*
 * Copyright (C) 2024 The Android Open Source Project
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

import android.os.SystemClock
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.WindowInsets
import android.view.WindowManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.Flags.FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX
import com.android.launcher3.Flags.enableTaskbarUiThread
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.TASKBAR_PINNING_IN_DESKTOP_FIRST_FULLSCREEN_MODE
import com.android.launcher3.LauncherPrefs.Companion.TASKBAR_PINNING_IN_DESKTOP_MODE
import com.android.launcher3.LauncherPrefs.Companion.TASKBAR_PINNING_IN_TOUCH_FIRST_MODE
import com.android.launcher3.QuickstepTransitionManager.PINNED_TASKBAR_TRANSITION_DURATION
import com.android.launcher3.R
import com.android.launcher3.desktop.DesktopStateProvider.getDesktopState
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.taskbar.StashedHandleViewController.ALPHA_INDEX_STASHED
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_BUBBLES
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_EDU_OPEN
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.asProperty
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IGNORE_IN_APP
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_DESKTOP_MODE_ON_CD
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_OVERVIEW
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_SECONDARY_LAUNCHER_ON_CD
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_STASHED_LAUNCHER_STATE
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_DEVICE_LOCKED
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_IME
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_IN_APP_AUTO
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_IN_OVERVIEW_FOR_TRANSLUCENT_APP
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_SMALL_SCREEN
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_SYSUI
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_TASKBAR_HIDDEN
import com.android.launcher3.taskbar.TaskbarStashController.TASKBAR_STASH_DURATION
import com.android.launcher3.taskbar.TaskbarStashController.TASKBAR_STASH_DURATION_FOR_IME
import com.android.launcher3.taskbar.TaskbarStashController.TASKBAR_STASH_DURATION_WITHOUT_ICON_ALIGNMENT
import com.android.launcher3.taskbar.TaskbarStashController.TRANSIENT_TASKBAR_STASH_ALPHA_DURATION
import com.android.launcher3.taskbar.TaskbarStashController.TRANSIENT_TASKBAR_STASH_DURATION
import com.android.launcher3.taskbar.TaskbarViewController.ALPHA_INDEX_STASH
import com.android.launcher3.taskbar.rules.SandboxParams
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.DESKTOP_TASKBAR
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.PINNED
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.THREE_BUTTONS
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.TRANSIENT
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule.UserSetupMode
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext_ModifiedComponent
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.RoboApiWrapper
import com.android.launcher3.util.RoboApiWrapper.convertToSpy
import com.android.systemui.shared.Flags.FLAG_SELECTIVE_DIALOG_TASKBAR_STASH
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_BUBBLES_EXPANDED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DIALOG_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DIALOG_STASH_TASKBAR
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_IME_VISIBLE
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN
import com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE
import com.android.window.flags.Flags.FLAG_SHOW_HOME_BEHIND_DESKTOP
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.TruthJUnit.assume
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.reset
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = TaskbarWindowSandboxContext_ModifiedComponent::class)
class TaskbarStashControllerTest {
    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1)
    val context =
        TaskbarWindowSandboxContext.create(
            params =
                SandboxParams(builderBase = mutatedComponentBuilder()) {
                    windowManagerSpy = it.windowManagerSpy
                }
        )
    @get:Rule(order = 2) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 3) val mockitoRule = MockitoJUnit.rule()
    @get:Rule(order = 4) val animatorTestRule = TaskbarAnimatorTestRule(this)
    @get:Rule(order = 5) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val stashController by taskbarUnitTestRule.delegate { it.taskbarStashController }
    private val viewController by taskbarUnitTestRule.delegate { it.taskbarViewController }
    private val stashedHandleViewController by
        taskbarUnitTestRule.delegate { it.stashedHandleViewController }
    private val dragLayerController by
        taskbarUnitTestRule.delegate { it.taskbarDragLayerController }
    private val autohideSuspendController by
        taskbarUnitTestRule.delegate { it.taskbarAutohideSuspendController }
    private val allAppsController by taskbarUnitTestRule.delegate { it.taskbarAllAppsController }
    private val bubbleBarViewController by
        taskbarUnitTestRule.delegate { it.bubbleControllers.orElseThrow().bubbleBarViewController }
    private val bubbleStashController by
        taskbarUnitTestRule.delegate { it.bubbleControllers.orElseThrow().bubbleStashController }
    private val insetsController by taskbarUnitTestRule.delegate { it.taskbarInsetsController }

    private val desktopVisibilityController: DesktopVisibilityController
        get() = DesktopVisibilityController.INSTANCE[context]

    private val activityContext by taskbarUnitTestRule::activityContext
    private lateinit var windowManagerSpy: WindowManager

    @After
    fun tearDown() {
        stashController.cancelTimeoutIfExists()
        reset(desktopVisibilityController)
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testInit_transientMode_stashedInApp() {
        assertThat(stashController.isStashedInApp).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testInit_pinnedMode_unstashedInApp() {
        assertThat(stashController.isStashedInApp).isFalse()
    }

    @Test
    @UserSetupMode
    @TaskbarMode(PINNED)
    fun testInit_userSetupWithPinnedMode_stashedInApp() {
        assertThat(stashController.isStashedInApp).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testSetSetupUiVisible_true_stashedInApp() {
        runOnTaskbarUiThreadSync { stashController.setSetupUIVisible(true) }
        assertThat(stashController.isStashedInApp).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testSetSetupUiVisible_false_unstashedInApp() {
        runOnTaskbarUiThreadSync { stashController.setSetupUIVisible(false) }
        assertThat(stashController.isStashedInApp).isFalse()
    }

    private fun testRecreateAsTransient_timeoutStarted() {
        var isPinned by TASKBAR_PINNING_IN_TOUCH_FIRST_MODE.asProperty(context)
        isPinned = true
        activityContext.controllers.sharedState?.taskbarWasPinned = true

        isPinned = false
        if (enableTaskbarUiThread()) {
            getInstrumentation().runOnMainSync {
                getTaskbarUiThread().execute {
                    assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()
                }
            }
        } else {
            assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()
        }
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testSupportsVisualStashing_transientMode_supported() {
        assertThat(stashController.supportsVisualStashing()).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testSupportsVisualStashing_pinnedMode_supported() {
        assertThat(stashController.supportsVisualStashing()).isTrue()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testSupportsVisualStashing_threeButtonsMode_unsupported() {
        assertThat(stashController.supportsVisualStashing()).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testGetStashDuration_transientMode() {
        if (!activityContext.controllers.taskbarRecentAppsController.canShowRecentApps) {
            assertThat(stashController.stashDuration).isEqualTo(TRANSIENT_TASKBAR_STASH_DURATION)
        } else {
            assertThat(stashController.stashDuration)
                .isEqualTo(TASKBAR_STASH_DURATION_WITHOUT_ICON_ALIGNMENT)
        }
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetStashDuration_pinnedMode() {
        assertThat(stashController.stashDuration).isEqualTo(PINNED_TASKBAR_TRANSITION_DURATION)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testGetStashDuration_inThreeButtonMode() {
        assertThat(stashController.stashDuration).isEqualTo(PINNED_TASKBAR_TRANSITION_DURATION)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsStashed_pinnedInApp_isUnstashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testIsStashed_transientInApp_isStashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testIsStashed_transientNotInApp_isUnstashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    fun testIsStashed_stashedInLauncherState_isStashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN,
    )
    fun testIsStashed_stashedInAppAutoOnHome_isStashed() {
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }
        LauncherPrefs.get(context).putSync(TASKBAR_PINNING_IN_DESKTOP_MODE.to(false))

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testPopupVisibilityChange_stashesTaskbarInDesktopMode() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            if (stashController.isStashed) {
                stashController.updateAndAnimatePinnedTaskbar(false)
                animatorTestRule.advanceTimeBy(stashController.stashDuration)
            }
        }
        assertThat(stashController.isStashed).isFalse()

        runOnTaskbarUiThreadSync { activityContext.onPopupVisibilityChanged(true) }
        assertThat(stashController.isStashed).isFalse()

        runOnTaskbarUiThreadSync {
            activityContext.onPopupVisibilityChanged(false)
            stashController.timeoutAlarm.finishAlarm()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testIsStashed_transientInOverview_isUnstashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsStashed_pinnedInOverviewWithIme_isStashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.updateStateForFlag(FLAG_STASHED_IME, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsStashed_inOverviewForTranslucentApp_isStashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.updateStateForFlag(FLAG_STASHED_IN_OVERVIEW_FOR_TRANSLUCENT_APP, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsStashed_pinnedTaskbarWithPinnedApp_isStashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.updateStateForFlag(FLAG_STASHED_SYSUI, true) // App pinned.
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    fun testIsStashed_secondaryDisplay_deviceLocked_isStashed() {
        val displayId = context.virtualDisplayRule.add()
        val secondaryActivityContext =
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(displayId))
        val secondaryStashController = secondaryActivityContext.controllers.taskbarStashController

        runOnTaskbarUiThreadSync {
            secondaryStashController.updateStateForFlag(FLAG_IN_DESKTOP_MODE_ON_CD, true)
            secondaryStashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, true)
            secondaryStashController.applyState(/* duration= */ 0)
        }

        assertThat(secondaryStashController.isStashed).isTrue()
    }

    @Test
    fun testIsStashed_secondaryDisplay_deviceUnlocked_isNotStashed() {
        val displayId = context.virtualDisplayRule.add()
        val secondaryActivityContext =
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(displayId))
        val secondaryStashController = secondaryActivityContext.controllers.taskbarStashController

        runOnTaskbarUiThreadSync {
            secondaryStashController.updateStateForFlag(FLAG_IN_DESKTOP_MODE_ON_CD, true)
            secondaryStashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, false)
            secondaryStashController.applyState(/* duration= */ 0)
        }

        assertThat(secondaryStashController.isStashed).isFalse()
    }

    @Test
    fun testIsInStashedLauncherState_flagUnset_false() {
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, false)
        assertThat(stashController.isInStashedLauncherState).isFalse()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testIsInStashedLauncherState_flagSetInThreeButtonsMode_false() {
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, true)
        assertThat(stashController.isInStashedLauncherState).isFalse()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsInStashedLauncherState_flagSetInPinnedMode_true() {
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, true)
        assertThat(stashController.isInStashedLauncherState).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsTaskbarVisibleAndNotStashing_pinnedButNotVisible_false() {
        runOnTaskbarUiThreadSync {
            viewController.taskbarIconAlpha.get(ALPHA_INDEX_STASH).value = 0f
        }
        assertThat(stashController.isTaskbarVisibleAndNotStashing).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testIsTaskbarVisibleAndNotStashing_visibleButStashed_false() {
        runOnTaskbarUiThreadSync {
            viewController.taskbarIconAlpha.get(ALPHA_INDEX_STASH).value = 1f
        }
        assertThat(stashController.isTaskbarVisibleAndNotStashing).isFalse()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testIsTaskbarVisibleAndNotStashing_pinnedAndVisible_true() {
        runOnTaskbarUiThreadSync {
            viewController.taskbarIconAlpha.get(ALPHA_INDEX_STASH).value = 1f
        }
        assertThat(stashController.isTaskbarVisibleAndNotStashing).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testGetTouchableHeight_isStashed_stashedHeight() {
        assertThat(stashController.touchableHeight).isEqualTo(stashController.stashedHeight)
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testGetTouchableHeight_unstashedTransientMode_heightAndBottomMargin() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, false)
            stashController.applyState(0)
        }

        val expectedHeight =
            activityContext.deviceProfile.taskbarProfile.run { height + bottomMargin }
        assertThat(stashController.touchableHeight).isEqualTo(expectedHeight)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetTouchableHeight_pinnedMode_taskbarHeight() {
        assertThat(stashController.touchableHeight)
            .isEqualTo(activityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testGetContentHeightToReportToApps_transientMode_stashedHeight() {
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(stashController.stashedHeight)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testGetContentHeightToReportToApps_threeButtonsMode_taskbarHeight() {
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(activityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetContentHeightToReportToApps_pinnedMode_taskbarHeight() {
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(activityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    @TaskbarMode(PINNED)
    @UserSetupMode
    fun testGetContentHeightToReportToApps_pinnedInSetupMode_setupWizardInsets() {
        stashController.mNavbarHiddenOverrideForTest = false
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(context.resources.getDimensionPixelSize(R.dimen.taskbar_suw_insets))
        stashController.mNavbarHiddenOverrideForTest = null
    }

    @Test
    @UserSetupMode
    fun testGetContentHeightToReportToApps_inExpressiveTheme_setupWizardInsets() {
        stashController.mNavbarHiddenOverrideForTest = true
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(stashController.stashedHeight)
        stashController.mNavbarHiddenOverrideForTest = null
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetContentHeightToReportToApps_pinnedModeButFolded_stashedHeight() {
        runOnTaskbarUiThreadSync {
            stashedHandleViewController.stashedHandleAlpha.get(ALPHA_INDEX_STASHED).value = 1f
            stashController.updateStateForFlag(FLAG_STASHED_SMALL_SCREEN, true)
        }
        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(stashController.stashedHeight)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetContentHeightToReportToApps_homeDisabledWhenFolded_zeroHeight() {
        runOnTaskbarUiThreadSync {
            stashedHandleViewController.stashedHandleAlpha.get(ALPHA_INDEX_STASHED).value = 1f
            stashedHandleViewController.setIsHomeButtonDisabled(true)
            stashController.updateStateForFlag(FLAG_STASHED_SMALL_SCREEN, true)
        }
        assertThat(stashController.contentHeightToReportToApps).isEqualTo(0)
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testGetTappableHeightToReportToApps_transientMode_zeroHeight() {
        assertThat(stashController.tappableHeightToReportToApps).isEqualTo(0)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testGetTappableHeightToReportToApps_pinnedMode_taskbarHeight() {
        assertThat(stashController.tappableHeightToReportToApps)
            .isEqualTo(activityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_unstashTaskbar_updatesState() {
        runOnTaskbarUiThreadSync { stashController.updateAndAnimateTransientTaskbar(false) }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_runUnstashAnimation_startsTaskbarTimeout() {
        runOnTaskbarUiThreadSync {
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testUpdateTaskbarTimeout_unPinnedTaskbarInDesktopMode_startsTaskbarTimeout() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }
        stashController.updateTaskbarTimeout(false)
        assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testUpdateTaskbarTimeout_pinnedTaskbarInDesktopMode_shouldNotStartsTaskbarTimeout() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, true)
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }
        stashController.updateTaskbarTimeout(false)
        assertThat(stashController.timeoutAlarm.alarmPending()).isFalse()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun shouldAllowTaskbarToAutoStash_ThreeButtonNavTaskbar() {
        assertThat(stashController.shouldAllowTaskbarToAutoStash()).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun shouldAllowTaskbarToAutoStash_transientTaskbar() {
        assertThat(stashController.shouldAllowTaskbarToAutoStash()).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun toggleTaskbarStash_autoStashedDesktopModeTaskbar() {
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        // Updating the preference will trigger the taskbar stash.
        runOnTaskbarUiThreadSync {
            stashController.updateStashStateForDesktopTaskbar(true)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isTrue()

        // First toggle unstashes the taskbar
        runOnTaskbarUiThreadSync {
            stashController.toggleTaskbarStash()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isFalse()

        // Second toggle stashes the taskbar again
        runOnTaskbarUiThreadSync {
            stashController.toggleTaskbarStash()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_finishTaskbarTimeout_taskbarStashes() {
        runOnTaskbarUiThreadSync {
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()

        runOnTaskbarUiThreadSync {
            stashController.timeoutAlarm.finishAlarm()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testOnTaskbarTimeout_stashingSuspended_doesNotStash() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        updateDesktopTaskbarInAppStateStashFlags(/* inApp= */ true, /* isHomeBehindDesktop= */ true)
        runOnTaskbarUiThreadSync {
            stashController.updateAndAnimatePinnedTaskbar(false)
            stashController.updateTaskbarTimeout(false)
        }
        assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()
        assertThat(stashController.isStashed).isFalse()

        // Suspend stashing due to dragging and fire timeout
        runOnTaskbarUiThreadSync {
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_DRAGGING, true)
            stashController.timeoutAlarm.finishAlarm()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }

        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_autoHideSuspendedForEdu_remainsUnstashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }

        runOnTaskbarUiThreadSync {
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_EDU_OPEN, true)
            stashController.updateAndAnimateTransientTaskbar(true)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_unstashTaskbarWithBubbles_bubbleBarUnstashes() {
        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.stashBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(false, true)
        }
        assertThat(bubbleStashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_unstashTaskbarWithoutBubbles_bubbleBarStashed() {
        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.stashBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(false, false)
        }
        assertThat(bubbleStashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_stashTaskbarWithBubbles_bubbleBarStashes() {
        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.showBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(true, true)
        }
        assertThat(bubbleStashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_whileNewBubbleAnimating_bubblesDoNotStash() {
        bubbleBarViewController.convertToSpy()
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(bubbleBarViewController).isNewBubbleAnimationRunningOrPending()
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.showBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(/* stash= */ true)
        }
        assertThat(bubbleStashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbarInSplitCreation_stashTaskbarWithBubbles_bubbleBarStashes() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_TASKBAR_HIDDEN, false)
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, true)
            stashController.applyState(0)
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.showBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(true, true)
        }
        assertThat(bubbleStashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_stashTaskbarWithoutBubbles_bubbleBarUnstashed() {
        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleStashController.showBubbleBarImmediate()
            stashController.updateAndAnimateTransientTaskbar(true, false)
        }
        assertThat(bubbleStashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUpdateAndAnimateTransientTaskbar_bubbleBarExpandedBeforeTimeout_expandedAfterwards() {
        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleBarViewController.animateExpanded(true)
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashController.timeoutAlarm.alarmPending()).isTrue()

        runOnTaskbarUiThreadSync {
            stashController.timeoutAlarm.finishAlarm()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(bubbleBarViewController.isExpanded).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testToggleTaskbarStash_pinnedMode_doesNothing() {
        runOnTaskbarUiThreadSync { stashController.toggleTaskbarStash() }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testToggleTaskbarStash_transientMode_unstashesTaskbar() {
        runOnTaskbarUiThreadSync { stashController.toggleTaskbarStash() }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testToggleTaskbarStash_twiceInTransientMode_stashesTaskbar() {
        runOnTaskbarUiThreadSync {
            stashController.toggleTaskbarStash()
            stashController.toggleTaskbarStash()
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testToggleTaskbarStash_notInAppWithTransientMode_doesNothing() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.applyState(0)
            stashController.toggleTaskbarStash()
        }
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testAnimateTransientTaskbar_bubblesShownInOverview_stashesTaskbar() {
        // Start in Overview. Should unstash Taskbar.
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, false)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()

        // Expand bubbles. Should stash Taskbar.
        runOnTaskbarUiThreadSync {
            stashController.updateStateForSysuiFlags(SYSUI_STATE_BUBBLES_EXPANDED, false)
            animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testAnimatePinnedTaskbar_imeShown_replacesIconsWithHandle() {
        try {
            activityContext.setImeDockedOverrideForTest(true)
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, false)
                animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION_FOR_IME)
            }
            assertThat(viewController.areIconsVisible()).isFalse()
            assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(PINNED)
    fun testAnimatePinnedTaskbar_imeHidden_replacesHandleWithIcons() {
        try {
            activityContext.setImeDockedOverrideForTest(true)
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, true)
                animatorTestRule.advanceTimeBy(0)
            }

            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(0, true)
                animatorTestRule.advanceTimeBy(0)
            }
            assertThat(stashedHandleViewController.isStashedHandleVisible).isFalse()
            assertThat(viewController.areIconsVisible()).isTrue()
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(PINNED)
    fun testAnimatePinnedTaskbar_imeHidden_verifyAnimationDuration() {
        try {
            activityContext.setImeDockedOverrideForTest(true)
            // Start with IME shown.
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, true)
                animatorTestRule.advanceTimeBy(0)
            }

            // Hide IME with animation.
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(0, false)
                // Fast forward without start delay.
                animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION_FOR_IME)
            }
            // Icons should not be visible yet due to start delay.
            assertThat(viewController.areIconsVisible()).isFalse()

            // Advance by start delay retroactively. Animation should complete.
            runOnTaskbarUiThreadSync {
                animatorTestRule.advanceTimeBy(stashController.taskbarStashStartDelayForIme)
            }
            assertThat(viewController.areIconsVisible()).isTrue()
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testAnimateThreeButtonsTaskbar_imeShown_hidesIconsAndBg() {
        try {
            activityContext.setImeDockedOverrideForTest(true)
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, false)
                animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION_FOR_IME)
            }
            assertThat(stashController.isStashed).isTrue()
            assertThat(viewController.areIconsVisible()).isFalse()
            assertThat(dragLayerController.imeBgTaskbar.value).isEqualTo(0)
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testAnimateThreeButtonsTaskbar_imeHidden_showsIconsAndBg() {
        try {
            activityContext.setImeDockedOverrideForTest(true)
            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, false)
                animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION_FOR_IME)
            }

            runOnTaskbarUiThreadSync {
                stashController.updateStateForSysuiFlags(0, false)
                animatorTestRule.advanceTimeBy(
                    TASKBAR_STASH_DURATION_FOR_IME + stashController.taskbarStashStartDelayForIme
                )
            }
            assertThat(viewController.areIconsVisible()).isTrue()
            assertThat(dragLayerController.imeBgTaskbar.value).isEqualTo(1)
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun testThreeButtonsTaskbarOnHome_homeShownBehindDesktop_showsIconsAndBg() {
        val desktopState = activityContext.getDesktopState()
        desktopState.convertToSpy()
        doReturn(true).whenever(desktopState).shouldShowHomeBehindDesktop(any())
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        taskbarUnitTestRule.recreateTaskbar()

        getInstrumentation().runOnMainSync {}
        assertThat(stashController.isStashed).isFalse()
        assertThat(viewController.areIconsVisible()).isTrue()
        assertThat(dragLayerController.imeBgTaskbar.value).isEqualTo(1)

        reset(desktopState)
    }

    @Test
    @TaskbarMode(PINNED)
    fun testSysuiStateImeShowingInApp_imeNotDocked_notStashedForIme() {
        try {
            activityContext.setImeDockedOverrideForTest(false)
            runOnTaskbarUiThreadSync {
                stashController.updateStateForFlag(FLAG_IN_APP, true)
                stashController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE, true)
            }

            assertThat(stashController.isStashed).isFalse()
        } finally {
            activityContext.setImeDockedOverrideForTest(null)
        }
    }

    @Test
    @TaskbarMode(PINNED)
    fun testUnlockTransition_pinnedMode_fadesOutHandle() {
        // Skip the test if we are currently running on a desktop device
        assume().that(activityContext.isDesktopFormFactor).isFalse()

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, true)
            stashController.applyState(0)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, false)
            stashController.applyState()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testUnlockTransition_transientMode_fadesOutHandleEarly() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, true)
            stashController.applyState(0)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_DEVICE_LOCKED, false)
            stashController.applyState()
            // Time it takes for just the handle to hide (full stash animation is longer).
            animatorTestRule.advanceTimeBy(TRANSIENT_TASKBAR_STASH_ALPHA_DURATION)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun unstashTaskbar_inApp_navBarForciblyShown() {
        val wmLayoutParamsCaptor = argumentCaptor<WindowManager.LayoutParams>()
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isFalse()
        assertThat(stashController.isStashedInApp).isFalse()

        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun stashTaskbar_inApp_withBubbleBarExpanded_navBarForciblyShown() {
        val wmLayoutParamsCaptor = argumentCaptor<WindowManager.LayoutParams>()
        runOnTaskbarUiThreadSync {
            // unstash taskbar in an app
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            stashController.updateAndAnimateTransientTaskbar(false)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)

            // suspend auto hide due to bubble bar and stash taskbar
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_BUBBLES, true)
            stashController.updateAndAnimateTransientTaskbar(
                /* stash= */ true,
                /* shouldBubblesFollow= */ false,
            )
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()
        assertThat(stashController.isStashedInApp).isTrue()

        // verify the nav bar window should be forcibly shown
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isTrue()

        // unsuspend auto hide and verify that the nav bar window is no longer forcibly shown
        runOnTaskbarUiThreadSync {
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_BUBBLES, false)
        }
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isFalse()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun stashTaskbar_taskbarAutohideSuspended_withForceShow_navBarForciblyShown() {
        val wmLayoutParamsCaptor = argumentCaptor<WindowManager.LayoutParams>()
        runOnTaskbarUiThreadSync {
            // stash taskbar in an app
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            stashController.updateAndAnimateTransientTaskbar(true)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()
        assertThat(stashController.isStashedInApp).isTrue()

        // verify the nav bar window is not forcibly shown
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isFalse()

        // suspend auto hide for bubbles and verify that the nav bar window is forcibly shown
        runOnTaskbarUiThreadSync {
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_BUBBLES, true)
        }
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun stashTaskbar_taskbarAutohideSuspended_withoutForceShow_navBarNotForciblyShown() {
        val wmLayoutParamsCaptor = argumentCaptor<WindowManager.LayoutParams>()
        runOnTaskbarUiThreadSync {
            // stash taskbar in an app
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            stashController.updateAndAnimateTransientTaskbar(true)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }
        assertThat(stashedHandleViewController.isStashedHandleVisible).isTrue()
        assertThat(stashController.isStashedInApp).isTrue()

        // verify the nav bar window is not forcibly shown
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isFalse()

        // suspend auto hide in a way that does not force show taskbar and verify that the nav bar
        // window is not forcibly shown
        runOnTaskbarUiThreadSync {
            autohideSuspendController.updateFlag(FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN, true)
        }
        verify(windowManagerSpy, atLeastOnce())
            .updateViewLayout(any(), wmLayoutParamsCaptor.capture())
        assertThat(isNavBarForciblyShown(wmLayoutParamsCaptor.lastValue.forciblyShownTypes))
            .isFalse()
    }

    @Test
    @TaskbarMode(PINNED)
    fun testNonDesktopModePinnedTaskbardoesNotAutoStash() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_TOUCH_FIRST_MODE, true)
        runOnTaskbarUiThreadSync {
            doReturn(false).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        updateDesktopTaskbarInAppStateStashFlags(
            /* inApp= */ true,
            /* isHomeBehindDesktop= */ false,
        )
        assertThat(stashController.shouldAllowTaskbarToAutoStash()).isFalse()
        assertThat(stashController.isStashed()).isFalse()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX)
    @DisableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testGetContentHeightToReportToApps_desktopModeUnpinned_onHome_returnsZeroHeight() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, false)
            stashController.applyState(0)
        }

        assertThat(stashController.contentHeightToReportToApps).isEqualTo(1)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testGetContentHeight_desktopTaskbarInFullscreen_autohiddenOnHome_returnsZeroHeight() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, false)
            stashController.applyState(0)
        }

        assertThat(stashController.contentHeightToReportToApps).isEqualTo(1)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testGetContentHeight_desktopTaskbarInFullscreenFeature_onHome_returnsZeroHeight() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, true)

        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, false)
            stashController.applyState(0)
        }

        assertThat(stashController.contentHeightToReportToApps)
            .isEqualTo(activityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testGetContentHeightToReportToApps_desktopModeUnpinned_inApp_returnsZero() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
        }

        assertThat(stashController.contentHeightToReportToApps).isEqualTo(1)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testGetContentHeightToReportToApps_desktopModeUnpinned_onHome_inFullscreen_returnsZero() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, false)
            stashController.applyState(0)
        }

        assertThat(stashController.contentHeightToReportToApps).isEqualTo(1)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX)
    fun testStateChange_inOverviewChanged_noWindowLayoutUpdate() {
        runOnTaskbarUiThreadSync { stashController.applyState(0) }
        clearInvocations(windowManagerSpy)

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.applyState(0)
        }

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.applyState(0)
        }

        verify(windowManagerSpy, never()).updateViewLayout(any(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testStateChange_inOverviewChanged_desktopTaskbarInFullscreenFeature_noWindowLayout() {
        runOnTaskbarUiThreadSync { stashController.applyState(0) }
        clearInvocations(windowManagerSpy)

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, true)
            stashController.applyState(0)
        }

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.applyState(0)
        }

        verify(windowManagerSpy, never()).updateViewLayout(any(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun testStateChange_desktopModeOnCdChanged_windowInsetsChangedCalled() {
        insetsController.convertToSpy()
        runOnTaskbarUiThreadSync { stashController.applyState(0) }
        clearInvocations(insetsController)

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_DESKTOP_MODE_ON_CD, true)
            stashController.applyState(0)
        }

        verify(insetsController).onTaskbarOrBubblebarWindowHeightOrInsetsChanged()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun testStateChange_desktopModeOnCdCleared_windowInsetsChangedCalled() {
        insetsController.convertToSpy()
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_DESKTOP_MODE_ON_CD, true)
            stashController.applyState(0)
        }
        clearInvocations(insetsController)

        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_DESKTOP_MODE_ON_CD, false)
            stashController.applyState(0)
        }

        verify(insetsController).onTaskbarOrBubblebarWindowHeightOrInsetsChanged()
    }

    @Test
    fun testGetContentHeightToReportToApps_secondaryDisplay_secondaryLauncherActive_returnsUnstashedHeight() {
        val displayId = context.virtualDisplayRule.add()
        val secondaryActivityContext =
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(displayId))
        val secondaryStashController = secondaryActivityContext.controllers.taskbarStashController

        runOnTaskbarUiThreadSync {
            secondaryStashController.updateStateForFlag(FLAG_IN_SECONDARY_LAUNCHER_ON_CD, true)
            secondaryStashController.applyState(/* duration= */ 0)
        }

        assertThat(secondaryStashController.contentHeightToReportToApps)
            .isEqualTo(secondaryActivityContext.deviceProfile.taskbarProfile.height)
    }

    @Test
    fun testStateChange_secondaryLauncherOnCdChanged_windowInsetsChangedCalled() {
        val displayId = context.virtualDisplayRule.add()
        val initialContext =
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(displayId))

        // Wait for the context to recreate if configuration changes are dispatched asynchronously.
        val secondaryActivityContext = awaitContextRecreation(displayId, initialContext)
        val secondaryStashController = secondaryActivityContext.controllers.taskbarStashController
        val secondaryInsetsController = secondaryActivityContext.controllers.taskbarInsetsController
        secondaryInsetsController.convertToSpy()

        runOnTaskbarUiThreadSync {
            secondaryStashController.updateStateForFlag(FLAG_IN_SECONDARY_LAUNCHER_ON_CD, false)
            secondaryStashController.applyState(0)
        }

        runOnTaskbarUiThreadSync {
            secondaryStashController.updateStateForFlag(FLAG_IN_SECONDARY_LAUNCHER_ON_CD, true)
            secondaryStashController.applyState(0)
        }

        verify(secondaryInsetsController, atLeastOnce())
            .onTaskbarOrBubblebarWindowHeightOrInsetsChanged()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testStateChange_stashPrefValueChange_windowLayoutUpdated() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        updateDesktopTaskbarInAppStateStashFlags(/* inApp= */ true, /* isHomeBehindDesktop= */ true)
        clearInvocations(windowManagerSpy)

        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, true)
        runOnTaskbarUiThreadSync { stashController.updateStashStateForDesktopTaskbar(true) }

        verify(windowManagerSpy, atLeastOnce()).updateViewLayout(any(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_SHOW_HOME_BEHIND_DESKTOP,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testStateChange_desktopModeChange_windowLayoutUpdated() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_FIRST_FULLSCREEN_MODE, false)
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, true)
        var testDesktopMode = true
        runOnTaskbarUiThreadSync {
            doAnswer { testDesktopMode }
                .whenever(desktopVisibilityController)
                .isInDesktopMode(context.displayId)
        }
        updateDesktopTaskbarInAppStateStashFlags(/* inApp= */ true, /* isHomeBehindDesktop= */ true)

        clearInvocations(windowManagerSpy)

        testDesktopMode = false
        assertThat(activityContext.showDesktopTaskbarForFreeformDisplay()).isTrue()
        updateDesktopTaskbarInAppStateStashFlags(
            /* inApp= */ true,
            /* isHomeBehindDesktop= */ false,
        )

        verify(windowManagerSpy, atLeastOnce()).updateViewLayout(any(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_SHOW_HOME_BEHIND_DESKTOP,
        FLAG_ENABLE_AUTOHIDDEN_DESKTOP_TASKBAR_INSETS_FIX,
    )
    fun testStateChange_desktopModeChange_noContentSizeChange_noWindowLayoutUpdate() {
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_FIRST_FULLSCREEN_MODE, true)
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, true)
        var testDesktopMode = true
        runOnTaskbarUiThreadSync {
            doAnswer { testDesktopMode }
                .whenever(desktopVisibilityController)
                .isInDesktopMode(context.displayId)
        }

        updateDesktopTaskbarInAppStateStashFlags(/* inApp= */ true, /* isHomeBehindDesktop= */ true)
        clearInvocations(windowManagerSpy)

        testDesktopMode = false
        assertThat(activityContext.showDesktopTaskbarForFreeformDisplay()).isTrue()
        updateDesktopTaskbarInAppStateStashFlags(
            /* inApp= */ true,
            /* isHomeBehindDesktop= */ false,
        )

        testDesktopMode = true
        updateDesktopTaskbarInAppStateStashFlags(/* inApp= */ true, /* isHomeBehindDesktop= */ true)

        verify(windowManagerSpy, never()).updateViewLayout(any(), any())
    }

    @Test
    @TaskbarMode(PINNED)
    @EnableFlags(FLAG_SELECTIVE_DIALOG_TASKBAR_STASH)
    fun testUpdateStateForSysuiFlags_selectiveStashingEnabled_stashesOnlyOnNewFlag() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()

        // Only SYSUI_STATE_DIALOG_SHOWING is set. Should NOT stash.
        runOnTaskbarUiThreadSync {
            stashController.updateStateForSysuiFlags(SYSUI_STATE_DIALOG_SHOWING.toLong(), false)
            animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION)
        }
        assertThat(stashController.isStashed).isFalse()

        // SYSUI_STATE_DIALOG_STASH_TASKBAR is set. Should stash.
        runOnTaskbarUiThreadSync {
            stashController.updateStateForSysuiFlags(SYSUI_STATE_DIALOG_STASH_TASKBAR, false)

            animatorTestRule.advanceTimeBy(TASKBAR_STASH_DURATION)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    private fun isNavBarForciblyShown(forciblyShownTypes: Int): Boolean =
        (forciblyShownTypes and WindowInsets.Type.navigationBars()) != 0

    private fun updateDesktopTaskbarInAppStateStashFlags(
        inApp: Boolean,
        isHomeBehindDesktop: Boolean,
    ) {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, inApp)
            stashController.updateStateForFlag(
                FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                isHomeBehindDesktop,
            )
            stashController.updateStashStateForDesktopTaskbar(false)
            stashController.applyState(0)
            animatorTestRule.advanceTimeBy(0)
        }
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN,
    )
    fun testIsStashed_openingAppFromHomeWithIgnoreInApp_remainsStashed() {
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        // Set preference to FALSE to enable autohide
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        // 1. Start on home and let it stash based on preference
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStashStateForDesktopTaskbar(true)
        }
        assertThat(stashController.isStashed).isTrue()

        // 2. Simulate opening an app (Transition Starts)
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, true)
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
        }

        // Taskbar should remain stashed during transition
        assertThat(stashController.isStashed).isTrue()

        // 3. Simulate Transition Ends (Reset ignore flag)
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, false)
            stashController.applyState(0)
        }

        // Taskbar should still remain stashed after transition ends
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN,
    )
    fun testIsStashed_openingAppFromHomeWithIgnoreInApp_homeBehindDesktop_remainsUnstashed() {
        // 1. Start on home
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)

            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_IN_OVERVIEW, false)
            stashController.updateStashStateForDesktopTaskbar(true)
        }
        assertThat(stashController.isStashed).isFalse()

        // 2. Simulate opening an app with FLAG_IGNORE_IN_APP and
        // FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, true)
            stashController.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP, true)
            stashController.applyState(0)
        }

        // Taskbar should remain unstashed during transition
        assertThat(stashController.isStashed).isFalse()

        // 3. Simulate Transition Ends (Reset ignore flag)
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, false)
            stashController.applyState(0)
        }

        // Taskbar should still remain unstashed after transition ends
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN,
    )
    fun testOnImeInsetChanged_duringAppLaunchWithIgnoreInApp_remainsUnstashed() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.applyState(0)
        }
        assertThat(stashController.isStashed).isFalse()

        // Simulate app launch starting where FLAG_IN_APP is false but
        // FLAG_STASHED_IN_APP_AUTO is set.
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, true)
            stashController.updateStateForFlag(FLAG_IN_APP, false)
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, true)
        }
        assertThat(stashController.isStashed).isFalse()

        // Simulate window layout traversal invoking onImeInsetChanged
        runOnTaskbarUiThreadSync {
            stashController.onImeInsetChanged()
            animatorTestRule.advanceTimeBy(0)
        }

        // Taskbar should not be stashed when the IME inset change is called.
        assertThat(stashController.isStashed).isFalse()
    }

    @Test
    @EnableFlags(
        FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        FLAG_ENABLE_DESKTOP_TASKBAR_AUTOHIDE_ON_HOMESCREEN,
    )
    fun testAllAppsOpen_desktopTaskbarMode_preventsAutoStash() {
        whenever(desktopVisibilityController.isInDesktopMode(context.displayId)).thenReturn(true)
        LauncherPrefs.get(context).put(TASKBAR_PINNING_IN_DESKTOP_MODE, false)

        // Simulate taskbar being auto-stashed
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, true)
            stashController.applyState(0)
            animatorTestRule.advanceTimeBy(0)
        }
        assertThat(stashController.isStashed).isTrue()

        // Simulate showing All Apps in desktop mode -> Taskbar should unstash
        runOnTaskbarUiThreadSync {
            allAppsController.show(/* animate= */ false, /* showKeyboard= */ false)
            animatorTestRule.advanceTimeBy(0)
        }
        assertThat(stashController.isStashed).isFalse()

        // Simulate closing All Apps -> Taskbar should return to stashed state
        runOnTaskbarUiThreadSync {
            allAppsController.close(/* animate= */ false)
            animatorTestRule.advanceTimeBy(0)
        }
        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testPlayTaskbarBackgroundAlphaAnimation_cueBarVisible_doesNotAnimate() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            activityContext.controllers.sharedState?.cueBarVisible = true
            val backgroundAlpha =
                activityContext.controllers.taskbarDragLayerController
                    .backgroundRendererAlphaForStash
            backgroundAlpha.value = 0f

            stashController.playTaskbarBackgroundAlphaAnimation()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)

            assertThat(backgroundAlpha.value).isEqualTo(0f)
        }
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun testPlayTaskbarBackgroundAlphaAnimation_cueBarNotVisible_animatesToVisible() {
        runOnTaskbarUiThreadSync {
            stashController.updateStateForFlag(FLAG_IN_APP, true)
            stashController.applyState(0)
            activityContext.controllers.sharedState?.cueBarVisible = false
            val backgroundAlpha =
                activityContext.controllers.taskbarDragLayerController
                    .backgroundRendererAlphaForStash
            backgroundAlpha.value = 0f

            stashController.playTaskbarBackgroundAlphaAnimation()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)

            assertThat(backgroundAlpha.value).isEqualTo(1f)
        }
    }

    private fun awaitContextRecreation(
        displayId: Int,
        initialContext: TaskbarActivityContext,
    ): TaskbarActivityContext {
        var secondaryActivityContext = initialContext
        val startTime = SystemClock.elapsedRealtime()
        while (SystemClock.elapsedRealtime() - startTime < 500) {
            flushLoopers()
            val currentContext = taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(displayId)
            if (currentContext != null && currentContext != secondaryActivityContext) {
                secondaryActivityContext = currentContext
                // Flushed loopers again to ensure the recreated context is fully initialized.
                flushLoopers()
                break
            }
        }
        return secondaryActivityContext
    }

    private fun flushLoopers() {
        RoboApiWrapper.waitForLooperSync(android.os.Looper.getMainLooper())
        RoboApiWrapper.waitForLooperSync(getTaskbarUiThread().looper)
    }
}

private fun TaskbarStashController.updateStateForFlag(flag: Int, value: Boolean) {
    updateStateForFlag(flag.toLong(), value)
}
