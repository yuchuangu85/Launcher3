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

package com.android.launcher3.deviceprofile

import android.content.res.Resources
import android.graphics.Point
import android.graphics.Rect
import androidx.core.util.TypedValueCompat.pxToDp
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.TYPE_DESKTOP
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.Utilities.getNormalizedIconDrawablePadding
import com.android.launcher3.deviceprofile.parser.DisplayOptionSpec
import com.android.launcher3.responsive.CalculatedCellSpec
import com.android.launcher3.responsive.CalculatedResponsiveSpec
import com.android.launcher3.util.CellContentDimensions
import com.android.launcher3.util.IconSizeSteps
import kotlin.math.max

data class AllAppsProfile(
    val borderSpacePx: Point,
    val cellHeightPx: Int,
    val iconSizePx: Int,
    val iconTextSizePx: Float,
    val iconDrawablePaddingPx: Int,
    val maxAllAppsTextLineCount: Int,
    val cellWidthPx: Int,
    val openDuration: Int,
    val closeDuration: Int,
    val leftRightMargin: Int,
    val padding: Rect,
    val shiftRange: Int,
    val numShownAllAppsColumns: Int,
    val numShownThumbnailColumns: Int = DEFAULT_NUM_THUMBNAILS_COLUMNS,
) {

    /**
     * Return a new AllAppsProfile with cellHeightPx changed. This function is needed for the java
     * code.
     */
    fun copyWithCellHeightPx(newCellHeightPx: Int): AllAppsProfile {
        return copy(cellHeightPx = newCellHeightPx)
    }

    companion object Factory {

        private const val DEFAULT_NUM_THUMBNAILS_COLUMNS = 4
        private const val REDUCED_NUM_THUMBNAILS_COLUMNS = 3

        private fun openDuration(inv: InvariantDeviceProfile, res: Resources) =
            when (inv.deviceType) {
                TYPE_DESKTOP -> res.getInteger(R.integer.config_allAppsOpenDurationDesktop)
                else -> res.getInteger(R.integer.config_allAppsOpenDuration)
            }

        private fun closeDuration(inv: InvariantDeviceProfile, res: Resources) =
            when (inv.deviceType) {
                TYPE_DESKTOP -> res.getInteger(R.integer.config_allAppsCloseDurationDesktop)
                else -> res.getInteger(R.integer.config_allAppsCloseDuration)
            }

        private fun calculateallAppsLeftRightMargin(
            cellWidthPx: Int,
            numShownAllAppsColumns: Int,
            borderSpacePx: Point,
            allAppsPadding: Rect,
            deviceProperties: DeviceProperties,
        ): Int {
            if (deviceProperties.isLargeScreen) {
                val usedWidth: Int =
                    ((cellWidthPx * numShownAllAppsColumns) +
                        (borderSpacePx.x * (numShownAllAppsColumns - 1)) +
                        allAppsPadding.left +
                        allAppsPadding.right)
                return max(1, (deviceProperties.availableWidthPx - usedWidth) / 2)
            } else {
                return 0
            }
        }

        fun createAllAppsWithResponsive(
            inv: InvariantDeviceProfile,
            deviceProperties: DeviceProperties,
            responsiveAllAppsCellSpec: CalculatedCellSpec,
            responsiveAllAppsWidthSpec: CalculatedResponsiveSpec,
            responsiveAllAppsHeightSpec: CalculatedResponsiveSpec,
            iconSizeSteps: IconSizeSteps,
            isVerticalBarLayout: Boolean,
            res: Resources,
            displayOptionSpec: DisplayOptionSpec,
            allAppsTopPadding: Int,
        ): AllAppsProfile {
            var allAppsIconSizePx = responsiveAllAppsCellSpec.iconSize
            var allAppsIconTextSizePx: Float = responsiveAllAppsCellSpec.iconTextSize.toFloat()
            var allAppsIconDrawablePaddingPx =
                getNormalizedIconDrawablePadding(
                    allAppsIconSizePx,
                    responsiveAllAppsCellSpec.iconDrawablePadding,
                )
            var maxAllAppsTextLineCount = responsiveAllAppsCellSpec.iconTextMaxLineCount
            val allAppsBorderSpacePx =
                Point(responsiveAllAppsWidthSpec.gutterPx, responsiveAllAppsHeightSpec.gutterPx)
            var allAppsCellHeightPx = responsiveAllAppsHeightSpec.cellSizePx
            var allAppsCellWidthPx = responsiveAllAppsWidthSpec.cellSizePx

            // Reduce the size of the app icon if it doesn't fit
            if (allAppsCellWidthPx < allAppsIconSizePx) {
                // get a smaller icon size
                allAppsIconSizePx = iconSizeSteps.getIconSmallerThan(allAppsCellWidthPx)
            }

            val cellContentDimensions =
                CellContentDimensions(
                    allAppsIconSizePx,
                    allAppsIconDrawablePaddingPx,
                    allAppsIconTextSizePx.toInt(),
                    maxAllAppsTextLineCount,
                )
            if (allAppsCellHeightPx < cellContentDimensions.getCellContentHeight()) {
                if (isVerticalBarLayout) {
                    if (allAppsCellHeightPx < allAppsIconSizePx) {
                        cellContentDimensions.iconSizePx =
                            iconSizeSteps.getIconSmallerThan(allAppsCellHeightPx)
                    }
                } else {
                    cellContentDimensions.resizeToFitCellHeight(allAppsCellHeightPx, iconSizeSteps)
                }
                allAppsIconSizePx = cellContentDimensions.iconSizePx
                allAppsIconDrawablePaddingPx = cellContentDimensions.iconDrawablePaddingPx
                allAppsIconTextSizePx = cellContentDimensions.iconTextSizePx.toFloat()
                maxAllAppsTextLineCount = cellContentDimensions.maxLineCount
            }

            allAppsCellHeightPx += responsiveAllAppsHeightSpec.gutterPx

            val numShownAllAppsColumns = displayOptionSpec.numAllAppsColumns

            // This workaround is needed to align AllApps icons with Workspace icons
            // since AllApps doesn't have borders between cells
            val halfBorder: Int = allAppsBorderSpacePx.x / 2
            val allAppsPadding =
                Rect(
                    /* left */ responsiveAllAppsWidthSpec.startPaddingPx - halfBorder,
                    /* top */ allAppsTopPadding,
                    /* right */ responsiveAllAppsWidthSpec.endPaddingPx - halfBorder,
                    /* bottom */ 0,
                )
            val threshold =
                pxToDp(
                    res.getDimensionPixelSize(R.dimen.config_allAppsThumbnailCountThresholdWidth)
                        .toFloat(),
                    res.displayMetrics,
                )
            val numShownThumbnailColumns =
                if (inv.displayInfo.screenSizeDp.width < threshold) REDUCED_NUM_THUMBNAILS_COLUMNS
                else DEFAULT_NUM_THUMBNAILS_COLUMNS

            val allAppsProfile =
                AllAppsProfile(
                    borderSpacePx = allAppsBorderSpacePx,
                    cellHeightPx = allAppsCellHeightPx,
                    iconSizePx = allAppsIconSizePx,
                    iconTextSizePx = allAppsIconTextSizePx,
                    iconDrawablePaddingPx = allAppsIconDrawablePaddingPx,
                    maxAllAppsTextLineCount = maxAllAppsTextLineCount,
                    cellWidthPx = allAppsCellWidthPx,
                    openDuration = openDuration(inv, res),
                    closeDuration = closeDuration(inv, res),
                    leftRightMargin =
                        calculateallAppsLeftRightMargin(
                            allAppsCellWidthPx,
                            numShownAllAppsColumns,
                            allAppsBorderSpacePx,
                            allAppsPadding,
                            deviceProperties,
                        ),
                    padding = allAppsPadding,
                    shiftRange =
                        deviceProperties.heightPx - allAppsTopPadding + deviceProperties.insets.top,
                    numShownAllAppsColumns = numShownAllAppsColumns,
                    numShownThumbnailColumns = numShownThumbnailColumns,
                )

            return when {
                isVerticalBarLayout -> autoResizeAllAppsCells(allAppsProfile)
                else -> allAppsProfile
            }
        }

        /** Re-computes the all-apps cell size to be independent of workspace */
        fun autoResizeAllAppsCells(allAppsProfile: AllAppsProfile): AllAppsProfile {
            val textHeight: Int =
                Utilities.calculateTextHeight(allAppsProfile.iconTextSizePx) *
                    allAppsProfile.maxAllAppsTextLineCount
            return allAppsProfile.copy(
                cellHeightPx =
                    allAppsProfile.iconSizePx +
                        allAppsProfile.iconDrawablePaddingPx +
                        textHeight +
                        (textHeight * 2)
            )
        }
    }
}
