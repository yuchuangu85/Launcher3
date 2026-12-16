/*
 * Copyright (C) 2020 The Android Open Source Project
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
package com.android.launcher3.model

import android.content.ComponentName
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.graphics.Point
import android.util.ArrayMap
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.android.launcher3.LauncherSettings.Favorites.APPWIDGET_ID
import com.android.launcher3.LauncherSettings.Favorites.APPWIDGET_PROVIDER
import com.android.launcher3.LauncherSettings.Favorites.CELLX
import com.android.launcher3.LauncherSettings.Favorites.CELLY
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.INTENT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.SCREEN
import com.android.launcher3.LauncherSettings.Favorites.SPANX
import com.android.launcher3.LauncherSettings.Favorites.SPANY
import com.android.launcher3.LauncherSettings.Favorites._ID
import com.android.launcher3.dragndrop.ResizeParams
import com.android.launcher3.model.data.AppPairInfo
import com.android.launcher3.util.IntArray
import com.android.launcher3.widget.WidgetManagerHelper
import kotlin.math.max

@VisibleForTesting(otherwise = VisibleForTesting.PACKAGE_PRIVATE)
class DbReader(val mDb: SQLiteDatabase, val mTableName: String, val mContext: Context) {
    var mLastScreenId: Int = -1

    var mWorkspaceEntriesByScreenId: MutableMap<Int, MutableList<DbEntry>> = ArrayMap()

    fun loadHotseatEntries(): List<DbEntry> {
        val hotseatEntries: MutableList<DbEntry> = ArrayList()
        val columnsToRead = arrayOf(_ID, ITEM_TYPE, INTENT, SCREEN)
        val c =
            ModelCursorWrapper(
                queryWorkspace(columnsToRead, (CONTAINER + " = " + CONTAINER_HOTSEAT)),
                columnsToRead,
            )

        val entriesToRemove = IntArray()
        while (c.moveToNext()) {
            val entry =
                DbEntry().apply {
                    id = c.id
                    itemType = c.itemType
                    screenId = c.screen
                }

            try {
                // calculate weight
                when (entry.itemType) {
                    ITEM_TYPE_DEEP_SHORTCUT,
                    ITEM_TYPE_APPLICATION -> {
                        entry.mIntent = c.intentString
                    }

                    ITEM_TYPE_FOLDER -> {
                        val total = getFolderItemsCount(entry)
                        // If the folder contains fewer than 2 items, it is likely that the
                        // folder was created by mistake and should be removed.
                        if (total < 2) {
                            throw Exception("Folder contains fewer than 2 items")
                        }
                    }

                    ITEM_TYPE_APP_GROUP -> {
                        val total = getFolderItemsCount(entry)
                        // If the app group contains an unsupported number of items, it is likely
                        // that the app pair was created by mistake and should be removed.
                        if (!AppPairInfo.hasValidItemCount(total)) {
                            throw Exception("App group contains an unsupported number of items")
                        }
                    }

                    else -> throw Exception("Invalid item type")
                }
            } catch (e: Exception) {
                if (DEBUG) {
                    Log.d(TAG, "Removing item " + entry.id, e)
                }
                entriesToRemove.add(entry.id)
                continue
            }
            hotseatEntries.add(entry)
        }
        GridSizeMigrationDBController.removeEntryFromDb(mDb, mTableName, entriesToRemove)
        c.close()
        return hotseatEntries
    }

    fun loadAllWorkspaceEntries(): List<DbEntry> {
        mWorkspaceEntriesByScreenId.clear()
        val workspaceEntries: MutableList<DbEntry> = ArrayList()
        val columnsToRead =
            arrayOf(
                _ID,
                ITEM_TYPE,
                SCREEN,
                CELLX,
                CELLY,
                SPANX,
                SPANY,
                INTENT,
                APPWIDGET_PROVIDER,
                APPWIDGET_ID,
            )
        val c =
            ModelCursorWrapper(
                queryWorkspace(columnsToRead, "$CONTAINER = $CONTAINER_DESKTOP"),
                columnsToRead,
            )

        val entriesToRemove = IntArray()
        val widgetManagerHelper = WidgetManagerHelper(mContext)
        while (c.moveToNext()) {
            val entry =
                DbEntry().apply {
                    id = c.id
                    itemType = c.itemType
                    screenId = c.screen
                    cellX = c.cellX
                    cellY = c.cellY
                    spanX = c.spanX
                    spanY = c.spanY
                }
            mLastScreenId = max(mLastScreenId, entry.screenId)

            try {
                // calculate weight
                when (entry.itemType) {
                    ITEM_TYPE_DEEP_SHORTCUT,
                    ITEM_TYPE_APPLICATION -> {
                        entry.mIntent = c.intentString
                    }

                    ITEM_TYPE_APPWIDGET -> {
                        val provider = c.appWidgetProvider!!
                        entry.mProvider = provider
                        entry.appWidgetId = c.appWidgetId
                        val cn = ComponentName.unflattenFromString(provider)

                        val spans: Point? =
                            widgetManagerHelper
                                .getLauncherAppWidgetInfo(entry.appWidgetId, cn)
                                ?.minSpans
                        if (spans != null) {
                            entry.resizeParams =
                                ResizeParams(
                                    minSpanX = if (spans.x > 0) spans.x else entry.spanX,
                                    minSpanY = if (spans.y > 0) spans.y else entry.spanY,
                                )
                        } else {
                            // Assume that the widget be resized down to 2x2
                            entry.resizeParams = ResizeParams(2, 2)
                        }
                    }

                    ITEM_TYPE_FOLDER ->
                        // Ensure that the folder has at least 2 items.
                        check(getFolderItemsCount(entry) > 1) { "Folder has too few items" }

                    ITEM_TYPE_APP_GROUP -> {
                        // Ensure that the app group has a supported number of items.
                        check(AppPairInfo.hasValidItemCount(getFolderItemsCount(entry))) {
                            "App group contains an unsupported number of items"
                        }
                    }

                    else -> throw Exception("Invalid item type")
                }
            } catch (e: Exception) {
                if (DEBUG) {
                    Log.d(TAG, "Removing item " + entry.id, e)
                }
                entriesToRemove.add(entry.id)
                continue
            }
            workspaceEntries.add(entry)
            mWorkspaceEntriesByScreenId.getOrPut(entry.screenId, ::ArrayList).add(entry)
        }
        GridSizeMigrationDBController.removeEntryFromDb(mDb, mTableName, entriesToRemove)
        c.close()
        return workspaceEntries
    }

    private fun getFolderItemsCount(entry: DbEntry): Int {
        val c = queryWorkspace(arrayOf(_ID, INTENT), "$CONTAINER = ${entry.id}")

        var total = 0
        while (c.moveToNext()) {
            try {
                val id = c.getInt(0)
                val intent = c.getString(1)
                total++
                if (!entry.mFolderItems.containsKey(intent)) {
                    entry.mFolderItems[intent] = HashSet()
                }
                entry.mFolderItems[intent]?.add(id)
            } catch (e: Exception) {
                if (DEBUG) {
                    Log.d(TAG, "Removing item " + c.getInt(0), e)
                }
                GridSizeMigrationDBController.removeEntryFromDb(
                    mDb,
                    mTableName,
                    IntArray.wrap(c.getInt(0)),
                )
            }
        }
        c.close()
        return total
    }

    private fun queryWorkspace(columns: Array<String>, where: String): Cursor =
        mDb.query(mTableName, columns, where, null, null, null, null)

    companion object {
        private const val TAG = "DbReader"
        private const val DEBUG = true
    }
}
