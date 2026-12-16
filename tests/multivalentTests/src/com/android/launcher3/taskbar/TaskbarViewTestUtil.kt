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

import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Bitmap.createBitmap
import android.graphics.Rect
import android.os.Process
import android.os.UserHandle
import android.view.Display.DEFAULT_DISPLAY
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.ThemedBitmap
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.AppPairInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.taskbar.TaskbarIconType.ALL_APPS
import com.android.launcher3.taskbar.TaskbarIconType.DIVIDER
import com.android.launcher3.taskbar.TaskbarIconType.HANDOFF_SUGGESTION
import com.android.launcher3.taskbar.TaskbarIconType.HOTSEAT
import com.android.launcher3.taskbar.TaskbarIconType.OVERFLOW
import com.android.launcher3.taskbar.TaskbarIconType.RECENT
import com.android.launcher3.taskbar.TaskbarIconType.REMOTE_APPS
import com.android.launcher3.taskbar.handoff.HandoffSuggestion
import com.android.launcher3.util.TaskKeyUtil
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.recents.model.Task
import com.android.wm.shell.shared.split.SplitBounds
import com.android.wm.shell.shared.split.SplitScreenConstants
import com.google.common.truth.FailureMetadata
import com.google.common.truth.Subject
import com.google.common.truth.Truth.assertAbout
import com.google.common.truth.Truth.assertThat

/** Common utilities for testing [TaskbarView]. */
object TaskbarViewTestUtil {

    /** Begins an assertion about a [TaskbarView]. */
    fun assertThat(view: TaskbarView): TaskbarViewSubject {
        return assertAbout(::TaskbarViewSubject).that(view)
    }

    /** Creates an array of fake hotseat items. */
    fun createHotseatItems(size: Int): Array<WorkspaceItemInfo> {
        return Array(size) { createHotseatWorkspaceItem(it) }
    }

    fun createHotseatWorkspaceItem(id: Int = 0): WorkspaceItemInfo {
        return createTestWorkspaceItem(
            id,
            "Test App $id",
            testIntent(testComponent(id)),
            Process.myUserHandle(),
            CONTAINER_HOTSEAT,
        )
    }

    // Helper to create a test WorkspaceItemInfo
    fun createTestWorkspaceItem(
        id: Int,
        title: String,
        intent: Intent,
        user: UserHandle,
        container: Int,
    ): WorkspaceItemInfo {
        val item = WorkspaceItemInfo()
        item.id = id
        item.title = title
        item.intent = intent
        item.user = user
        item.container = container
        // Create a placeholder icon so that the test  doesn't try to load a high-res icon.
        item.bitmap =
            BitmapInfo(
                icon = createBitmap(1, 1, Bitmap.Config.ALPHA_8),
                color = 0,
                themedBitmap = ThemedBitmap.NOT_SUPPORTED,
            )
        return item
    }

    fun createHotseatAppPairsItem(): AppPairInfo {
        return AppPairInfo().apply {
            add(createHotseatWorkspaceItem(1))
            add(createHotseatWorkspaceItem(2))
        }
    }

    fun createHotseatFolderItem(): FolderInfo {
        return FolderInfo().apply {
            title = "Test Folder"
            add(createHotseatWorkspaceItem(1))
            add(createHotseatWorkspaceItem(2))
            add(createHotseatWorkspaceItem(3))
        }
    }

    /** Creates a list of fake recent tasks. */
    fun createRecents(size: Int): List<GroupTask> {
        return List(size) { createRecentTask(it) }
    }

    fun createRecentTask(id: Int = 0, componentName: ComponentName? = null): GroupTask =
        SingleTask(createTask(id, componentName))

    /** Creates a [SingleTask] (usually fullscreen) for testing. */
    fun createSingleTask(
        id: Int = 0,
        packageName: String = TEST_PACKAGE,
        windowingMode: Int = WINDOWING_MODE_FULLSCREEN,
        isVisible: Boolean = true,
        isMinimized: Boolean = false,
    ) = SingleTask(createTask(id, packageName, windowingMode, isVisible, isMinimized = isMinimized))

    /** Creates a [DesktopTask] (freeform group) for testing. */
    fun createDesktopTask(
        deskId: Int = 0,
        displayId: Int = DEFAULT_DISPLAY,
        tasks: List<Task> = emptyList(),
        deskLastActiveTime: Long = 0L,
    ) = DesktopTask(deskId, displayId, ArrayList(tasks), deskLastActiveTime)

    /** Creates a [SplitTask] for testing. */
    fun createSplitTask(
        id1: Int = 0,
        componentName1: ComponentName? = null,
        componentName2: ComponentName? = null,
        pkg1: String = TEST_PACKAGE,
        id2: Int = id1 + 1,
        pkg2: String = TEST_PACKAGE_2,
        isVisible: Boolean = true,
    ): SplitTask {
        val cn1 = componentName1 ?: ComponentName(pkg1, "Activity $id1")
        val cn2 = componentName2 ?: ComponentName(pkg2, "Activity $id2")
        return SplitTask(
            createTask(
                id1,
                componentName = cn1,
                windowingMode = WINDOWING_MODE_FULLSCREEN,
                isVisible = isVisible,
            ),
            createTask(
                id2,
                componentName = cn2,
                windowingMode = WINDOWING_MODE_FULLSCREEN,
                isVisible = isVisible,
            ),
            SplitBounds(
                /* leftTopBounds = */ Rect(),
                /* rightBottomBounds = */ Rect(),
                /* leftTopTaskId = */ id1,
                /* rightBottomTaskId = */ id2,
                /* snapPosition = */ SplitScreenConstants.SNAP_TO_2_50_50,
            ),
        )
    }

