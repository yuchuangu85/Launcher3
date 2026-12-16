/*
 * Copyright (C) 2008 The Android Open Source Project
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
package com.android.launcher3

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PointF
import android.graphics.Rect
import com.android.launcher3.CellLayout.ContainerType
import com.android.launcher3.deviceprofile.AllAppsProfile
import com.android.launcher3.deviceprofile.BottomSheetProfile
import com.android.launcher3.deviceprofile.DeviceProfileBuilder
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.deviceprofile.DropTargetProfile
import com.android.launcher3.deviceprofile.FolderProfile
import com.android.launcher3.deviceprofile.HotseatProfile
import com.android.launcher3.deviceprofile.OverviewProfile
import com.android.launcher3.deviceprofile.SysuiProfile
import com.android.launcher3.deviceprofile.TaskbarProfile
import com.android.launcher3.deviceprofile.WorkspaceProfile
import com.android.launcher3.deviceprofile.parser.DisplayOptionSpec
import com.android.launcher3.display.DisplayController.Companion.getNavigationMode
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.icons.IconNormalizer
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.PrettyPrinter
import com.android.systemui.shared.Flags
import java.io.PrintWriter
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min

@SuppressLint("NewApi")
data class DeviceProfile(
    @JvmField val inv: InvariantDeviceProfile,
    val displayInfo: LauncherDisplayInfo,
    val deviceProperties: DeviceProperties,
    val viewScaleProvider: ViewScaleProvider,
    val displayOptionSpec: DisplayOptionSpec,

    // Variables used only when creating the DeviceProfile.
    val isScalableGrid: Boolean,
    var workspaceProfile: WorkspaceProfile,
    val bottomSheetProfile: BottomSheetProfile,
    val folderProfile: FolderProfile,
    val allAppsProfile: AllAppsProfile,
    val overviewProfile: OverviewProfile,

    // Hotseat
    val hotseatProfile: HotseatProfile,
    val sysuiProfile: SysuiProfile,
    val dropTargetProfile: DropTargetProfile,
    val taskbarProfile: TaskbarProfile,
) {

    val maxAllAppsRowCount: Int
        /**
         * Return maximum of all apps row count displayed on screen. Note that 1) Partially
         * displayed row is counted as 1 row, and 2) we don't exclude the space of floating search
         * bar. This method is used for calculating number of [BubbleTextView] we need to
         * pre-inflate. Thus reasonable over estimation is fine.
         */
        get() =
            (ceil(
                    ((deviceProperties.availableHeightPx - allAppsProfile.padding.top) /
                        allAppsProfile.cellHeightPx.toFloat())
                ))
                .toInt()

    /** Creates a builder with the current properties filled in */
    fun toBuilder(): DeviceProfileBuilder {
        val bounds = deviceProperties.createWindowBounds()
        bounds.bounds.offsetTo(deviceProperties.windowX, deviceProperties.windowY)
        bounds.insets.set(deviceProperties.insets)

        return inv.newDPBuilder(displayInfo)
            .setWindowBounds(bounds)
            .setIsMultiDisplay(deviceProperties.deviceConfiguration.isMultiDisplay)
            .setExternalDisplay(deviceProperties.deviceConfiguration.isExternalDisplay)
            .setGestureMode(deviceProperties.deviceConfiguration.isGestureMode)
            .setDisplayOptionSpec(displayOptionSpec)
    }

    /**
     * Creates a copy of the current device profile. Some parts of DeviceProfile are still mutable
     * which can affect the behavior of copy()
     */
    fun deepCopy(): DeviceProfile = toBuilder().build()

    /** TODO: Make it immutable */
    fun updateInsets(insets: Rect) = deviceProperties.insets.set(insets)

    /**
     * The current device insets. This is generally same as the insets being dispatched to
     * [Insettable] elements, but can differ if the element is using a different profile.
     */
    val insets: Rect
        get() = deviceProperties.insets

    /** Gets the number of panels within the workspace. */
    val panelCount: Int
        get() = deviceProperties.panelCount

    /**
     * Gets the space in px from the bottom of last item in the vertical-bar hotseat to the bottom
     * of the screen.
     */
    private fun getVerticalHotseatLastItemBottomOffset(context: Context): Int {
        val hotseatBarPadding = getHotseatLayoutPadding(context)
        val cellHeight =
            calculateCellHeight(
                (deviceProperties.heightPx - hotseatBarPadding.top - hotseatBarPadding.bottom),
                hotseatProfile.borderSpace,
                hotseatProfile.numShownIcons,
            )
        val extraIconEndSpacing = (cellHeight - workspaceProfile.iconSizePx) / 2
        return extraIconEndSpacing + hotseatBarPadding.bottom
    }

    /** Gets the scaled top of the workspace in px for the spring-loaded edit state. */
    val cellLayoutSpringLoadShrunkTop: Float
        get() =
            (deviceProperties.insets.top +
                    dropTargetProfile.barTopMarginPx +
                    dropTargetProfile.barSizePx +
                    dropTargetProfile.barBottomMarginPx)
                .toFloat()

    /**
     * Returns the total height of the drop target bar, including its top and bottom margins and the
     * padding below it.
     */
    val dropTargetBarHeight: Float
        get() =
            (dropTargetProfile.barSizePx +
                    dropTargetProfile.barTopMarginPx +
                    dropTargetProfile.barBottomMarginPx +
                    dropTargetProfile.buttonWorkspaceEdgeGapPx)
                .toFloat()

    /** Gets the scaled bottom of the workspace in px for the spring-loaded edit state. */
    fun getCellLayoutSpringLoadShrunkBottom(context: Context): Float {
        val topOfHotseat = (hotseatProfile.barSizePx + hotseatProfile.springLoadedBarTopMarginPx)
        return (deviceProperties.heightPx -
                (if (isVerticalBarLayout) getVerticalHotseatLastItemBottomOffset(context)
                else topOfHotseat))
            .toFloat()
    }

    /** Gets the scale of the workspace for the spring-loaded edit state. */
    fun getWorkspaceSpringLoadScale(context: Context): Float {
        var scale =
            ((getCellLayoutSpringLoadShrunkBottom(context) - cellLayoutSpringLoadShrunkTop) /
                cellLayoutHeight)
        scale = min(scale, 1.0f)

        // Reduce scale if next pages would not be visible after scaling the workspace.
        val workspaceWidth = deviceProperties.availableWidthPx
        val scaledWorkspaceWidth = workspaceWidth * scale
        val maxAvailableWidth =
            (workspaceWidth - (2 * workspaceProfile.workspaceSpringLoadedMinNextPageVisiblePx))
        if (scaledWorkspaceWidth > maxAvailableWidth) {
            scale *= maxAvailableWidth / scaledWorkspaceWidth
        }
        return scale
    }

    /**
     * Gets the width of a single Cell Layout, aka a single panel within a Workspace.
     *
     * This is the width of a Workspace, less its horizontal padding. Note that two-panel layouts
     * have two Cell Layouts per workspace.
     */
    val cellLayoutWidth: Int
        get() =
            (deviceProperties.availableWidthPx - workspaceProfile.getTotalWorkspacePadding().x) /
                panelCount

    /**
     * Gets the height of a single Cell Layout, aka a single panel within a Workspace.
     *
     * This is the height of a Workspace, less its vertical padding.
     */
    val cellLayoutHeight: Int
        get() = (deviceProperties.availableHeightPx - workspaceProfile.getTotalWorkspacePadding().y)

    /**
     * Returns the new border space that should be used between hotseat icons after adjusting it to
     * the bubble bar.
     *
     * If there's no adjustment needed, this method returns `0`.
     */
    fun getHotseatAdjustedBorderSpaceForBubbleBar(context: Context): Float {
        if (
            deviceProperties.isPhone ||
                shouldAlignBubbleBarWithQSB() ||
                !shouldAdjustHotseatOrQsbForBubbleBar(context)
        ) {
            return 0f
        }
        // The adjustment is shrinking the hotseat's width by 1 icon on either side.
        val iconsWidth =
            (workspaceProfile.iconSizePx * hotseatProfile.numShownIcons +
                hotseatProfile.borderSpace * (hotseatProfile.numShownIcons - 1))
        val newWidth = iconsWidth - 2 * workspaceProfile.iconSizePx
        // Evenly space the icons within the boundaries of the new width.
        return (newWidth - workspaceProfile.iconSizePx * hotseatProfile.numShownIcons).toFloat() /
            (hotseatProfile.numShownIcons - 1)
    }

    /**
     * Returns the hotseat icon translation X for the cellX index.
     *
     * Does not check for visible bubbles persistence, so caller should call
     * [.shouldAdjustHotseatOrQsbForBubbleBar] first.
     *
     * If there's no adjustment needed, this method returns `0`.
     *
     * @see .shouldAdjustHotseatOrQsbForBubbleBar
     */
    fun getHotseatAdjustedTranslation(context: Context, cellX: Int): Float {
        val borderSpace = getHotseatAdjustedBorderSpaceForBubbleBar(context)
        if (borderSpace == 0f) return borderSpace
        val borderSpaceDelta = borderSpace - hotseatProfile.borderSpace
        return workspaceProfile.iconSizePx + cellX * borderSpaceDelta
    }

    /** Returns whether hotseat should be adjusted for the bubble bar. */
    fun shouldAdjustHotseatForBubbleBar(context: Context, hasBubbles: Boolean): Boolean {
        return !deviceProperties.isPhone &&
            hasBubbles &&
            shouldAlignBubbleBarWithHotseat() &&
            shouldAdjustHotseatOrQsbForBubbleBar(context)
    }

    /** Returns whether hotseat or QSB should be adjusted for the bubble bar. */
    fun shouldAdjustHotseatOrQsbForBubbleBar(context: Context): Boolean {
        // only need to adjust if QSB is on top of the hotseat and there's not enough space for the
        // bubble bar to either side of the hotseat.
        if (hotseatProfile.isQsbInline || deviceProperties.isPhone) return false
        val hotseatPadding = getHotseatLayoutPadding(context)
        val hotseatMinHorizontalPadding = min(hotseatPadding.left, hotseatPadding.right)
        return hotseatMinHorizontalPadding <= sysuiProfile.mBubbleBarSpaceThresholdPx
    }

    /** Returns the padding for hotseat view */
    fun getHotseatLayoutPadding(context: Context): Rect {
        val hotseatBarPadding = Rect()
        if (isVerticalBarLayout) {
            // The hotseat icons will be placed in the middle of the hotseat cells.
            // Changing the hotseatCellHeightPx is not affecting hotseat icon positions
            // in vertical bar layout.
            val paddingTop =
                max((deviceProperties.insets.top + workspaceProfile.cellLayoutPaddingPx.top), 0)
            val paddingBottom =
                max(
                    (deviceProperties.insets.bottom + workspaceProfile.cellLayoutPaddingPx.bottom),
                    0,
                )

            if (isSeascape) {
                hotseatBarPadding[
                    deviceProperties.insets.left + hotseatProfile.barEdgePaddingPx,
                    paddingTop,
                    hotseatProfile.barWorkspaceSpacePx] = paddingBottom
            } else {
                hotseatBarPadding[
                    hotseatProfile.barWorkspaceSpacePx,
                    paddingTop,
                    deviceProperties.insets.right + hotseatProfile.barEdgePaddingPx] = paddingBottom
            }
        } else if (inv.isFixedLandscape) {
            // Center the QSB vertically with hotseat
            val hotseatBarBottomPadding = hotseatBarBottomPadding
            val hotseatPlusQSBWidth = workspaceProfile.getIconToIconWidthForColumns(inv.numColumns)

            // This is needed because of b/235886078 since QSB needs to span to the icon borders
            val iconExtraSpacePx =
                workspaceProfile.iconSizePx - getIconVisibleSizePx(workspaceProfile.iconSizePx)
            val qsbWidth = additionalQsbSpace + iconExtraSpacePx / 2

            val availableWidthPxForHotseat =
                ((deviceProperties.availableWidthPx -
                    abs(workspaceProfile.workspacePadding.width()) -
                    abs(workspaceProfile.cellLayoutPaddingPx.width())))
            val remainingSpaceOnSide = (availableWidthPxForHotseat - hotseatPlusQSBWidth) / 2

            hotseatBarPadding[
                (remainingSpaceOnSide +
                    deviceProperties.insets.left +
                    workspaceProfile.workspacePadding.left +
                    workspaceProfile.cellLayoutPaddingPx.left),
                (hotseatProfile.barSizePx - hotseatBarBottomPadding - hotseatProfile.cellHeightPx),
                (remainingSpaceOnSide +
                    deviceProperties.insets.right +
                    workspaceProfile.workspacePadding.right +
                    workspaceProfile.cellLayoutPaddingPx.right)] = hotseatBarBottomPadding
            if (Utilities.isRtl(context.resources)) {
                hotseatBarPadding.right += qsbWidth
            } else {
                hotseatBarPadding.left += qsbWidth
            }
        } else if (deviceProperties.taskbarConfiguration.isTaskbarPresent) {
            // Center the QSB vertically with hotseat
            val hotseatBarBottomPadding = hotseatBarBottomPadding
            val hotseatBarTopPadding =
                (hotseatProfile.barSizePx - hotseatBarBottomPadding - hotseatProfile.cellHeightPx)

            val hotseatWidth = hotseatRequiredWidth
            var startSpacing: Int
            val endSpacing: Int
            // Hotseat aligns to the left with nav buttons
            if (hotseatProfile.barEndOffset > 0) {
                startSpacing = hotseatProfile.inlineNavButtonsEndSpacingPx
                endSpacing =
                    (deviceProperties.availableWidthPx - hotseatWidth - startSpacing +
                        hotseatProfile.borderSpace)
            } else {
                startSpacing = (deviceProperties.availableWidthPx - hotseatWidth) / 2
                endSpacing = startSpacing
            }
            startSpacing += additionalQsbSpace

            hotseatBarPadding.top = hotseatBarTopPadding
            hotseatBarPadding.bottom = hotseatBarBottomPadding
            val isRtl = Utilities.isRtl(context.resources)
            if (isRtl) {
                hotseatBarPadding.left = endSpacing
                hotseatBarPadding.right = startSpacing
            } else {
                hotseatBarPadding.left = startSpacing
                hotseatBarPadding.right = endSpacing
            }
        } else if (isScalableGrid) {
            val iconExtraSpacePx =
                workspaceProfile.iconSizePx - getIconVisibleSizePx(workspaceProfile.iconSizePx)
            val sideSpacing =
                ((deviceProperties.availableWidthPx -
                    (hotseatProfile.qsbWidth + iconExtraSpacePx)) / 2)
            hotseatBarPadding[sideSpacing, 0, sideSpacing] = hotseatBarBottomPadding
        } else {
            // We want the edges of the hotseat to line up with the edges of the workspace, but the
            // icons in the hotseat are a different size, and so don't line up perfectly. To account
            // for this, we pad the left and right of the hotseat with half of the difference of a
            // workspace cell vs a hotseat cell.
            val workspaceCellWidth = deviceProperties.widthPx.toFloat() / inv.numColumns
            val hotseatCellWidth = deviceProperties.widthPx.toFloat() / hotseatProfile.numShownIcons
            val hotseatAdjustment = Math.round((workspaceCellWidth - hotseatCellWidth) / 2)
            hotseatBarPadding[
                (hotseatAdjustment +
                    workspaceProfile.workspacePadding.left +
                    workspaceProfile.cellLayoutPaddingPx.left +
                    deviceProperties.insets.left),
                0,
                (hotseatAdjustment +
                    workspaceProfile.workspacePadding.right +
                    workspaceProfile.cellLayoutPaddingPx.right +
                    deviceProperties.insets.right)] = hotseatBarBottomPadding
        }
        return hotseatBarPadding
    }

    /** The margin between the edge of all apps and the edge of the first icon. */
    fun getAllAppsIconStartMargin(context: Context): Int {
        val allAppsSpacing =
            if (isVerticalBarLayout) {
                // On phones, the landscape layout uses a different setup.
                (workspaceProfile.workspacePadding.left + workspaceProfile.workspacePadding.right)
            } else {
                (allAppsProfile.padding.left +
                    allAppsProfile.padding.right +
                    allAppsProfile.leftRightMargin * 2)
            }

        val cellWidth =
            calculateCellWidth(
                deviceProperties.availableWidthPx - allAppsSpacing,
                0, /* borderSpace */
                allAppsProfile.numShownAllAppsColumns,
            )
        val iconAlignmentMargin = (cellWidth - getIconVisibleSizePx(allAppsProfile.iconSizePx)) / 2

        return (if (Utilities.isRtl(context.resources)) allAppsProfile.padding.right
        else allAppsProfile.padding.left) + iconAlignmentMargin
    }

    /**
     * TODO(b/235886078): workaround needed because of this bug Icons are 10% larger on XML than
     *   their visual size, so remove that extra space to get some dimensions correct.
     *
     * When this bug is resolved this method will no longer be needed and we would be able to
     * replace all instances where this method is called with iconSizePx.
     */
    private fun getIconVisibleSizePx(iconSizePx: Int): Int {
        return Math.round(IconNormalizer.ICON_VISIBLE_AREA_FACTOR * iconSizePx)
    }

    private val additionalQsbSpace: Int
        get() =
            if (hotseatProfile.isQsbInline) (hotseatProfile.qsbWidth + hotseatProfile.borderSpace)
            else 0

    /** Calculate how much space the hotseat needs to be shown completely */
    private val hotseatRequiredWidth: Int
        get() = hotseatProfile.run {
            val additionalQsbSpace = additionalQsbSpace
            return (workspaceProfile.iconSizePx * numShownIcons +
                borderSpace * (numShownIcons - (if (areNavButtonsInline) 0 else 1)) +
                additionalQsbSpace)
        }

    /** Returns the number of pixels the QSB is translated from the bottom of the screen. */
    val qsbOffsetY: Int
        get() = hotseatProfile.run {
            if (isQsbInline) {
                (hotseatBarBottomPadding - ((qsbHeight - cellHeightPx) / 2))
            } else if (deviceProperties.taskbarConfiguration.isTaskbarPresent) { // QSB on top
                (barSizePx - qsbHeight + qsbShadowHeight)
            } else {
                barBottomSpacePx - qsbShadowHeight
            }
        }

    /** Returns the number of pixels the hotseat is translated from the bottom of the screen. */
    private val hotseatBarBottomPadding: Int
        get() = hotseatProfile.run {
            // QSB on top or inline
            if (deviceProperties.taskbarConfiguration.isTaskbarPresent || isQsbInline) {
                (barBottomSpacePx - (abs((cellHeightPx - workspaceProfile.iconSizePx)) / 2))
            } else {
                barSizePx - cellHeightPx
            }
        }

    /**
     * Returns the number of pixels the hotseat icons or QSB vertical center is translated from the
     * bottom of the screen.
     */
    val bubbleBarVerticalCenterForHome: Int
        get() = hotseatProfile.run {
            if (shouldAlignBubbleBarWithHotseat()) {
                ((barSizePx -
                    (if (isQsbInline) 0 else qsbVisualHeight) -
                    qsbSpace -
                    (cellHeightPx / 2)) + ((cellHeightPx - workspaceProfile.iconSizePx) / 2))
            } else {
                barSizePx - (qsbVisualHeight / 2)
            }
        }

    /** Returns whether bubble bar should be aligned with the hotseat. */
    fun shouldAlignBubbleBarWithQSB(): Boolean = !shouldAlignBubbleBarWithHotseat()

    /** Returns whether bubble bar should be aligned with the hotseat. */
    fun shouldAlignBubbleBarWithHotseat(): Boolean =
        hotseatProfile.isQsbInline || deviceProperties.deviceConfiguration.isGestureMode

    /** Returns the number of pixels the taskbar is translated from the bottom of the screen. */
    val taskbarOffsetY: Int
        get() {
            val taskbarIconBottomSpace = (taskbarProfile.height - workspaceProfile.iconSizePx) / 2
            val launcherIconBottomSpace =
                min(
                    ((hotseatProfile.cellHeightPx - workspaceProfile.iconSizePx) / 2),
                    workspaceProfile.gridVisualizationPaddingY,
                )
            // Taskbar Icon Alignment Animation is On
            // We need this for taskbar icons to softly land on hotseat icons.
            if (taskbarProfile.isTransientTaskbar && !Flags.enableRecentsInTaskbar()) {
                return hotseatBarBottomPadding + launcherIconBottomSpace - taskbarIconBottomSpace
            } else {
                // when icon alignment animation is not on, we only use taskbar activity device
                // profile, so we need to add the hot seat bottom padding + half of the hot seat
                // cell item and subtract half of nav button container height for it to center.
                val hotSeatIconHalf = hotseatProfile.cellHeightPx / 2
                val navButtonContainerHalf = taskbarProfile.height / 2
                return hotseatProfile.barBottomSpacePx + hotSeatIconHalf - navButtonContainerHalf
            }
        }

    /** Returns the number of pixels required below OverviewActions. */
    val overviewActionsClaimedSpaceBelow: Int
        get() =
            if (deviceProperties.taskbarConfiguration.isTaskbarPresent)
                taskbarProfile.transientTaskbarClaimedSpace
            else deviceProperties.insets.bottom

    /** Gets the space that the overview actions will take, including bottom margin. */
    val overviewActionsClaimedSpace: Int
        get() {
            val overviewActionsSpace =
                if (deviceProperties.isLargeScreen) 0
                else (overviewProfile.actionsTopMarginPx + overviewProfile.actionsHeight)
            return overviewActionsSpace + overviewActionsClaimedSpaceBelow
        }

    /**
     * Takes the View and return the scales of width and height depending on the DeviceProfile
     * specifications
     *
     * @param itemInfo The tag of the widget view
     * @return A PointF instance with the x set to be the scale of width, and y being the scale of
     *   height
     */
    fun getAppWidgetScale(itemInfo: ItemInfo?): PointF =
        viewScaleProvider.getScaleFromItemInfo(itemInfo)

    /** @return the bounds for which the open folders should be contained within */
    val absoluteOpenFolderBounds: Rect
        get() {
            if (isVerticalBarLayout) {
                // Folders should only appear right of the drop target bar and left of the hotseat
                return Rect(
                    (deviceProperties.insets.left +
                        dropTargetProfile.barSizePx +
                        workspaceProfile.edgeMarginPx),
                    deviceProperties.insets.top,
                    ((deviceProperties.insets.left + deviceProperties.availableWidthPx) -
                        hotseatProfile.barSizePx -
                        workspaceProfile.edgeMarginPx),
                    deviceProperties.insets.top + deviceProperties.availableHeightPx,
                )
            } else {
                // Folders should only appear below the drop target bar and above the hotseat
                val hotseatTop =
                    if (deviceProperties.taskbarConfiguration.isTaskbarPresent)
                        taskbarProfile.height
                    else hotseatProfile.barSizePx
                return Rect(
                    deviceProperties.insets.left + workspaceProfile.edgeMarginPx,
                    (deviceProperties.insets.top +
                        dropTargetProfile.barSizePx +
                        workspaceProfile.edgeMarginPx),
                    deviceProperties.insets.left + deviceProperties.availableWidthPx -
                        workspaceProfile.edgeMarginPx,
                    ((deviceProperties.insets.top + deviceProperties.availableHeightPx) -
                        hotseatTop -
                        workspaceProfile.workspacePageIndicatorHeight -
                        workspaceProfile.edgeMarginPx),
                )
            }
        }

    /**
     * When `true`, the device is in landscape mode and the hotseat is on the right column. When
     * `false`, either device is in portrait mode or the device is in landscape mode and the hotseat
     * is on the bottom row.
     */
    val isVerticalBarLayout: Boolean
        get() = deviceProperties.isVerticalBarLayout

    val isSeascape: Boolean
        get() = deviceProperties.isSeascape(inv)

    fun shouldFadeAdjacentWorkspaceScreens(): Boolean = isVerticalBarLayout

    fun getCellContentHeight(@ContainerType containerType: Int): Int {
        return when (containerType) {
            CellLayout.WORKSPACE -> workspaceProfile.cellHeightPx
            CellLayout.FOLDER -> folderProfile.cellHeightPx
            CellLayout
                .HOTSEAT -> // The hotseat is the only container where the cell height is going to
                // be
                // different from the content within that cell.
                workspaceProfile.iconSizePx

            else -> // ??
            0
        }
    }

    /** Dumps various DeviceProfile variables to the specified writer. */
    fun dump(context: Context, prefix: String, writer: PrintWriter) {
        val printer = PrettyPrinter(writer, prefix)
        printer.printDataObject("DeviceProfile", this)
    }

    /** Returns a reduced representation of this DeviceProfile. */
    fun toSmallString(): String {
        return ("isTablet:" +
            deviceProperties.isLargeScreen +
            ", " +
            "mDeviceProperties.isMultiDisplay():" +
            deviceProperties.deviceConfiguration.isMultiDisplay +
            ", " +
            "widthPx:" +
            deviceProperties.widthPx +
            ", " +
            "heightPx:" +
            deviceProperties.heightPx +
            ", " +
            "insets:" +
            deviceProperties.insets +
            ", " +
            "rotationHint:" +
            deviceProperties.rotationHint)
    }

    /** Returns hotseat translation X for the bubble bar position. */
    fun getHotseatTranslationXForNavBar(context: Context, isBubblesOnLeft: Boolean): Int {
        if (shouldAdjustHotseatOnNavBarLocationUpdate(context)) {
            val isRtl = Utilities.isRtl(context.resources)
            return if (isBubblesOnLeft) {
                if (isRtl) -hotseatProfile.navButtonsLayoutWidthPx else 0
            } else {
                if (isRtl) 0 else hotseatProfile.navButtonsLayoutWidthPx
            }
        } else {
            return 0
        }
    }

    /**
     * Callback when a component changes the DeviceProfile associated with it, as a result of
     * configuration change
     */
    fun interface OnDeviceProfileChangeListener {
        /**
         * Called when the device profile is reassigned. Note that for layout and measurements, it
         * is sufficient to listen for inset changes. Use this callback when you need to perform a
         * one time operation.
         */
        fun onDeviceProfileChanged(dp: DeviceProfile)
    }

    /** Handler that deals with ItemInfo of the views for the DeviceProfile */
    fun interface ViewScaleProvider {
        /**
         * Get the scales from the view
         *
         * @param itemInfo The tag of the widget view
         * @return PointF instance containing the scale information, or null if using the default
         *   app widget scale of this device profile.
         */
        fun getScaleFromItemInfo(itemInfo: ItemInfo?): PointF
    }

    companion object {

        val DEFAULT_SCALE: PointF = PointF(1.0f, 1.0f)

        @JvmStatic
        fun calculateCellWidth(width: Int, borderSpacing: Int, countX: Int): Int =
            (width - ((countX - 1) * borderSpacing)) / countX

        @JvmStatic
        fun calculateCellHeight(height: Int, borderSpacing: Int, countY: Int): Int =
            (height - ((countY - 1) * borderSpacing)) / countY

        /**
         * Returns whether Taskbar and Hotseat should adjust horizontally on bubble bar location
         * update.
         */
        @JvmStatic
        fun shouldAdjustHotseatOnNavBarLocationUpdate(context: Context): Boolean =
            !getNavigationMode(context).hasGestures
    }
}
