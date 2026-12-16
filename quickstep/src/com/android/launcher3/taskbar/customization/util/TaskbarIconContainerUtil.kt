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

package com.android.launcher3.taskbar.customization.util

import com.android.app.tracing.traceSection
import com.android.launcher3.taskbar.customization.enums.OverflowIconPosition
import kotlin.math.max

object TaskbarIconContainerUtil {
    const val DEFAULT_BOUNCE_SCALE = 1f

    /**
     * Returns maximum amount of icons we show in a container.
     *
     * We use number of overflowing items to determine how many icons to show. This later helps us
     * divide the icons into overflow and non overflow buckets.
     */
    fun getMaxIconCount(
        itemCount: Int,
        overflowingItems: Int,
        isOverflowEnabled: Boolean,
        containerMinimumIcons: Int,
    ): Int {
        // If overflow not enabled or item to show is already less than container minimum, return
        // item count.
        return if (itemCount <= containerMinimumIcons || !isOverflowEnabled) {
            itemCount
        } else if (overflowingItems >= 1) {
            // If overflow enabled, return max of item count and container minimum.
            max(itemCount - overflowingItems, containerMinimumIcons)
        } else {
            // If not overflowing and overflow enabled, return item count.
            itemCount
        }
    }

    /** Returns lists of icons to show in taskbar and in overflow */
    fun <T> getOverflowAndNonOverflowLists(
        itemList: List<T>,
        overflowIconPosition: OverflowIconPosition,
        numMaxIcons: Int,
    ): TaskbarContainerIconsBySection<T> {
        return when (overflowIconPosition) {
            OverflowIconPosition.END -> {
                val startIdx = 0
                val endIdx = if (itemList.size > numMaxIcons) numMaxIcons - 1 else itemList.size
                TaskbarContainerIconsBySection(
                    itemList.subList(startIdx, endIdx),
                    itemList.subList(endIdx, itemList.size),
                )
            }

            OverflowIconPosition.START -> {
                if (itemList.size <= numMaxIcons)
                    return TaskbarContainerIconsBySection(itemList, emptyList())

                val startIdx = itemList.size - numMaxIcons + 1
                val endIdx = itemList.size
                itemList.subList(startIdx, endIdx)
                TaskbarContainerIconsBySection(
                    itemList.subList(startIdx, endIdx),
                    itemList.subList(0, startIdx),
                )
            }
        }
    }

    /** Applies and traces [body] for each list instance. */
    inline fun <T> forEachIcon(traceTag: String, icons: List<T>, body: (Int, T) -> Unit) {
        for ((index, icon) in icons.withIndex()) {
            traceSection("$traceTag.icon") { body(index, icon) }
        }
    }
}
