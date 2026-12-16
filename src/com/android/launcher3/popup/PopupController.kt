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

package com.android.launcher3.popup

import android.view.View
import com.android.launcher3.Flags
import com.android.launcher3.LauncherModel
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemFactory
import com.android.launcher3.util.ShortcutUtil
import com.android.launcher3.views.ActivityContext

/**
 * Controller interface for popups. It handles actions for the popups such as showing and dismissing
 * popups.
 */
interface PopupController {
    /**
     * Shows the popup when called.
     *
     * @return Popup which handles drag related actions due to showing the popup.
     */
    fun show(view: View): Popup?

    /** Dismisses the popup when called. */
    fun dismiss() {}

    /** Factory for making a popup controller. */
    companion object PopupControllerFactory {

        /** Creates a popup controller */
        fun createPopupController(activityContext: ActivityContext): PopupController =
            if (shouldUseInjectablePopupController())
                activityContext.activityComponent.popupController
            else
                PopupControllerForExtraHomeScreenItems(
                    activityContext.activityComponent.popupDataRepository,
                    activityContext.dragController,
                )

        /** Creates a popup controller for app icons */
        fun createPopupControllerForAppIcons(activityContext: ActivityContext): PopupController =
            if (shouldUseInjectablePopupController())
                activityContext.activityComponent.popupController
            else PopupControllerForAppIcon()

        @JvmStatic
        fun shouldUseInjectablePopupController() =
            Flags.injectablePopupController() &&
                Flags.expandableLongPressMenu() &&
                LauncherModel.useModelRepositoryBinding()

        /** Converts the provided view tag into an [ItemInfo] for dragging */
        @JvmStatic
        fun ActivityContext.getItemInfoForDragFromViewTag(tag: Any?): ItemInfo? =
            when {
                tag is ItemInfo && ShortcutUtil.supportsShortcuts(tag) -> tag
                tag is WorkspaceItemFactory -> tag.makeWorkspaceItem(asContext())
                // Prioritize WorkspaceItemFactory over items which do not support shortcuts
                tag is ItemInfo -> tag
                else -> null
            }
    }
}
