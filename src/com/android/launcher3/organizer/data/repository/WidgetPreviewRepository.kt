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

package com.android.launcher3.organizer.data.repository

import com.android.launcher3.widget.DatabaseWidgetPreviewLoader
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widgetpicker.shared.model.WidgetId

interface WidgetPreviewRepository {

    /** Obtain the [WidgetPreviewInfo] for a given WidgetId. */
    suspend fun getWidgetPreviewInfo(id: WidgetId): DatabaseWidgetPreviewLoader.WidgetPreviewInfo?

    /** Return a list of the available widgets that can be shown as a Preview. */
    suspend fun getAvailableWidgets(): List<LauncherAppWidgetProviderInfo>
}
