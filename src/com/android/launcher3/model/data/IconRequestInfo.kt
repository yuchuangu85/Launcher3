/*
 * Copyright (C) 2021 The Android Open Source Project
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
package com.android.launcher3.model.data

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.graphics.BitmapFactory
import android.util.Log
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.LauncherIcons.Companion.obtain
import com.android.launcher3.icons.cache.CacheLookupFlag

/**
 * Class representing one request for an icon to be queried in a sql database.
 *
 * @param [itemInfo] subclass whose title and icon can be loaded and filled by an sql query.
 */
data class IconRequestInfo<T : ItemInfoWithIcon>
@JvmOverloads
constructor(
    val itemInfo: T,
    val launcherActivityInfo: LauncherActivityInfo?,
    val iconBlob: ByteArray? = null,
    val isBlobFullBleed: Boolean = false,
    val lookupFlag: CacheLookupFlag,
) {

    /**
     * Loads this request's item info's title and icon from given iconBlob from Launcher.db.
     * Generally used for restoring Promise Icons and pre-archived icons from backup. This method
     * should only be used on [IconRequestInfo] for [WorkspaceItemInfo] or [AppInfo].
     */
    fun loadIconFromDbBlob(context: Context): Boolean {
        check(itemInfo is WorkspaceItemInfo || itemInfo is AppInfo) {
            "loadIconFromDb should only be used for either WorkspaceItemInfo or AppInfo: $itemInfo"
        }

        obtain(context).use { li ->
            val bitmap = parseIconBlob(li)
            val info: ItemInfoWithIcon = itemInfo
            if (bitmap == null) {
                Log.d(
                    TAG,
                    "loadIconFromDb: icon blob null, returning. Component=${info.targetComponent}",
                )
                return false
            }
            info.bitmap = bitmap
            return true
        }
    }

    /** Tries to parse the icon from blob, or null on failure */
    fun parseIconBlob(iconFactory: BaseIconFactory): BitmapInfo? =
        runCatching {
                iconBlob?.let {
                    iconFactory.createIconBitmap(
                        BitmapFactory.decodeByteArray(
                            iconBlob,
                            0,
                            iconBlob.size,
                        ), /* isFullBleed **/
                        isBlobFullBleed,
                    )
                }
            }
            .getOrElse {
                Log.e(TAG, "Failed to decode byte array for info $itemInfo", it)
                null
            }

    fun <K : ItemInfoWithIcon> dedupeIconBlob(
        others: List<IconRequestInfo<K>>
    ): IconRequestInfo<T> =
        others
            .find { it.itemInfo.targetComponent == itemInfo.targetComponent && it.iconBlob != null }
            ?.let {
                Log.d(
                    TAG,
                    "dedupeIconBlob found existing icon blob for ${itemInfo.targetComponent}",
                )
                copy(iconBlob = it.iconBlob, isBlobFullBleed = it.isBlobFullBleed)
            } ?: this

    companion object {
        private const val TAG = "IconRequestInfo"
    }
}
