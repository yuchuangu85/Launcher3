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
package com.android.launcher3.deviceprofile.parser

import androidx.annotation.XmlRes
import com.android.launcher3.R
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.COUNT_SIZES
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.INDEX_DEFAULT
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.INDEX_LANDSCAPE
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.INDEX_TWO_PANEL_LANDSCAPE
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap.INDEX_TWO_PANEL_PORTRAIT
import com.android.launcher3.testing.shared.ResourceUtils.INVALID_RESOURCE_HANDLE

/** Class to expose properties required for external displays to [DeviceProfile] */
data class DisplayOptionSpec(
    @JvmField val typeIndex: Int,
    @JvmField val numShownHotseatIcons: Int,
    @JvmField val numAllAppsColumns: Int,
    @XmlRes @JvmField val hotseatSpecsId: Int,
    @XmlRes @JvmField val workspaceCellSpecsId: Int,
    @XmlRes @JvmField val workspaceSpecsId: Int,
    @XmlRes @JvmField val allAppsSpecsId: Int,
    @XmlRes @JvmField val folderSpecsId: Int,
    @XmlRes @JvmField val allAppsCellSpecsId: Int,
    val taskbarAlignmentMap: BooleanArray,
) {
    @JvmField val startAlignTaskbar: Boolean = taskbarAlignmentMap[typeIndex]

    @JvmOverloads
    fun mapTypeIndex(isLandscape: Boolean, isTwoPanels: Boolean = false) =
        copy(
            typeIndex =
                when {
                    isTwoPanels && isLandscape -> INDEX_TWO_PANEL_LANDSCAPE
                    isTwoPanels && !isLandscape -> INDEX_TWO_PANEL_PORTRAIT
                    !isTwoPanels && isLandscape -> INDEX_LANDSCAPE
                    else -> INDEX_DEFAULT
                }
        )

    fun ensureValid() =
        copy(
            hotseatSpecsId = hotseatSpecsId.ifInvalid(R.xml.spec_fallback_hotseat),
            workspaceCellSpecsId =
                workspaceCellSpecsId.ifInvalid(R.xml.spec_fallback_workspace_cell),
            workspaceSpecsId = workspaceSpecsId.ifInvalid(R.xml.spec_fallback_workspace),
            allAppsSpecsId = allAppsSpecsId.ifInvalid(R.xml.spec_fallback_all_apps),
            folderSpecsId = folderSpecsId.ifInvalid(R.xml.spec_fallback_folder),
            allAppsCellSpecsId = allAppsCellSpecsId.ifInvalid(R.xml.spec_fallback_all_apps_cell),
        )

    companion object {

        private fun Int.ifInvalid(@XmlRes resId: Int) =
            if (this == INVALID_RESOURCE_HANDLE) resId else this

        @JvmField
        val DEFAULT_SPEC =
            DisplayOptionSpec(
                    typeIndex = INDEX_DEFAULT,
                    numShownHotseatIcons = 4,
                    numAllAppsColumns = 4,
                    hotseatSpecsId = INVALID_RESOURCE_HANDLE,
                    workspaceCellSpecsId = INVALID_RESOURCE_HANDLE,
                    workspaceSpecsId = INVALID_RESOURCE_HANDLE,
                    allAppsSpecsId = INVALID_RESOURCE_HANDLE,
                    folderSpecsId = INVALID_RESOURCE_HANDLE,
                    allAppsCellSpecsId = INVALID_RESOURCE_HANDLE,
                    taskbarAlignmentMap = BooleanArray(COUNT_SIZES),
                )
                .ensureValid()
    }
}
