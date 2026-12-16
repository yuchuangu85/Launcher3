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
package com.android.launcher3.workspacefunctions.testing

import android.content.ComponentName
import android.content.Context
import com.android.launcher3.util.WidgetUtils
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo

object FakeLauncherAppWidgetProviderInfo {
    fun create(
        context: Context,
        component: ComponentName = ComponentName("com.pkg", "com.pkg.Widget"),
        spanXValue: Int = 2,
        spanYValue: Int = 2,
    ): LauncherAppWidgetProviderInfo {
        val info = WidgetUtils.createAppWidgetProviderInfo(component)
        val launcherInfo = LauncherAppWidgetProviderInfo.fromProviderInfo(context, info)
        launcherInfo.spanX = spanXValue
        launcherInfo.spanY = spanYValue
        return launcherInfo
    }
}
