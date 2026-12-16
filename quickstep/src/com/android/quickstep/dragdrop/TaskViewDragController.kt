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

package com.android.quickstep.dragdrop

import android.content.ClipData
import android.content.ClipDescription
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Point
import android.graphics.PointF
import android.os.UserHandle
import android.util.Log
import android.view.DragEvent
import android.view.View
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Alarm
import com.android.launcher3.OverviewFlags.enableTasksDragAndDropInOverview
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.RecentsViewContainer
import com.android.systemui.shared.recents.model.Task
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/** Controller to handle dragging tasks within Overview. */
class TaskViewDragController
@AssistedInject
constructor(@Assisted private val recentsView: RecentsView<*, *>, private val hoverAlarm: Alarm) :
    View.OnDragListener {

    init {
        hoverAlarm.setOnAlarmListener { dropSession?.activeTarget?.onDragHovered() }
    }

    private var dragSession: DragSession? = null
    private var dropSession: DropSession? = null
    private val pendingDroppedTaskIds = mutableSetOf<Int>()

    private val attachListener =
        object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                reset()
            }
        }

    /** Initiates drag and drop for the specified [task] starting from [taskContentView]. */
    fun startDrag(task: Task, taskContentView: View, sourceView: DragSource) {
        if (!enableTasksDragAndDropInOverview()) return
        pendingDroppedTaskIds.clear()
        if (dragSession != null || dropSession != null) {
            Log.d(TAG, "Can't start drag, drag operation in progress (task = ${task.key.id})")
            return
        }
        Log.d(TAG, "startDrag() called with: task = ${task.key.id}")
        dragSession = DragSession(taskContentView, task.key.id, sourceView)
        taskContentView.addOnAttachStateChangeListener(attachListener)

        val clipDescription = ClipDescription(task.titleDescription, arrayOf(MIME_TYPE))

        val intent =
            Intent().apply {
                putExtra(Intent.EXTRA_TASK_ID, task.key.id)
                putExtra(Intent.EXTRA_USER, UserHandle.of(task.key.userId))
            }

        val clipData = ClipData(clipDescription, ClipData.Item(intent))

        val touchPoint = calculateShadowTouchPoint(taskContentView)
        val shadowBuilder = DesktopTaskDragShadowBuilder(taskContentView, touchPoint)

        // Register for drag events to handle the return animation or completion cleanup
        recentsView.setOnDragListener(this)

        taskContentView.apply {
            startDragAndDrop(clipData, shadowBuilder, task, View.DRAG_FLAG_OPAQUE)
            visibility = View.INVISIBLE
        }
    }

    private fun calculateShadowTouchPoint(taskView: View): PointF {
        val downPos = recentsView.lastTouchDownPos
        val container: RecentsViewContainer =
            RecentsViewContainer.containerFromContext(recentsView.context)
        val coord = floatArrayOf(downPos.x, downPos.y)
        container.dragLayer.getDescendantCoordRelativeToSelf(recentsView, coord)
        container.dragLayer.mapCoordInSelfToDescendant(taskView, coord)
        val touchX = coord[0]
        val touchY = coord[1]

        return if (
            touchX in 0f..taskView.width.toFloat() && touchY in 0f..taskView.height.toFloat()
        ) {
            PointF(touchX, touchY)
        } else {
            PointF(taskView.width / 2f, taskView.height / 2f)
        }
    }

    override fun onDrag(v: View, event: DragEvent): Boolean =
        when (event.action) {
            DragEvent.ACTION_DRAG_STARTED -> handleDragStarted(event)
            DragEvent.ACTION_DRAG_ENTERED -> handleDragEntered(v)
            DragEvent.ACTION_DRAG_EXITED -> handleDragExited(v)
            DragEvent.ACTION_DROP -> handleDrop(v, event)
            DragEvent.ACTION_DRAG_ENDED -> handleDragEnded(event)
            else -> false
        }

    private fun handleDragStarted(event: DragEvent): Boolean =
        event.clipDescription.hasMimeType(MIME_TYPE)

    private fun handleDragEntered(v: View): Boolean {
        if (v !is DropTarget) return true
        val session = dropSession ?: DropSession().also { dropSession = it }
        session.apply {
            activeTarget = v
            lastActiveTarget = v
        }
        v.onDragEntered()
        hoverAlarm.setAlarm(ENTER_ALARM_DELAY_MS)
        return true
    }

    /**
     * Resets the active target state and clears any pending alarms.
     *
     * This is called when the drag leaves a target or when the drag session ends.
     */
    private fun handleDragExited(v: View): Boolean {
        if (v !is DropTarget) return true
        hoverAlarm.cancelAlarm()
        v.onDragExited()
        dropSession?.activeTarget = null
        return true
    }

    private fun handleDrop(v: View, event: DragEvent): Boolean {
        hoverAlarm.cancelAlarm()
        val target = v as? DropTarget ?: return false
        val taskId = getTaskIdFromClipData(event) ?: return false
        dropSession =
            (dropSession ?: DropSession()).also {
                it.dropTarget = target
                it.taskId = taskId
            }

        pendingDroppedTaskIds.add(taskId)

        if (target != dragSession?.sourceView) {
            target.onDrop(taskId)
        }
        return true
    }

    /** Returns true if a task drop operation is ongoing, matching task with id [taskId]. */
    fun isDropOngoing(taskId: Int): Boolean = pendingDroppedTaskIds.contains(taskId)

    @VisibleForTesting
    fun getTaskIdFromClipData(event: DragEvent): Int? {
        val clipData = event.clipData ?: return null
        if (clipData.itemCount <= 0) return null

        val intent = clipData.getItemAt(0).intent ?: return null
        val taskId = intent.getIntExtra(Intent.EXTRA_TASK_ID, -1)
        if (taskId == -1) return null

        return taskId
    }

    @VisibleForTesting
    fun getTaskIdFromLocalState(event: DragEvent): Int? = (event.localState as? Task)?.key?.id

    private fun handleDragEnded(event: DragEvent): Boolean {
        if (event.result) {
            handleSuccessfulDrop(event)
        }
        reset()
        return true
    }

    private fun handleSuccessfulDrop(event: DragEvent) {
        val taskId = getTaskIdFromLocalState(event) ?: return
        val source = dragSession?.sourceView
        if (source == null || dropSession?.dropTarget == source) return

        source.onTaskRemoved(taskId)
    }

    /** Cancels any ongoing drag operation and returns the dragged view to its original desk. */
    fun cancelDrag() {
        dragSession?.let { session ->
            Log.d(TAG, "cancelDrag() called")
            session.draggableView.cancelDragAndDrop()
            reset()
        }
    }

    /**
     * Resets controller state and clears view references/listeners to prevent leaks upon
     * detachment.
     */
    fun reset() {
        Log.d(TAG, "reset() called")
        hoverAlarm.cancelAlarm()
        dropSession?.activeTarget?.onDragEnded()
        dragSession?.draggableView?.let { draggableView ->
            draggableView.removeOnAttachStateChangeListener(attachListener)
            draggableView.visibility = View.VISIBLE
        }
        dragSession = null
        dropSession = null
        recentsView.setOnDragListener(null)
    }

    /** Encapsulates source-specific state of an ongoing drag session. */
    private data class DragSession(
        val draggableView: View,
        val taskId: Int,
        val sourceView: DragSource,
    )

    /** Encapsulates target hover/drop state on the receiving display controller. */
    private data class DropSession(
        var activeTarget: DropTarget? = null,
        var lastActiveTarget: DropTarget? = null,
        var dropTarget: DropTarget? = null,
        var taskId: Int? = null,
    )

    /** Custom Shadow Builder that handles precise window-relative touch offsets. */
    private class DesktopTaskDragShadowBuilder(view: View, private val localTouchPoint: PointF) :
        View.DragShadowBuilder(view) {

        override fun onProvideShadowMetrics(size: Point, touch: Point) {
            val shadowView = view
            size.set(shadowView.width, shadowView.height)

            // Clamp touch point within view bounds for stability
            val touchX = localTouchPoint.x.toInt().coerceIn(0, shadowView.width)
            val touchY = localTouchPoint.y.toInt().coerceIn(0, shadowView.height)
            touch.set(touchX, touchY)
        }

        override fun onDrawShadow(canvas: Canvas) {
            view.draw(canvas)
        }
    }

    /** Interface for views that can receive dropped tasks. */
    interface DropTarget {
        /** Called immediately when a drag enters the target's bounds. */
        fun onDragEntered() {}

        /** Called when a drag has hovered over the target's bounds for a delay. */
        fun onDragHovered() {}

        /** Called when a drag exits the target's bounds. */
        fun onDragExited() {}

        /** Called when a drag ends. */
        fun onDragEnded() {}

        /** Called when a task is dropped onto this target. */
        fun onDrop(taskId: Int) {}
    }

    /** Interface for views that act as the source container of a dragged task. */
    interface DragSource {
        /** Called when a task has been removed from this source container due to a drop. */
        fun onTaskRemoved(taskId: Int) {}
    }

    /** Dagger assisted factory for creating [TaskViewDragController]. */
    @AssistedFactory
    interface Factory {
        fun create(recentsView: RecentsView<*, *>): TaskViewDragController
    }

    companion object {
        private const val TAG = "TaskViewDragController"
        const val MIME_TYPE = "application/x-launcher-overview-task"
        private const val ENTER_ALARM_DELAY_MS = 500L
    }
}
