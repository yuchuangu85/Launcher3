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

package com.android.quickstep.task.thumbnail

import android.animation.Animator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Rect
import android.os.Bundle
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewStub
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
import androidx.core.view.isInvisible
import com.android.compose.theme.PlatformTheme
import com.android.launcher3.Flags.enableRefactorTaskHeaderView
import com.android.launcher3.R
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_TOP_OR_LEFT
import com.android.launcher3.util.SplitConfigurationOptions.StagePosition
import com.android.launcher3.util.ViewPool
import com.android.quickstep.orientation.RecentsPagedOrientationHandler
import com.android.quickstep.task.apptimer.TaskAppTimerUiState
import com.android.quickstep.task.apptimer.TaskAppTimerUiState.Uninitialized
import com.android.quickstep.task.apptimer.TaskAppTimerViewModel
import com.android.quickstep.task.apptimer.ui.composable.AppTimerToast
import com.android.quickstep.task.thumbnail.TaskHeaderUiState.HideHeader
import com.android.quickstep.util.BorderAnimator
import com.android.quickstep.util.BorderAnimator.Companion.DEFAULT_BORDER_COLOR
import com.android.quickstep.util.BorderAnimator.Companion.createSimpleBorderAnimator
import com.android.quickstep.views.RecentsViewContainer
import com.android.quickstep.views.TaskHeaderView
import com.android.quickstep.views.composable.TaskHeader
import com.android.wm.shell.shared.split.SplitBounds

/**
 * TaskContentView is a wrapper around the TaskHeaderView, TaskThumbnailView and Digital wellbeing
 * app timer toast. It is a sibling to AiAi (TaskOverlay).
 */
