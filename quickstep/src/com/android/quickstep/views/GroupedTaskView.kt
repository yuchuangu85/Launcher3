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
package com.android.quickstep.views

import android.app.ActivityTaskManager.INVALID_TASK_ID
import android.content.Context
import android.graphics.PointF
import android.util.AttributeSet
import android.util.Log
import android.view.View
import android.view.ViewStub
import com.android.internal.jank.Cuj
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_BOTTOM_OR_RIGHT
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_TOP_OR_LEFT
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_UNDEFINED
import com.android.quickstep.FullscreenDrawParams
import com.android.quickstep.TaskOverlayFactory
import com.android.quickstep.orientation.RecentsPagedOrientationHandler
import com.android.quickstep.recents.ui.viewmodel.GroupedTaskViewModel
import com.android.quickstep.split.SplitSelectStateController
import com.android.quickstep.util.RecentsOrientedState
import com.android.quickstep.util.SplitCornerRadiusUtil.getGroupedTaskCornerRadii
import com.android.quickstep.util.SplitCornerRadiusUtil.getSplitCornerRadii
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.system.InteractionJankMonitorWrapper
import com.android.window.flags.Flags.enableRectMaximizedWindows
import com.android.wm.shell.Flags.splitTighterInnerCornerRadius
import com.android.wm.shell.shared.split.SplitBounds
import com.android.wm.shell.shared.split.SplitScreenConstants.PersistentSnapPosition
import javax.inject.Inject

/**
 * TaskView that contains and shows thumbnails for not one, BUT TWO(!!) tasks
 *
 * That's right. If you call within the next 5 minutes we'll go ahead and double your order and send
 * you !! TWO !! Tasks along with their TaskThumbnailViews complimentary. On. The. House. And not
 * only that, we'll even clean up your thumbnail request if you don't like it. All the benefits of
 * one TaskView, except DOUBLED!
 *
 * (Icon loading sold separately, fees may apply. Shipping & Handling for Overlays not included).
 */
class GroupedTaskView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    TaskView(context, attrs, type = TaskViewType.GROUPED) {

    private val MINIMUM_RATIO_TO_SHOW_ICON = 0.25f

    val leftTopTaskContainer: TaskContainer
        get() = taskContainers[0]

    val rightBottomTaskContainer: TaskContainer
        get() = taskContainers[1]

    var splitBoundsConfig: SplitBounds? = null
        private set

    @get:PersistentSnapPosition
    val snapPosition: Int
        /** Returns the [PersistentSnapPosition] of this pair of tasks. */
        get() = splitBoundsConfig?.snapPosition ?: STAGE_POSITION_UNDEFINED

    @Inject lateinit var groupedTaskViewModel: GroupedTaskViewModel

    override fun initialiseInjectables(component: ActivityContextComponent) {
        component.inject(this)
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val widthSize = MeasureSpec.getSize(widthMeasureSpec)
        val heightSize = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(widthSize, heightSize)
        val splitBoundsConfig = splitBoundsConfig ?: return
        val inSplitSelection = getThisTaskCurrentlyInSplitSelection() != INVALID_TASK_ID
        pagedOrientationHandler.measureGroupedTaskViewThumbnailBounds(
            leftTopTaskContainer.taskContentView,
            rightBottomTaskContainer.taskContentView,
            widthSize,
            heightSize,
            splitBoundsConfig,
            container.deviceProfile,
            layoutDirection == LAYOUT_DIRECTION_RTL,
            inSplitSelection,
        )
    }

    override fun inflateViewStubs() {
        super.inflateViewStubs()
        findViewById<ViewStub>(R.id.bottomright_task_content_view)
            ?.apply { layoutResource = R.layout.task_content_view }
            ?.inflate()
    }

    override fun onUnbind() {
        super.onUnbind()
        splitBoundsConfig = null
    }

    fun bind(
        splitTask: SplitTask,
        orientedState: RecentsOrientedState,
        taskOverlayFactory: TaskOverlayFactory,
    ) {
        this.boundGroupTask = splitTask
        taskContainers =
            listOf(
                createTaskContainer(
                    splitTask.topLeftTask,
                    R.id.task_content_view,
                    R.id.snapshot,
                    R.id.icon,
                    STAGE_POSITION_TOP_OR_LEFT,
                    taskOverlayFactory,
                    FullscreenDrawParams(context),
                ),
                createTaskContainer(
                    splitTask.bottomRightTask,
                    R.id.bottomright_task_content_view,
                    R.id.snapshot,
                    R.id.bottomRight_icon,
                    STAGE_POSITION_BOTTOM_OR_RIGHT,
                    taskOverlayFactory,
                    FullscreenDrawParams(context),
                ),
            )
        this.splitBoundsConfig = splitTask.splitBounds
        onBind(orientedState, taskOverlayFactory)
    }

