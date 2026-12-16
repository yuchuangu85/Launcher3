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

package com.android.launcher3.taskbar.customization.containers

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Insets
import android.util.Size
import android.view.Gravity.CENTER_VERTICAL
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import androidx.core.graphics.withTranslation
import androidx.core.view.children
import androidx.core.view.contains
import androidx.core.view.isEmpty
import androidx.core.view.isVisible
import com.android.app.tracing.traceSection
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags.enableCursorDrivenWorkflows
import com.android.launcher3.Flags.enableFocusRings
import com.android.launcher3.Flags.enableTaskbarTransitionManager
import com.android.launcher3.R
import com.android.launcher3.Reorderable
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.Utilities.isRtl
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.folder.PreviewBackground
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.TaskItemInfo.Companion.isSameItem
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.taskbar.ItemInfoWrapper
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarDropTargetGhostView
import com.android.launcher3.taskbar.TaskbarOverflowView
import com.android.launcher3.taskbar.TaskbarPopupController
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.customization.TaskbarContainer
import com.android.launcher3.taskbar.customization.enums.OverflowIconPosition
import com.android.launcher3.taskbar.customization.listeners.TaskbarIconsContainerHoverListener
import com.android.launcher3.taskbar.customization.listeners.TaskbarIconsContainerOverflowClickListeners
import com.android.launcher3.taskbar.customization.overflow.TaskbarIconsContainerOverflowViewHelper
import com.android.launcher3.taskbar.customization.overflow.TaskbarOverflowIconWrapper
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerLayoutParams
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil.DEFAULT_BOUNCE_SCALE
import com.android.launcher3.taskbar.customization.util.TaskbarIconContainerUtil.getMaxIconCount
import com.android.launcher3.taskbar.customization.viewfactory.TaskbarPinnedAppsIconsViewFactory
import com.android.launcher3.touch.CustomTouchDelegate
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.util.Themes
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.PredictedAppIcon
import kotlin.math.min

