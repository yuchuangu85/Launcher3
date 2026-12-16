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
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.PointF
import android.os.Looper
import android.os.UserHandle
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.DragEvent
import android.view.View
import android.widget.FrameLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Alarm
import com.android.launcher3.Flags.FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW
import com.android.launcher3.dragndrop.DragController
import com.android.launcher3.util.TaskKeyUtil.createTaskKey
import com.android.launcher3.views.BaseDragLayer
import com.android.quickstep.dragdrop.TaskViewDragController.Companion.MIME_TYPE
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.RecentsViewContainer
import com.android.systemui.shared.recents.model.Task
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskViewDragControllerTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private val recentsView: RecentsView<*, *> = mock()
    private val container: TestRecentsViewContainer = mock()
    private val dragLayer: BaseDragLayer<*> = mock()
    private val dragController: DragController = mock()
    private val taskKey = createTaskKey(1)
    private val task = Task(taskKey).apply { titleDescription = "Test Task" }
    private val taskContentView: View = mock()
    private val dragSource: TaskViewDragController.DragSource = mock()
    private val clipDescription: ClipDescription = mock()
    private lateinit var hoverAlarm: Alarm
    private lateinit var controller: TaskViewDragController

    @Before
    fun setUp() {
        if (Looper.myLooper() == null) {
            Looper.prepare()
        }
        hoverAlarm = Alarm()
        doReturn(container).whenever(recentsView).context
        doReturn(container).whenever(recentsView).container
        doReturn(PointF(0f, 0f)).whenever(recentsView).lastTouchDownPos
        doReturn(dragLayer).whenever(container).dragLayer
        doReturn(dragController).whenever(container).dragController
        doReturn(Point(0, 0)).whenever(dragController).downPoint

        controller = TaskViewDragController(recentsView, hoverAlarm)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun startDrag_flagEnabled_initiatesDrag() {
        controller.startDrag(task, taskContentView, dragSource)

        val clipDataCaptor = argumentCaptor<ClipData>()
        verify(taskContentView)
            .startDragAndDrop(clipDataCaptor.capture(), any(), eq(task), eq(View.DRAG_FLAG_OPAQUE))

        verify(taskContentView).setVisibility(View.INVISIBLE)
        verify(recentsView).setOnDragListener(controller)

        val clipData = clipDataCaptor.firstValue
        assertThat(clipData.description.label).isEqualTo(task.titleDescription)
        assertThat(clipData.description.getMimeType(0)).isEqualTo(TaskViewDragController.MIME_TYPE)

        val intent = clipData.getItemAt(0).intent
        assertThat(intent.getIntExtra(Intent.EXTRA_TASK_ID, -1)).isEqualTo(task.key.id)
        assertThat(intent.getParcelableExtra<UserHandle>(Intent.EXTRA_USER))
            .isEqualTo(UserHandle.of(task.key.userId))
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragEnded_restoresVisibility() {
        controller.startDrag(task, taskContentView, dragSource)

        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENDED }

        controller.onDrag(taskContentView, dragEvent)

        verify(taskContentView).setVisibility(View.VISIBLE)
        verify(recentsView).setOnDragListener(null)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragEntered_dropTarget_callsOnDragEnteredAndSetsAlarm() {
        val dropTarget: TestDropTarget = mock()
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENTERED }

        controller.onDrag(dropTarget, dragEvent)

        verify(dropTarget).onDragEntered()
        assertThat(hoverAlarm.alarmPending()).isTrue()
        assertThat(hoverAlarm.lastSetTimeout).isEqualTo(500L)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragEntered_notDropTarget_doesNotSetAlarm() {
        val view: View = mock()
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENTERED }

        controller.onDrag(view, dragEvent)

        assertThat(hoverAlarm.alarmPending()).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_alarmTriggered_callsOnDragHovered() {
        val dropTarget: TestDropTarget = mock()
        controller.startDrag(task, taskContentView, dragSource)
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENTERED }
        controller.onDrag(dropTarget, dragEvent)

        hoverAlarm.finishAlarm()

        verify(dropTarget).onDragHovered()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragExited_dropTarget_cancelsAlarmAndCallsOnDragExited() {
        val dropTarget: TestDropTarget = mock()
        controller.startDrag(task, taskContentView, dragSource)
        val enterEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENTERED }
        controller.onDrag(dropTarget, enterEvent)
        assertThat(hoverAlarm.alarmPending()).isTrue()

        val exitEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_EXITED }
        controller.onDrag(dropTarget, exitEvent)

        assertThat(hoverAlarm.alarmPending()).isFalse()
        verify(dropTarget).onDragExited()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun startDrag_alreadyInProgress_doesNotStartSecondDrag() {
        val secondView: View = mock()
        controller.startDrag(task, taskContentView, dragSource)
        controller.startDrag(task, secondView, dragSource)

        verify(secondView, never()).setVisibility(eq(View.INVISIBLE))
        verify(secondView, never()).startDragAndDrop(any(), any(), any(), any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun calculateShadowTouchPoint_outsideBounds_fallsBackToCenter() {
        doReturn(PointF(-100f, -100f)).whenever(recentsView).lastTouchDownPos
        doReturn(200).whenever(taskContentView).width
        doReturn(200).whenever(taskContentView).height

        controller.startDrag(task, taskContentView, dragSource)

        verify(taskContentView).setVisibility(View.INVISIBLE)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onViewDetachedFromWindow_callsResetAndRestoresVisibility() {
        controller.startDrag(task, taskContentView, dragSource)

        val captor = argumentCaptor<View.OnAttachStateChangeListener>()
        verify(taskContentView).addOnAttachStateChangeListener(captor.capture())

        captor.firstValue.onViewDetachedFromWindow(taskContentView)

        verify(taskContentView).setVisibility(View.VISIBLE)
        verify(recentsView).setOnDragListener(null)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragStarted_withValidMimeType_returnsTrue() {
        doReturn(true).whenever(clipDescription).hasMimeType(TaskViewDragController.MIME_TYPE)
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DRAG_STARTED
                on { clipDescription } doReturn clipDescription
            }

        val result = controller.onDrag(taskContentView, dragEvent)

        assertThat(result).isTrue()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragStarted_withInvalidMimeType_returnsFalse() {
        doReturn(false).whenever(clipDescription).hasMimeType(TaskViewDragController.MIME_TYPE)
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DRAG_STARTED
                on { clipDescription } doReturn clipDescription
            }

        val result = controller.onDrag(taskContentView, dragEvent)

        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragExited_notDropTarget_cancelsAlarmWithoutError() {
        val view: View = mock()
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_EXITED }

        val result = controller.onDrag(view, dragEvent)

        assertThat(result).isTrue()
        assertThat(hoverAlarm.alarmPending()).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDragEnded_clearsActiveTargetAndCallsOnDragEnded() {
        val dropTarget: TestDropTarget = mock()
        controller.startDrag(task, taskContentView, dragSource)
        val enterEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENTERED }
        controller.onDrag(dropTarget, enterEvent)

        val endEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_ENDED }
        controller.onDrag(dropTarget, endEvent)

        verify(dropTarget).onDragEnded()
        assertThat(hoverAlarm.alarmPending()).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun getTaskIdFromClipData_returnsExtraTaskId() {
        val intent = Intent().apply { putExtra(Intent.EXTRA_TASK_ID, 123) }
        val clipData = ClipData(clipDescription, ClipData.Item(intent))
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DROP
                on { this.clipData } doReturn clipData
            }

        assertThat(controller.getTaskIdFromClipData(dragEvent)).isEqualTo(123)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun getTaskIdFromLocalState_returnsTaskKeyId() {
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DRAG_ENDED
                on { localState } doReturn task
            }

        assertThat(controller.getTaskIdFromLocalState(dragEvent)).isEqualTo(task.key.id)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_otherAction_returnsFalse() {
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DRAG_LOCATION }

        val result = controller.onDrag(taskContentView, dragEvent)

        assertThat(result).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onAlarm_whenActiveTargetIsNull_doesNothing() {
        hoverAlarm.setAlarm(100L)
        hoverAlarm.finishAlarm()
        verify(recentsView, never()).setOnDragListener(null)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDrop_withValidTaskIdAndDifferentTarget_callsOnDrop() {
        val dropTarget: TestDropTarget = mock()
        hoverAlarm.setAlarm(100L)
        val intent = Intent().apply { putExtra(Intent.EXTRA_TASK_ID, task.key.id) }
        val clipData = ClipData(ClipDescription("task", arrayOf(MIME_TYPE)), ClipData.Item(intent))
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DROP
                on { getClipData() } doReturn clipData
            }

        val result = controller.onDrag(dropTarget, dragEvent)

        assertThat(result).isTrue()
        assertThat(hoverAlarm.alarmPending()).isFalse()
        verify(dropTarget).onDrop(task.key.id)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDrop_withValidTaskIdAndSameTarget_doesNotCallOnDrop() {
        val dropTarget: TestDropTarget = mock()
        doReturn(dropTarget).whenever(taskContentView).parent
        controller.startDrag(task, taskContentView, sourceView = dropTarget)
        hoverAlarm.setAlarm(100L)
        val intent = Intent().apply { putExtra(Intent.EXTRA_TASK_ID, task.key.id) }
        val clipData = ClipData(ClipDescription("task", arrayOf(MIME_TYPE)), ClipData.Item(intent))
        val dragEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DROP
                on { getClipData() } doReturn clipData
            }

        val result = controller.onDrag(dropTarget, dragEvent)

        assertThat(result).isTrue()
        assertThat(hoverAlarm.alarmPending()).isFalse()
        verify(dropTarget, never()).onDrop(any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun onDrag_actionDrop_withInvalidTaskId_returnsFalse() {
        val dropTarget: TestDropTarget = mock()
        val dragEvent = mock<DragEvent> { on { action } doReturn DragEvent.ACTION_DROP }

        val result = controller.onDrag(dropTarget, dragEvent)

        assertThat(result).isFalse()
        verify(dropTarget, never()).onDrop(any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun cancelDrag_whenDragging_cancelsDragAndRestoresVisibility() {
        controller.startDrag(task, taskContentView, dragSource)

        controller.cancelDrag()

        verify(taskContentView).cancelDragAndDrop()
        verify(taskContentView).setVisibility(View.VISIBLE)
        verify(recentsView).setOnDragListener(null)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun cancelDrag_whenNotDragging_doesNothing() {
        controller.cancelDrag()

        verify(taskContentView, never()).cancelDragAndDrop()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun isDropOngoing_noDragSession_returnsFalse() {
        assertThat(controller.isDropOngoing(task.key.id)).isFalse()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_TASKS_DRAG_AND_DROP_IN_OVERVIEW)
    fun isDropOngoing_whenDropped_matchingTaskId_returnsTrue() {
        controller.startDrag(task, taskContentView, dragSource)
        val dropTarget: TestDropTarget = mock()
        val intent = Intent().apply { putExtra(Intent.EXTRA_TASK_ID, task.key.id) }
        val clipData = ClipData(ClipDescription("task", arrayOf(MIME_TYPE)), ClipData.Item(intent))
        val dropEvent =
            mock<DragEvent> {
                on { action } doReturn DragEvent.ACTION_DROP
                on { getClipData() } doReturn clipData
            }

        assertThat(controller.isDropOngoing(task.key.id)).isFalse()

        controller.onDrag(dropTarget, dropEvent)

        assertThat(controller.isDropOngoing(task.key.id)).isTrue()
        assertThat(controller.isDropOngoing(99999)).isFalse()
    }

    private abstract class TestDropTarget(context: Context) :
        FrameLayout(context), TaskViewDragController.DropTarget, TaskViewDragController.DragSource

    private abstract class TestRecentsViewContainer : Context(), RecentsViewContainer
}
