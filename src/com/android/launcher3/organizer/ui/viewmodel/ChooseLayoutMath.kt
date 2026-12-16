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

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.launcher3.organizer.ui.composable.ChooseLayoutDimens

/** Encapsulates computed outer and inner dimensions of the Choose Layout preview card. */
data class ChooseLayoutCardSize(
    val outerWidth: Dp,
    val outerHeight: Dp,
    val innerWidth: Dp,
    val innerHeight: Dp,
)

/**
 * Mathematical utility class that calculates layout preview card dimensions using split-screen
 * capping safety constraints.
 */
// TODO(b/514401179): Implement a long-term approach that better handles widget previews,
// grid size changes, and capping safety constraints.
object ChooseLayoutMath {

    fun calculateCardSize(
        screenWidth: Dp,
        screenHeight: Dp,
        topInset: Dp,
        bottomInset: Dp,
        cellAspectRatio: Float,
        gridColumns: Int,
        gridRows: Int,
        cellLayoutBorderSpaceHorizontal: Dp,
        cellLayoutBorderSpaceVertical: Dp,
    ): ChooseLayoutCardSize {
        // 1. Calculate the maximum allowed height budget
        val titleBarArea = ChooseLayoutDimens.titleBarHeight + ChooseLayoutDimens.titleBarTopPadding
        val controlsArea =
            ChooseLayoutDimens.spacerBelowPager +
                ChooseLayoutDimens.paginationDotsHeight +
                ChooseLayoutDimens.spacerBelowDots +
                ChooseLayoutDimens.addButtonHeight
        val safetySpacing = if (screenWidth > screenHeight) 16.dp else 32.dp
        val maxCardOuterHeight =
            screenHeight - topInset - bottomInset - titleBarArea - controlsArea - safetySpacing

        // 2. Compute responsive target card dimensions (width locked to 75.7% of screen)
        val targetCardWidth = screenWidth * ChooseLayoutDimens.outerCardWidthRatio
        val targetInnerWidth = targetCardWidth - (cellLayoutBorderSpaceHorizontal * 2)

        // 3. Compute cell dimensions under width-constrained portrait scaling
        val previewCellWidth =
            calculateCellDimension(
                totalDimension = targetInnerWidth,
                borderSpace = cellLayoutBorderSpaceHorizontal,
                count = gridColumns,
            )
        val previewCellHeight = previewCellWidth / cellAspectRatio

        // 4. Compute dynamic height
        val targetInnerHeight =
            (previewCellHeight * gridRows) + cellLayoutBorderSpaceVertical * (gridRows - 1)
        val targetOuterHeight = targetInnerHeight + (cellLayoutBorderSpaceVertical * 2)

        // 5. Happy Path: If default height fits within the budget, return immediately
        if (targetOuterHeight <= maxCardOuterHeight) {
            return ChooseLayoutCardSize(
                outerWidth = targetCardWidth,
                outerHeight = targetOuterHeight,
                innerWidth = targetInnerWidth,
                innerHeight = targetInnerHeight,
            )
        }

        // 6. Fallback Safety Capping: Switch to height-constrained inverse scaling
        val constrainedOuterHeight = maxCardOuterHeight
        val constrainedInnerHeight =
            (constrainedOuterHeight - (cellLayoutBorderSpaceVertical * 2)).coerceAtLeast(0.dp)

        val cellHeightSafe =
            calculateCellDimension(
                totalDimension = constrainedInnerHeight,
                borderSpace = cellLayoutBorderSpaceVertical,
                count = gridRows,
            )
        val constrainedCellWidth = cellHeightSafe * cellAspectRatio

        val constrainedInnerWidth =
            constrainedCellWidth * gridColumns + cellLayoutBorderSpaceHorizontal * (gridColumns - 1)
        val constrainedOuterWidth = constrainedInnerWidth + (cellLayoutBorderSpaceHorizontal * 2)

        return ChooseLayoutCardSize(
            outerWidth = constrainedOuterWidth,
            outerHeight = constrainedOuterHeight,
            innerWidth = constrainedInnerWidth,
            innerHeight = constrainedInnerHeight,
        )
    }

    private fun calculateCellDimension(totalDimension: Dp, borderSpace: Dp, count: Int): Dp {
        if (count <= 0) return 0.dp
        val availableSpace = totalDimension - (borderSpace * (count - 1))
        return (availableSpace / count).coerceAtLeast(0.dp)
    }
}