/** Taskbar container which hosts its pinned apps. */
class TaskbarPinnedAppIconContainer(context: Context) :
    LinearLayout(context),
    Reorderable,
    TaskbarContainer,
    TaskbarIconsContainerHoverListener,
    TaskbarIconsContainerOverflowClickListeners,
    FolderIcon.FolderIconParent {

    private var itemMarginLeftRight = 0
    private val activityContext: TaskbarActivityContext = ActivityContext.lookupContext(context)
    override val translateDelegate = MultiTranslateDelegate(this)
    override var reorderBounceScale = DEFAULT_BOUNCE_SCALE
    private val isRtl = isRtl(activityContext.resources)

    private var dropTargetGhostView: View? = null
    private var indexOfChildHiddenForDrag = -1
    private var dropSpotIndex = -1

    override val taskbarIconViewSize: Size by lazy {
        val size =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconTouchSize, activityContext)
        Size(size, size)
    }

    override val minimumIconsToShowWithOverflow: Int = 2

    override val taskbarIconViewPadding: Insets by lazy {
        val padding =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconPadding, activityContext)
        Insets.of(padding, padding, padding, padding)
    }

    override val overflowIconClickListener: OnClickListener
        get() = taskbarViewCallbacks.pinnedOverflowOnClickListener

    override val overflowIconLongClickListener: OnLongClickListener
        get() = taskbarViewCallbacks.pinnedOverflowOnLongClickListener

    override val isGroupIconContainer: Boolean = true
    override val supportsOverflow: Boolean = true
    override var assignedOverflowingItems: Int = 0

    override var itemCount = 0

    override var shownItemCount = 0

    private val itemViewFactory = TaskbarPinnedAppsIconsViewFactory(activityContext, this)

    private var numMaxIcons = 0

    private val taskbarIconsContainerOverflowHelper =
        TaskbarIconsContainerOverflowViewHelper.create(
            taskbarIconViewSize,
            taskbarIconViewPadding,
            OverflowIconPosition.END,
            TaskbarOverflowIconWrapper<ItemInfo> { item -> ItemInfoWrapper(item, activityContext) },
            parentView = this,
            TaskbarOverflowView.OverflowType.PINNED,
            viewId = null,
        )

    override val isOverflowEnabled
        get() = TaskbarPopupController.canPinAppsOverflow()

    val overflowView: TaskbarOverflowView =
        taskbarIconsContainerOverflowHelper.taskbarContainerOverflowView

    val isOverflowViewShowing: Boolean
        get() = overflowView in this

    private lateinit var taskbarViewCallbacks: TaskbarViewCallbacks

    private var leaveBehindFolderIcon: FolderIcon? = null

    private val folderLeaveBehindColor: Int =
        Themes.getAttrColor(activityContext, android.R.attr.textColorTertiary)

    init {
        orientation = HORIZONTAL
        gravity = CENTER_VERTICAL
        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT)
    }

    fun setUpCallbacks(taskbarViewCallbacks: TaskbarViewCallbacks) {
        this.taskbarViewCallbacks = taskbarViewCallbacks
    }

    fun prepareForOverflow(itemInfos: List<ItemInfo>) {
        val itemList =
            if (isOverflowEnabled) {
                itemInfos
            } else {
                itemInfos.dropLast(activityContext.ignorePinnedIconCountForNonDesktop)
            }
        itemCount = itemList.size
    }

    fun updateIcons(itemInfos: List<ItemInfo>, forceUpdate: Boolean) {
        traceSection("TaskbarPinnedAppIconContainer#updateIcons") {
            updateIconsInternal(itemInfos, forceUpdate)
        }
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

    private fun updateIconsInternal(itemInfos: List<ItemInfo>, forceUpdate: Boolean) {
        var numViewsAnimated = 0

        var itemList =
            if (isOverflowEnabled) {
                itemInfos
            } else {
                itemInfos.dropLast(activityContext.ignorePinnedIconCountForNonDesktop)
            }
        if (isRtl) itemList = itemList.reversed()
        itemCount = itemList.size

        numMaxIcons =
            getMaxIconCount(
                itemCount,
                assignedOverflowingItems,
                isOverflowEnabled,
                minimumIconsToShowWithOverflow,
            )

        val taskbarContainerIconsBySection =
            TaskbarIconContainerUtil.getOverflowAndNonOverflowLists(
                itemList,
                OverflowIconPosition.END,
                numMaxIcons,
            )

        if (isOverflowViewShowing && taskbarContainerIconsBySection.overflownItems.isEmpty()) {
            removeView(overflowView)
        }

        TaskbarIconContainerUtil.forEachIcon(
            "TaskbarPinnedAppIconContainer#forEachIcon.icon",
            taskbarContainerIconsBySection.nonOverflownItems,
        ) { index, item ->
            val itemView = itemViewFactory.getView(item, index)
            itemView.setPadding(
                taskbarIconViewPadding.left,
                taskbarIconViewPadding.top,
                taskbarIconViewPadding.right,
                taskbarIconViewPadding.bottom,
            )

            val lp = getLayoutParams(index, itemCount)
            if (!forceUpdate && item.isSameItem(itemView.tag) && itemView in this) {
                // Might have been wrapped in TaskItemInfo by recents update.
                itemView.tag = item
                itemView.layoutParams = lp
                return@forEachIcon
            }

            if (itemView !in this) {
                addView(itemView, index, lp)
            } else {
                itemView.layoutParams = lp
            }

            if (itemView is FolderIcon) {
                itemView.onItemsChanged(false)
                itemView.folder.reapplyItemInfo()
            }

            if (item is WorkspaceItemInfo) {
                when (itemView) {
                    is PredictedAppIcon -> {
                        if (itemView.applyFromWorkspaceItemWithAnimation(item, numViewsAnimated)) {
                            numViewsAnimated++
                        }
                    }

                    is BubbleTextView -> {
                        itemView.applyFromWorkspaceItem(item)
                    }
                }
            }

            setItemViewListeners(itemView)
        }

        // Recycle the remaining views if view count is more than items to show
        val expectedChildCount =
            taskbarContainerIconsBySection.nonOverflownItems.size +
                (if (isOverflowViewShowing) 1 else 0)
        for (i in childCount - 1 downTo 0) {
            if (childCount <= expectedChildCount) break
            val child = getChildAt(i)
            if (child != overflowView) {
                itemViewFactory.removeAndRecycle(child)
            }
        }

        if (isOverflowEnabled) {
            taskbarIconsContainerOverflowHelper.setUpOverflowView(
                taskbarContainerIconsBySection.overflownItems,
                itemMarginLeftRight,
            )
            taskbarIconsContainerOverflowHelper.setUpCallbacks(
                hoverListener = this,
                overflowClickListeners = this,
                focusChangeListener = activityContext.dragLayer.focusIndicatorHelper,
            )
        }

        this.shownItemCount = childCount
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

    /** Reserves a spot for a drop event by inserting a ghost view. */
    fun reserveDropSlot(index: Int) {
        if (dropTargetGhostView != null && dropSpotIndex == index) {
            return
        }
        // Remove old ghost and restore original item if position changed
        releaseDropSlot()
        dropSpotIndex = index

        // If no valid drop index, just return
        if (dropSpotIndex < 0) {
            return
        }

        if (isOverflowViewShowing) {
            dropSpotIndex =
                min(
                    dropSpotIndex,
                    indexOfChild(overflowView) - if (indexOfChildHiddenForDrag != -1) 1 else 0,
                )
        }

        if (dropTargetGhostView == null) {
            dropTargetGhostView = TaskbarDropTargetGhostView(activityContext, taskbarIconViewSize)
        }
        val lp =
            TaskbarIconContainerLayoutParams(taskbarIconViewSize.width, taskbarIconViewSize.height)
        lp.marginStart = itemMarginLeftRight
        lp.marginEnd = itemMarginLeftRight
        var insertionIndex = dropSpotIndex

        if (indexOfChildHiddenForDrag != -1 && insertionIndex >= indexOfChildHiddenForDrag) {
            insertionIndex++
        }

        if (enableTaskbarTransitionManager()) {
            taskbarViewCallbacks.beginDelayedReorderTransition()
        }
        addView(dropTargetGhostView, min(insertionIndex, childCount), lp)
    }

    fun updateItemViewVisibilityForDragState(itemView: View, isDragged: Boolean): Boolean {
        val indexOfDraggedView = indexOfChild(itemView)
        if (indexOfDraggedView < 0) {
            indexOfChildHiddenForDrag = -1
            return false
        }

        if (enableTaskbarTransitionManager() && isDragged) {
            taskbarViewCallbacks.beginDelayedReorderTransition()
        }

        // Making drag view visible again takes up an extra space in taskbar, so any items moved
        // from overflow during the drag may need to be moved back.
        val needsToRearrangeItems = !isDragged && indexOfChildHiddenForDrag >= 0
        indexOfChildHiddenForDrag = if (isDragged) indexOfDraggedView else -1
        itemView.visibility = if (isDragged) GONE else VISIBLE

        if (needsToRearrangeItems) {
            rearrangeItemsForDrag()
        }

        return true
    }

    fun updateForDroppedItem(item: ItemInfo): Boolean {
        val dropIndex = dropSpotIndex
        if (enableTaskbarTransitionManager()) {
            taskbarViewCallbacks.endTransitions()
        }
        releaseDropSlot(animate = false)
        if (dropIndex < 0) {
            return false
        }

        val draggedView =
            if (indexOfChildHiddenForDrag >= 0) getChildAt(indexOfChildHiddenForDrag) else null
        if (draggedView != null) {
            removeView(draggedView)
            // Cancel any pending drag view disappearing animation - the dragged view is not visible
            // at this time and will be readded to the container immediately.
            layoutTransition?.cancel()
            // Keep drag view invisible, but make it take up space during layout - it will be
            // changed to visible when resetting the drag state.
            draggedView.visibility = INVISIBLE
        }

        val itemView =
            draggedView
                ?: itemViewFactory.getView(item, childCount).also {
                    if (item is WorkspaceItemInfo) {
                        (it as? BubbleTextView)?.applyFromWorkspaceItem(item)
                    }
                    setItemViewListeners(it)
                }

        itemView.layoutParams = getLayoutParams(dropIndex, childCount + 1)
        indexOfChildHiddenForDrag = -1

        addView(itemView, dropIndex)
        layoutTransition?.cancel()

        // Adding item view may trigger layout animations. Given that the item view is replacing
        // drop ghost item, the position of non-dragged views should not change, but the added
        // dragged view may end up animating from its current location if it's reused (either as
        // an original drag view, or as a recycled item view) - cancel changing animation, and
        // appearing animation when they get started on next layout to avoid unwanted motion.
        addOnLayoutChangeListener(
            object : OnLayoutChangeListener {
                override fun onLayoutChange(
                    view: View?,
                    left: Int,
                    top: Int,
                    right: Int,
                    bottom: Int,
                    oldLeft: Int,
                    oldTop: Int,
                    oldRight: Int,
                    oldBottom: Int,
                ) {
                    view?.removeOnLayoutChangeListener(this)
                    layoutTransition?.cancel()
                    layoutTransition?.endChangingAnimations()
                }
            }
        )

        return itemView != draggedView
    }

    /** Removes the ghost view and restores the original item if it was hidden. */
    @JvmOverloads
    fun releaseDropSlot(animate: Boolean = true) {
        dropSpotIndex = -1
        dropTargetGhostView?.let {
            if (animate) taskbarViewCallbacks.beginDelayedReorderTransition()
            removeView(it)
        }
    }

    fun removeDraggedView() {
        if (indexOfChildHiddenForDrag < 0 || indexOfChildHiddenForDrag >= childCount) {
            return
        }
        removeViewAt(indexOfChildHiddenForDrag)
        clearDisappearingChildren()
        indexOfChildHiddenForDrag = -1
    }

    override val spaceNeeded: Int
        get() {
            val visibleChildCount = getVisibleChildCount()
            if (visibleChildCount == 0) return 0
            return (visibleChildCount * taskbarIconViewSize.width) +
                ((visibleChildCount - 1) * 2 * itemMarginLeftRight)
        }

    fun getVisibleChildCount(): Int {
        if (isEmpty()) return 0
        return childCount - if (indexOfChildHiddenForDrag >= 0) 1 else 0
    }

    override fun getHoverListener(icon: View): OnHoverListener =
        taskbarViewCallbacks.getIconOnHoverListener(icon)

    override fun drawFolderLeaveBehindForIcon(child: FolderIcon) {
        leaveBehindFolderIcon = child
        invalidate()
    }

    override fun clearFolderLeaveBehind(child: FolderIcon) {
        leaveBehindFolderIcon = null
        invalidate()
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        val folderIcon = leaveBehindFolderIcon
        if (folderIcon != null) {
            canvas.withTranslation(
                folderIcon.left + folderIcon.translationX,
                folderIcon.top.toFloat(),
            ) {
                val previewBackground: PreviewBackground = folderIcon.folderBackground
                previewBackground.drawLeaveBehind(this, folderLeaveBehindColor)
            }
        }
    }

    fun rearrangeItemsForDrag() {
        val visibleCount = getVisibleChildCount()
        if (numMaxIcons == 0 || visibleCount == numMaxIcons) return

        if (visibleCount > numMaxIcons) {
            if (!isOverflowViewShowing) {
                // TODO: Group the extra icons to an overflow view.
                return
            }

            indexOfChild(overflowView)
            val viewToMove =
                children.toList().lastOrNull {
                    it.isVisible && it !is TaskbarDropTargetGhostView && it != overflowView
                } ?: return

            overflowView.prependItem(ItemInfoWrapper(viewToMove.tag as ItemInfo, activityContext))
            itemViewFactory.removeAndRecycle(viewToMove)
            return
        }

        // visibleCount < numMaxIcons
        if (!isOverflowViewShowing) {
            return
        }

        val itemToMoveWrapper = overflowView.removeFirstVisibleItem() ?: return
        val itemToMove = (itemToMoveWrapper as? ItemInfoWrapper)?.itemInfo ?: return

        // Create the view for the item to move.
        val index = indexOfChild(overflowView)
        val newView: View = itemViewFactory.getView(itemToMove, childCount)
        if (newView is BubbleTextView && itemToMove is WorkspaceItemInfo) {
            newView.applyFromWorkspaceItem(itemToMove)
        }
        setItemViewListeners(newView)

        // Move the first icon in the overflow icon to the end of the pinned section.
        val lp = getLayoutParams(index, getVisibleChildCount())
        addView(newView, index, lp)
    }

    companion object {
        /** Returns a new instance of [TaskbarPinnedAppIconContainer]. */
        @JvmStatic
        fun create(context: Context, itemMarginLeftRight: Int): TaskbarPinnedAppIconContainer {
            return TaskbarPinnedAppIconContainer(context).apply {
                this.itemMarginLeftRight = itemMarginLeftRight
                // App icon views draw running state indicators outside of the icon view bounds, and
                // thus outside the icons container bounds - don't clip the children so running
                // state indicators remain visible.
                this.clipChildren = false
            }
        }
    }
}
