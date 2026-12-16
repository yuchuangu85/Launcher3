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

package com.android.launcher3.taskbar.overlay

import android.app.ActivityManager.RunningTaskInfo
import android.app.ActivityTaskManager
import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.CHANGE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.INSERT
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.MOVE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.NONE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.REMOVE
import com.android.launcher3.util.LooperExecutor
import com.google.common.truth.Truth.assertThat
import java.util.Collections
import kotlin.test.Test
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskbarOverlayRunningTaskListDifferTest {

    @get:Rule val mockito = MockitoJUnit.rule()

    @Mock private lateinit var activityTaskManager: ActivityTaskManager
    @Mock private lateinit var executor: LooperExecutor

    private var runningTaskList: MutableList<RunningTaskInfo> = mutableListOf()
    private lateinit var runningTaskListDiffer: TaskbarOverlayRunningTaskListDiffer

    @Before
    fun setUp() {
        whenever(activityTaskManager.getTasks(Integer.MAX_VALUE)).thenAnswer { runningTaskList }
        whenever(executor.execute(any())).thenAnswer { it.getArgument<Runnable>(0).run() }

        runningTaskListDiffer =
            TaskbarOverlayRunningTaskListDiffer(
                activityTaskManager = activityTaskManager,
                executor = executor,
            )
    }

    @Test
    fun testDiffWithNoOperation() {
        // Case: Diff with empty state.
        @Operation var operations: Int? = null
        runningTaskListDiffer.diff()
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(NONE)

        // Case: Diff with populated state.
        operations = null
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskListDiffer.diff()
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(NONE)
    }

    @Test
    fun testDiffWithEveryOperation() {
        // Init state.
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskList += createRunningTaskInfo(taskId = 2, ComponentName("pkg2", "clazz2"))
        runningTaskList += createRunningTaskInfo(taskId = 3, ComponentName("pkg3", "clazz3"))
        runningTaskList += createRunningTaskInfo(taskId = 4, ComponentName("pkg4", "clazz4"))
        runningTaskListDiffer.diff()

        // Case: Change, insert, move, and remove.
        @Operation var operations: Int? = null
        runningTaskList.first().topActivity = ComponentName("pkg1", "clazz2")
        runningTaskList.add(1, createRunningTaskInfo(taskId = 5, ComponentName("pkg5", "clazz5")))
        runningTaskList.swap(2, 3)
        runningTaskList.removeAt(4)
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(CHANGE or INSERT or MOVE or REMOVE)
    }

    @Test
    fun testDiffWithChangeOperation() {
        // Init state.
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskListDiffer.diff()

        // Case: Change component class name.
        @Operation var operations: Int? = null
        runningTaskList.first().topActivity = ComponentName("pkg1", "clazz2")
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(CHANGE)

        // Case: Change component package name.
        operations = null
        runningTaskList.first().topActivity = ComponentName("pkg2", "clazz2")
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(CHANGE)
    }

    @Test
    fun testDiffWithInsertOperation() {
        // Case: Insert from empty state.
        @Operation var operations: Int? = null
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(INSERT)

        // Case: Insert from populated state.
        operations = null
        runningTaskList += createRunningTaskInfo(taskId = 2, ComponentName("pkg2", "clazz2"))
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(INSERT)
    }

    @Test
    fun testDiffWithMoveOperation() {
        // Init state.
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskList += createRunningTaskInfo(taskId = 2, ComponentName("pkg2", "clazz2"))
        runningTaskListDiffer.diff()

        // Case: Move.
        @Operation var operations: Int? = null
        runningTaskList.reverse()
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(MOVE)
    }

    @Test
    fun testDiffWithRemoveOperation() {
        // Init state.
        runningTaskList += createRunningTaskInfo(taskId = 1, ComponentName("pkg1", "clazz1"))
        runningTaskListDiffer.diff()

        // Case: Remove.
        @Operation var operations: Int? = null
        runningTaskList.clear()
        runningTaskListDiffer.diff { operations = it.operations }
        assertThat(operations).isEqualTo(REMOVE)
    }

    private fun createRunningTaskInfo(taskId: Int, topActivity: ComponentName?) =
        mock<RunningTaskInfo> {
            it.taskId = taskId
            it.topActivity = topActivity
        }

    private fun <T> List<T>.swap(i: Int, j: Int) = Collections.swap(this, i, j)
}
