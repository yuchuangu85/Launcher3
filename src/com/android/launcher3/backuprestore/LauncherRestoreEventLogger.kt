package com.android.launcher3.backuprestore

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.UserHandle
import androidx.annotation.StringDef
import androidx.annotation.VisibleForTesting
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Favorites.TABLE_NAME
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.pm.UserCache
import com.android.users.UserType
import javax.inject.Inject

/**
 * Wrapper for logging Restore event metrics for both success and failure to restore the Launcher
 * workspace from a backup.
 */
open class LauncherRestoreEventLogger
@Inject
constructor(
    @ApplicationContext protected val context: Context,
    protected val userCache: UserCache,
) {

    /** Enumeration of potential errors returned to calls of pause/resume app updates. */
    @Retention(AnnotationRetention.SOURCE)
    @StringDef(
        RestoreError.PROFILE_DELETED,
        RestoreError.MISSING_WIDGET_PROVIDER,
        RestoreError.OVERLAPPING_ITEM,
        RestoreError.INVALID_WIDGET_SIZE,
        RestoreError.INVALID_WIDGET_CONTAINER,
        RestoreError.SHORTCUT_NOT_FOUND,
        RestoreError.APP_NO_TARGET_PACKAGE,
        RestoreError.APP_NO_DB_INTENT,
        RestoreError.APP_NO_LAUNCH_INTENT,
        RestoreError.APP_NOT_RESTORED_OR_INSTALLING,
        RestoreError.APP_NOT_INSTALLED_EXTERNAL_MEDIA,
        RestoreError.WIDGETS_DISABLED,
        RestoreError.PROFILE_NOT_RESTORED,
        RestoreError.WIDGET_REMOVED,
        RestoreError.DATABASE_FILE_NOT_RESTORED,
        RestoreError.GRID_MIGRATION_FAILURE,
        RestoreError.NO_SEARCH_WIDGET,
        RestoreError.INVALID_WIDGET_ID,
        RestoreError.OTHER_WIDGET_INFLATION_FAIL,
        RestoreError.UNSPECIFIED_WIDGET_INFLATION_RESULT,
        RestoreError.UNRESTORED_PENDING_WIDGET,
        RestoreError.INVALID_CUSTOM_WIDGET_ID,
        RestoreError.BLANK_ICON_REGRESSION,
        RestoreError.WIDGET_ID_MAP_LATE,
        RestoreError.WIDGET_ID_MAP_DUPLICATE,
        RestoreError.RESTORE_DB_ERROR,
        RestoreError.DISABLED_WIDGET,
        RestoreError.ZOMBIE_WIDGET,
    )
    annotation class RestoreError {
        companion object {
            const val PROFILE_DELETED = "user_profile_deleted"
            const val MISSING_WIDGET_PROVIDER = "missing_widget_provider"
            const val OVERLAPPING_ITEM = "overlapping_item"
            const val INVALID_WIDGET_SIZE = "invalid_widget_size"
            const val INVALID_WIDGET_CONTAINER = "invalid_widget_container"
            const val SHORTCUT_NOT_FOUND = "shortcut_not_found"
            const val APP_NO_TARGET_PACKAGE = "app_no_target_package"
            const val APP_NO_DB_INTENT = "app_no_db_intent"
            const val APP_NO_LAUNCH_INTENT = "app_no_launch_intent"
            const val APP_NOT_RESTORED_OR_INSTALLING = "app_not_restored_or_installed"
            const val APP_NOT_INSTALLED_EXTERNAL_MEDIA = "app_not_installed_external_media"
            const val WIDGETS_DISABLED = "widgets_disabled"
            const val PROFILE_NOT_RESTORED = "profile_not_restored"
            const val DATABASE_FILE_NOT_RESTORED = "db_file_not_restored"
            const val WIDGET_REMOVED = "widget_not_found"
            const val GRID_MIGRATION_FAILURE = "grid_migration_failed"
            const val NO_SEARCH_WIDGET = "no_search_widget"
            const val INVALID_WIDGET_ID = "invalid_widget_id"
            const val OTHER_WIDGET_INFLATION_FAIL = "other_widget_fail"
            const val UNSPECIFIED_WIDGET_INFLATION_RESULT = "unspecified_widget_inflation_result"
            const val UNRESTORED_PENDING_WIDGET = "unrestored_pending_widget"
            const val INVALID_CUSTOM_WIDGET_ID = "invalid_custom_widget_id"
            const val BLANK_ICON_REGRESSION = "blank_icon_regression"
            const val WIDGET_ID_MAP_LATE = "widget_id_map_late"
            const val WIDGET_ID_MAP_DUPLICATE = "widget_id_map_duplicate"
            const val RESTORE_DB_ERROR = "restore_db_error"
            const val DISABLED_WIDGET = "disabled_widget"
            const val ZOMBIE_WIDGET = "zombie_widget"
            const val FILE_SYSTEM_ITEM_FROM_BACKUP = "file_system_item_from_backup"
            const val FILE_SYSTEM_ITEM_FROM_PLACEHOLDER = "file_system_item_from_placeholder"
            const val FILE_SYSTEM_ITEM_NO_LONGER_EXISTS = "file_system_item_no_longer_exists"
        }
    }

    @VisibleForTesting
    fun getColumnValueString(
        cursor: Cursor,
        columnName: String,
        itemType: Int,
        mainProfileId: Long? = null,
        managedProfileIds: Set<Long>? = null,
    ): String {
        val index = cursor.getColumnIndex(columnName)
        if (index == -1) return "MISSING_COLUMN"
        if (cursor.isNull(index)) return "null"

        return when (columnName) {
            Favorites.ITEM_TYPE -> Favorites.itemTypeToString(itemType)
            Favorites.CONTAINER -> Favorites.containerToString(cursor.getInt(index))
            Favorites.RESTORED -> getRestoreFlagString(cursor.getInt(index), itemType)
            Favorites.PROFILE_ID ->
                getProfileIdString(cursor.getLong(index), mainProfileId, managedProfileIds)
            else -> cursor.getString(index) ?: "null"
        }
    }

    /**
     * Formats a profile ID (serial number) into a human-readable string.
     *
     * If the profile type can be resolved (e.g., MAIN, MANAGED, WORK, CLONE, PRIVATE), it returns a
     * string in the format "id (LABEL)" (e.g., "10 (WORK)"). Otherwise, it just returns the raw ID
     * string (e.g., "10").
     *
     * @param id The profile serial number.
     * @param mainProfileId The serial number of the main profile, if known.
     * @param managedProfileIds The set of serial numbers for managed profiles, if known.
     * @return The formatted profile ID string.
     */
    private fun getProfileIdString(
        id: Long,
        mainProfileId: Long? = null,
        managedProfileIds: Set<Long>? = null,
    ): String {
        val label =
            when {
                mainProfileId != null && id == mainProfileId -> "MAIN"
                managedProfileIds?.contains(id) == true -> "MANAGED"
                else ->
                    userCache
                        .getUserForSerialNumber(id)
                        ?.takeIf { userCache.getSerialNumberForUser(it) == id }
                        ?.let { userCache.getUserInfo(it) }
                        ?.type
                        ?.toAccountTypeString()
            }
        return if (label != null) "$id ($label)" else id.toString()
    }

    /**
     * Queries and logs the items from the Favorites table in the launcher db. This is to understand
     * why items might be missing during the restore process for Launcher.
     *
     * @param database The Launcher db to query from.
     * @param logHeader First line in log statement, used to explain what is being logged.
     * @param selection Query being used for the select statement.
     * @param myProfileId The profile ID for the current user.
     * @param managedProfileIds Set of managed profile IDs (e.g. from old phone).
     */
    fun logFavoritesTable(
        database: SQLiteDatabase,
        logHeader: String,
        selection: String? = null,
        mainProfileId: Long? = null,
        managedProfileIds: Set<Long>? = null,
    ) {
        try {
            database
                .query(
                    /* table */ TABLE_NAME,
                    /* columns */ DB_COLUMNS_TO_LOG,
                    /* selection */ selection,
                    /* selection args */ null,
                    /* groupBy */ null,
                    /* having */ null,
                    /* orderBy */ null,
                )
                .use { cursor ->
                    if (cursor.moveToFirst()) {
                        val columnNames = cursor.columnNames
                        val stringBuilder = StringBuilder(logHeader + "\n")
                        do {
                            val itemType = cursor.getInt(cursor.getColumnIndex(Favorites.ITEM_TYPE))
                            for (columnName in columnNames) {
                                stringBuilder
                                    .append(columnName)
                                    .append("=")
                                    .append(
                                        getColumnValueString(
                                            cursor,
                                            columnName,
                                            itemType,
                                            mainProfileId,
                                            managedProfileIds,
                                        )
                                    )
                                    .append(" ")
                            }
                            stringBuilder.append("\n")
                        } while (cursor.moveToNext())
                        FileLog.d(TAG, stringBuilder.toString())
                    } else {
                        FileLog.d(
                            TAG,
                            "logFavoritesTable: No items found from query for \"$logHeader\"",
                        )
                    }
                }
        } catch (e: Exception) {
            FileLog.e(TAG, "logFavoritesTable: Error reading from database", e)
        }
    }

    companion object {
        const val TAG = "LauncherRestoreEventLogger"

        @VisibleForTesting
        val DB_COLUMNS_TO_LOG: Array<String> =
            arrayOf(
                "profileId",
                "title",
                "itemType",
                "screen",
                "container",
                "cellX",
                "cellY",
                "spanX",
                "spanY",
                "intent",
                "appWidgetProvider",
                "appWidgetId",
                "restored",
            )

        /** Returns a human-readable string representation of the [flag]. */
        fun getRestoreFlagString(flag: Int, itemType: Int): String {
            if (flag == 0) return "RESTORE_COMPLETED"
            val flagsList = mutableListOf<String>()
            if (
                itemType == Favorites.ITEM_TYPE_APPWIDGET ||
                    itemType == Favorites.ITEM_TYPE_CUSTOM_APPWIDGET ||
                    itemType == Favorites.ITEM_TYPE_QSB
            ) {
                if (flag and LauncherAppWidgetInfo.FLAG_ID_NOT_VALID != 0)
                    flagsList.add("FLAG_ID_NOT_VALID")
                if (flag and LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY != 0)
                    flagsList.add("FLAG_PROVIDER_NOT_READY")
                if (flag and LauncherAppWidgetInfo.FLAG_UI_NOT_READY != 0)
                    flagsList.add("FLAG_UI_NOT_READY")
                if (flag and LauncherAppWidgetInfo.FLAG_RESTORE_STARTED != 0)
                    flagsList.add("FLAG_RESTORE_STARTED")
                if (flag and LauncherAppWidgetInfo.FLAG_ID_ALLOCATED != 0)
                    flagsList.add("FLAG_ID_ALLOCATED")
                if (flag and LauncherAppWidgetInfo.FLAG_DIRECT_CONFIG != 0)
                    flagsList.add("FLAG_DIRECT_CONFIG")
            } else {
                if (flag and WorkspaceItemInfo.FLAG_RESTORED_ICON != 0)
                    flagsList.add("FLAG_RESTORED_ICON")
                if (flag and WorkspaceItemInfo.FLAG_AUTOINSTALL_ICON != 0)
                    flagsList.add("FLAG_AUTOINSTALL_ICON")
                if (flag and WorkspaceItemInfo.FLAG_RESTORE_STARTED != 0)
                    flagsList.add("FLAG_RESTORE_STARTED")
                if (flag and WorkspaceItemInfo.FLAG_SUPPORTS_WEB_UI != 0)
                    flagsList.add("FLAG_SUPPORTS_WEB_UI")
                if (flag and WorkspaceItemInfo.FLAG_START_FOR_RESULT != 0)
                    flagsList.add("FLAG_START_FOR_RESULT")
                if (flag and WorkspaceItemInfo.FLAG_RESTORED_FULL_BLEED != 0)
                    flagsList.add("FLAG_RESTORED_FULL_BLEED")
            }
            return if (flagsList.isEmpty()) flag.toString()
            else "[${flagsList.joinToString(" | ")}] ($flag)"
        }
    }

    /**
     * For logging when multiple items of a given data type failed to restore.
     *
     * @param dataType The data type that was not restored.
     * @param count the number of data items that were not restored.
     * @param error error type for why the data was not restored.
     * @param user The user handle for the items that failed to restore.
     * @param isManagedProfile Manual override to indicate if the items belong to a managed profile.
     * @param isArchived Manual override to indicate if the items are pre-archived.
     */
    @JvmOverloads
    open fun logLauncherItemsRestoreFailed(
        dataType: String,
        count: Int,
        error: String?,
        user: UserHandle? = null,
        isManagedProfile: Boolean = false,
        isArchived: Boolean = false,
    ) {
        // no-op
    }

    /**
     * For logging when multiple items of a given data type were successfully restored.
     *
     * @param dataType The data type that was restored.
     * @param count the number of data items restored.
     */
    open fun logLauncherItemsRestored(dataType: String, count: Int) {
        // no-op
    }

    /**
     * Helper to log successfully restoring a single item from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was restored.
     */
    open fun logSingleFavoritesItemRestored(favoritesId: Int) {
        // no-op
    }

    /**
     * Helper to log successfully restoring multiple items from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was restored.
     * @param count number of items that restored.
     */
    open fun logFavoritesItemsRestored(favoritesId: Int, count: Int) {
        // no-op
    }

    /**
     * Helper to log a failure to restore a single item from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was not restored.
     * @param error error type for why the data was not restored.
     * @param user The user handle for the item that failed to restore.
     * @param isManagedProfile Manual override to indicate if the item belongs to a managed profile.
     * @param isArchived Manual override to indicate if the items are pre-archived.
     */
    @JvmOverloads
    open fun logSingleFavoritesItemRestoreFailed(
        favoritesId: Int,
        @RestoreError error: String?,
        user: UserHandle? = null,
        isManagedProfile: Boolean = false,
        isArchived: Boolean = false,
    ) {
        // no-op
    }

    /**
     * Helper to log a failure to restore items from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was not restored.
     * @param count number of items that failed to restore.
     * @param error error type for why the data was not restored.
     * @param user The user handle for the items that failed to restore.
     * @param isManagedProfile Manual override to indicate if the items belong to a managed profile.
     * @param isArchived Manual override to indicate if the items are pre-archived.
     */
    @JvmOverloads
    open fun logFavoritesItemsRestoreFailed(
        favoritesId: Int,
        count: Int,
        @RestoreError error: String?,
        user: UserHandle? = null,
        isManagedProfile: Boolean = false,
        isArchived: Boolean = false,
    ) {
        // no-op
    }

    /** Helper to log a generic restore failure not tied to a specific item type. */
    open fun logGenericRestoreError(@RestoreError error: String?) {
        // no-op
    }

    /**
     * Uses the current [restoreEventLogger] to report its results to the [backupManager]. Use when
     * done restoring items for Launcher.
     */
    open fun reportLauncherRestoreResults() {
        // no-op
    }
}

/** Returns a consistent string representation of the account type. */
fun UserType.toAccountTypeString(): String {
    return when (this) {
        UserType.MAIN -> "MAIN"
        UserType.WORK -> "WORK"
        UserType.CLONED -> "CLONE"
        UserType.PRIVATE -> "PRIVATE"
        else -> name
    }
}
