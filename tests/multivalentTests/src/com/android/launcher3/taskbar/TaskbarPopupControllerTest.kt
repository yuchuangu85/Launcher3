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

import android.content.ComponentName
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags.FLAG_ALL_APPS_SURFACE
import com.android.launcher3.Flags.FLAG_BIND_MODEL_USING_REPOSITORY
import com.android.launcher3.Flags.FLAG_ENABLE_MULTI_INSTANCE_MENU_TASKBAR
import com.android.launcher3.Flags.FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.WidgetItem
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.PackageItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.SystemShortcut.AddToHomeScreen
import com.android.launcher3.popup.SystemShortcut.BubbleShortcut
import com.android.launcher3.popup.SystemShortcut.Widgets
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatFolderItem
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatWorkspaceItem
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createRecents
import com.android.launcher3.taskbar.rules.MockedRecentsModelHelper
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext_ModifiedComponent
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.ModelTestExtensions.preloadModelData
import com.android.launcher3.util.TaskKeyUtil
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.launcher3.widget.model.WidgetsListContentEntry
import com.android.quickstep.RecentsModel
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.systemui.shared.recents.model.Task
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.window.flags.Flags.FLAG_ENABLE_PINNING_APP_WITH_CONTEXT_MENU
import com.android.wm.shell.shared.bubbles.FakeBubbleFeatureConfig
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.mockito.kotlin.doReturn

@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = TaskbarWindowSandboxContext_ModifiedComponent::class)
class TaskbarPopupControllerTest {
    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()

    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()

    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val popupController by taskbarUnitTestRule.delegate { it.taskbarPopupController }

    private val taskbarContext: TaskbarActivityContext
        get() = taskbarUnitTestRule.activityContext

    private val desktopVisibilityController: DesktopVisibilityController
        get() = DesktopVisibilityController.INSTANCE[context]

    private val mockRecentsModelHelper: MockedRecentsModelHelper = MockedRecentsModelHelper()
    @BindValue val recentsModel: RecentsModel by mockRecentsModelHelper
    private lateinit var taskbarView: TaskbarView
    private lateinit var hotseatIcon: BubbleTextView
    private lateinit var recentTaskIcon: BubbleTextView
    private lateinit var folderIcon: FolderIcon

    @Before
    fun setup() {
        taskbarContext.controllers.uiController.init(taskbarContext.controllers)
        runOnTaskbarUiThreadSync {
            taskbarView = taskbarContext.dragLayer.findViewById(R.id.taskbar_view)
        }

        val hotseatItems =
            arrayOf(
                createHotseatWorkspaceItem(),
                createHotseatFolderItem().apply {
                    container = LauncherSettings.Favorites.CONTAINER_HOTSEAT
                },
            )
        if (LauncherModel.useModelRepositoryBinding()) {
            context.preloadModelData(*hotseatItems)
        } else {
            popupController.setApps(
                hotseatItems
                    .filterIsInstance<WorkspaceItemInfo>()
                    .map { item ->
                        AppInfo(item.targetComponent, item.title, item.user, item.intent)
                    }
                    .toTypedArray()
            )
        }
        val recentItems = createRecents(2)
        runOnTaskbarUiThreadSync {
            taskbarView.updateItems(hotseatItems, recentItems, emptyList())
            hotseatIcon =
                taskbarView.iconViews.filterIsInstance<BubbleTextView>().first {
                    it.tag is WorkspaceItemInfo
                }
            recentTaskIcon =
                taskbarView.iconViews.filterIsInstance<BubbleTextView>().first {
                    it.tag is SingleTask
                }
            folderIcon = taskbarView.iconViews.filterIsInstance<FolderIcon>().first()
        }
    }

    private fun updateRecentsModel(tasks: List<GroupTask>) {
        runOnTaskbarUiThreadSync {
            taskbarContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(tasks)
        }
        runOnTaskbarUiThreadSync { mockRecentsModelHelper.resolvePendingTaskRequests() }
        // Wait for any pending tasks posted to Taskbar UI thread
        runOnTaskbarUiThreadSync {}
    }

