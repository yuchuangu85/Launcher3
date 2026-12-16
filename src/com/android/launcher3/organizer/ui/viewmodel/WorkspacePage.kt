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

package com.android.launcher3.organizer.ui.viewmodel

import android.graphics.RenderNode

/** Holds the information needed to render the preview of the Workspace pages. */
data class WorkspacePage(val renderNode: RenderNode? = null, val screenId: Int, val pageId: Int)

/**
 * Reorders the list by moving an item and re-syncing the [screenId] values to the provided
 * [slotIds].
 */
fun List<WorkspacePage>.reorderedWithSlots(
    fromIndex: Int,
    toIndex: Int,
    slotIds: List<Int>,
): List<WorkspacePage> {
    if (fromIndex !in indices || toIndex !in indices || fromIndex == toIndex) {
        return this
    }
    if (fromIndex == 0 || toIndex == 0) {
        return this
    }
    val reordered =
        toMutableList().apply {
            val itemToMove = removeAt(fromIndex)
            add(toIndex, itemToMove)
        }
    return reordered.mapIndexed { index, page -> page.copy(screenId = slotIds[index]) }
}
