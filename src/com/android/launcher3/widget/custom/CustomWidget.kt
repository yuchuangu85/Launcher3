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

package com.android.launcher3.widget.custom

import android.appwidget.AppWidgetHostView
import android.content.Context
import android.graphics.Bitmap
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo

/** Interface defining a custom widget that can be added to Launcher's workspace */
interface CustomWidget {

    val id: String

    /** Updates the [info] to represents the widget's configuration */
    fun updateWidgetInfo(context: Context, info: LauncherAppWidgetProviderInfo)

    /** Creates a view for the provided [context] */
    fun createView(context: Context, info: LauncherAppWidgetProviderInfo): AppWidgetHostView

    /** Optionally renders a custom preview bitmap for the widget picker. */
    fun createPreviewBitmap(
        context: Context,
        info: LauncherAppWidgetProviderInfo,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap? = null
}