    @Test
    fun showForIcon_hotseatItem() {
        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync { taskbarContext.showPopupMenuForIcon(hotseatIcon) }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PINNING_APP_WITH_CONTEXT_MENU)
    fun showForIcon_recentTask() {
        runOnTaskbarUiThreadSync { doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId) }

        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync { taskbarContext.showPopupMenuForIcon(recentTaskIcon) }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_PINNING_APP_WITH_CONTEXT_MENU)
    fun showForIcon_folderItem() {
        runOnTaskbarUiThreadSync { doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId) }

        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync { taskbarContext.showPopupMenuForIcon(folderIcon) }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun showForIcon_recentTask_notInDesktopMode() {
        // Verifies popup menu is shown for recent tasks even when not in desktop mode.
        runOnTaskbarUiThreadSync { doReturn(false).whenever(desktopVisibilityController).isInDesktopMode(context.displayId) }

        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync { taskbarContext.showPopupMenuForIcon(recentTaskIcon) }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun showForIcon_recentTask_mismatchedComponent() {
        // Create a task with a component name that doesn't match any in AllAppsStore,
        // but has the same package name as one of the apps.
        val originalTask = (recentTaskIcon.tag as SingleTask).task
        val mismatchedComponent = ComponentName(originalTask.key.packageName, "MismatchedActivity")
        val mismatchedTask =
            Task().apply {
                key =
                    TaskKeyUtil.createTaskKey(
                        taskId = 123,
                        windowingMode = originalTask.key.windowingMode,
                        intent =
                            originalTask.key.baseIntent
                                .cloneFilter()
                                .setComponent(mismatchedComponent),
                        sourceComponent = mismatchedComponent,
                        userId = originalTask.key.userId,
                        lastActiveTime = originalTask.key.lastActiveTime,
                        lastFocusedTime = originalTask.key.lastFocusedTime,
                    )
            }
        val mismatchedSingleTask = SingleTask(mismatchedTask)

        runOnTaskbarUiThreadSync {
            recentTaskIcon.tag = mismatchedSingleTask
            assertThat(hasPopupMenu()).isFalse()
            taskbarContext.showPopupMenuForIcon(recentTaskIcon)
        }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun showForIcon_recentTask_mismatchedPackage() {
        // Create a task with a component name that doesn't match any in AllAppsStore,
        // but has the same package name as one of the apps.
        val originalTask = (recentTaskIcon.tag as SingleTask).task
        val mismatchedComponent = ComponentName("MismatchedPackage", "MismatchedActivity")
        val mismatchedTask =
            Task().apply {
                key =
                    TaskKeyUtil.createTaskKey(
                        taskId = 123,
                        windowingMode = originalTask.key.windowingMode,
                        intent =
                            originalTask.key.baseIntent
                                .cloneFilter()
                                .setComponent(mismatchedComponent),
                        sourceComponent = mismatchedComponent,
                        userId = originalTask.key.userId,
                        lastActiveTime = originalTask.key.lastActiveTime,
                        lastFocusedTime = originalTask.key.lastFocusedTime,
                    )
            }
        val mismatchedSingleTask = SingleTask(mismatchedTask)

        runOnTaskbarUiThreadSync {
            recentTaskIcon.tag = mismatchedSingleTask
            assertThat(hasPopupMenu()).isFalse()
            taskbarContext.showPopupMenuForIcon(recentTaskIcon)
        }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isFalse()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun showForIconUsingA11yAction_hotseatItem() {
        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)

            hotseatIcon.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null)
        }
        assertThat(getOnTaskbarUiThread { hasPopupMenu() }).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        assertThat(hasTaskbarDragView()).isFalse()

        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
        assertThat(hasTaskbarDragView()).isFalse()
    }

    @Test
    fun showForIconUsingA11yAction_recentTask() {
        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync {
            doReturn(true).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)

            recentTaskIcon.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null)
        }
        assertThat(hasPopupMenu()).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        assertThat(hasTaskbarDragView()).isFalse()

        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
        assertThat(hasTaskbarDragView()).isFalse()
    }

    @Test
    fun showForIconUsingA11yAction_recentTask_notInDesktopMode() {
        // Verifies popup menu is shown for recent tasks via a11y action even when not in desktop
        // mode.
        assertThat(hasPopupMenu()).isFalse()
        runOnTaskbarUiThreadSync {
            doReturn(false).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)

            recentTaskIcon.performAccessibilityAction(AccessibilityNodeInfo.ACTION_LONG_CLICK, null)
        }
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()
        assertThat(hasPopupMenu()).isTrue()
        assertThat(hasTaskbarDragView()).isFalse()

        closePopupMenu()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
        assertThat(hasTaskbarDragView()).isFalse()
    }

    private fun hasTaskbarDragView(): Boolean {
        return getOnTaskbarUiThread {
            val dragView: DragView? =
                taskbarContext.dragLayer.findViewByPredicate { it is DragView }
            dragView != null
        }
    }

    private fun hasPopupMenu(): Boolean {
        return getOnTaskbarUiThread {
            AbstractFloatingView.hasOpenView(taskbarContext, AbstractFloatingView.TYPE_ACTION_POPUP)
        }
    }

    private fun closePopupMenu() {
        runOnTaskbarUiThreadSync {
            val popup: AbstractFloatingView =
                AbstractFloatingView.getOpenView(
                    taskbarContext,
                    AbstractFloatingView.TYPE_ACTION_POPUP,
                )
            popup?.close(false)
        }
    }

    @Test
    fun getShortcuts_hasBubbleShortcut() {
        val itemInfo = hotseatIcon.getTag() as ItemInfo
        val systemShortcuts =
            popupController
                .getSystemShortcuts()
                .map { it.getShortcut(taskbarContext, itemInfo, hotseatIcon) }
                .toList()

        val hasBubble = systemShortcuts.any { it is BubbleShortcut }
        assertThat(hasBubble).isTrue()
    }

    @Test
    fun getShortcuts_bubblesNotSupported() {
        val bubbleFeatureConfig = FakeBubbleFeatureConfig()
        bubbleFeatureConfig.areAppBubblesSupported = false
        taskbarContext.overrideBubbleFeatureConfigForTests(bubbleFeatureConfig)
        val itemInfo = hotseatIcon.getTag() as ItemInfo
        val systemShortcuts =
            popupController
                .getSystemShortcuts()
                .map { it.getShortcut(taskbarContext, itemInfo, hotseatIcon) }
                .toList()

        val hasBubble = systemShortcuts.any { it is BubbleShortcut }
        assertThat(hasBubble).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MULTI_INSTANCE_MENU_TASKBAR)
    fun createNewWindowShortcutFactory_appDoesNotSupportMultiInstance_returnsNull() {
        val originalTask = (recentTaskIcon.tag as SingleTask).task
        val componentKey =
            ComponentKey(originalTask.key.component, UserHandle.of(originalTask.key.userId))
        // Disable multi-instance
        val appInfo = popupController.getApp(componentKey)
        assertThat(appInfo).isNotNull()
        appInfo!!.runtimeStatusFlags =
            appInfo.runtimeStatusFlags and ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE.inv()
        val shortcuts =
            popupController.multiInstanceMenuOptions
                .map {
                    it.getShortcut(
                        taskbarContext,
                        appInfo.makeWorkspaceItem(context),
                        recentTaskIcon,
                    )
                }
                .toList()
                .filterNotNull()
        assertThat(shortcuts).isEmpty()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MULTI_INSTANCE_MENU_TASKBAR)
    @DisableFlags(FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS)
    fun createManageWindowsShortcutFactory_noAppInstanceRunning_returnsNull() {

        val originalTask = (recentTaskIcon.tag as SingleTask).task
        val componentKey =
            ComponentKey(originalTask.key.component, UserHandle.of(originalTask.key.userId))
        // Enable multi-instance
        val appInfo = popupController.getApp(componentKey)
        assertThat(appInfo).isNotNull()
        appInfo!!.runtimeStatusFlags =
            appInfo.runtimeStatusFlags or ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE
        val workspaceItemInfo = appInfo.makeWorkspaceItem(context)
        // Make the app not running (taskbarRunningTasks is empty by default)
        updateRecentsModel(emptyList<GroupTask>())
        runOnTaskbarUiThreadSync {
            val shortcuts =
                popupController.multiInstanceMenuOptions
                    .map { it.getShortcut(taskbarContext, workspaceItemInfo, recentTaskIcon) }
                    .toList()
            assertThat(shortcuts).hasSize(2)
            assertThat(shortcuts[0]).isInstanceOf(NewWindowTaskbarShortcut::class.java)
            assertThat(shortcuts[1]).isNull()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MULTI_INSTANCE_MENU_TASKBAR, FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS)
    fun getShortcuts_recentTask_multiInstanceSupported_desktopClicksEnabled_hidesManageWindows() {
        val originalTask = (recentTaskIcon.tag as SingleTask).task
        val componentKey =
            ComponentKey(originalTask.key.component, UserHandle.of(originalTask.key.userId))

        // Enable multi-instance
        val appInfo = popupController.getApp(componentKey)
        assertThat(appInfo).isNotNull()
        appInfo!!.runtimeStatusFlags =
            appInfo.runtimeStatusFlags or ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE

        val workspaceItemInfo = appInfo.makeWorkspaceItem(context)
        val taskItemInfo =
            SingleTask.createTaskItemInfo(recentTaskIcon.tag as SingleTask, workspaceItemInfo)

        val shortcuts =
            popupController.multiInstanceMenuOptions
                .map { it.getShortcut(taskbarContext, taskItemInfo, recentTaskIcon) }
                .toList()

        assertThat(shortcuts).hasSize(1)
        assertThat(shortcuts[0]).isInstanceOf(NewWindowTaskbarShortcut::class.java)
    }

    @Test
    @EnableFlags(FLAG_ALL_APPS_SURFACE, FLAG_BIND_MODEL_USING_REPOSITORY)
    fun getAllAppsItemShortcuts_hasWidgetsShortcut() {
        val itemInfo =
            (hotseatIcon.tag as WorkspaceItemInfo).clone().apply {
                container = LauncherSettings.Favorites.CONTAINER_ALL_APPS
            }

        // Mock widget availability
        val pkgItemInfo = PackageItemInfo(itemInfo.targetComponent!!.packageName, itemInfo.user)
        val widgetsList = listOf(mock<WidgetItem>())
        val widgetsListContentEntry =
            WidgetsListContentEntry(pkgItemInfo, "sectionName", widgetsList)
        context.base.appComponent.homeScreenRepository.dispatchWidgetsChange(
            listOf(widgetsListContentEntry)
        )

        val systemShortcuts =
            popupController
                .getSystemShortcuts()
                .map { it.getShortcut(taskbarContext, itemInfo, hotseatIcon) }
                .toList()
        val hasWidgetsShortcut = systemShortcuts.any { it is Widgets }
        assertThat(hasWidgetsShortcut).isTrue()
    }

    @Test
    @EnableFlags(FLAG_ALL_APPS_SURFACE)
    fun getAllAppsItemShortcuts_hasAddToHomeScreenShortcut() {
        taskbarContext.setUIController(
            object : TaskbarUIController() {
                override fun canAddWorkspaceShortcut(): Boolean = true
            }
        )

        val itemInfo =
            (hotseatIcon.tag as WorkspaceItemInfo).clone().apply {
                container = LauncherSettings.Favorites.CONTAINER_ALL_APPS
            }

        val systemShortcuts =
            popupController
                .getSystemShortcuts()
                .map { it.getShortcut(taskbarContext, itemInfo, hotseatIcon) }
                .toList()
        val hasAddToHomeScreenShortcut = systemShortcuts.any { it is AddToHomeScreen }
        assertThat(hasAddToHomeScreenShortcut).isTrue()
    }
}
