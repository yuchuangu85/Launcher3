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

package com.android.launcher3

object OverviewFlags {

    @JvmStatic fun enableOverviewPagination() = Flags.enableOverviewPagination()

    @JvmStatic fun enablePredictiveBackInOverview() = Flags.enablePredictiveBackInOverview()

    @JvmStatic
    fun enableSimultaneousOverviewTriggerOnExtendedDesktop() =
        Flags.enableSimultaneousOverviewTriggerOnExtendedDesktop()

    @JvmStatic
    fun enableOverviewDesktopTileWallpaperBackground() =
        Flags.enableOverviewDesktopTileWallpaperBackground()

    @JvmStatic fun enableLaterIsLockedCheck() = Flags.enableLaterIsLockedCheck()

    @JvmStatic fun enableOverviewSelectTextView() = Flags.enableOverviewSelectTextView()

    @JvmStatic fun enableTasksDragAndDropInOverview() = Flags.enableTasksDragAndDropInOverview()

    @JvmStatic fun enableRecentsWindowBlur() = Flags.enableRecentsWindowBlur()

    @JvmStatic fun enableLauncherOverviewInWindow() = Flags.enableLauncherOverviewInWindow()

    @JvmStatic fun enableFallbackOverviewInWindow() = Flags.enableFallbackOverviewInWindow()

    @JvmStatic fun delayHandoffRecentsTargets() = Flags.delayHandoffRecentsTargets()

    @JvmStatic fun rejectOverviewToHomeGesture() = Flags.rejectOverviewToHomeGesture()

    @JvmStatic fun enableRecentsTransitionTuning() = Flags.enableRecentsTransitionTuning()

    @JvmStatic
    fun enableDismissWidgetPickerAsSystemDialog() = Flags.dismissWidgetPickerAsSystemDialog()

    @JvmStatic
    fun finishSyntheticTransitionInOverview() = Flags.finishSyntheticTransitionInOverview()

    @JvmStatic fun enableHomeAsDefaultDeskForRecents() = Flags.enableHomeAsDefaultDeskForRecents()

    @JvmStatic
    fun skipRecentsResetForStateAnimationCancel() = Flags.skipRecentsResetForStateAnimationCancel()

    @JvmStatic fun enableEnforceMainThreadRecents() = Flags.enableEnforceMainThreadRecents()

    @JvmStatic fun enableDesktopFourFingerQuickSwitch() = Flags.enableDesktopFourFingerQuickSwitch()

    @JvmStatic
    fun reparentOverviewOverlayOnHomeTaskOverlay() =
        Flags.reparentOverviewOverlayOnHomeTaskOverlay()

    @JvmStatic
    fun enableWorkspaceAnimationForOverviewTransitionFromDesk() =
        Flags.enableWorkspaceAnimationForOverviewTransitionFromDesk()

    @JvmStatic fun useTaskbarUiStateForTaskDimension() = Flags.useTaskbarUiStateForTaskDimension()

    @JvmStatic fun allowFloatingTasksInRecentsWindow() = Flags.allowFloatingTasksInRecentsWindow()
}
