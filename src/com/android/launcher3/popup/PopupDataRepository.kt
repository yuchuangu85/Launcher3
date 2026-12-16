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
import com.android.launcher3.R
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.data.ItemInfo
import javax.inject.Inject
import javax.inject.Named

class PopupDataRepository
@Inject
constructor(
    @Named(POPUP_DATA_MAPPER) val mappers: Set<@JvmSuppressWildcards PopupDataMapper>,
    @ApplicationContext private val context: Context,
) {

    /**
     * Retrieves the popup data for a specific [ItemInfo].
     *
     * @param itemInfo The item to retrieve popup data for.
     * @return the list of [PopupData] if available, or null if the item type is not supported.
     */
    fun getAllSupportedPopupActions(itemInfo: ItemInfo): List<PopupData>? =
        mappers
            .mapNotNull { it.getPopupDataByItemInfo(itemInfo) }
            .flatten()
            .ifEmpty { null }
            ?.sortByType()

    private fun List<PopupData>.sortByType(): List<PopupData> {
        val order = context.resources.getStringArray(R.array.sorted_popup_types)
        return sortedBy { if (it.type.isEmpty()) null else order.indexOf(it.type) }
    }

    companion object {
        const val POPUP_DATA_MAPPER = "POPUP_DATA_MAPPER"
        const val ICON_POPUP_DATA_MAPPER = "ICON_POPUP_DATA_MAPPER"
    }
}
