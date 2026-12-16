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

package com.android.launcher3.taskbar.customization

import android.app.StatusBarManager
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarView
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskbarDividerClickTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val animatorTestRule = TaskbarAnimatorTestRule(this)
    @get:Rule(order = 2) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 3) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 4) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val activityContext by taskbarUnitTestRule::activityContext
    private lateinit var taskbarView: TaskbarView
    private lateinit var divider: TaskbarDividerContainer

    @Before
    fun setUp() {
        taskbarView =
            activityContext.dragLayer.findViewById(com.android.launcher3.R.id.taskbar_view)
        divider = checkNotNull(taskbarView.taskbarDividerViewContainer)
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    @EnableFlags(FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK)
    fun testDividerClick_flagEnabled_shadeExpanded_collapsesPanels() {
        // Mock StatusBarManager for child contexts
        val statusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { statusBarManager }

        // Simulate notification shade expanded
        runOnTaskbarUiThreadSync {
            activityContext.updateSysuiStateFlags(SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE, false)
        }

        // Verify click listener is set and perform click
        runOnTaskbarUiThreadSync {
            assertThat(divider.hasOnClickListeners()).isTrue()
            divider.performClick()
        }

        // Verify it collapsed panels
        verify(statusBarManager).collapsePanels()
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    @DisableFlags(FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK)
    fun testDividerClick_flagDisabled_doesNotCollapse() {
        val statusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { statusBarManager }

        // Simulate notification shade expanded
        runOnTaskbarUiThreadSync {
            activityContext.updateSysuiStateFlags(SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE, false)
        }

        runOnTaskbarUiThreadSync {
            // Click listener is STILL set in current implementation even if flag is disabled
            assertThat(divider.hasOnClickListeners()).isTrue()
            divider.performClick()
        }

        // Verify it did NOT collapse panels
        verifyNoInteractions(statusBarManager)
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    @EnableFlags(FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK)
    fun testDividerClick_flagEnabled_shadeNotExpanded_doesNotCollapse() {
        val statusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { statusBarManager }

        // Ensure shade is NOT expanded (flags don't have the visible bit)
        runOnTaskbarUiThreadSync { activityContext.updateSysuiStateFlags(0, false) }

        runOnTaskbarUiThreadSync {
            assertThat(divider.hasOnClickListeners()).isTrue()
            divider.performClick()
        }

        // Verify it did NOT collapse panels
        verifyNoInteractions(statusBarManager)
    }
}
