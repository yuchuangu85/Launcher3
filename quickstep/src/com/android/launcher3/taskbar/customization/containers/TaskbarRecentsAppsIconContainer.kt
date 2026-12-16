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

package com.android.launcher3.taskbar.customization.containers

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Insets
import android.util.Size
import android.view.Gravity.CENTER_VERTICAL
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.window.DesktopModeFlags.ENABLE_TASKBAR_OVERFLOW
import androidx.core.view.contains
import androidx.core.view.get
import androidx.core.view.isVisible
import androidx.core.view.iterator
import com.android.app.tracing.traceSection
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags
import com.android.launcher3.Flags.enableCursorDrivenWorkflows
import com.android.launcher3.Flags.enableFocusRings
import com.android.launcher3.R
import com.android.launcher3.Reorderable
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.Utilities.isRtl
import com.android.launcher3.apppairs.AppPairIcon
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.icons.BitmapInfo.Companion.FLAG_THEMED
import com.android.launcher3.icons.BitmapInfo.DrawableCreationFlags
import com.android.launcher3.icons.FastBitmapDrawable
import com.android.launcher3.taskbar.TaskWrapper
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarOverflowView
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.customization.TaskbarContainer
import com.android.launcher3.taskbar.customization.enums.OverflowIconPosition
import com.android.launcher3.taskbar.customization.listeners.TaskbarIconsContainerHoverListener
import com.android.launcher3.taskbar.customization.listeners.TaskbarIconsContainerOverflowClickListeners
import com.android.launcher3.taskbar.customization.overflow.TaskbarIconsContainerOverflowViewHelper
import com.android.launcher3.taskbar.customization.overflow.TaskbarOverflowIconWrapper
import com.android.launcher3.taskbar.customization.util.TaskbarContainerIconsBySection
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerLayoutParams
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil.DEFAULT_BOUNCE_SCALE
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil.getMaxIconCount
import com.android.launcher3.taskbar.customization.util.TaskbarViewUtil
import com.android.launcher3.taskbar.customization.viewfactory.TaskbarRecentsAppsIconsViewFactory
import com.android.launcher3.touch.CustomTouchDelegate
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.views.ActivityContext
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.recents.model.Task

