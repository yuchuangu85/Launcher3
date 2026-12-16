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

import android.content.Context
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.concurrent.annotations.LightweightBackgroundContext
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.WidgetItem
import com.android.launcher3.model.WidgetsModel
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.widget.DatabaseWidgetPreviewLoader
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.util.WidgetSizes
import com.android.launcher3.widgetpicker.shared.model.WidgetId
import javax.inject.Inject
import javax.inject.Provider
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

class WidgetPreviewRepositoryImp
@Inject
constructor(
    @param:ApplicationContext private val appContext: Context,
    val idp: InvariantDeviceProfile,
    private val databaseWidgetPreviewLoader: DatabaseWidgetPreviewLoader,
    widgetsModelProvider: Provider<WidgetsModel>,
    // TODO(b/497048491): Make sure to use the correct background executor and context
    @LightweightBackgroundContext(priority = UI)
    private val lightweightBackgroundContext: CoroutineContext,
) : WidgetPreviewRepository {

    private val _widgetsModel = widgetsModelProvider.get()

    val widgetsByComponentKey = MutableStateFlow<Map<ComponentKey, WidgetItem>>(emptyMap())

    init {
        // Populate the _widgetsModel
        MODEL_EXECUTOR.execute {
            _widgetsModel.update(/* packageUser= */ null)
            widgetsByComponentKey.update { _widgetsModel.widgetsByComponentKey }
        }
    }

    override suspend fun getAvailableWidgets(): List<LauncherAppWidgetProviderInfo> {
        val widgetsMap = widgetsByComponentKey.filter { it.isNotEmpty() }.first()
        return widgetsMap.values.mapNotNull { it.widgetInfo }
    }

    override suspend fun getWidgetPreviewInfo(
        id: WidgetId
    ): DatabaseWidgetPreviewLoader.WidgetPreviewInfo? {
        val deviceProfile = idp.getDeviceProfile(appContext)
        val componentKey = ComponentKey(id.componentName, id.userHandle)
        val widgetsMap = widgetsByComponentKey.filter { it.isNotEmpty() }.first()
        val widgetItem = widgetsMap[componentKey] ?: return null
        val previewSizePx = WidgetSizes.getWidgetItemSizePx(appContext, deviceProfile, widgetItem)
        return withContext(lightweightBackgroundContext) {
            databaseWidgetPreviewLoader.generatePreviewInfoBg(
                widgetItem,
                previewSizePx.width,
                previewSizePx.height,
            )
        }
    }
}
