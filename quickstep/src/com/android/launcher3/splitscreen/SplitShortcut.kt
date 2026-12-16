/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.launcher3.splitscreen

import android.content.Intent
import android.view.View
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.PopupCategory
import com.android.launcher3.popup.PopupData
import com.android.launcher3.popup.PopupDataMapper
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.util.SplitConfigurationOptions
import com.android.launcher3.util.SplitConfigurationOptions.SplitSelectSource
import com.android.launcher3.views.ActivityContext
import javax.inject.Inject

/** Shortcut to allow starting split. */
class SplitShortcut @Inject constructor(private val activity: ActivityContext) : PopupDataMapper {

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {
        val parsedInfo = resolveParsedItemInfo(itemInfo) ?: return null
        val position = activity.supportedSplitPosition ?: return null

        return listOf(
            PopupData(
                iconResId = position.iconResId,
                labelResId = position.textResId,
                category = PopupCategory.SYSTEM_SHORTCUT,
                type = "split_screen",
                popupAction = { _, _, view ->
                    activity.startSplitSelection(
                        SplitSelectSource(
                            view,
                            parsedInfo.iconProvider.newIcon(activity.asContext()),
                            parsedInfo.intent,
                            position,
                            itemInfo,
                            SplitConfigurationOptions.getLogEventForPosition(position.stagePosition),
                        )
                    )
                },
            )
        )
    }

    private data class ParsedItemInfo(val intent: Intent, val iconProvider: ItemInfoWithIcon)

    companion object {

        private fun resolveParsedItemInfo(itemInfo: ItemInfo): ParsedItemInfo? =
            when (itemInfo) {
                is WorkspaceItemInfo -> ParsedItemInfo(itemInfo.intent, itemInfo)
                is com.android.launcher3.model.data.AppInfo ->
                    ParsedItemInfo(itemInfo.intent, itemInfo)
                else -> null
            }

        @JvmField
        val SHORTCUT_FACTORY: SystemShortcut.Factory<ActivityContext> =
            SystemShortcut.Factory { activity, item, view ->
                val parsedInfo = resolveParsedItemInfo(item) ?: return@Factory null
                val position = activity.supportedSplitPosition ?: return@Factory null
                object :
                    SystemShortcut<ActivityContext>(
                        position.iconResId,
                        position.textResId,
                        activity,
                        item,
                        view,
                    ) {

                    override fun onClick(v: View?) {
                        activity.startSplitSelection(
                            SplitSelectSource(
                                mOriginalView,
                                parsedInfo.iconProvider.newIcon(activity.asContext()),
                                parsedInfo.intent,
                                position,
                                mItemInfo,
                                SplitConfigurationOptions.getLogEventForPosition(
                                    position.stagePosition
                                ),
                            )
                        )
                    }
                }
            }

        @JvmStatic
        fun <T : ActivityContext> getShortcutFactory(): SystemShortcut.Factory<T> =
            SHORTCUT_FACTORY as SystemShortcut.Factory<T>
    }
}