    fun createHandoffSuggestions(size: Int): List<HandoffSuggestion> {
        return List(size) { createHandoffSuggestion(it) }
    }

    fun createHandoffSuggestion(id: Int = 0): HandoffSuggestion {
        return HandoffSuggestion(id, id, AppInfo())
    }

    /**
     * Creates a [Task] for testing.
     *
     * @param packageName package name of the task. If [componentName] is provided, this is ignored.
     * @param componentName component name of the task. If null, one is generated from
     *   [packageName].
     */
    fun createTask(
        id: Int,
        packageName: String? = null,
        windowingMode: Int = WINDOWING_MODE_FREEFORM,
        isVisible: Boolean = true,
        localUserHandle: UserHandle? = null,
        isMinimized: Boolean = false,
        componentName: ComponentName? = null,
        lastActiveTime: Long = System.currentTimeMillis(),
    ): Task {
        val cn = componentName ?: ComponentName(packageName ?: TEST_PACKAGE, "Activity $id")
        return Task(
                TaskKeyUtil.createTaskKey(
                    taskId = id,
                    windowingMode = windowingMode,
                    intent = Intent().setComponent(cn),
                    sourceComponent = cn,
                    userId = localUserHandle?.identifier ?: Process.myUserHandle().identifier,
                    lastActiveTime = lastActiveTime,
                )
            )
            .apply {
                this.title = "Task$id"
                this.isVisible = isVisible
                this.isMinimized = isMinimized
            }
    }

    /** Overload for [createTask] that takes a [ComponentName] for legacy support. */
    fun createTask(
        id: Int,
        componentName: ComponentName?,
        windowingMode: Int = WINDOWING_MODE_FREEFORM,
    ): Task = createTask(id, null, windowingMode, true, null, false, componentName)

    fun createItemInfo(
        packageName: String,
        userHandle: UserHandle = Process.myUserHandle(),
    ): ItemInfo {
        val appInfo = AppInfo()
        appInfo.intent = Intent().setComponent(ComponentName(packageName, "className"))
        appInfo.user = userHandle
        return WorkspaceItemInfo(appInfo)
    }

    fun createAppInfo(id: Int = 0): AppInfo {
        return AppInfo().apply {
            componentName = testComponent(id)
            user = Process.myUserHandle()
            intent = testIntent(componentName!!)
            title = "Test App $id"
        }
    }

    val GroupTask.packageNames: List<String>
        get() = tasks.map { task -> task.key.packageName }
}

/** A `Truth` [Subject] with extensions for verifying [TaskbarView]. */
class TaskbarViewSubject(failureMetadata: FailureMetadata, private val view: TaskbarView?) :
    Subject(failureMetadata, view) {

    /** Verifies that the types of icons match [expectedTypes] in order. */
    fun hasIconTypes(vararg expectedTypes: TaskbarIconType) {
        val actualTypes =
            view?.iconViews?.map {
                when (it) {
                    view.allAppsButtonContainer -> ALL_APPS
                    view.taskbarDividerViewContainer,
                    view.taskbarRecentsDividerViewContainer -> DIVIDER
                    view.remoteAppsButtonContainer -> REMOTE_APPS
                    view.taskbarRecentsOverflowView -> OVERFLOW
                    view.taskbarPinnedOverflowView -> OVERFLOW
                    view?.taskbarHotseatIconsContainer?.overflowView -> OVERFLOW
                    view?.recentsAppIconContainer?.overflowView -> OVERFLOW
                    else ->
                        when (it.tag) {
                            is ItemInfo -> HOTSEAT
                            is GroupTask -> RECENT
                            is HandoffSuggestion -> HANDOFF_SUGGESTION
                            else -> throw IllegalStateException("Unknown type for $it")
                        }
                }
            }
        assertThat(actualTypes).containsExactly(*expectedTypes).inOrder()
    }

    /** Verifies that recents from [startIndex] have IDs that match [expectedIds] in order. */
    fun hasRecentsOrder(startIndex: Int, expectedIds: List<Int>) {
        val actualIds =
            view?.iconViews?.slice(startIndex..<startIndex + expectedIds.size)?.flatMap {
                assertThat(it.tag).isInstanceOf(GroupTask::class.java)
                (it.tag as GroupTask).tasks.map { task -> task.key.id }
            }
        assertThat(actualIds).containsExactlyElementsIn(expectedIds).inOrder()
    }
}

/** Types of icons in the [TaskbarView]. */
enum class TaskbarIconType {
    ALL_APPS,
    DIVIDER,
    HOTSEAT,
    RECENT,
    OVERFLOW,
    HANDOFF_SUGGESTION,
    REMOTE_APPS;

    operator fun times(size: Int) = Array(size) { this }
}

private const val TEST_PACKAGE = "com.android.launcher3.taskbar"
private const val TEST_PACKAGE_2 = "com.android.launcher3.taskbar.test_package_2"
private val testComponent = { i: Int -> ComponentName(TEST_PACKAGE, "Activity $i") }
private val testIntent = { cn: ComponentName ->
    Intent().apply {
        `package` = cn.packageName
        component = cn
    }
}