class TaskContentView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) :
    ConstraintLayout(context, attrs), ViewPool.Reusable {

    @Deprecated("This view is getting replaced by the compose version taskheaderCompose")
    private var taskHeaderView: TaskHeaderView? = null
    private var taskHeaderCompose: ComposeView? = null
    private val useComposeTaskHeader
        get() = enableRefactorTaskHeaderView()

    private var taskHeaderState by mutableStateOf<TaskHeaderUiState>(HideHeader)
    private var closeTaskAccessibilityAction: AccessibilityAction? = null

    private var taskThumbnailView: TaskThumbnailView? = null
    private var taskAppTimerToast: View? = null
    private val taskAppTimerViewModel by lazy { TaskAppTimerViewModel() }
    private val recentsViewContainer by
        lazy<RecentsViewContainer> { RecentsViewContainer.containerFromContext(context) }

    private var timerUiState: TaskAppTimerUiState = Uninitialized

    private var onSizeChanged: ((width: Int, height: Int) -> Unit)? = null

    private val borderWidthPx: Int by lazy {
        context.resources.getDimensionPixelSize(R.dimen.task_hover_focus_border_width)
    }

    private val borderOffsetPx: Int by lazy {
        context.resources.getDimensionPixelSize(R.dimen.task_hover_focus_offset_size)
    }

    private var activeFocusAnimator: Animator? = null
    private var activeHoverAnimator: Animator? = null

    private val focusBorderColor: Int
    private val hoverBorderColor: Int

    private var hoverBorderVisible = false
        set(value) {
            if (field == value) {
                return
            }

            field = value

            activeHoverAnimator?.cancel()
            activeHoverAnimator = animateBorder(hoverBorderAnimator, value)
        }

    var borderEnabled = false
        set(value) {
            if (field == value) {
                return
            }

            field = value

            activeHoverAnimator?.cancel()
            activeHoverAnimator = animateBorder(hoverBorderAnimator, value && isHovered)
            activeFocusAnimator?.cancel()
            activeFocusAnimator = animateBorder(focusBorderAnimator, value && isFocused)
        }

    var isHoverable: Boolean = false

    var cornerRadius: Float = 0f
        set(value) {
            field = value
            taskThumbnailView?.cornerRadius = value
        }

    var cornerRadii: FloatArray = floatArrayOf(0f, 0f, 0f, 0f)
        set(value) {
            field = value
            taskThumbnailView?.cornerRadii = value
        }

    var taskCornerRadius: Float = 0f

    var outlineBounds: Rect? = null
        set(value) {
            field = value
            taskThumbnailView?.outlineBounds = value
        }

    init {
        setWillNotDraw(false)
        context.obtainStyledAttributes(attrs, R.styleable.TaskContentView).use {
            focusBorderColor =
                it.getColor(R.styleable.TaskContentView_focusBorderColor, DEFAULT_BORDER_COLOR)
            hoverBorderColor =
                it.getColor(R.styleable.TaskContentView_hoverBorderColor, DEFAULT_BORDER_COLOR)
        }
    }

    private val focusBorderAnimator: BorderAnimator by lazy {
        createSimpleBorderAnimator(
            borderRadiusPx = taskCornerRadius.toInt() + borderOffsetPx,
            borderWidthPx = borderWidthPx,
            boundsBuilder = {
                it.set(0, 0, width, height)
                it.inset(-borderOffsetPx, -borderOffsetPx)
            },
            targetView = this,
            borderColor = focusBorderColor,
        )
    }

    private val hoverBorderAnimator: BorderAnimator by lazy {
        createSimpleBorderAnimator(
            borderRadiusPx = taskCornerRadius.toInt() + borderOffsetPx,
            borderWidthPx = borderWidthPx,
            boundsBuilder = {
                it.set(0, 0, width, height)
                it.inset(-borderOffsetPx, -borderOffsetPx)
            },
            targetView = this,
            borderColor = hoverBorderColor,
        )
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        createTaskThumbnailView()
    }

    override fun setScaleX(scaleX: Float) {
        super.setScaleX(scaleX)
        taskThumbnailView?.parentScaleX = scaleX
    }

    override fun setScaleY(scaleY: Float) {
        super.setScaleY(scaleY)
        taskThumbnailView?.parentScaleY = scaleY
    }

    override fun onRecycle() {
        taskHeaderView?.isInvisible = true
        taskHeaderView?.alpha = 1.0f
        taskHeaderCompose?.alpha = 1.0f
        taskHeaderState = HideHeader
        closeTaskAccessibilityAction = null
        onSizeChanged = null
        alpha = 1.0f
        taskThumbnailView?.onRecycle()
        timerUiState = Uninitialized
        if (taskAppTimerToast != null) taskAppTimerViewModel.setState(Uninitialized)
        hoverBorderVisible = false
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun doOnSizeChange(action: (width: Int, height: Int) -> Unit) {
        onSizeChanged = action
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        onSizeChanged?.invoke(width, height)
    }

    override fun draw(canvas: Canvas) {
        super.draw(canvas)
        if (borderEnabled && isFocusable) {
            focusBorderAnimator.drawBorder(canvas)
        }
        if (borderEnabled && isHoverable) {
            hoverBorderAnimator.drawBorder(canvas)
        }
    }

    public override fun onFocusChanged(
        gainFocus: Boolean,
        direction: Int,
        previouslyFocusedRect: Rect?,
    ) {
        super.onFocusChanged(gainFocus, direction, previouslyFocusedRect)

        if (!borderEnabled) return

        activeFocusAnimator?.cancel()
        activeFocusAnimator = animateBorder(focusBorderAnimator, gainFocus)
    }

    override fun onHoverEvent(event: MotionEvent): Boolean {
        if (!isHoverable || !borderEnabled) return false
        when (event.action) {
            MotionEvent.ACTION_HOVER_ENTER -> {
                hoverBorderVisible = true
            }
            MotionEvent.ACTION_HOVER_EXIT -> {
                hoverBorderVisible = false
            }
        }
        return true
    }

    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        if (useComposeTaskHeader) {
            val taskDescription = (taskHeaderState as? TaskHeaderUiState.ThumbnailHeader)?.title
            closeTaskAccessibilityAction =
                createCloseTaskAccessibilityAction(context, taskDescription).also {
                    info.addAction(it)
                }
        } else {
            with(info) { taskHeaderView?.getSupportedAccessibilityActions()?.forEach(::addAction) }
        }
    }

    fun onParentAnimationProgress(progress: Float) {
        taskAppTimerToast?.apply { alpha = progress }
    }

    /** Returns accessibility actions supported by items in the task content view. */
    fun getSupportedAccessibilityActions(): List<AccessibilityAction> {
        return emptyList()
    }

    fun handleAccessibilityAction(action: Int) = false

    fun getTaskAppTimerToastHeight() = taskAppTimerToast?.height ?: 0

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        if (useComposeTaskHeader) {
            closeTaskAccessibilityAction?.let {
                val taskCloseAction =
                    (taskHeaderState as? TaskHeaderUiState.ThumbnailHeader)?.onClickClose
                if (action == it.id && taskCloseAction != null) {
                    taskCloseAction.invoke()
                    return true
                }
            }
        } else {
            taskHeaderView?.let {
                if (it.handleAccessibilityAction(action)) {
                    return true
                }
            }
        }
        return super.performAccessibilityAction(action, arguments)
    }

    private fun updateTaskHeaderState(taskHeaderState: TaskHeaderUiState) {
        if (useComposeTaskHeader) {
            updateTaskHeaderComposeState(taskHeaderState)
        } else {
            updateTaskHeaderViewState(taskHeaderState)
        }
    }

    private fun updateTaskHeaderViewState(taskHeaderState: TaskHeaderUiState) {
        if (taskHeaderView == null && taskHeaderState is TaskHeaderUiState.ThumbnailHeader) {
            createTaskHeaderView()
        }
        taskHeaderView?.setState(taskHeaderState)
    }

    private fun updateTaskHeaderComposeState(taskHeaderState: TaskHeaderUiState) {
        if (taskHeaderCompose == null && taskHeaderState is TaskHeaderUiState.ThumbnailHeader) {
            createTaskHeaderComposeUi()
        }
        this.taskHeaderState = taskHeaderState
    }

    private fun createTaskHeaderComposeUi() {
        taskHeaderCompose =
            ComposeView(context).apply {
                setContent { PlatformTheme { TaskHeader(taskHeaderState) } }
            }
        addHeaderViewToLayout()
    }

    private fun createTaskHeaderView() {
        taskHeaderView =
            findViewById<ViewStub>(R.id.task_header_view)
                .apply { layoutResource = R.layout.task_header_view }
                .inflate() as TaskHeaderView
    }

    private fun addHeaderViewToLayout() {
        val params =
            LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                startToStart = PARENT_ID
                endToEnd = PARENT_ID
                topToTop = PARENT_ID
            }
        addView(taskHeaderCompose, params)
    }

    private fun createTaskThumbnailView() {
        if (taskThumbnailView == null) {
            taskThumbnailView =
                findViewById<ViewStub>(R.id.snapshot)
                    .apply { layoutResource = R.layout.task_thumbnail }
                    .inflate() as TaskThumbnailView
        }
    }

    private fun createAppTimerToastView(taskAppTimerUiState: TaskAppTimerUiState) {
        if (taskAppTimerUiState is TaskAppTimerUiState.Timer && taskAppTimerToast == null) {
            taskAppTimerToast =
                ComposeView(context).apply {
                    setContent {
                        val timerUiState by taskAppTimerViewModel.uiState
                        PlatformTheme { AppTimerToast(timerUiState, taskAppTimerViewModel) }
                    }
                }
            addAppTimerToastToLayout()
        }
    }

    private fun addAppTimerToastToLayout() {
        val params =
            LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                startToStart = PARENT_ID
                endToEnd = PARENT_ID
                bottomToBottom = R.id.snapshot
            }
        addView(taskAppTimerToast, params)
    }

    fun setState(
        taskHeaderState: TaskHeaderUiState,
        taskThumbnailUiState: TaskThumbnailUiState,
        taskAppTimerUiState: TaskAppTimerUiState,
        taskId: Int?,
    ) {
        updateTaskHeaderState(taskHeaderState)
        updateCloseTaskAccessibilityAction(taskHeaderState)
        taskThumbnailView?.setState(taskThumbnailUiState, taskId)
        createAppTimerToastView(taskAppTimerUiState)

        if (timerUiState != taskAppTimerUiState) {
            setAppTimerToastState(taskAppTimerUiState)
            updateContentDescriptionWithTimer(taskAppTimerUiState)
        }
    }

    private fun updateCloseTaskAccessibilityAction(taskHeaderState: TaskHeaderUiState) {
        if (useComposeTaskHeader) {
            closeTaskAccessibilityAction =
                if (taskHeaderState is TaskHeaderUiState.ThumbnailHeader) {
                    createCloseTaskAccessibilityAction(context, taskHeaderState.title)
                } else {
                    null
                }
        }
    }

    fun setTaskHeaderAlpha(alpha: Float) {
        if (useComposeTaskHeader) {
            taskHeaderCompose?.alpha = alpha
        } else {
            taskHeaderView?.alpha = alpha
        }
    }

    fun onTaskViewDisplayConfigChanged(
        taskViewWidth: Int,
        taskViewHeight: Int,
        isGroupedTaskView: Boolean,
        splitBounds: SplitBounds?,
        orientationHandler: RecentsPagedOrientationHandler,
        @StagePosition stagePosition: Int,
    ) {
        updateTaskAppTimerOrientation(
            taskViewWidth,
            taskViewHeight,
            isGroupedTaskView,
            splitBounds,
            orientationHandler,
            stagePosition,
        )
    }

    /**
     * This method updates the orientation of the task app timer toast. Practically This is only
     * needed while Recents(overview) relies on Fake Landscape/Seascape. This code may be removed
     * when Recents in a window project is completed b/292269949
     */
    private fun updateTaskAppTimerOrientation(
        taskViewWidth: Int,
        taskViewHeight: Int,
        isGroupedTaskView: Boolean,
        splitBounds: SplitBounds?,
        orientationHandler: RecentsPagedOrientationHandler,
        @StagePosition stagePosition: Int,
    ) {
        val appTimer = taskAppTimerToast ?: return

        val (snapshotWidth, snapshotHeight) =
            computeSnapshotDimensions(
                splitBounds,
                taskViewWidth,
                taskViewHeight,
                orientationHandler,
                stagePosition,
            )

        orientationHandler.updateAppTimerLayout(
            taskViewWidth,
            taskViewHeight,
            isGroupedTaskView,
            recentsViewContainer.deviceProfile,
            snapshotWidth,
            snapshotHeight,
            appTimer,
        )
    }

    private fun computeSnapshotDimensions(
        splitBounds: SplitBounds?,
        taskViewWidth: Int,
        taskViewHeight: Int,
        pagedOrientationHandler: RecentsPagedOrientationHandler,
        @StagePosition stagePosition: Int,
    ): Pair<Int, Int> {
        val snapshotWidth: Int
        val snapshotHeight: Int
        if (splitBounds == null) {
            snapshotWidth = taskViewWidth
            snapshotHeight = taskViewHeight
        } else {
            val groupedTaskSize =
                pagedOrientationHandler.getGroupedTaskViewSizes(
                    recentsViewContainer.deviceProfile,
                    splitBounds,
                    taskViewWidth,
                    taskViewHeight,
                )
            if (stagePosition == STAGE_POSITION_TOP_OR_LEFT) {
                snapshotWidth = groupedTaskSize.first.x
                snapshotHeight = groupedTaskSize.first.y
            } else {
                snapshotWidth = groupedTaskSize.second.x
                snapshotHeight = groupedTaskSize.second.y
            }
        }

        return Pair(snapshotWidth, snapshotHeight)
    }

    private fun updateContentDescriptionWithTimer(state: TaskAppTimerUiState) {
        taskThumbnailView?.contentDescription =
            when (state) {
                is Uninitialized -> return
                is TaskAppTimerUiState.NoTimer -> state.taskDescription
                is TaskAppTimerUiState.Timer ->
                    context.getString(
                        R.string.task_contents_description_with_remaining_time,
                        state.taskDescription,
                        context.getString(
                            R.string.time_left_for_app,
                            taskAppTimerViewModel.getFormattedDuration(state.timeRemaining, context),
                        ),
                    )
            }
    }

    private fun setAppTimerToastState(state: TaskAppTimerUiState) {
        timerUiState = state
        if (taskAppTimerToast != null) taskAppTimerViewModel.setState(state)
    }

    private fun animateBorder(borderAnimator: BorderAnimator, show: Boolean) =
        borderAnimator.buildAnimator(show).apply { start() }

    companion object {
        const val TAG = "TaskContentView"

        private fun createCloseTaskAccessibilityAction(context: Context, taskDescription: String?) =
            AccessibilityAction(
                R.id.action_close,
                context.getString(R.string.close_task_accessibility, taskDescription),
            )
    }
}