/** Taskbar container which hosts its recent/running apps. */
class TaskbarRecentsAppsIconContainer(context: Context) :
    LinearLayout(context),
    Reorderable,
    TaskbarContainer,
    TaskbarIconsContainerHoverListener,
    TaskbarIconsContainerOverflowClickListeners {

    private var itemMarginLeftRight = 0
    private val activityContext: TaskbarActivityContext = ActivityContext.lookupContext(context)
    override val translateDelegate = MultiTranslateDelegate(this)
    override var reorderBounceScale = DEFAULT_BOUNCE_SCALE
    private val isRtl = isRtl(activityContext.resources)

    private var currentItems: List<GroupTask> = emptyList()
    private var maxIconsCount = -1
    lateinit var itemsBySection: TaskbarContainerIconsBySection<GroupTask>
    override var itemCount = 0

    override var shownItemCount = 0
    override val taskbarIconViewSize: Size by lazy {
        val size =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconTouchSize, activityContext)
        Size(size, size)
    }
    override val taskbarIconViewPadding: Insets by lazy {
        val padding =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconPadding, activityContext)
        Insets.of(padding, padding, padding, padding)
    }

    override val overflowIconClickListener: OnClickListener
        get() = taskbarViewCallbacks.recentsOverflowOnClickListener

    override val overflowIconLongClickListener: OnLongClickListener
        get() = taskbarViewCallbacks.recentsOverflowOnLongClickListener

    override val minimumIconsToShowWithOverflow: Int = 3

    override val isGroupIconContainer: Boolean = true
    override val supportsOverflow: Boolean = true
    override var assignedOverflowingItems: Int = 0

    private val itemViewFactory = TaskbarRecentsAppsIconsViewFactory(activityContext, this)

    private val taskbarIconsContainerOverflowHelper =
        TaskbarIconsContainerOverflowViewHelper.create(
            taskbarIconViewSize,
            taskbarIconViewPadding,
            OverflowIconPosition.START,
            TaskbarOverflowIconWrapper<GroupTask> { item ->
                TaskWrapper(activityContext, item as SingleTask)
            },
            parentView = this,
            TaskbarOverflowView.OverflowType.RECENTS,
            viewId = R.id.taskbar_overflow_view,
        )

    override val isOverflowEnabled
        get() = ENABLE_TASKBAR_OVERFLOW.isTrue && activityContext.isTaskbarShowingDesktopTasks

    val overflowView: TaskbarOverflowView =
        taskbarIconsContainerOverflowHelper.taskbarContainerOverflowView

    val isOverflowViewShowing: Boolean
        get() = overflowView in this

    private lateinit var taskbarViewCallbacks: TaskbarViewCallbacks

    init {
        orientation = HORIZONTAL
        gravity = CENTER_VERTICAL
        layoutParams = LayoutParams(WRAP_CONTENT, MATCH_PARENT)
    }

    /** Sets up the callbacks for taskbar view interactions. */
    fun setUpCallbacks(taskbarViewCallbacks: TaskbarViewCallbacks) {
        this.taskbarViewCallbacks = taskbarViewCallbacks
    }

    fun prepareForOverflow(items: List<GroupTask>) {
        itemCount = items.size
    }

    /** Updates the icons inside the container based on the provided [GroupTask]. */
    fun updateIcons(items: List<GroupTask>) {
        traceSection("TaskbarRecentsAppIconContainer#updateIcons") { updateIconsInternal(items) }
    }

    private fun updateIconsInternal(items: List<GroupTask>) {
        val numMaxIcons =
            getMaxIconCount(
                items.size,
                assignedOverflowingItems,
                isOverflowEnabled,
                minimumIconsToShowWithOverflow,
            )

        // List of items is unchanged and also the maximum numbers of icon we can show is also same.
        if (currentItems == items && maxIconsCount == numMaxIcons) return

        itemCount = items.size
        currentItems = items
        maxIconsCount = numMaxIcons

        val itemList = if (isRtl) items.asReversed() else items

        val wasOverflowVisible = overflowView.isVisible

        itemsBySection =
            TaskbarIconContainerUtil.getOverflowAndNonOverflowLists(
                itemList,
                OverflowIconPosition.START,
                numMaxIcons,
            )

        // Remove overflow view first, since overflow view is present, but it won't be after update.
        // Also, since this helps us simply the recycling view.
        if (wasOverflowVisible && itemsBySection.overflownItems.isEmpty()) {
            removeView(overflowView)
        }

        TaskbarIconContainerUtil.forEachIcon(
            "TaskbarRecentsAppIconContainer#forEachIcon.icon",
            itemsBySection.nonOverflownItems,
        ) { index, item ->
            val nonOverflowIndex = if (isOverflowViewShowing) index + 1 else index
            val itemView = itemViewFactory.getView(item, nonOverflowIndex)
            itemView.setPadding(
                taskbarIconViewPadding.left,
                taskbarIconViewPadding.top,
                taskbarIconViewPadding.right,
                taskbarIconViewPadding.bottom,
            )
            val lp = getLayoutParams(nonOverflowIndex, itemCount)
            if (itemView in this) {
                updateItem(itemView, item)
                itemView.layoutParams = lp
                return@forEachIcon
            }

            addView(itemView, nonOverflowIndex, lp)

            updateItem(itemView, item)

            setClickAndLongClickListenersForIcon(itemView)
            if (itemView.getTag(R.id.taskbar_icon_has_hover_listener) == true) {
                // Creating hover listener is expensive due to view inflation, so reuse if possible.
                return@forEachIcon
            }
            itemView.setOnHoverListener(taskbarViewCallbacks.getIconOnHoverListener(itemView))
            itemView.setTag(R.id.taskbar_icon_has_hover_listener, true)
        }

        // Include overflow icon to count if overflow is present.
        val containerItemCount =
            if (isOverflowViewShowing) itemsBySection.nonOverflownItems.size + 1
            else itemsBySection.nonOverflownItems.size

        // Recycle the remaining view if view count is more than items to show
        while (childCount > containerItemCount) {
            itemViewFactory.removeAndRecycle(this[childCount - 1])
        }

        if (isOverflowEnabled && itemsBySection.overflownItems.isNotEmpty()) {
            val overflowItems = itemsBySection.overflownItems.filter { item -> item is SingleTask }
            taskbarIconsContainerOverflowHelper.setUpOverflowView(
                overflowItems,
                itemMarginLeftRight,
            )
            taskbarIconsContainerOverflowHelper.setUpCallbacks(
                hoverListener = this,
                overflowClickListeners = this,
                focusChangeListener = activityContext.dragLayer.focusIndicatorHelper,
            )
        }

        shownItemCount = childCount
        itemViewFactory.commitRecycledViews()
    }

    private fun updateItem(itemView: View, item: GroupTask) {
        if (itemView.tag == item) {
            itemView.tag = item
            return
        }
        if (itemView is AppPairIcon && item is SplitTask) {
            itemView.updateInfo(item.toAppPairInfo())
        } else if (item is SingleTask) {
            applySingleTaskToBubbleTextView(itemView as BubbleTextView, item)
        } else if (item is DesktopTask) {
            applyDesktopTaskToBubbleTextView(itemView as BubbleTextView, item)
        }
    }

    /** Binds the SingleTask to the BubbleTextView to be ready to present to the user. */
    private fun applySingleTaskToBubbleTextView(btv: BubbleTextView, groupTask: SingleTask) {
        traceSection("TaskbarRecentsAppIconContainer#applyGroupTaskToBubbleTextView") {
            // TODO(b/344038728): use FastBitmapDrawable instead of Drawable, to get disabled state
            //  while dragging.
            val bitmapInfo = groupTask.bitmapInfos.first()
            val themeManager = ThemeManager.INSTANCE[activityContext]

            @DrawableCreationFlags
            val creationFlags = if (themeManager.isIconThemeEnabled) FLAG_THEMED else 0
            val iconShape =
                if (Flags.enableLauncherIconShapes()) themeManager.iconShapeData.value else null
            val taskIcon = bitmapInfo?.newIcon(activityContext, creationFlags, iconShape)

            val task = groupTask.task
            if (taskIcon is FastBitmapDrawable) {
                taskIcon.hoverScaleEnabledForDisplay = false
            }
            btv.applyIconAndLabel(taskIcon, task.title, task.titleDescription)
            btv.tag = groupTask
        }
    }

    /** Find the icon view(s) that changed. */
    fun onTaskUpdated(task: Task, parentGroupTask: GroupTask) {
        for (view in this) {
            if (view is BubbleTextView && view.tag is SingleTask) {
                val singleTask = view.tag as SingleTask
                if (singleTask.containsTask(task.key.id)) {
                    applySingleTaskToBubbleTextView(view, singleTask)
                    updateDescriptionWithRunningState(view)
                }
            } else if (
                view is AppPairIcon &&
                    view.tag is SplitTask &&
                    (view.tag as SplitTask).containsTask(task.key.id)
            ) {
                val splitTask = view.tag as SplitTask
                view.updateInfo(splitTask.toAppPairInfo())
            } else if (view is TaskbarOverflowView && parentGroupTask is SingleTask) {
                view.updateTaskIsShown(parentGroupTask)
            }
        }
    }

    private fun updateDescriptionWithRunningState(btv: BubbleTextView) {
        val tagDescription = TaskbarViewUtil.getContentDescriptionFromTag(btv)

        if (!activityContext.shouldShowDesktopTasksInTaskbarPrimaryDisplay()) {
            return btv.setContentDescription(tagDescription)
        }
        val iconStateDescription = btv.iconStateDescription
        val contentDescription =
            if (iconStateDescription.isEmpty()) {
                tagDescription
            } else {
                activityContext.getString(
                    R.string.running_app_description,
                    tagDescription,
                    iconStateDescription,
                )
            }
        btv.setContentDescription(contentDescription)
    }

    /** Binds the DesktopTask to the BubbleTextView to be ready to present to the user. */
    private fun applyDesktopTaskToBubbleTextView(btv: BubbleTextView, desktopTask: DesktopTask) {
        traceSection("TaskbarRecentsAppIconContainer#applyDesktopTaskToBubbleTextView") {
            val themeManager = ThemeManager.INSTANCE[activityContext]
            val iconShape =
                if (Flags.enableLauncherIconShapes()) themeManager.iconShapeData.value else null
            val taskIcon = desktopTask.icon?.newIcon(activityContext, creationFlags = 0, iconShape)
            val label = activityContext.getString(R.string.recent_task_desktop)
            if (taskIcon is FastBitmapDrawable) {
                taskIcon.hoverScaleEnabledForDisplay = false
            }
            btv.applyIconAndLabel(taskIcon, label, label)
            btv.tag = desktopTask
        }
    }

    /** Find the desktop task icon view(s) that changed. */
    fun onDesktopTaskUpdated(task: DesktopTask) {
        for (view in this) {
            if (view is BubbleTextView && task == view.tag) {
                applyDesktopTaskToBubbleTextView(view, task)
            }
        }
    }

    private fun getLayoutParams(index: Int, itemsCount: Int): TaskbarIconContainerLayoutParams {
        val lp =
            TaskbarIconContainerLayoutParams(taskbarIconViewSize.width, taskbarIconViewSize.height)
        if (index != 0) {
            lp.marginStart = itemMarginLeftRight
        }
        if (index != itemsCount - 1) {
            lp.marginEnd = itemMarginLeftRight
        }
        return lp
    }

    /** Sets OnClickListener and OnLongClickListener for the given view. */
    @SuppressLint("ClickableViewAccessibility")
    private fun setClickAndLongClickListenersForIcon(icon: View) {
        icon.setOnClickListener(taskbarViewCallbacks.iconOnClickListener)
        icon.onLongClickListener = taskbarViewCallbacks.iconOnLongClickListener
        if (enableFocusRings()) {
            icon.onFocusChangeListener = activityContext.dragLayer.focusIndicatorHelper
        }
        if (enableCursorDrivenWorkflows()) {
            (icon as? CustomTouchDelegate)?.customActionsListener =
                taskbarViewCallbacks.iconCustomActionsListener
        } else {
            // Add right-click support to btv icons.
            icon.setOnTouchListener { v, event ->
                if (
                    event.isFromSource(InputDevice.SOURCE_MOUSE) &&
                        (event.buttonState and MotionEvent.BUTTON_SECONDARY) != 0 &&
                        (v is BubbleTextView || v is FolderIcon)
                ) {
                    activityContext.showPopupMenuForIcon(v)
                    true
                } else {
                    false
                }
            }
        }
    }

    override val spaceNeeded: Int
        get() {
            val visibleChildCount = childCount
            if (visibleChildCount == 0) return 0
            return (visibleChildCount * taskbarIconViewSize.width) +
                ((visibleChildCount - 1) * 2 * itemMarginLeftRight)
        }

    override fun getHoverListener(icon: View): OnHoverListener =
        taskbarViewCallbacks.getIconOnHoverListener(icon)

    companion object {
        /** Returns a new instance of [TaskbarRecentsAppsIconContainer]. */
        @JvmStatic
        fun create(context: Context, itemMarginLeftRight: Int): TaskbarRecentsAppsIconContainer {
            return TaskbarRecentsAppsIconContainer(context).apply {
                this.itemMarginLeftRight = itemMarginLeftRight
                // App icon views draw running state indicators outside of the icon view bounds, and
                // thus outside the icons container bounds - don't clip the children so running
                // state indicators remain visible.
                this.clipChildren = false
            }
        }
    }
}