    override fun onPagedOrientationHandlerChanged(
        orientationHandler: RecentsPagedOrientationHandler
    ) {
        splitBoundsConfig?.let {
            val groupedTaskViewSizes =
                orientationHandler.getGroupedTaskViewSizes(
                    container.deviceProfile,
                    it,
                    layoutParams.width,
                    layoutParams.height,
                )
            val iconViewMarginStart =
                resources.getDimensionPixelSize(
                    R.dimen.task_thumbnail_icon_menu_expanded_top_start_margin
                )
            val iconViewBackgroundMarginStart =
                resources.getDimensionPixelSize(
                    R.dimen.task_thumbnail_icon_menu_background_margin_top_start
                )
            val iconMargins = (iconViewMarginStart + iconViewBackgroundMarginStart) * 2
            val spaceForTaskDismissButton = calculateSpaceForTaskDismissButton()
            // setMaxWidth() needs to be called before mIconView.setIconOrientationHandler which is
            // called in the super below.
            leftTopTaskContainer.iconView.maxWidth =
                groupedTaskViewSizes.first.x - iconMargins - spaceForTaskDismissButton
            rightBottomTaskContainer.iconView.maxWidth =
                groupedTaskViewSizes.second.x - iconMargins - spaceForTaskDismissButton
        }
        super.onPagedOrientationHandlerChanged(orientationHandler)
        updateIconPlacement()
    }

    private fun calculateSpaceForTaskDismissButton() =
        if (groupedTaskViewModel.showTaskDismissButton()) {
            val taskDismissBtnWidth =
                resources.getDimensionPixelSize(R.dimen.task_dismiss_button_width)
            val taskDismissBtnMargin =
                resources.getDimensionPixelSize(R.dimen.task_dismiss_button_margin)
            val taskDismissBtnPadding =
                resources.getDimensionPixelSize(R.dimen.task_dismiss_button_padding)

            taskDismissBtnWidth + taskDismissBtnMargin + taskDismissBtnPadding
        } else {
            0
        }

    private fun updateIconPlacement() {
        val splitBoundsConfig = splitBoundsConfig ?: return
        val deviceProfile = container.deviceProfile
        val inSplitSelection = getThisTaskCurrentlyInSplitSelection() != INVALID_TASK_ID

        // Update values for both icons' setFlexSplitAlpha. Mainly, we want to hide an icon if
        // its app tile is too small. But we also have to set the alphas back if we go to
        // split selection.
        val hideLeftTopIcon: Boolean
        val hideRightBottomIcon: Boolean
        if (inSplitSelection) {
            hideLeftTopIcon =
                getThisTaskCurrentlyInSplitSelection() == splitBoundsConfig.leftTopTaskId
            hideRightBottomIcon =
                getThisTaskCurrentlyInSplitSelection() == splitBoundsConfig.rightBottomTaskId
        } else {
            hideLeftTopIcon = splitBoundsConfig.leftTopTaskPercent < MINIMUM_RATIO_TO_SHOW_ICON
            hideRightBottomIcon =
                splitBoundsConfig.rightBottomTaskPercent < MINIMUM_RATIO_TO_SHOW_ICON
        }

        leftTopTaskContainer.iconView.flexSplitAlpha = if (hideLeftTopIcon) 0f else 1f
        rightBottomTaskContainer.iconView.flexSplitAlpha = if (hideRightBottomIcon) 0f else 1f

        val isDeviceRtl = Utilities.isRtl(resources)
        val groupedTaskViewSizes =
            pagedOrientationHandler.getGroupedTaskViewSizes(
                deviceProfile,
                splitBoundsConfig,
                layoutParams.width,
                layoutParams.height,
            )
        pagedOrientationHandler.setSplitIconParams(
            leftTopTaskContainer.iconView,
            rightBottomTaskContainer.iconView,
            groupedTaskViewSizes.first.x,
            groupedTaskViewSizes.first.y,
            layoutParams.height,
            layoutParams.width,
            isDeviceRtl,
            deviceProfile,
            splitBoundsConfig,
            inSplitSelection,
        )
    }

    fun updateSplitBoundsConfig(splitBounds: SplitBounds?) {
        splitBoundsConfig = splitBounds
        taskContainers.forEach { it.onTaskViewDisplayConfigChanged() }
        invalidate()
    }

    override fun launchAsStaticTile(): RunnableList? {
        val recentsView = recentsView ?: return null
        val endCallback = RunnableList()
        // Callbacks run from remote animation when recents animation not currently running
        InteractionJankMonitorWrapper.begin(
            this,
            Cuj.CUJ_SPLIT_SCREEN_ENTER,
            "Enter form GroupedTaskView",
        )
        launchTaskInternal(isQuickSwitch = false, launchingExistingTaskView = true) {
            endCallback.executeAllAndDestroy()
            InteractionJankMonitorWrapper.end(Cuj.CUJ_SPLIT_SCREEN_ENTER)
        }

        // Callbacks get run from recentsView for case when recents animation already running
        recentsView.addSideTaskLaunchCallback(endCallback)
        return endCallback
    }

