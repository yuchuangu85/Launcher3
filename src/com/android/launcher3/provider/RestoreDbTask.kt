/*
 * Copyright (C) 2016 The Android Open Source Project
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
package com.android.launcher3.provider

import android.app.backup.BackupManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.os.Process
import android.util.Log
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.PROFILE_ID
import com.android.launcher3.LauncherSettings.Favorites.TABLE_NAME
import com.android.launcher3.Utilities
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger.RestoreError
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.provider.LauncherDbUtils.SQLiteTransaction
import com.android.launcher3.provider.LauncherDbUtils.asSequence
import com.android.launcher3.provider.LauncherDbUtils.dropTable
import com.android.launcher3.provider.LauncherDbUtils.queryIntArray
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.LogConfig
import com.android.launcher3.util.SQLiteTable
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.io.InvalidObjectException

/**
 * Utility class to update DB schema after it has been restored.
 *
 * This task is executed when Launcher starts for the first time and not immediately after restore.
 * This helps keep the model consistent if the launcher updates between restore and first startup.
 */
class RestoreDbTask
@AssistedInject
constructor(
    @ApplicationContext private val context: Context,
    private val restoreEventLogger: LauncherRestoreEventLogger,
    private val restoreStateManager: RestoreStateManager,
    private val backupManager: BackupManager,
    @Assisted private val restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
    @Assisted private val controller: ModelDbController,
) {

    @AssistedFactory
    interface Factory {
        fun create(
            restoreDbTaskWriteDao: IRestoreDbTaskWriteDao,
            controller: ModelDbController,
        ): RestoreDbTask
    }

    /**
     * Makes the following changes in the provider DB.
     * 1. Removes all entries belonging to any profiles that were not restored.
     * 2. Marks all entries as restored. The flags are updated during first load or as the restored
     *    apps get installed.
     * 3. If the user serial for any restored profile is different than that of the previous device,
     *    update the entries to the new profile id.
     * 4. If restored from a single display backup, remove gaps between screenIds
     * 5. Override shortcuts that need to be replaced.
     *
     * @return number of items deleted
     */
    @Throws(Exception::class)
    fun sanitizeDB(db: SQLiteDatabase): Int {
        // Primary user ids
        val mainProfileId = controller.getSerialNumberForUser(Process.myUserHandle())
        val oldProfileId = getDefaultProfileId(controller.getTable())
        FileLog.d(TAG, "sanitizeDB: mainProfileId= $mainProfileId, oldProfileId= $oldProfileId")
        val oldManagedProfileIds = getManagedProfileIds(db, oldProfileId)

        restoreEventLogger.logFavoritesTable(
            db,
            "[$TAG] Old Launcher Database before sanitizing:",
            mainProfileId = oldProfileId,
            managedProfileIds = oldManagedProfileIds.toSet(),
        )

        // Build mapping of restored profile ids to their new profile ids.
        val profileMapping = buildMap {
            put(oldProfileId, mainProfileId)
            oldManagedProfileIds.forEach { oldManagedProfileId ->
                val user = backupManager.getUserForAncestralSerialNumber(oldManagedProfileId)
                if (user != null) {
                    val newManagedProfileId = controller.getSerialNumberForUser(user)
                    put(oldManagedProfileId, newManagedProfileId)
                    FileLog.d(
                        TAG,
                        "sanitizeDB: managed profile id=$oldManagedProfileId should be mapped to new id=$newManagedProfileId",
                    )
                } else {
                    FileLog.e(
                        TAG,
                        "sanitizeDB: No User found for old profileId, Ancestral Serial Number: $oldManagedProfileId",
                    )
                }
            }
        }

        // Delete all entries which do not belong to any restored profile(s).
        val selectionStr = "profileId NOT IN (${profileMapping.keys.joinToString()})"
        restoreEventLogger.logFavoritesTable(
            db,
            "[$TAG] items to delete from unrestored profiles:",
            selection = selectionStr,
            mainProfileId = oldProfileId,
            managedProfileIds = oldManagedProfileIds.toSet(),
        )

        restoreEventLogger.sendMetricsForFailedMigration(
            controller.getTable(),
            RestoreError.PROFILE_NOT_RESTORED,
            selectionStr,
        )
        val itemsDeletedCount =
            restoreDbTaskWriteDao.deleteItemsFromUnrestoredProfiles(profileMapping.keys)
        FileLog.d(TAG, "$itemsDeletedCount total items from unrestored user(s) were deleted")

        // Mark all items as restored.
        val keepAllIcons = Utilities.isPropertyEnabled(LogConfig.KEEP_ALL_ICONS)
        val baseItemRestoreFlag =
            WorkspaceItemInfo.FLAG_RESTORED_ICON or
                (if (keepAllIcons) WorkspaceItemInfo.FLAG_RESTORE_STARTED else 0)
        restoreDbTaskWriteDao.bulkUpdateRestoredFlag(baseItemRestoreFlag)

        // Mark widgets with appropriate restore flag.
        val widgetRestoreFlag =
            LauncherAppWidgetInfo.FLAG_ID_NOT_VALID or
                LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY or
                LauncherAppWidgetInfo.FLAG_UI_NOT_READY or
                (if (keepAllIcons) LauncherAppWidgetInfo.FLAG_RESTORE_STARTED else 0)
        restoreDbTaskWriteDao.bulkUpdateRestoredFlag(
            widgetRestoreFlag,
            Favorites.ITEM_TYPE_APPWIDGET,
        )

        // Migrate ids. To avoid any overlap, we initially move conflicting ids to a temp
        // location. Using Long.MIN_VALUE since profile ids can not be negative, so there will
        // be no overlap.
        var tempLocationOffset = Long.MIN_VALUE
        val tempMigratedIds = mutableMapOf<Long, Long>()

        profileMapping.forEach { (oldId, newId) ->
            var shiftedNewId = newId
            if (oldId != newId) {
                if (profileMapping.containsKey(newId)) {
                    shiftedNewId = tempLocationOffset + newId
                    tempMigratedIds[shiftedNewId] = newId
                    tempLocationOffset++
                }
                restoreDbTaskWriteDao.migrateProfileId(oldId, shiftedNewId)
            }
        }

        // Migrate ids from their temporary id to their actual final id.
        tempMigratedIds.forEach { (oldId, newId) ->
            restoreDbTaskWriteDao.migrateProfileId(oldId, newId)
        }

        if (mainProfileId != oldProfileId) {
            restoreDbTaskWriteDao.updateDefaultProfileId(mainProfileId)
        }

        // If restored from a single display backup, remove gaps between screenIds
        if (!restoreStateManager.isRestoredDeviceMultiDisplay()) {
            removeScreenIdGaps(db)
        }

        // Override shortcuts
        maybeOverrideShortcuts(context, controller, db, mainProfileId, restoreDbTaskWriteDao)
        return itemsDeletedCount
    }

    /**
     * Remove gaps between screenIds to make sure no empty pages are left in between.
     *
     * e.g. [0, 3, 4, 6, 7] -> [0, 1, 2, 3, 4]
     */
    fun removeScreenIdGaps(db: SQLiteDatabase) {
        FileLog.d(TAG, "Removing gaps between screenIds")
        val distinctScreens =
            queryIntArray(
                true,
                db,
                Favorites.TABLE_NAME,
                Favorites.SCREEN,
                "$CONTAINER = $CONTAINER_DESKTOP",
                null,
                Favorites.SCREEN,
            )
        if (distinctScreens.isEmpty) return

        // If there is no 0-screen, let there be an empty screen 0
        val startScreenId = if (distinctScreens.contains(0)) 0 else 1
        restoreDbTaskWriteDao.removeScreenIdGaps(
            Favorites.CONTAINER_DESKTOP,
            distinctScreens.toArray(),
            startScreenId,
        )
    }

    /** Updates profile id of all entries from {@param oldProfileId} to {@param newProfileId}. */
    fun migrateProfileId(db: SQLiteDatabase, oldProfileId: Long, newProfileId: Long) {
        FileLog.d(TAG, "Changing profile user id from $oldProfileId to $newProfileId")
        // Update existing entries.
        val values = ContentValues()
        values.put(Favorites.PROFILE_ID, newProfileId)
        db.update(Favorites.TABLE_NAME, values, "profileId = ?", arrayOf(oldProfileId.toString()))
    }

    /** Changes the default value for the column. */
    fun changeDefaultColumn(db: SQLiteDatabase, newProfileId: Long) {
        db.execSQL("ALTER TABLE favorites RENAME TO favorites_old;")
        Favorites.addTableToDb(db, newProfileId, false)
        db.execSQL("INSERT INTO favorites SELECT * FROM favorites_old;")
        dropTable(db, "favorites_old")
    }

    /**
     * Returns a list of the managed profile id(s) used in the favorites table of the provided db.
     */
    private fun getManagedProfileIds(db: SQLiteDatabase, defaultProfileId: Long): List<Long> =
        buildList {
            db.rawQuery(
                    "SELECT profileId from favorites WHERE profileId != ? GROUP BY profileId",
                    arrayOf(defaultProfileId.toString()),
                )
                .use { c ->
                    while (c.moveToNext()) {
                        add(c.getLong(c.getColumnIndex(PROFILE_ID)))
                    }
                }
        }

    /** Returns the profile id used in the favorites table of the provided db. */
    companion object {
        private const val TAG = "RestoreDbTask"
        const val RESTORED_DEVICE_TYPE: String = "restored_task_pending"
        const val FIRST_LOAD_AFTER_RESTORE_KEY: String = "first_load_after_restore"

        private const val INFO_COLUMN_NAME = "name"
        private const val INFO_COLUMN_DEFAULT_VALUE = "dflt_value"

        const val APPWIDGET_OLD_IDS: String = "appwidget_old_ids"
        const val APPWIDGET_IDS: String = "appwidget_ids"

        /** Returns the profile id used in the favorites table of the provided db. */
        @Throws(Exception::class)
        fun getDefaultProfileId(table: SQLiteTable): Long {
            table.rawQuery("PRAGMA table_info (favorites)").use { c ->
                val nameIndex = c.getColumnIndex(INFO_COLUMN_NAME)
                while (c.moveToNext()) {
                    if (Favorites.PROFILE_ID == c.getString(nameIndex)) {
                        return c.getLong(c.getColumnIndex(INFO_COLUMN_DEFAULT_VALUE))
                    }
                }
                throw InvalidObjectException("Table does not have a profile id column")
            }
        }

        private fun maybeOverrideShortcuts(
            context: Context,
            controller: ModelDbController,
            db: SQLiteDatabase,
            mainProfileId: Long,
            writeDao: IRestoreDbTaskWriteDao,
        ) {
            val activityOverrides = ApiWrapper.INSTANCE[context].activityOverrides
            if (activityOverrides == null || activityOverrides.isEmpty()) return

            try {
                db.query(
                        Favorites.TABLE_NAME,
                        arrayOf(Favorites._ID, Favorites.INTENT),
                        "$ITEM_TYPE=$ITEM_TYPE_APPLICATION AND $PROFILE_ID=$mainProfileId AND ( ${getTelephonyIntentSQLLiteSelection(activityOverrides.keys)} )",
                        null,
                        null,
                        null,
                        null,
                    )
                    .use { c ->
                        SQLiteTransaction(db).use { t ->
                            val idIndex = c.getColumnIndexOrThrow(Favorites._ID)
                            val intentIndex = c.getColumnIndexOrThrow(Favorites.INTENT)
                            while (c.moveToNext()) {
                                val activityOverride =
                                    activityOverrides[
                                        Intent.parseUri(c.getString(intentIndex), 0)
                                            .component
                                            ?.packageName] ?: continue

                                val newProfileId =
                                    controller.getSerialNumberForUser(activityOverride.user)
                                val newIntentUri =
                                    AppInfo.makeLaunchIntent(activityOverride).toUri(0)

                                writeDao.updateShortcutOverride(
                                    itemId = c.getInt(idIndex),
                                    newIntentUri = newIntentUri,
                                    newProfileId = newProfileId,
                                )
                            }
                            t.commit()
                        }
                    }
            } catch (ex: Exception) {
                Log.e(TAG, "Error while overriding shortcuts", ex)
            }
        }

        private fun getTelephonyIntentSQLLiteSelection(packages: Collection<String>) =
            packages.joinToString(" OR ") { "intent LIKE '%' || '$it' || '%' " }

        /**
         * Queries and reports the count of each itemType to be removed due to unrestored profiles.
         *
         * @param selection Query being used for to find unrestored profiles
         */
        fun LauncherRestoreEventLogger.sendMetricsForFailedMigration(
            table: SQLiteTable,
            @RestoreError error: String,
            selection: String? = null,
        ) {
            try {
                val oldProfileId = runCatching { getDefaultProfileId(table) }.getOrDefault(0L)
                table.query(arrayOf(ITEM_TYPE, PROFILE_ID), selection) {
                    asSequence()
                        .map { Pair(getInt(0), getLong(1)) }
                        .groupBy { it.first }
                        .forEach { (type, items) ->
                            val personalCount = items.count { it.second == oldProfileId }
                            val workCount = items.size - personalCount
                            if (personalCount > 0) {
                                logFavoritesItemsRestoreFailed(
                                    favoritesId = type,
                                    count = personalCount,
                                    error = error,
                                    isManagedProfile = false,
                                )
                            }
                            if (workCount > 0) {
                                logFavoritesItemsRestoreFailed(
                                    favoritesId = type,
                                    count = workCount,
                                    error = error,
                                    isManagedProfile = true,
                                )
                            }
                        }
                }
            } catch (e: Exception) {
                FileLog.e(TAG, "sendMetricsForFailedMigration: Error reading from database", e)
            }
        }
    }
}
