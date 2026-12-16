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

import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Flags as LauncherFlags
import com.android.launcher3.Hotseat
import com.android.launcher3.LauncherInteractor
import com.android.launcher3.LauncherUiState
import com.android.launcher3.taskbar.LauncherTaskbarUIController.IME_PROGRESS_INDEX
import com.android.launcher3.taskbar.LauncherTaskbarUIController.MINUS_ONE_PAGE_PROGRESS_INDEX
import com.android.launcher3.taskbar.LauncherTaskbarUIController.SYSUI_SURFACE_PROGRESS_INDEX
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.THREE_BUTTONS
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.SafeCloseable
import com.android.quickstep.HomeVisibilityState
import com.android.wm.shell.shared.IHomeTransitionListener
import com.android.wm.shell.shared.IShellTransitions
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class LauncherTaskbarUIControllerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val sandboxContext = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarModeRule = TaskbarModeRule(sandboxContext)
    @get:Rule(order = 3)
    val taskbarUnitTestRule =
        TaskbarUnitTestRule(sandboxContext) {
            setupLauncherMock()
            setupUIController()
        }

    private val launcher = mock<QuickstepLauncher>()
    private val hotseat = mock<Hotseat>()
    private val bubbleStashController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.get().bubbleStashController
    }

    private val homeVisibilityState = HomeVisibilityState()
    private lateinit var launcherInteractor: LauncherInteractor
    private lateinit var launcherTaskbarUIController: LauncherTaskbarUIController

    private fun setupLauncherMock() {
        val activityContext = taskbarUnitTestRule.activityContext
        val deviceProfile = activityContext.deviceProfile
        val launcherUiStateMock = LauncherUiState()
        launcherUiStateMock.setDeviceProfile(deviceProfile)

        launcher.stub {
            on { hotseat } doReturn hotseat
            on { launcherUiState } doReturn launcherUiStateMock
            on { isSplitSelectionActive() } doReturn false
        }

        launcherInteractor =
            mock<LauncherInteractor> {
                on { getDeviceProfile() } doReturn deviceProfile
                on { homeVisibilityState } doReturn
                    this@LauncherTaskbarUIControllerTest.homeVisibilityState
                on { addStateListener(any(), any()) } doReturn SafeCloseable {}
                val recentsViewContainerMock = mock<RecentsViewContainerInteractor>()
                on { recentsViewContainerInteractor } doReturn recentsViewContainerMock
                on { launcherUiState } doReturn launcherUiStateMock
            }

        // Stub hotseat getIconsTranslationX to return a dummy MultiProperty
        val mockView = mock<View>()
        val mockProperty = mock<android.util.FloatProperty<View>>()
        val factory =
            com.android.launcher3.util.MultiPropertyFactory(
                mockView,
                mockProperty,
                1,
                { a, b -> a + b },
            )
        val dummyMultiProperty = factory.get(0)
        hotseat.stub { on { getIconsTranslationX(any()) } doReturn dummyMultiProperty }
    }

    private fun setupUIController() {
        launcherTaskbarUIController = LauncherTaskbarUIController(launcherInteractor)
        taskbarUnitTestRule.activityContext.setUIController(launcherTaskbarUIController)
    }

    @Test
    @EnableFlags(LauncherFlags.FLAG_ENABLE_BUBBLE_BAR_IN_APP_DISPLAY_PROGRESS_FIX)
    fun onProgressUpdate_excludesImeAndPropagatesCorrectly() {
        // When updating SYSUI progress to 0.8
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                0.8f,
                SYSUI_SURFACE_PROGRESS_INDEX,
            )
        }

        // Then progress is propagated to bubble stash controller
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(0.8f)

        // When updating IME progress to 1.0
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                1.0f,
                IME_PROGRESS_INDEX,
            )
        }

        // Then it should NOT update bubble stash controller (IME is excluded, so progress remains
        // 0.8f)
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(0.8f)
    }

    @Test
    @EnableFlags(LauncherFlags.FLAG_ENABLE_BUBBLE_BAR_IN_APP_DISPLAY_PROGRESS_FIX)
    fun onProgressUpdate_duringHomeNavigation_propagatesToBubbleBar() {
        // Simulate being on minus-one page first so onNavigateHome() sets the flag
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                1.0f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(1.0f)

        // Given we are ignoring overlay updates (e.g. returning home from overlay)
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onNavigateHome()
        } // Sets mIgnoreOverlayUpdateOnHomePress = true

        // When updating MINUS_ONE progress to 0.5 (animating down)
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                0.5f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }

        // Then progress is still propagated to bubble stash controller (no early return)
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(0.5f)
    }

    @Test
    @DisableFlags(LauncherFlags.FLAG_ENABLE_BUBBLE_BAR_IN_APP_DISPLAY_PROGRESS_FIX)
    fun onProgressUpdate_duringHomeNavigation_doesNotPropagateToBubbleBar() {
        // Simulate being on minus-one page first so onNavigateHome() sets the flag
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                1.0f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(1.0f)

        // Given we are ignoring overlay updates
        runOnTaskbarUiThreadSync { launcherTaskbarUIController.onNavigateHome() }

        // When updating MINUS_ONE progress to 0.5 (animating down)
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                0.5f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }

        // Then it returns early and does NOT update bubble stash controller (remains 1.0f)
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(1.0f)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @EnableFlags(LauncherFlags.FLAG_ENABLE_BUBBLE_BAR_IN_APP_DISPLAY_PROGRESS_FIX)
    fun onProgressUpdate_threeButtons_duringHomeNavigation_propagatesToBubbleBar() {
        // Simulate being on minus-one page first so onNavigateHome() sets the flag
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                1.0f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(1.0f)

        // Given we are ignoring overlay updates (e.g. returning home from overlay)
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onNavigateHome()
        } // Sets mIgnoreOverlayUpdateOnHomePress = true

        // When updating MINUS_ONE progress to 0.5 (animating down)
        runOnTaskbarUiThreadSync {
            launcherTaskbarUIController.onTaskbarInAppDisplayProgressUpdate(
                0.5f,
                MINUS_ONE_PAGE_PROGRESS_INDEX,
            )
        }

        // Then progress is still propagated to bubble stash controller (no early return)
        assertThat(bubbleStashController.inAppDisplayOverrideProgress).isEqualTo(0.5f)
    }

    @Test
    fun onHomeVisibilityChanged_updatesLauncherVisibility() {
        val transitions = mock<IShellTransitions>()
        val listenerCaptor = argumentCaptor<IHomeTransitionListener>()
        homeVisibilityState.init(transitions)
        verify(transitions)
            .setHomeTransitionListener(listenerCaptor.capture(), eq(UserHandle.myUserId()))
        val transitionListener = listenerCaptor.firstValue

        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ false,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ true,
        )
        MAIN_EXECUTOR.submit {}.get()
        runOnTaskbarUiThreadSync {}

        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ true,
            /* skipHomeRevealAnimation = */ false,
        )
        MAIN_EXECUTOR.submit {}.get()
        runOnTaskbarUiThreadSync {}
    }
}
