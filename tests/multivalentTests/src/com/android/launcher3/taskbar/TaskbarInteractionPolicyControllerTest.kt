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

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherState
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.quickstep.SplitSelectionListener
import com.android.quickstep.fallback.RecentsState
import com.android.window.flags.Flags.FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarInteractionPolicyControllerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val policyController
        by taskbarUnitTestRule.delegate { it.taskbarInteractionPolicyController }

    private val recentsViewInteractor: RecentsViewInteractor = mock()
    private val customUiController: TaskbarUIController = mock()

    @Before
    fun setUp() {
        whenever(customUiController.getRecentsViewInteractor()).thenReturn(recentsViewInteractor)
        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.setUIController(customUiController)
        }
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testOnRecentsStateChanged_defaultState() {
        runOnTaskbarUiThreadSync {
            policyController.onRecentsStateChanged(RecentsState.DEFAULT)
        }
        assertThat(policyController.disallowGlobalDrag).isTrue()
        assertThat(policyController.disallowLongClick).isFalse()
        assertThat(policyController.allowInitialSplitSelection).isTrue()
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testOnRecentsStateChanged_splitSelectState() {
        runOnTaskbarUiThreadSync {
            policyController.onRecentsStateChanged(RecentsState.OVERVIEW_SPLIT_SELECT)
        }
        assertThat(policyController.disallowGlobalDrag).isFalse()
        assertThat(policyController.disallowLongClick).isFalse()
        assertThat(policyController.allowInitialSplitSelection).isFalse()
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testOnLauncherStateChanged_normalState() {
        runOnTaskbarUiThreadSync {
            policyController.onLauncherStateChanged(
                launcherState = LauncherState.NORMAL,
                launcherIsSplitSelectActive = false,
                launcherIsAnimatingToLauncher = false,
            )
        }
        assertThat(policyController.disallowGlobalDrag).isFalse()
        assertThat(policyController.disallowLongClick).isFalse()
        assertThat(policyController.allowInitialSplitSelection).isFalse()
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testOnLauncherStateChanged_overviewState() {
        runOnTaskbarUiThreadSync {
            policyController.onLauncherStateChanged(
                launcherState = LauncherState.OVERVIEW,
                launcherIsSplitSelectActive = true,
                launcherIsAnimatingToLauncher = false,
            )
        }
        assertThat(policyController.disallowGlobalDrag).isTrue()
        assertThat(policyController.disallowLongClick).isFalse()
        assertThat(policyController.allowInitialSplitSelection).isTrue()
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testSplitSelectionActive_disallowsGlobalDragAndLongClick() {
        val captor = argumentCaptor<SplitSelectionListener>()
        verify(recentsViewInteractor).setSplitSelectionListener(captor.capture())
        val splitListener = captor.lastValue

        runOnTaskbarUiThreadSync {
            policyController.onLauncherStateChanged(
                launcherState = LauncherState.NORMAL,
                launcherIsSplitSelectActive = false,
                launcherIsAnimatingToLauncher = false,
            )
            splitListener.onSplitSelectionActive()
        }

        assertThat(policyController.disallowGlobalDrag).isTrue()
        assertThat(policyController.disallowLongClick).isTrue()

        runOnTaskbarUiThreadSync {
            splitListener.onSplitSelectionExit(launchedSplit = false)
        }

        assertThat(policyController.disallowGlobalDrag).isFalse()
        assertThat(policyController.disallowLongClick).isFalse()
    }

    @Test
    @EnableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testLauncherIsAnimatingToLauncher_disallowsLongClick() {
        runOnTaskbarUiThreadSync {
            policyController.onLauncherStateChanged(
                launcherState = LauncherState.NORMAL,
                launcherIsSplitSelectActive = false,
                launcherIsAnimatingToLauncher = true,
            )
        }
        assertThat(policyController.disallowLongClick).isTrue()
    }

    @Test
    @DisableFlags(FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun testFlagDisabled_doesNotUpdateState() {
        runOnTaskbarUiThreadSync {
            policyController.onRecentsStateChanged(RecentsState.OVERVIEW_SPLIT_SELECT)
        }
        // Should not change anything because flag is disabled
        assertThat(policyController.disallowGlobalDrag).isFalse()
        assertThat(policyController.disallowLongClick).isFalse()
        assertThat(policyController.allowInitialSplitSelection).isFalse()
    }
}
