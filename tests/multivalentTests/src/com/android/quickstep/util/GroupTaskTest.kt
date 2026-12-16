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

package com.android.quickstep.util

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.UserHandle
import android.view.Display.DEFAULT_DISPLAY
import android.view.Display.INVALID_DISPLAY
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.ModelTestExtensions.preloadAppStore
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TaskKeyUtil
import com.android.launcher3.util.TestActivityContext
import com.android.systemui.shared.recents.model.Task
import com.android.wm.shell.shared.split.SplitBounds
import com.android.wm.shell.shared.split.SplitScreenConstants
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(LauncherMultivalentJUnit::class)
class GroupTaskTest {
    @get:Rule val app = SandboxApplication()
    @get:Rule val context = TestActivityContext(app)

    @Test
    fun testGroupTask_sameInstance_isEqual() {
        val task = SingleTask(createTask(1))
        assertThat(task).isEqualTo(task)
    }

    @Test
    fun testGroupTask_identicalConstructor_isEqual() {
        val task1 = SingleTask(createTask(1))
        val task2 = SingleTask(createTask(1))
        assertThat(task1).isEqualTo(task2)
    }

    @Test
    fun testGroupTask_copy_isEqual() {
        val task1 = SingleTask(createTask(1))
        val task2 = task1.copy()
        assertThat(task1).isEqualTo(task2)
    }

    @Test
    fun testGroupTask_differentId_isNotEqual() {
        val task1 = SingleTask(createTask(1))
        val task2 = SingleTask(createTask(2))
        assertThat(task1).isNotEqualTo(task2)
    }

