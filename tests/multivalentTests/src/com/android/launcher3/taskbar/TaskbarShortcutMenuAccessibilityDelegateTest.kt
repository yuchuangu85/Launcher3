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

import android.content.Intent
import android.os.UserHandle
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo.ACTION_LONG_CLICK
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.accessibility.BaseAccessibilityDelegate
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.DEEP_SHORTCUTS
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatWorkspaceItem
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createRecents
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createSplitTask
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.ModelTestExtensions.preloadAppStore
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.launcher3.views.ActivityContext
import com.android.quickstep.util.SingleTask
import com.google.common.truth.Truth.assertThat
import java.util.function.Consumer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

private const val TEST_APP_NAME = "Test App"

@RunWith(AndroidJUnit4::class)
class TaskbarShortcutMenuAccessibilityDelegateTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val taskbarContext by taskbarUnitTestRule::activityContext
    private val popupController by taskbarUnitTestRule.delegate { it.taskbarPopupController }
    private val supportedActions =
        mutableListOf<BaseAccessibilityDelegate<TaskbarActivityContext>.LauncherAction>()

    private lateinit var delegate: TaskbarShortcutMenuAccessibilityDelegate
    private lateinit var taskbarView: TaskbarView
    private lateinit var recentTaskIcon: BubbleTextView

    @Before
    fun setUp() {
        delegate = taskbarContext.accessibilityDelegate as TaskbarShortcutMenuAccessibilityDelegate

        taskbarView = getOnTaskbarUiThread {
            taskbarContext.dragLayer.findViewById(R.id.taskbar_view)
        }

        runOnTaskbarUiThreadSync {
            // Set up a basic taskbar layout with 1 Hotseat item and 1 recent task.
            taskbarView.updateItems(
                arrayOf(createHotseatWorkspaceItem()),
                createRecents(1),
                emptyList(),
            )
            recentTaskIcon =
                taskbarView.iconViews.filterIsInstance<BubbleTextView>().first {
                    it.tag is SingleTask
                }
        }
    }

    @Test
    fun getSupportedActions_nullHost_noActions() {
        runOnTaskbarUiThreadSync {
            delegate.getSupportedActions(/* host= */ null, /* item= */ null, supportedActions)
        }
        assertThat(supportedActions).isEmpty()
    }

    @Test
    fun getSupportedActions_unsupportedRecentTask_noActions() {
        recentTaskIcon.tag = createSplitTask()
        runOnTaskbarUiThreadSync {
            delegate.getSupportedActions(recentTaskIcon, /* item= */ null, supportedActions)
        }
        assertThat(supportedActions).isEmpty()
    }

    @Test
    fun getSupportedActions_recentTaskForUnknownApp_noActions() {
        runOnTaskbarUiThreadSync {
            // Since we have not preloaded AppStore, the app will not be found.
            delegate.getSupportedActions(recentTaskIcon, /* item= */ null, supportedActions)
        }
        assertThat(supportedActions).isEmpty()
    }

    @Test
    fun getSupportedActions_recentTaskForKnownApp_populatesActions() {
        val singleTask = recentTaskIcon.tag as SingleTask
        val key = singleTask.task.key
        val componentName = key.component

        val appInfo =
            AppInfo(
                componentName,
                TEST_APP_NAME,
                UserHandle.of(key.userId),
                Intent().setComponent(componentName),
            )
        if (LauncherModel.useModelRepositoryBinding()) {
            taskbarContext.preloadAppStore(arrayOf(appInfo))
        } else {
            popupController.setApps(arrayOf(appInfo))
        }

        runOnTaskbarUiThreadSync {
            delegate.getSupportedActions(recentTaskIcon, /* item= */ null, supportedActions)
        }

        val actionIds = supportedActions.map { it.accessibilityAction.id }
        assertThat(actionIds).contains(DEEP_SHORTCUTS)
    }

    @Test
    fun performAction_unsupportedRecentTask_returnsFalse() {
        recentTaskIcon.tag = createSplitTask()
        val performed = getOnTaskbarUiThread {
            delegate.performAction(recentTaskIcon, item = null, DEEP_SHORTCUTS)
        }
        assertThat(performed).isFalse()
    }

    @Test
    fun performAction_recentTaskForUnknownApp_returnsFalse() {
        val performed = getOnTaskbarUiThread {
            // Since we have not preloaded AppStore, the app will not be found.
            delegate.performAction(recentTaskIcon, item = null, DEEP_SHORTCUTS)
        }
        assertThat(performed).isFalse()
    }

    @Test
    fun performAction_recentTaskForKnownApp_performsAction() {
        val singleTask = recentTaskIcon.tag as SingleTask
        val key = singleTask.task.key
        val componentName = key.component

        val appInfo =
            AppInfo(
                componentName,
                TEST_APP_NAME,
                UserHandle.of(key.userId),
                Intent().setComponent(componentName),
            )
        if (LauncherModel.useModelRepositoryBinding()) {
            taskbarContext.preloadAppStore(arrayOf(appInfo))
        } else {
            popupController.setApps(arrayOf(appInfo))
        }

        val performed = getOnTaskbarUiThread {
            delegate.performAction(recentTaskIcon, item = null, DEEP_SHORTCUTS)
        }
        assertThat(performed).isTrue()
    }

    @Test
    fun getSupportedActions_deepShortcut_populatesAddToWorkspace() {
        taskbarContext.setUIController(
            object : TaskbarUIController() {
                override fun canAddWorkspaceShortcut(): Boolean = true
            }
        )
        val deepShortcutItem =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                intent = Intent()
            }
        val view = BubbleTextView(taskbarContext).apply { tag = deepShortcutItem }

        runOnTaskbarUiThreadSync {
            delegate.getSupportedActions(view, deepShortcutItem, supportedActions)
        }

        val actionIds = supportedActions.map { it.accessibilityAction.id }
        assertThat(actionIds).contains(TaskbarShortcutMenuAccessibilityDelegate.ADD_TO_WORKSPACE)
    }

    @Test
    fun performAction_addToWorkspace_performsAction() {
        var addToWorkspaceCalled = false
        taskbarContext.setUIController(
            object : TaskbarUIController() {
                override fun canAddWorkspaceShortcut(): Boolean = true

                override fun addToWorkspace(
                    item: ItemInfo,
                    accessibility: Boolean,
                    callback: Consumer<Boolean>?,
                ) {
                    addToWorkspaceCalled = true
                }
            }
        )
        val deepShortcutItem =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                intent = Intent()
            }
        val view = BubbleTextView(taskbarContext).apply { tag = deepShortcutItem }

        val performed = getOnTaskbarUiThread {
            delegate.performAction(
                view,
                deepShortcutItem,
                TaskbarShortcutMenuAccessibilityDelegate.ADD_TO_WORKSPACE,
            )
        }
        assertThat(performed).isTrue()
        assertThat(addToWorkspaceCalled).isTrue()
    }

    @Test
    fun performAction_deepShortcuts_inTaskbar_showsPopupAndSetsTaskbarFullscreen() {
        preloadRecentTaskApp()

        assertThat(hasPopupMenu(taskbarContext)).isFalse()
        val performed = getOnTaskbarUiThread {
            delegate.performAction(recentTaskIcon, item = null, DEEP_SHORTCUTS)
        }
        assertThat(performed).isTrue()
        assertThat(hasPopupMenu(taskbarContext)).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()

        closePopupMenu(taskbarContext)
        assertThat(hasPopupMenu(taskbarContext)).isFalse()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun performAction_deepShortcuts_inOverlay_showsPopupAndDoesNotSetTaskbarFullscreen() {
        preloadRecentTaskApp()

        val overlayContext = getOnTaskbarUiThread {
            taskbarContext.controllers.taskbarOverlayController.requestWindow()
        }
        val overlayIcon = BubbleTextView(overlayContext).apply {
            tag = recentTaskIcon.tag
        }

        assertThat(hasPopupMenu(overlayContext)).isFalse()
        val performed = getOnTaskbarUiThread {
            delegate.performAction(overlayIcon, item = null, DEEP_SHORTCUTS)
        }
        assertThat(performed).isTrue()
        assertThat(hasPopupMenu(overlayContext)).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()

        closePopupMenu(overlayContext)
        assertThat(hasPopupMenu(overlayContext)).isFalse()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun performAction_longClick_inTaskbar_showsPopupAndSetsTaskbarFullscreen() {
        preloadRecentTaskApp()

        assertThat(hasPopupMenu(taskbarContext)).isFalse()
        val performed = getOnTaskbarUiThread {
            delegate.performAction(recentTaskIcon, item = null, ACTION_LONG_CLICK)
        }
        assertThat(performed).isTrue()
        assertThat(hasPopupMenu(taskbarContext)).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isTrue()

        closePopupMenu(taskbarContext)
        assertThat(hasPopupMenu(taskbarContext)).isFalse()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    @Test
    fun performAction_longClick_inOverlay_showsPopupAndDoesNotSetTaskbarFullscreen() {
        preloadRecentTaskApp()

        val overlayContext = getOnTaskbarUiThread {
            taskbarContext.controllers.taskbarOverlayController.requestWindow()
        }
        val overlayIcon = BubbleTextView(overlayContext).apply {
            tag = recentTaskIcon.tag
        }

        assertThat(hasPopupMenu(overlayContext)).isFalse()
        val performed = getOnTaskbarUiThread {
            delegate.performAction(overlayIcon, item = null, ACTION_LONG_CLICK)
        }
        assertThat(performed).isTrue()
        assertThat(hasPopupMenu(overlayContext)).isTrue()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()

        closePopupMenu(overlayContext)
        assertThat(hasPopupMenu(overlayContext)).isFalse()
        assertThat(getOnTaskbarUiThread { taskbarContext.isTaskbarWindowFullscreen }).isFalse()
    }

    private fun preloadRecentTaskApp() {
        val singleTask = recentTaskIcon.tag as SingleTask
        val key = singleTask.task.key
        val componentName = key.component

        val appInfo =
            AppInfo(
                componentName,
                TEST_APP_NAME,
                UserHandle.of(key.userId),
                Intent().setComponent(componentName),
            )
        if (LauncherModel.useModelRepositoryBinding()) {
            taskbarContext.preloadAppStore(arrayOf(appInfo))
        } else {
            popupController.setApps(arrayOf(appInfo))
        }
    }

    private fun hasPopupMenu(context: ActivityContext): Boolean {
        return getOnTaskbarUiThread {
            AbstractFloatingView.hasOpenView(context, AbstractFloatingView.TYPE_ACTION_POPUP)
        }
    }

    private fun closePopupMenu(context: ActivityContext) {
        runOnTaskbarUiThreadSync {
            val popup: AbstractFloatingView? =
                AbstractFloatingView.getOpenView(
                    context,
                    AbstractFloatingView.TYPE_ACTION_POPUP,
                )
            popup?.close(false)
        }
    }
}

private fun TaskbarShortcutMenuAccessibilityDelegate.performAction(
    host: View?,
    item: ItemInfo?,
    action: Int,
): Boolean = performAction(host, item, action, /* fromKeyboard= */ false)
