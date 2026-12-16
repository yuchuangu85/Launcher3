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

import android.app.ActivityManager
import android.app.ActivityTaskManager
import androidx.annotation.IntDef
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListUpdateCallback
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.CHANGE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.INSERT
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.MOVE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.NONE
import com.android.launcher3.taskbar.overlay.TaskbarOverlayRunningTaskListDiffer.Diff.Operation.Companion.REMOVE
import com.android.launcher3.util.LooperExecutor
import java.util.function.Consumer

/** Helper class used to diff changes to the running task list. */
class TaskbarOverlayRunningTaskListDiffer(
    private val activityTaskManager: ActivityTaskManager,
    private val executor: LooperExecutor,
) {

    /** Cached representation of the running task list since the last call to [diff]. */
    private var taskList: List<Task> = emptyList()

    /**
     * Performs a diff of the running task list since the last call to [diff]. Note that the diff is
     * performed and the [callback] is run via the constructor-provided [executor].
     */
    fun diff(callback: Consumer<Diff>? = null) {
        executor.execute {
            val oldTaskList = taskList
            taskList = activityTaskManager.getTasks(Integer.MAX_VALUE).map(Task::from)
            callback?.run {
                val diffCallback = DiffCallback(oldTaskList, taskList)
                val diffResultCallback = DiffResultCallback()
                DiffUtil.calculateDiff(diffCallback).dispatchUpdatesTo(diffResultCallback)
                accept(diffResultCallback.collect())
            }
        }
    }

    /**
     * Resets the cached representation of the running task list. Note that the reset is performed
     * via the constructor-provided [executor] so as not to preempt any concurrent calls to [diff].
     */
    fun reset() {
        executor.execute { taskList = emptyList() }
    }

    /** Represents a diff between versions of the running task list. */
    data class Diff(@Operation val operations: Int) {

        /** Represents an operation that was performed between versions of the running task list. */
        @Retention
        @IntDef(flag = true, value = [NONE, CHANGE, INSERT, MOVE, REMOVE])
        annotation class Operation {
            companion object {
                const val NONE = 0
                const val CHANGE = 1 shl 0
                const val INSERT = 1 shl 1
                const val MOVE = 1 shl 2
                const val REMOVE = 1 shl 3
            }
        }
    }

    /** Callback used to inform the diff between versions of the running task list. */
    private class DiffCallback(
        private val oldTaskList: List<Task>,
        private val newTaskList: List<Task>,
    ) : DiffUtil.Callback() {

        /** NOTE: Tasks are considered equal if all cached attributes are equal. */
        override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            oldTaskList[oldItemPosition] == newTaskList[newItemPosition]

        /** NOTE: Tasks refer to the same underlying object if their [Task.id]s match. */
        override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
            oldTaskList[oldItemPosition].id == newTaskList[newItemPosition].id

        override fun getNewListSize(): Int = newTaskList.size

        override fun getOldListSize(): Int = oldTaskList.size
    }

    /** Callback used to collect the diff between versions of the running task list. */
    private class DiffResultCallback : ListUpdateCallback {

        /** Represents an operation that was performed between versions of the running task list. */
        @Operation var operations: Int = NONE

        /** Returns the collected diff between versions of the running task list. */
        fun collect() = Diff(operations)

        override fun onChanged(position: Int, count: Int, payload: Any?) {
            operations = operations or CHANGE
        }

        override fun onInserted(position: Int, count: Int) {
            operations = operations or INSERT
        }

        override fun onMoved(fromPosition: Int, toPosition: Int) {
            operations = operations or MOVE
        }

        override fun onRemoved(position: Int, count: Int) {
            operations = operations or REMOVE
        }
    }

    /** Simplified representation of a task used for diffing. */
    private data class Task(val id: Int, val topActivityHashCode: Int?) {
        companion object {
            /** Returns a [Task] constructed from the provided [runningTaskInfo]. */
            fun from(runningTaskInfo: ActivityManager.RunningTaskInfo) =
                Task(
                    id = runningTaskInfo.taskId,
                    topActivityHashCode = runningTaskInfo.topActivity?.hashCode(),
                )
        }
    }
}
