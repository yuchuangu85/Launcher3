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
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Process
import androidx.annotation.WorkerThread
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherSettings
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.LoaderTask
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.pm.UserCache
import com.android.launcher3.provider.IRestoreDbTaskWriteDao
import com.android.launcher3.provider.RestoreStateManager
import javax.inject.Inject

class RestoreAppWidgetIdsImpl
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val restoreStateManager: RestoreStateManager,
    private val restoreEventLogger: LauncherRestoreEventLogger,
    private val appWidgetHost: AppWidgetHost,
) : RestoreAppWidgetIds {

    override fun restore(
        controller: ModelDbController,
        restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
    ) {
        if (restoreStateManager.hasPendingAppWidgetIdMapping()) {
            restoreAppWidgetIds(
                controller,
                restoreDbTaskWriteDao,
                restoreStateManager.getOldAppWidgetIds(),
                restoreStateManager.getAppWidgetIds(),
            )
        } else {
            FileLog.d(TAG, "Did not receive new app widget id map during Launcher restore")
        }

        restoreStateManager.removeAppWidgetIdMapping()
    }

    /** Updates the app widgets whose id has changed during the restore process. */
    @WorkerThread
    private fun restoreAppWidgetIds(
        controller: ModelDbController,
        restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
        oldWidgetIds: IntArray,
        newWidgetIds: IntArray,
    ) {
        if (!restoreStateManager.isPending()) {
            // Someone has already gone through our DB once, probably LoaderTask. Skip any further
            // modifications of the DB.
            FileLog.e(TAG, "Skipping widget ID remap as DB already in use")
            for (widgetId in newWidgetIds) {
                FileLog.d(TAG, "Deleting widgetId: $widgetId")
                appWidgetHost.deleteAppWidgetId(widgetId)
            }
            return
        }

        val widgets = AppWidgetManager.getInstance(context)
        FileLog.d(
            TAG,
            "restoreAppWidgetIds: oldWidgetIds=[${oldWidgetIds.joinToString()}], newWidgetIds=[${newWidgetIds.joinToString()}]",
        )

        // b/135926478: Work profile widget restore is broken in platform. This forces us to
        // recreate the widget during loading with the correct host provider.
        val mainProfileId =
            UserCache.INSTANCE[context].getSerialNumberForUser(Process.myUserHandle())

        for (i in oldWidgetIds.indices) {
            FileLog.i(TAG, "migrating appWidgetId: ${oldWidgetIds[i]} => ${newWidgetIds[i]}")

            val provider = widgets.getAppWidgetInfo(newWidgetIds[i])
            val state =
                if (LoaderTask.isValidProvider(provider)) {
                    // This will ensure that we show 'Click to setup' UI if required.
                    LauncherAppWidgetInfo.FLAG_UI_NOT_READY
                } else {
                    LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY
                }

            val controllerProfileId = controller.getSerialNumberForUser(Process.myUserHandle())
            val oldWidgetId = oldWidgetIds[i].toString()
            FileLog.d(
                TAG,
                "restoreAppWidgetIds: querying profile id=$mainProfileId with controller profile ID=$controllerProfileId",
            )
            val wasUpdated =
                restoreDbTaskWriteDao.updateAppWidgetId(
                    oldWidgetId = oldWidgetIds[i],
                    newWidgetId = newWidgetIds[i],
                    newRestoreState = state,
                    profileId = mainProfileId,
                )
            if (!wasUpdated) {
                // TODO(b/234700507): Remove the logs after the bug is fixed
                FileLog.e(
                    TAG,
                    "restoreAppWidgetIds: remapping failed since the widget is not in" +
                        " the database anymore",
                )
                controller.db
                    .query(
                        LauncherSettings.Favorites.TABLE_NAME,
                        arrayOf(LauncherSettings.Favorites.APPWIDGET_ID),
                        "appWidgetId=?",
                        arrayOf(oldWidgetId),
                        null,
                        null,
                        null,
                    )
                    .use { cursor ->
                        if (!cursor.moveToFirst()) {
                            // The widget no long exists.
                            FileLog.d(
                                TAG,
                                ("Deleting widgetId: " +
                                    newWidgetIds[i] +
                                    " with old id: " +
                                    oldWidgetId),
                            )
                            appWidgetHost.deleteAppWidgetId(newWidgetIds[i])
                            restoreEventLogger.logSingleFavoritesItemRestoreFailed(
                                LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET,
                                LauncherRestoreEventLogger.RestoreError.WIDGET_REMOVED,
                                Process.myUserHandle(),
                            )
                        }
                    }
            }
        }

        restoreEventLogger.logFavoritesTable(
            controller.db,
            "[$TAG] launcher db after remap widget ids",
            mainProfileId = mainProfileId,
        )
        LauncherAppState.INSTANCE[context].model.reloadIfActive("restoreAppWidgetIds")
    }

    companion object {
        private const val TAG = "RestoreAppWidgetIds"
    }
}
