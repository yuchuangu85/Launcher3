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

package com.android.launcher3.backuprestore

import android.appwidget.AppWidgetHost
import com.android.launcher3.LauncherSettings
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.provider.IRestoreDbTaskWriteDao
import com.android.launcher3.provider.RestoreStateManager
import javax.inject.Inject
import javax.inject.Provider

class NoOpRestoreAppWidgetIds
@Inject
constructor(
    private val restoreEventLogger: LauncherRestoreEventLogger,
    private val restoreStateManager: RestoreStateManager,
    private val appWidgetHostProvider: Provider<AppWidgetHost>,
) : RestoreAppWidgetIds {

    override fun restore(
        controller: ModelDbController,
        restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
    ) {
        FileLog.e(TAG, "Skipping widget ID remap as widgets not supported")
        appWidgetHostProvider.get().deleteHost()
        restoreEventLogger.logFavoritesItemsRestoreFailed(
            favoritesId = LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
            count = restoreStateManager.getOldAppWidgetIds().size,
            error = LauncherRestoreEventLogger.RestoreError.WIDGETS_DISABLED,
            user = android.os.Process.myUserHandle(),
        )
        restoreStateManager.removeAppWidgetIdMapping()
    }

    companion object {
        private const val TAG = "RestoreAppWidgetIds"
    }
}
