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

package com.android.launcher3.dragndrop

import android.appwidget.AppWidgetHostView
import android.view.View
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo

/** Class to represent parameters for a resize operation */
data class ResizeParams(@JvmField val minSpanX: Int, @JvmField val minSpanY: Int) {

    companion object {

        @JvmField val DEFAULT = ResizeParams(1, 1)

        /** Returns the [ResizeParams] for the provided view */
        @JvmStatic
        fun forView(view: View?): ResizeParams {
            if (view is AppWidgetHostView) {
                val info = view.getAppWidgetInfo()
                if (info != null) {
                    val launcherInfo =
                        LauncherAppWidgetProviderInfo.fromProviderInfo(view.getContext(), info)
                    return ResizeParams(launcherInfo.minSpanX, launcherInfo.minSpanY)
                }
            }
            return forItemInfo(view?.tag as? ItemInfo)
        }

        @JvmStatic
        fun forItemInfo(info: ItemInfo?): ResizeParams =
            if (info == null) DEFAULT else ResizeParams(info.spanX, info.spanY)
    }
}
