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

import android.graphics.Point
import android.graphics.Rect
import androidx.compose.ui.graphics.ImageBitmap
import com.android.launcher3.model.data.ItemInfo

/** Size of the Workspace grid used for the ChooseLayoutState. */
data class ChooseLayoutGridSize(val x: Int, val y: Int)

/** Data class that represents the ChooseLayout view state. */
data class ChooseLayoutState(
    val chooseLayoutGridSize: ChooseLayoutGridSize = ChooseLayoutGridSize(0, 0),
    val layouts: List<List<ItemInfo>> = listOf(),
    val tailoredPageIndices: List<Int> = listOf(),
    val selectedLayout: Int = 0,
    val cellSize: Point = Point(0, 0),
    val widgetPadding: Rect = Rect(0, 0, 0, 0),
    val cellLayoutBorderSpacePxX: Int = 0,
    val cellLayoutBorderSpacePxY: Int = 0,
    val cellAspectRatio: Float = 0f,
    val topInsetPx: Int = 0,
    val bottomInsetPx: Int = 0,
    val wallpaper: ImageBitmap? = null,
    val isWorkspaceDarkText: Boolean = false,
)
