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

package com.android.launcher3.popup

import android.content.Context
import android.content.Intent
import android.util.Log
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.R
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.SystemShortcut.TaskbarBubbleActivityStarter
import com.android.launcher3.views.ActivityContext
import com.android.wm.shell.shared.bubbles.BubbleFeatureConfigImpl
import com.android.wm.shell.shared.bubbles.logging.EntryPoint
import com.android.wm.shell.shared.desktopmode.DesktopState
import javax.inject.Inject

private const val TAG = "BubblePopupDataMapper"

class BubblePopupDataMapper
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val activity: ActivityContext,
    private val desktopState: DesktopState,
) : PopupDataMapper {

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {

        if (!BubbleFeatureConfigImpl(context, desktopState).areAppBubblesSupported()) return null
        if (
            (itemInfo.itemType != ITEM_TYPE_DEEP_SHORTCUT) &&
                (itemInfo.itemType != ITEM_TYPE_APPLICATION) &&
                (itemInfo !is WorkspaceItemInfo)
        ) {
            return null
        }

        if (itemInfo is ItemInfoWithIcon) {
            // Don't show bubble shortcut if the item is non-resizeable but not supported.
            if (itemInfo.isNonResizeable) {
                val isSmallScreen = activity.deviceProfile.deviceProperties.isPhone
                if (!systemSupportsNonResizableMultiWindow(isSmallScreen)) return null
            }
            // Don't show the bubble shortcut if the app is archived
            if (itemInfo.isArchived) return null
        }

        val starter = activity as? SystemShortcut.BubbleActivityStarter ?: return null

        val isInTaskbar = activity is TaskbarBubbleActivityStarter
        val entryPoint =
            when {
                itemInfo.isInAllApps -> EntryPoint.ALL_APPS_ICON_MENU
                itemInfo.isInHotseat && isInTaskbar -> EntryPoint.TASKBAR_ICON_MENU
                itemInfo.isInHotseat -> EntryPoint.HOTSEAT_ICON_MENU
                else -> EntryPoint.LAUNCHER_ICON_MENU
            }

        return listOf(
            PopupData(
                iconResId = R.drawable.ic_bubble_button,
                labelResId = R.string.bubble,
                category = PopupCategory.SYSTEM_SHORTCUT,
                type = "bubble",
                popupAction = { _, _, _ ->
                    // TODO: handle GroupTask (single) items so that recent items in taskbar work
                    if (itemInfo is WorkspaceItemInfo) {
                        val shortcutInfo = itemInfo.deepShortcutInfo
                        if (shortcutInfo != null) {
                            starter.showShortcutBubble(shortcutInfo, entryPoint)
                            return@PopupData
                        }
                    }

                    // If we're here check for an intent
                    val intent = itemInfo.intent
                    if (intent != null) {
                        val copyIntent = Intent(intent)
                        if (copyIntent.getPackage() == null) {
                            copyIntent.setPackage(itemInfo.targetPackage)
                        }
                        starter.showAppBubble(copyIntent, itemInfo.user, entryPoint)
                    } else Log.w(TAG, "unable to bubble, no intent: $itemInfo")
                },
            )
        )
    }

    /**
     * Checks if the system framework policy supports multi-window for non-resizable activities. The
     * support is defined by a device specific config and can be conditional on screen size.
     *
     * @param isSmallScreen true if the current device display is considered a small screen.
     * @return true if non-resizable activities are allowed in multi-window, false otherwise.
     */
    private fun systemSupportsNonResizableMultiWindow(isSmallScreen: Boolean): Boolean =
        when (
            context.resources.getInteger(
                com.android.internal.R.integer.config_supportsNonResizableMultiWindow
            )
        ) {
            -1 -> false
            0 -> !isSmallScreen
            1 -> true
            else -> false
        }
}
