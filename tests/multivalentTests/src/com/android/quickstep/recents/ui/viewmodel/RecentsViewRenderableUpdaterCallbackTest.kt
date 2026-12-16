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

package com.android.quickstep.recents.ui.viewmodel

import android.content.ComponentName
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.TaskKeyUtil
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Desktop
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Single
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Split
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.quickstep.views.DesktopTaskView
import com.android.quickstep.views.GroupedTaskView
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.TaskView
import com.android.quickstep.views.TaskViewType
import com.android.systemui.shared.recents.model.Task
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [RecentsViewRenderableUpdaterCallback]. */
@RunWith(AndroidJUnit4::class)
class RecentsViewRenderableUpdaterCallbackTest {
    val singleTask = SingleTask(createTask(TASK_ID_1))
    private val mockTaskView1 = mock<TaskView>()
    private val mockTaskView2 = mock<TaskView>()
    private val recentsView = mock<RecentsView<*, *>>()

    @Before
    fun setUp() {
        whenever(recentsView.pagedViewOrientedState).thenReturn(mock())
        whenever(recentsView.taskOverlayFactory).thenReturn(mock())
        whenever(recentsView.getChildAt(0)).thenReturn(mockTaskView1)
        whenever(mockTaskView1.groupTask).thenReturn(singleTask)
    }

    @Test
    fun onInserted_singleTask_addsViewFromPool() {
        val singleTask2 = SingleTask(createTask(TASK_ID_2))
        whenever(recentsView.getTaskViewFromPool(TaskViewType.SINGLE)).thenReturn(mockTaskView2)

        val callback =
            RecentsViewRenderableUpdaterCallback(
                recentsView,
                listOf(singleTask, singleTask2),
                listOf(Single(TASK_ID_1), Single(TASK_ID_2)),
            )

        callback.onInserted(position = 1, count = 1)

        verify(recentsView).addView(mockTaskView2, 1)
        verify(mockTaskView2).bind(eq(singleTask2), any(), any())
    }

    @Test
    fun onInserted_singleTask_reusesScrapView_bypassingGlobalPool() {
        val singleTask2 = SingleTask(createTask(TASK_ID_2))

        val callback =
            RecentsViewRenderableUpdaterCallback(
                recentsView,
                listOf(singleTask2),
                listOf(Single(TASK_ID_2)),
            )

        // Remove Task 1 (sends mockTaskView to scrap heap)
        callback.onRemoved(position = 0, count = 1)

        // Insert Task 2 (should reuse mockTaskView from scrap and bind it)
        callback.onInserted(position = 0, count = 1)

        // Verify we bypassed the global pool completely and bound new task
        verify(recentsView, never()).getTaskViewFromPool(any())
        verify(mockTaskView1).bind(eq(singleTask2), any(), any())
    }

    @Test
    fun onInserted_splitTask_addsViewFromPool() {
        val mockSplitView = mock<GroupedTaskView>()
        whenever(recentsView.getTaskViewFromPool(TaskViewType.GROUPED)).thenReturn(mockSplitView)

        val task2 = createTask(TASK_ID_2)
        val task3 = createTask(TASK_ID_3)
        val splitTask = SplitTask(task2, task3, null)

        val callback =
            RecentsViewRenderableUpdaterCallback(
                recentsView,
                listOf(singleTask, splitTask),
                listOf(Single(TASK_ID_1), Split(TASK_ID_2, TASK_ID_3)),
            )

        callback.onInserted(position = 1, count = 1)

        verify(recentsView).addView(mockSplitView, 1)
        verify(mockSplitView).bind(eq(splitTask), any(), any())
    }

    @Test
    fun onInserted_desktopTask_addsViewFromPool() {
        val mockDesktopView = mock<DesktopTaskView>()
        whenever(recentsView.getTaskViewFromPool(TaskViewType.DESKTOP)).thenReturn(mockDesktopView)

        val task2 = createTask(TASK_ID_2)
        val task3 = createTask(TASK_ID_3)
        val desktopTask = DesktopTask(deskId = 1, desktopDisplayId = 0, listOf(task2, task3))

        val callback =
            RecentsViewRenderableUpdaterCallback(
                recentsView,
                listOf(singleTask, desktopTask),
                listOf(
                    Single(TASK_ID_1),
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1, TASK_ID_2)),
                ),
            )

        callback.onInserted(position = 1, count = 1)

        verify(recentsView).addView(mockDesktopView, 1)
        verify(mockDesktopView).bind(eq(desktopTask), any(), any())
    }

    @Test
    fun onRemoved_singleTask_addsToScrapAndDoesNotRecycleImmediately() {
        val callback = RecentsViewRenderableUpdaterCallback(recentsView, emptyList(), emptyList())

        callback.onRemoved(position = 0, count = 1)

        verify(recentsView).removeViewAt(0)
        verify(recentsView, never()).clearAndRecycleTaskView(any())
    }

    @Test
    fun recycleRemainingRenderables_recyclesLeftoverScrapViews() {
        val callback = RecentsViewRenderableUpdaterCallback(recentsView, emptyList(), emptyList())

        // Populate scrap heap
        callback.onRemoved(position = 0, count = 1)

        // Flush scrap heap
        callback.recycleRemainingRenderables()

        verify(recentsView).clearAndRecycleTaskView(mockTaskView1)
    }

    @Test
    fun onMoved_movesTaskViewInRecentsView() {
        val callback = RecentsViewRenderableUpdaterCallback(recentsView, emptyList(), emptyList())

        callback.onMoved(fromPosition = 0, toPosition = 1)

        verify(recentsView).removeView(mockTaskView1)
        verify(recentsView).addView(mockTaskView1, 1)
    }

    @Test
    fun onChanged_rebindsViewInPlace() {
        val singleTask2 = SingleTask(createTask(TASK_ID_2))
        val callback =
            RecentsViewRenderableUpdaterCallback(
                recentsView,
                listOf(singleTask2),
                listOf(Single(TASK_ID_2)),
            )

        callback.onChanged(position = 0, count = 1, payload = null)

        verify(mockTaskView1).bind(eq(singleTask2), any(), any())
    }

    private fun createTask(id: Int): Task {
        val intent = Intent()
        val component = ComponentName("pkg", "class")
        intent.component = component
        return Task(
            TaskKeyUtil.createTaskKey(
                /* taskId = */ id,
                /* windowingMode = */ 0,
                /* intent = */ intent,
                /* sourceComponent = */ component,
                /* userId = */ 0,
                /* lastActiveTime = */ 0,
            )
        )
    }

    private companion object {
        private const val TASK_ID_1 = 1
        private const val TASK_ID_2 = 2
        private const val TASK_ID_3 = 3
    }
}