    @Test
    fun testGroupTask_equalSplitTasks_isEqual() {
        val splitBounds = SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_50_50)
        val task1 = SplitTask(createTask(1), createTask(2), splitBounds)
        val task2 = SplitTask(createTask(1), createTask(2), splitBounds)
        assertThat(task1).isEqualTo(task2)
    }

    @Test
    fun testGroupTask_differentSplitTasks_isNotEqual() {
        val splitBounds1 = SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_50_50)
        val splitBounds2 = SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_33_66)
        val task1 = SplitTask(createTask(1), createTask(2), splitBounds1)
        val task2 = SplitTask(createTask(1), createTask(2), splitBounds2)
        assertThat(task1).isNotEqualTo(task2)
    }

    @Test
    fun testGroupTask_differentType_isNotEqual() {
        val task1 = SingleTask(createTask(1))
        val task2 = DesktopTask(deskId = 0, DEFAULT_DISPLAY, listOf(createTask(1)))
        assertThat(task1).isNotEqualTo(task2)
    }

    @Test
    fun testGetTaskById() {
        val taskId1 = 1
        val task1 = createTask(taskId1, INVALID_DISPLAY)
        val taskId2 = 2
        val task2 = createTask(taskId2, INVALID_DISPLAY)
        val task = DesktopTask(deskId = 0, DEFAULT_DISPLAY, listOf(task1, task2))
        assertThat(task.getTaskById(taskId1)).isEqualTo(task1)
        assertThat(task.getTaskById(taskId2)).isEqualTo(task2)

        val taskId3 = 3
        assertThat(task.getTaskById(taskId3)).isNull()
    }

    @Test
    fun testDesktopTask_matchesDisplayId() {
        val task1 = DesktopTask(deskId = 0, DEFAULT_DISPLAY, listOf(createTask(1, INVALID_DISPLAY)))
        assertThat(task1.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task1.matchesDisplayId(DISPLAY_2)).isFalse()
        val task2 = DesktopTask(deskId = 0, DISPLAY_2, listOf(createTask(1, DISPLAY_2)))
        assertThat(task2.matchesDisplayId(DEFAULT_DISPLAY)).isFalse()
        assertThat(task2.matchesDisplayId(DISPLAY_2)).isTrue()
        val task3 = DesktopTask(deskId = 0, DISPLAY_2, listOf(createTask(1, INVALID_DISPLAY)))
        assertThat(task3.matchesDisplayId(DEFAULT_DISPLAY)).isFalse()
        assertThat(task3.matchesDisplayId(DISPLAY_2)).isTrue()
    }

    @Test
    fun testSingleTask_matchesDisplayId() {
        val task1 = SingleTask(createTask(1, INVALID_DISPLAY))
        assertThat(task1.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task1.matchesDisplayId(DISPLAY_2)).isFalse()
        val task2 = SingleTask(createTask(1, DISPLAY_2))
        assertThat(task2.matchesDisplayId(DEFAULT_DISPLAY)).isFalse()
        assertThat(task2.matchesDisplayId(DISPLAY_2)).isTrue()
        val task3 = SingleTask(createTask(1, DEFAULT_DISPLAY))
        assertThat(task3.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task3.matchesDisplayId(DISPLAY_2)).isFalse()
    }

    @Test
    fun testSplitTask_matchesDisplayId() {
        val splitBounds = SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_50_50)
        val task1 =
            SplitTask(createTask(1, INVALID_DISPLAY), createTask(2, INVALID_DISPLAY), splitBounds)
        assertThat(task1.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task1.matchesDisplayId(DISPLAY_2)).isFalse()
        val task2 = SplitTask(createTask(1, INVALID_DISPLAY), createTask(2, DISPLAY_2), splitBounds)
        assertThat(task2.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task2.matchesDisplayId(DISPLAY_2)).isFalse()
        val task3 = SplitTask(createTask(1, DISPLAY_2), createTask(2, INVALID_DISPLAY), splitBounds)
        assertThat(task3.matchesDisplayId(DEFAULT_DISPLAY)).isFalse()
        assertThat(task3.matchesDisplayId(DISPLAY_2)).isTrue()
        val task4 =
            SplitTask(createTask(1, DEFAULT_DISPLAY), createTask(2, DEFAULT_DISPLAY), splitBounds)
        assertThat(task4.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task4.matchesDisplayId(DISPLAY_2)).isFalse()
        val task5 = SplitTask(createTask(1, DEFAULT_DISPLAY), createTask(2, DISPLAY_2), splitBounds)
        assertThat(task5.matchesDisplayId(DEFAULT_DISPLAY)).isTrue()
        assertThat(task5.matchesDisplayId(DISPLAY_2)).isFalse()
        val task6 = SplitTask(createTask(1, DISPLAY_2), createTask(2, DEFAULT_DISPLAY), splitBounds)
        assertThat(task6.matchesDisplayId(DEFAULT_DISPLAY)).isFalse()
        assertThat(task6.matchesDisplayId(DISPLAY_2)).isTrue()
    }

    @Test
    fun testSingleTask_makeWorkspaceItem() {
        val testComponentName = ComponentName(PACKAGE, "")
        val matchingApp =
            AppInfo().apply {
                componentName = testComponentName
                user = UserHandle.of(0)
                title = "Test App"
                intent = Intent().setComponent(testComponentName)
            }
        context.preloadAppStore(arrayOf(matchingApp))

        val machingTask = SingleTask(createTask(id = 0, displayId = DISPLAY_2, pkg = PACKAGE))
        val workspaceItemInfo = machingTask.makeWorkspaceItem(context)

        assertThat(workspaceItemInfo).isNotNull()
        assertThat(workspaceItemInfo!!.title).isEqualTo(matchingApp.title)

        val anotherTask =
            SingleTask(createTask(id = 0, displayId = DISPLAY_2, pkg = "OTHER_PACKAGE"))
        val mismatchingItemInfo = anotherTask.makeWorkspaceItem(context)
        assertThat(mismatchingItemInfo).isNull()
    }

    @Test
    fun makeWorkspaceItem_findsAppByExactComponent() {
        // Sets up an app in the store and verifies that makeWorkspaceItem can find it
        // using an exact component name and user match.
        val component = ComponentName(PACKAGE, "$PACKAGE.Activity1")
        val appInfo = createAppInfo(component, "App 1", 0)
        context.preloadAppStore(arrayOf(appInfo))

        val task = createTask(id = 1, componentName = component, userId = 0)
        val workspaceItemInfo = SingleTask(task).makeWorkspaceItem(context)

        assertThat(workspaceItemInfo).isNotNull()
        assertThat(workspaceItemInfo?.title).isEqualTo("App 1")
    }

    @Test
    fun makeWorkspaceItem_findsAppByPackageAsFallback() {
        // Verifies that if an exact component match fails, makeWorkspaceItem falls back to
        // matching by package name.
        val storedComponent = ComponentName(PACKAGE, "$PACKAGE.Activity1")
        val taskComponent = ComponentName(PACKAGE, "$PACKAGE.Activity2")
        val appInfo = createAppInfo(storedComponent, "App 1", 0)
        context.preloadAppStore(arrayOf(appInfo))

        val task = createTask(id = 1, componentName = taskComponent, userId = 0)
        val workspaceItemInfo = SingleTask(task).makeWorkspaceItem(context)

        assertThat(workspaceItemInfo).isNotNull()
        assertThat(workspaceItemInfo?.title).isEqualTo("App 1")
    }

    @Test
    fun makeWorkspaceItem_prefersExactComponentOverPackageMatch() {
        // Sets up two apps with the same package. Verifies that makeWorkspaceItem chooses the
        // one with the exact component match, not just the first one with a package match.
        val component1 = ComponentName(PACKAGE, "$PACKAGE.Activity1")
        val component2 = ComponentName(PACKAGE, "$PACKAGE.Activity2")
        val appInfo1 = createAppInfo(component1, "App 1", 0)
        val appInfo2 = createAppInfo(component2, "App 2", 0)
        context.preloadAppStore(arrayOf(appInfo1, appInfo2))

        val task = createTask(id = 1, componentName = component2, userId = 0)
        val workspaceItemInfo = SingleTask(task).makeWorkspaceItem(context)

        assertThat(workspaceItemInfo).isNotNull()
        assertThat(workspaceItemInfo?.title).isEqualTo("App 2")
    }

    @Test
    fun makeWorkspaceItem_returnsNullForUserMismatch() {
        // Verifies that if an app component matches but the user ID does not,
        // makeWorkspaceItem returns null.
        val component = ComponentName(PACKAGE, "$PACKAGE.Activity1")
        val appInfo = createAppInfo(component, "App 1", userId = 0)
        context.preloadAppStore(arrayOf(appInfo))

        val task = createTask(id = 1, componentName = component, userId = 10)
        val workspaceItemInfo = SingleTask(task).makeWorkspaceItem(context)

        assertThat(workspaceItemInfo).isNull()
    }

    @Test
    fun testSplitTask_toAppPairInfo_nullSplitBounds_returnsPairWithAppsInOrder() {
        val splitTask =
            SplitTask(
                createTask(id = 1, title = TITLE_1),
                createTask(id = 2, title = TITLE_2),
                splitBounds = null,
            )

        val contents = splitTask.toAppPairInfo().getAppContents()
        assertThat(contents).hasSize(2)
        assertThat(contents[0].title).isEqualTo(TITLE_1)
        assertThat(contents[1].title).isEqualTo(TITLE_2)
    }

    @Test
    fun testSplitTask_toAppPairInfo_firstTaskIsTopLeft_returnsPairWithAppsInOrder() {
        val splitTask =
            SplitTask(
                createTask(id = 1, title = TITLE_1),
                createTask(id = 2, title = TITLE_2),
                SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_50_50),
            )

        val contents = splitTask.toAppPairInfo().getAppContents()
        assertThat(contents).hasSize(2)
        assertThat(contents[0].title).isEqualTo(TITLE_1)
        assertThat(contents[1].title).isEqualTo(TITLE_2)
    }

    @Test
    fun testSplitTask_toAppPairInfo_secondTaskIsTopLeft_returnsPairWithAppsReversed() {
        val splitTask =
            SplitTask(
                createTask(id = 1, title = TITLE_1),
                createTask(id = 2, title = TITLE_2),
                SplitBounds(Rect(), Rect(), 2, 1, SplitScreenConstants.SNAP_TO_2_50_50),
            )

        val contents = splitTask.toAppPairInfo().getAppContents()
        assertThat(contents).hasSize(2)
        assertThat(contents[0].title).isEqualTo(TITLE_2)
        assertThat(contents[1].title).isEqualTo(TITLE_1)
    }

    @Test
    fun testSplitTask_toAppPairInfo_withBitmapInfos_appsInOrder_returnsPairWithBitmapsInOrder() {
        val splitTask =
            SplitTask(
                createTask(id = 1, title = TITLE_1),
                createTask(id = 2, title = TITLE_2),
                SplitBounds(Rect(), Rect(), 1, 2, SplitScreenConstants.SNAP_TO_2_50_50),
            )
        splitTask.bitmapInfos[0] = BITMAP_INFO_1
        splitTask.bitmapInfos[1] = BITMAP_INFO_2

        val contents = splitTask.toAppPairInfo().getAppContents()
        assertThat(contents).hasSize(2)
        assertThat(contents[0].bitmap).isEqualTo(BITMAP_INFO_1)
        assertThat(contents[1].bitmap).isEqualTo(BITMAP_INFO_2)
    }

    @Test
    fun testSplitTask_toAppPairInfo_withBitmapInfos_appsReversed_returnsPairWithBitmapsReversed() {
        val splitTask =
            SplitTask(
                createTask(id = 1, title = TITLE_1),
                createTask(id = 2, title = TITLE_2),
                SplitBounds(Rect(), Rect(), 2, 1, SplitScreenConstants.SNAP_TO_2_50_50),
            )
        splitTask.bitmapInfos[0] = BITMAP_INFO_1
        splitTask.bitmapInfos[1] = BITMAP_INFO_2

        val contents = splitTask.toAppPairInfo().getAppContents()
        assertThat(contents).hasSize(2)
        assertThat(contents[0].bitmap).isEqualTo(BITMAP_INFO_2)
        assertThat(contents[1].bitmap).isEqualTo(BITMAP_INFO_1)
    }

    private fun createAppInfo(component: ComponentName, title: String, userId: Int): AppInfo {
        return AppInfo().apply {
            componentName = component
            this.title = title
            user = UserHandle.of(userId)
            intent = Intent().setComponent(component)
        }
    }

    private fun createTask(
        id: Int,
        displayId: Int = INVALID_DISPLAY,
        componentName: ComponentName = ComponentName("", ""),
        userId: Int = 0,
        pkg: String? = null,
        title: String? = null,
    ): Task {
        val finalComponentName =
            componentName.takeIf { it.packageName.isNotEmpty() } ?: ComponentName(pkg ?: "", "")
        val intent = Intent().setComponent(finalComponentName)
        (pkg ?: finalComponentName.packageName.takeIf { it.isNotEmpty() })?.let {
            intent.setPackage(it)
        }
        return Task(
                TaskKeyUtil.createTaskKey(
                    taskId = id,
                    windowingMode = 0,
                    intent = intent,
                    sourceComponent = finalComponentName,
                    userId = userId,
                    lastActiveTime = 0,
                    displayId = displayId,
                )
            )
            .apply { this.title = title }
    }

    companion object {
        const val DISPLAY_2 = 2
        const val PACKAGE = "com.android.launcher3"

        const val TITLE_1 = "title 1"
        const val TITLE_2 = "title 2"

        val BITMAP_INFO_1 =
            BitmapInfo.fromBitmap(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        val BITMAP_INFO_2 =
            BitmapInfo.fromBitmap(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888))
    }
}
