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

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import androidx.annotation.VisibleForTesting
import com.android.internal.jank.Cuj
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN
import com.android.launcher3.taskbar.overlay.TaskbarOverlayContext
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.TouchController
import com.android.launcher3.views.ActivityContext
import com.android.quickstep.RecentsModel
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.recents.model.ThumbnailData
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.InteractionJankMonitorWrapper
import com.android.window.flags.Flags
import com.android.window.flags.Flags.enableDesktopTaskbarInFullscreenMode
import com.android.wm.shell.shared.desktopmode.DesktopModeTransitionSource
import com.android.wm.shell.shared.desktopmode.DesktopTaskToFrontReason
import com.android.wm.shell.shared.multiinstance.ManageWindowsViewContainer
import com.android.wm.shell.shared.multiinstance.ManageWindowsViewContainer.ManageWindowsInstanceData

/**
 * A single menu item shortcut to execute displaying open instances of an app. Default interaction
 * for [onClick] is to open the menu in a floating window. Touching one of the displayed tasks
 * launches it.
 */
class ManageWindowsTaskbarShortcut<T>(
    private val target: T,
    private val itemInfo: ItemInfo?,
    private val originalView: View,
    private val controllers: TaskbarControllers,
) :
    SystemShortcut<T>(
        R.drawable.desktop_mode_ic_taskbar_menu_manage_windows,
        R.string.manage_windows_option_taskbar,
        target,
        itemInfo,
        originalView,
    ) where T : Context?, T : ActivityContext? {
    private lateinit var taskbarShortcutAllWindowsView: TaskbarShortcutManageWindowsView
    private val recentsModel = RecentsModel.INSTANCE[controllers.taskbarActivityContext]

    override fun onClick(v: View?) {
        activate()
    }

    fun activate() {
        val targetPackage = itemInfo?.getTargetPackage()
        val targetUserId = itemInfo?.user?.identifier
        val recentsViewInteractor = controllers.uiController.recentsViewInteractor

        val activateForTasks = { tasks: List<Task> ->
            val onTasksFiltered = { filteredTasks: List<Task> ->
                if (filteredTasks.isNotEmpty()) {
                    // Since fetching thumbnails is asynchronous, use `awaitedTaskIds` to gate until
                    // the tasks are ready to display
                    val awaitedTaskIds = filteredTasks.map { it.key.id }.toMutableSet()
                    createAndShowTaskShortcutView(filteredTasks, awaitedTaskIds)
                }
            }

            if (recentsViewInteractor != null) {
                recentsViewInteractor.filterOutInitialSplitTask(tasks, onTasksFiltered)
            } else {
                onTasksFiltered(tasks)
            }
        }

        if (enableDesktopTaskbarInFullscreenMode()) {
            val tasks =
                controllers.taskbarRecentAppsController.getRunningTasksForPackage(
                    targetPackage,
                    targetUserId,
                )
            activateForTasks(tasks)
        } else {
            recentsModel.getTasks { tasks ->
                val packageTasks =
                    TaskbarRecentAppsController.getMultiInstanceTasks(
                        tasks,
                        targetPackage,
                        targetUserId,
                    )
                activateForTasks(packageTasks)
            }
        }
    }

    /**
     * Processes a list of tasks to generate thumbnails and create a taskbar shortcut view.
     *
     * Iterates through the tasks, retrieves thumbnails, and adds them to a list. When all
     * thumbnails are processed, it creates a [TaskbarShortcutManageWindowsView] with the collected
     * thumbnails and positions it appropriately.
     */
    private fun createAndShowTaskShortcutView(tasks: List<Task>, pendingTaskIds: MutableSet<Int>) {
        val taskMap = mutableMapOf<Int, ManageWindowsInstanceData>()
        tasks.forEach { task ->
            recentsModel.thumbnailCache.getThumbnailInBackground(task) {
                thumbnailData: ThumbnailData ->
                pendingTaskIds.remove(task.key.id)
                // Add the current pair of task id and ThumbnailData to the list of all tasks
                // Only load the icon if the thumbnail is missing - icon is used only as a fallback
                // when thumbnail is not available.
                var iconDrawable: Drawable? = null
                if (thumbnailData.thumbnail == null) {
                    iconDrawable =
                        task.icon
                            ?.constantState
                            ?.newDrawable(
                                controllers.taskbarActivityContext.resources,
                                controllers.taskbarActivityContext.theme,
                            )
                            ?: (itemInfo as? ItemInfoWithIcon)
                                ?.bitmap
                                ?.newIcon(controllers.taskbarActivityContext)
                }

                taskMap[task.key.id] =
                    ManageWindowsInstanceData(
                        taskId = task.key.id,
                        snapshot = thumbnailData.thumbnail,
                        icon = iconDrawable,
                        backgroundColor = task.colorBackground,
                    )
                // If the set is empty, all thumbnails have been fetched
                if (pendingTaskIds.isEmpty()) {
                    val taskList =
                        tasks
                            .sortedByDescending {
                                if (Flags.enableDesktopAlttabLastfocusedtime()) {
                                    it.key.lastFocusedTime
                                } else {
                                    it.key.lastActiveTime
                                }
                            }
                            .mapNotNull { t -> taskMap[t.key.id] }

                    if (taskList.isNotEmpty()) {
                        getTaskbarUiThread().execute { createAndPositionTaskbarShortcut(taskList) }
                    }
                }
            }
        }
    }

    /**
     * Creates and positions the [TaskbarShortcutManageWindowsView] with the provided thumbnails.
     */
    private fun createAndPositionTaskbarShortcut(taskList: List<ManageWindowsInstanceData>) {
        val onIconClickListener = { taskId: Int ->
            taskbarShortcutAllWindowsView.animateClose()

            val parentTask =
                controllers.taskbarRecentAppsController.getRunningGroupTaskContainingTask(taskId)
            val taskToLaunch: GroupTask? =
                if (parentTask is SplitTask) {
                    parentTask
                } else {
                    controllers.taskbarRecentAppsController.getRunningTaskWithId(taskId)?.let {
                        SingleTask(it)
                    }
                }

            if (taskToLaunch != null) {
                controllers.taskbarActivityContext.handleGroupTaskLaunch(
                    taskToLaunch,
                    /* remoteTransition= */ null,
                    controllers.taskbarActivityContext.isTaskbarShowingDesktopTasks,
                    DesktopTaskToFrontReason.TASKBAR_MANAGE_WINDOW,
                    originalView,
                    DesktopModeTransitionSource.TASKBAR,
                )
            }
        }

        val onCloseContainerRequested = { taskbarShortcutAllWindowsView.animateClose() }

        val onCloseInstanceClickListener = { taskId: Int ->
            ActivityManagerWrapper.getInstance().removeTask(taskId)
        }

        taskbarShortcutAllWindowsView =
            TaskbarShortcutManageWindowsView(
                originalView,
                controllers.taskbarOverlayController.requestWindow(),
                taskList,
                onIconClickListener,
                onCloseContainerRequested,
                onCloseInstanceClickListener,
                controllers,
            )

        // If the view is removed from elsewhere, reset the state to allow the taskbar to auto-stash
        taskbarShortcutAllWindowsView.menuView.scrollableMenuView.addOnAttachStateChangeListener(
            object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    return
                }

                override fun onViewDetachedFromWindow(v: View) {
                    controllers.taskbarAutohideSuspendController.updateFlag(
                        FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN,
                        false,
                    )
                    controllers.taskbarPopupController.cleanUpMultiInstanceMenuReference()
                }
            }
        )
    }

    fun isMultiInstanceMenuOpen(): Boolean {
        return ::taskbarShortcutAllWindowsView.isInitialized &&
            taskbarShortcutAllWindowsView.menuView.scrollableMenuView.isAttachedToWindow
    }

    /** Closes the multi-instance menu if it has been initialized. */
    fun closeMultiInstanceMenu() {
        if (::taskbarShortcutAllWindowsView.isInitialized) {
            taskbarShortcutAllWindowsView.animateClose()
        }
    }

    /**
     * A view container for displaying the window of open instances of an app
     *
     * Handles showing the window snapshots, adding the carousel to the overlay, and closing it.
     * Also acts as a touch controller to intercept touch events outside the carousel to close it.
     */
    class TaskbarShortcutManageWindowsView(
        private val originalView: View,
        private val taskbarOverlayContext: TaskbarOverlayContext,
        snapshotList: List<ManageWindowsInstanceData>,
        onIconClickListener: (Int) -> Unit,
        onCloseContainerRequested: () -> Unit,
        onCloseInstanceClickListener: (Int) -> Unit,
        private val controllers: TaskbarControllers,
    ) :
        ManageWindowsViewContainer(
            originalView.context,
            originalView.context.getColor(R.color.materialColorSurfaceBright),
        ),
        TouchController {
        private val taskbarActivityContext = controllers.taskbarActivityContext

        init {
            createAndShowMenuView(
                snapshotList,
                onIconClickListener,
                onCloseContainerRequested,
                onCloseInstanceClickListener,
                /* updateMenuOnInstanceClose= */ true,
            )
            taskbarOverlayContext.dragLayer.addTouchController(this)
            InteractionJankMonitorWrapper.begin(
                originalView,
                Cuj.CUJ_DESKTOP_MODE_TASKBAR_MULTI_INSTANCE_MENU_OPEN,
            )
            animateOpen {
                InteractionJankMonitorWrapper.end(
                    Cuj.CUJ_DESKTOP_MODE_TASKBAR_MULTI_INSTANCE_MENU_OPEN
                )
            }
        }

        /** Adds the carousel menu to the taskbar overlay drag layer */
        override fun addToContainer(menuView: ManageWindowsView) {
            positionCarouselMenu()

            controllers.taskbarAutohideSuspendController.updateFlag(
                FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN,
                true,
            )
            AbstractFloatingView.closeAllOpenViewsExcept(
                taskbarActivityContext,
                AbstractFloatingView.TYPE_TASKBAR_OVERLAY_PROXY,
            )
            val layoutParams =
                FrameLayout.LayoutParams(menuView.menuWidth, menuView.scrollableMenuHeight)
            taskbarOverlayContext.dragLayer?.addView(menuView.scrollableMenuView, layoutParams)

            menuView.scrollableMenuView.requestFocus()
        }

        override fun updateContainerSize() {
            val layoutParams = menuView.scrollableMenuView.layoutParams as FrameLayout.LayoutParams
            layoutParams.width = menuView.menuWidth
            layoutParams.height = menuView.scrollableMenuHeight
            menuView.scrollableMenuView.layoutParams = layoutParams
            positionCarouselMenu()
        }

        /**
         * Positions the carousel menu relative to the taskbar and the calling app's icon.
         *
         * Calculates the Y position to place the carousel above the taskbar, and the X position to
         * align with the calling app while ensuring it doesn't go beyond the screen edge.
         */
        @VisibleForTesting
        public fun positionCarouselMenu() {
            val deviceProfile = taskbarActivityContext.deviceProfile
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            // Calculate the Y position to place the carousel above the taskbar
            menuView.scrollableMenuView.translationY =
                deviceProfile.deviceProperties.availableHeightPx -
                    menuView.scrollableMenuHeight -
                    controllers.taskbarStashController.touchableHeight -
                    margin

            // Calculate the max X position to avoid clashing with the screen edge.
            val maxMenuX =
                deviceProfile.deviceProperties.availableWidthPx - menuView.menuWidth - margin

            // Calculate the X position to align with the calling app,
            // but avoid clashing with the screen edge
            val originalViewLocationOnScreen = IntArray(2)
            originalView.getLocationOnScreen(originalViewLocationOnScreen)
            val originalViewCenterX = originalViewLocationOnScreen[0] + originalView.width / 2
            menuView.scrollableMenuView.translationX =
                if (Utilities.isRtl(context.resources)) {
                    (originalViewCenterX + menuView.menuWidth / 2 -
                            deviceProfile.deviceProperties.availableWidthPx)
                        .toFloat()
                        .coerceIn(-maxMenuX, -margin)
                } else {
                    (originalViewCenterX - menuView.menuWidth / 2)
                        .toFloat()
                        .coerceIn(margin, maxMenuX)
                }
        }

        /** Closes the carousel menu and removes it from the taskbar overlay drag layer */
        override fun removeFromContainer() {
            controllers.taskbarAutohideSuspendController.updateFlag(
                FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN,
                false,
            )
            taskbarOverlayContext.dragLayer?.removeView(menuView.scrollableMenuView)
            taskbarOverlayContext.dragLayer.removeTouchController(this)
            controllers.taskbarPopupController.cleanUpMultiInstanceMenuReference()
        }

        /** TouchController implementations for closing the carousel when touched outside */
        override fun onControllerTouchEvent(ev: MotionEvent?): Boolean {
            return false
        }

        override fun onControllerInterceptTouchEvent(ev: MotionEvent?): Boolean {
            ev?.let {
                if (
                    it.action == MotionEvent.ACTION_DOWN &&
                        !taskbarOverlayContext.dragLayer.isEventOverView(
                            menuView.scrollableMenuView,
                            it,
                        )
                ) {
                    animateClose()
                }
            }
            return false
        }
    }
}