    override fun launchWithoutAnimation(
        isQuickSwitch: Boolean,
        callback: (launched: Boolean) -> Unit,
    ) {
        launchTaskInternal(isQuickSwitch, launchingExistingTaskView = false, callback)
    }

    /**
     * @param launchingExistingTaskView [SplitSelectStateController.launchExistingSplitPair] uses
     *   existence of GroupedTaskView as control flow of how to animate in the incoming task. If
     *   we're launching from overview (from overview thumbnails) then pass in `true`, otherwise
     *   pass in `false` for case like quickswitching from home to task
     */
    private fun launchTaskInternal(
        isQuickSwitch: Boolean,
        launchingExistingTaskView: Boolean,
        callback: (launched: Boolean) -> Unit,
    ) {
        recentsView?.let {
            it.splitSelectController.launchExistingSplitPair(
                if (launchingExistingTaskView) this else null,
                leftTopTaskContainer.task.key.id,
                rightBottomTaskContainer.task.key.id,
                STAGE_POSITION_TOP_OR_LEFT,
                callback,
                isQuickSwitch,
                snapPosition,
            )
            Log.d(
                TAG,
                "launchTaskInternal - launchExistingSplitPair: $groupTask, launchingExistingTaskView: $launchingExistingTaskView",
            )
        }
    }

    /**
     * Returns taskId that split selection was initiated with, [INVALID_TASK_ID] if no tasks in this
     * TaskView are part of split selection
     */
    private fun getThisTaskCurrentlyInSplitSelection(): Int {
        val initialTaskId = recentsView?.splitSelectController?.initialTaskId
        return if (initialTaskId != null && containsTaskId(initialTaskId)) initialTaskId
        else INVALID_TASK_ID
    }

    override fun getLastSelectedChildTaskIndex(): Int {
        if (recentsView?.splitSelectController?.isDismissingFromSplitPair == true) {
            // return the container index of the task that wasn't initially selected to split
            // with because that is the only remaining app that can be selected. The coordinate
            // checks below aren't reliable since both of those views may be gone/transformed
            val initSplitTaskId = getThisTaskCurrentlyInSplitSelection()
            if (initSplitTaskId != INVALID_TASK_ID) {
                return if (initSplitTaskId == leftTopTaskContainer.task.key.id) 1 else 0
            }
        }

        // Check which of the two apps was selected
        if (
            rightBottomTaskContainer.iconView.containsPoint(lastTouchDownPosition) ||
                rightBottomTaskContainer.snapshotView.containsPoint(lastTouchDownPosition)
        ) {
            return 1
        }
        return super.getLastSelectedChildTaskIndex()
    }

    private fun View.containsPoint(position: PointF): Boolean {
        val localPos = floatArrayOf(position.x, position.y)
        Utilities.mapCoordInSelfToDescendant(this, this@GroupedTaskView, localPos)
        return Utilities.pointInView(this, localPos[0], localPos[1], 0f /* slop */)
    }

    override fun updateFullscreenParams() {
        super.updateFullscreenParams()
        if (!splitTighterInnerCornerRadius()) {
            return
        }
        val splitBounds = splitBoundsConfig ?: return
        val recentsViewScale = recentsView?.scaleX ?: 1f

        if (enableRectMaximizedWindows()) {
            updateTaskContentViewCornerRadii(
                isLeftRightSplit = !splitBounds.appsStackedVertically,
                isTopLeft = true,
                recentsViewScale = recentsViewScale,
            )
            updateTaskContentViewCornerRadii(
                isLeftRightSplit = !splitBounds.appsStackedVertically,
                isTopLeft = false,
                recentsViewScale = recentsViewScale,
            )
        } else {
            val taskRadius = thumbnailFullscreenParams.taskCornerRadius / recentsViewScale / scaleX
            val dividerRadius = thumbnailFullscreenParams.currentDividerInnerCornerRadius

            val (topLeftRadii, bottomRightRadii) =
                getGroupedTaskCornerRadii(
                    !splitBounds.appsStackedVertically,
                    taskRadius,
                    dividerRadius,
                )

            leftTopTaskContainer.taskContentView.cornerRadii = topLeftRadii
            rightBottomTaskContainer.taskContentView.cornerRadii = bottomRightRadii
        }
    }

    private fun updateTaskContentViewCornerRadii(
        isLeftRightSplit: Boolean,
        isTopLeft: Boolean,
        recentsViewScale: Float,
    ) {
        val taskContainer = if (isTopLeft) leftTopTaskContainer else rightBottomTaskContainer
        val fullscreenDrawParams = taskContainer.fullscreenDrawParams
        val taskContentView = taskContainer.taskContentView

        val taskRadius = fullscreenDrawParams.taskCornerRadius / recentsViewScale / scaleX
        val dividerRadius = fullscreenDrawParams.currentDividerInnerCornerRadius

        taskContentView.cornerRadii =
            getSplitCornerRadii(isLeftRightSplit, isTopLeft, taskRadius, dividerRadius)
    }

    companion object {
        private const val TAG = "GroupedTaskView"
    }
}
