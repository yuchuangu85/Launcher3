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
@file:JvmName("FindSpaceOnWorkspace")

package com.android.launcher3

import android.util.Log
import com.android.launcher3.util.IntArray as LauncherIntArray
import com.android.launcher3.util.IntSet

private const val TAG = "FindSpaceOnWorkspace"

/**
 * Finds empty space on workspace for an item of size ([spanX], [spanY]) and writes the (cellX,
 * cellY) coordinates into the [outCoordinates] array.
 *
 * @return the screenId where the space was found, or -1 if no space could be allocated.
 */
fun Workspace<*>.findSpace(outCoordinates: IntArray, spanX: Int, spanY: Int): Int {
    val workspaceScreens: LauncherIntArray = screenOrder
    var screenId: Int

    // First check if there is space on the current screen.
    var screenIndex = currentPage
    screenId = workspaceScreens.get(screenIndex)
    var layout = getPageAt(screenIndex) as CellLayout

    var found = layout.findCellForSpan(outCoordinates, spanX, spanY)
    screenIndex = 0
    while (!found && screenIndex < workspaceScreens.size()) {
        screenId = workspaceScreens.get(screenIndex)
        layout = getPageAt(screenIndex) as CellLayout
        found = layout.findCellForSpan(outCoordinates, spanX, spanY)
        screenIndex++
    }

    if (found) {
        return screenId
    }

    addExtraEmptyScreens()
    val emptyScreenIds: IntSet = commitExtraEmptyScreens()
    if (emptyScreenIds.isEmpty) {
        // Couldn't create extra empty screens for some reason (e.g. Workspace is loading)
        return -1
    }

    screenId = emptyScreenIds.array.get(0)
    layout = getScreenWithId(screenId)
    found = layout.findCellForSpan(outCoordinates, spanX, spanY)

    if (!found) {
        Log.wtf(TAG, "Not enough space on an empty screen")
    }
    return screenId
}

