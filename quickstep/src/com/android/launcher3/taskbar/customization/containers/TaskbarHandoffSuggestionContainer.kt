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
import android.widget.LinearLayout
import androidx.core.view.contains
import androidx.core.view.get
import com.android.app.tracing.traceSection
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags.enableCursorDrivenWorkflows
import com.android.launcher3.R
import com.android.launcher3.Reorderable
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.Utilities.isRtl
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.customization.TaskbarContainer
import com.android.launcher3.taskbar.customization.listeners.TaskbarIconsContainerHoverListener
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerLayoutParams
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil.DEFAULT_BOUNCE_SCALE
import com.android.launcher3.taskbar.customization.viewfactory.TaskbarHandoffSuggestionIconsViewFactory
import com.android.launcher3.taskbar.handoff.HandoffSuggestion
import com.android.launcher3.touch.CustomTouchDelegate
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.PredictedAppIcon

/**
 * A container for [HandoffSuggestion] items in the taskbar.
 *
 * This container manages a list of [HandoffSuggestion] items, inflating and recycling views as
 * needed using [TaskbarHandoffSuggestionIconsViewFactory].
 */
class TaskbarHandoffSuggestionContainer(context: Context) :
    LinearLayout(context), Reorderable, TaskbarContainer, TaskbarIconsContainerHoverListener {

    private var itemMarginLeftRight = 0
    private val activityContext: TaskbarActivityContext = ActivityContext.lookupContext(context)
    override val translateDelegate = MultiTranslateDelegate(this)
    override var reorderBounceScale = DEFAULT_BOUNCE_SCALE

    private val isRtl = isRtl(activityContext.resources)

    private val itemViewFactory = TaskbarHandoffSuggestionIconsViewFactory(activityContext, this)

    override val minimumIconsToShowWithOverflow: Int = 2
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

    override val isGroupIconContainer: Boolean = true

    override var itemCount = 0

    override var shownItemCount = 0

    override val spaceNeeded: Int
        get() {
            val visibleChildCount = childCount
            if (visibleChildCount == 0) return 0
            return (visibleChildCount * taskbarIconViewSize.width) +
                ((visibleChildCount - 1) * 2 * itemMarginLeftRight)
        }

    private lateinit var taskbarViewCallbacks: TaskbarViewCallbacks

    init {
        orientation = HORIZONTAL
        gravity = CENTER_VERTICAL
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
    }

    /** Sets up the callbacks for taskbar view interactions. */
    fun setUpCallbacks(taskbarViewCallbacks: TaskbarViewCallbacks) {
        this.taskbarViewCallbacks = taskbarViewCallbacks
    }

    /** Updates the icons inside the container based on the provided [itemInfos]. */
    fun updateIcons(itemInfos: List<HandoffSuggestion>) {
        traceSection("TaskbarHandoffSuggestionContainer#updateIcons") {
            updateIconsInternal(itemInfos)
        }
    }

    private fun updateIconsInternal(itemInfos: List<HandoffSuggestion>) {
        itemCount = itemInfos.size
        val itemList = if (isRtl) itemInfos.asReversed() else itemInfos
        TaskbarIconContainerUtil.forEachIcon("TaskbarHandoffSuggestionContainer", itemList) {
            index,
            item ->
            val itemView = itemViewFactory.getView(item, index)
            itemView.setPadding(
                taskbarIconViewPadding.left,
                taskbarIconViewPadding.top,
                taskbarIconViewPadding.right,
                taskbarIconViewPadding.bottom,
            )

            val lp = getLayoutParams(index, itemCount)
            if (item == itemView.tag && itemView in this) {
                // Might have been wrapped in TaskItemInfo by recents update.
                itemView.tag = item
                itemView.layoutParams = lp
                return@forEachIcon
            }

            if (itemView !in this) {
                addView(itemView, lp)
            } else {
                itemView.layoutParams = lp
            }

            applyHandoffSuggestionToPredictedAppIcon(itemView as PredictedAppIcon, item)
            setItemViewListeners(itemView)
        }

        // Recycle the remaining view if view count is more than items to show
        while (childCount > itemList.size) {
            itemViewFactory.removeAndRecycle(this[childCount - 1])
        }

        this.shownItemCount = childCount
    }

    private fun applyHandoffSuggestionToPredictedAppIcon(
        predictedAppIcon: PredictedAppIcon,
        handoffSuggestion: HandoffSuggestion,
    ) {
        predictedAppIcon.applyFromItemInfoWithIcon(handoffSuggestion.itemInfoWithIcon)
        predictedAppIcon.tag = handoffSuggestion
    }

    private fun setItemViewListeners(itemView: View) {
        setClickAndLongClickListenersForIcon(itemView)
        if (itemView.getTag(R.id.taskbar_icon_has_hover_listener) == true) {
            // Creating hover listener is expensive due to view inflation, so reuse if possible.
            return
        }
        itemView.setOnHoverListener(taskbarViewCallbacks.getIconOnHoverListener(itemView))
        itemView.setTag(R.id.taskbar_icon_has_hover_listener, true)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setClickAndLongClickListenersForIcon(icon: View) {
        icon.setOnClickListener(taskbarViewCallbacks.iconOnClickListener)
        icon.onLongClickListener = taskbarViewCallbacks.iconOnLongClickListener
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

    override fun getHoverListener(icon: View): OnHoverListener =
        taskbarViewCallbacks.getIconOnHoverListener(icon)

    companion object {
        /** Returns a new instance of [TaskbarHandoffSuggestionContainer]. */
        @JvmStatic
        fun create(context: Context, itemMarginLeftRight: Int): TaskbarHandoffSuggestionContainer {
            return TaskbarHandoffSuggestionContainer(context).apply {
                this.itemMarginLeftRight = itemMarginLeftRight
                // App icon views draw running state indicators outside of the icon view bounds, and
                // thus outside the icons container bounds - don't clip the children so running
                // state indicators remain visible.
                this.clipChildren = false
            }
        }
    }
}
