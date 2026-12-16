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

package com.android.launcher3.taskbar

import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.content.Context
import com.android.internal.policy.DesktopModeCompatPolicy
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.recents.model.Task
import com.android.window.flags.Flags.enableDesktopTaskbarInFullscreenMode
import javax.inject.Inject

/** Strategy for filtering running tasks to be shown in the Taskbar. */
interface TaskbarRunningTasksFilter {
    /** Processes a list of [GroupTask]s and returns the final list that should be shown. */
    fun process(tasks: List<GroupTask>): List<GroupTask>
}

/**
 * Filter for desktop-first devices.
 *
 * Handles desktop first device specific rules (intended to show Desktop, Fullscreen and Split
 * tasks). Currently restricted to only Desktop tasks.
 */
internal class AllRunningTasksFilter(private val desktopModeCompatPolicy: DesktopModeCompatPolicy) :
    TaskbarRunningTasksFilter {
    override fun process(tasks: List<GroupTask>): List<GroupTask> {
        return tasks.flatMap { groupTask ->
            when (groupTask) {
                is DesktopTask -> {
                    // Redundant check because freeform desktop tasks can never be transparent
                    // overlays (which must be fullscreen). Kept for backward compatibility.
                    filterTransparentOverlay(groupTask.tasks, desktopModeCompatPolicy).map { task ->
                        SingleTask(task)
                    }
                }
                is SingleTask -> {
                    filterTransparentOverlay(listOf(groupTask.task), desktopModeCompatPolicy)
                        .filter { it.key.windowingMode == WINDOWING_MODE_FULLSCREEN }
                        .map { SingleTask(it) }
                }
                is SplitTask -> {
                    groupTask.tasks.map { task -> SingleTask(task) }
                }
                else -> emptyList()
            }
        }
    }
}

/** Filter for touch-first devices. Only shows Desktop tasks. */
internal class DesktopTasksFilter(private val desktopModeCompatPolicy: DesktopModeCompatPolicy) :
    TaskbarRunningTasksFilter {
    override fun process(tasks: List<GroupTask>): List<GroupTask> {
        return tasks.flatMap { groupTask ->
            when (groupTask) {
                is DesktopTask -> {
                    filterTransparentOverlay(groupTask.tasks, desktopModeCompatPolicy).map { task ->
                        SingleTask(task)
                    }
                }
                else -> emptyList()
            }
        }
    }
}

private fun filterTransparentOverlay(
    tasks: List<Task>,
    desktopModeCompatPolicy: DesktopModeCompatPolicy,
): List<Task> {
    return tasks.filterNot { task ->
        desktopModeCompatPolicy.isTransparentOverlay(
            task.key.isActivityStackTransparent,
            task.key.numActivities,
            task.key.windowingMode,
        )
    }
}

/** Filter that always returns an empty list. Used when running tasks are not supported. */
internal object EmptyRunningTasksFilter : TaskbarRunningTasksFilter {
    override fun process(tasks: List<GroupTask>): List<GroupTask> = emptyList()
}

/** Factory for creating the appropriate [TaskbarRunningTasksFilter]. */
class TaskbarRunningTasksFilterFactory
@Inject
constructor(private val desktopModeCompatPolicy: DesktopModeCompatPolicy) {
    fun getFilter(): TaskbarRunningTasksFilter =
        if (enableDesktopTaskbarInFullscreenMode()) {
            AllRunningTasksFilter(desktopModeCompatPolicy)
        } else {
            DesktopTasksFilter(desktopModeCompatPolicy)
        }

    companion object {
        @JvmStatic
        fun newInstance(context: Context): TaskbarRunningTasksFilterFactory {
            return context.appComponent.getTaskbarRunningTasksFilterFactory()
        }
    }
}
