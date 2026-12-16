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

import android.content.ComponentName
import android.content.Intent
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createRecentTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createSplitTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createTestWorkspaceItem
import com.android.launcher3.taskbar.rules.MockedRecentsModelHelper
import com.android.launcher3.taskbar.rules.SandboxParams
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext_ModifiedComponent
import com.android.quickstep.RecentsModel
import com.android.quickstep.util.DesktopTask
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify

/** Tests for [CloseAppTaskbarShortcut]. */
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = TaskbarWindowSandboxContext_ModifiedComponent::class)
class CloseAppTaskbarShortcutTest {
    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()

    private val mockRecentsModelHelper: MockedRecentsModelHelper = MockedRecentsModelHelper()

    @BindValue val recentsModel: RecentsModel by mockRecentsModelHelper

    @get:Rule(order = 1)
    val context =
        TaskbarWindowSandboxContext.create(
            params = SandboxParams(builderBase = mutatedComponentBuilder())
        )

    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val taskbarActivityContext: TaskbarActivityContext
        get() = taskbarUnitTestRule.activityContext

    private val mockActivityManagerWrapper: ActivityManagerWrapper = mock()

    private fun createItemInfo(packageName: String, userId: Int): WorkspaceItemInfo {
        return createTestWorkspaceItem(
            id = 1,
            title = "Test App",
            intent = Intent().setPackage(packageName),
            user = UserHandle.of(userId),
            container = 0,
        )
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testOnClick_flagEnabled_closesAllMatchingTasks() {
        val itemInfo = createItemInfo(TARGET_PACKAGE, TARGET_USER_ID)

        val task1 = createRecentTask(1, MATCHING_COMPONENT)
        val task2 = createRecentTask(2, OTHER_COMPONENT)
        val task3 = createRecentTask(3, MATCHING_COMPONENT)
        val task4 = createRecentTask(4, OTHER_COMPONENT)
        val splitTask = createSplitTask(5, OTHER_COMPONENT, MATCHING_COMPONENT)

        val desktopTask =
            DesktopTask(/* deskId */ 0, /* displayId */ 0, (task1.tasks + task2.tasks))

        mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask, task3, task4, splitTask))

        runOnTaskbarUiThreadSync {
            val view = View(taskbarActivityContext)
            val shortcut =
                spy(
                    CloseAppTaskbarShortcut(
                        taskbarActivityContext,
                        itemInfo,
                        view,
                        taskbarActivityContext.controllers,
                        mockActivityManagerWrapper,
                    )
                )

            shortcut.onClick(null)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(mockActivityManagerWrapper).removeTask(eq(1))
        verify(mockActivityManagerWrapper).removeTask(eq(3))
        verify(mockActivityManagerWrapper).removeTask(eq(6))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(2))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(4))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(5))
    }

    @Test
    @DisableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testOnClick_flagDisabled_closesOnlyMatchingDesktopTasks() {
        val itemInfo = createItemInfo(TARGET_PACKAGE, TARGET_USER_ID)

        val task1 = createRecentTask(1, MATCHING_COMPONENT)
        val task2 = createRecentTask(2, OTHER_COMPONENT)
        val task3 = createRecentTask(3, MATCHING_COMPONENT)
        val task4 = createRecentTask(4, OTHER_COMPONENT)
        val splitTask = createSplitTask(5, OTHER_COMPONENT, MATCHING_COMPONENT)

        val desktopTask =
            DesktopTask(/* deskId */ 0, /* displayId */ 0, (task1.tasks + task2.tasks))

        mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask, task3, task4, splitTask))

        runOnTaskbarUiThreadSync {
            val view = View(taskbarActivityContext)
            val shortcut =
                spy(
                    CloseAppTaskbarShortcut(
                        taskbarActivityContext,
                        itemInfo,
                        view,
                        taskbarActivityContext.controllers,
                        mockActivityManagerWrapper,
                    )
                )

            shortcut.onClick(null)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        // Only task 1 should be closed because it's the only matching task inside a DesktopTask
        verify(mockActivityManagerWrapper).removeTask(eq(1))

        // These matching tasks should NOT be closed because the flag is disabled and they aren't in
        // DesktopTask
        verify(mockActivityManagerWrapper, never()).removeTask(eq(3))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(6))

        // These should never be closed regardless of flag
        verify(mockActivityManagerWrapper, never()).removeTask(eq(2))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(4))
        verify(mockActivityManagerWrapper, never()).removeTask(eq(5))
    }

    companion object {
        private const val TARGET_PACKAGE = "com.test.app"
        private val TARGET_USER_ID = UserHandle.myUserId()
        private val MATCHING_COMPONENT = ComponentName("com.test.app", "Activity")
        private val OTHER_COMPONENT = ComponentName("com.other.app", "Activity")
    }
}
