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

package com.android.launcher3.taskbar.customization

import androidx.annotation.VisibleForTesting
import com.android.launcher3.taskbar.TaskbarView
import java.util.PriorityQueue
import kotlin.math.min

/** Coordinator to maintain the number of items in the taskbar. */
class TaskbarIconContainersCoordinator(private val taskbarView: TaskbarView) {

    @VisibleForTesting
    var overflowPriorityMap =
        hashMapOf("TaskbarRecentsAppsIconContainer" to 0, "TaskbarPinnedAppIconContainer" to 10)

    // Returns the total number of items(includes items in overflow) in the taskbar.
    fun getNumberOfTaskbarItems(): Int {
        var totalItemCount = 0
        for (container in taskbarView.getTaskbarIconContainers()) {
            totalItemCount += container.itemCount
        }
        return totalItemCount
    }

    /**
     * Coordinates how many overflowing icons are assigned to each group container. Containers with
     * lower overflow priority[overflowPriorityMap] numbers will put their icons into overflow
     * first, until they reach their [TaskbarContainer.minimumIconsToShowWithOverflow] state.
     */
    fun coordinateOverflow(totalOverflowingItems: Int) {
        val overflowContainers =
            taskbarView.getGroupIconContainers().filter {
                it.supportsOverflow && it.isOverflowEnabled
            }

        overflowContainers.forEach { it.assignedOverflowingItems = 0 }

        if (totalOverflowingItems <= 0) return

        val pq =
            PriorityQueue<TaskbarContainer>(
                compareBy { requireNotNull(overflowPriorityMap[it.javaClass.simpleName]) }
            )
        pq.addAll(overflowContainers.filter { it.itemCount > it.minimumIconsToShowWithOverflow })

        var remainingOverflow = totalOverflowingItems

        while (remainingOverflow > 0 && pq.isNotEmpty()) {
            val container = pq.poll()!!
            // Finds maximum amount of icons can be put in overflow for this container.
            val maxCanOverflow = container.itemCount - container.minimumIconsToShowWithOverflow

            // If current container can overflow, assign appropriate overflow icons.
            val toOverflow = min(remainingOverflow, maxCanOverflow)
            container.assignedOverflowingItems = toOverflow
            remainingOverflow -= toOverflow
        }
    }
}
