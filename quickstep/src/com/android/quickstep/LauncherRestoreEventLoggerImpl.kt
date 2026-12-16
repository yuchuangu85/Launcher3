package com.android.quickstep

import android.app.backup.BackupManager
import android.app.backup.BackupRestoreEventLogger
import android.app.backup.BackupRestoreEventLogger.BackupRestoreDataType
import android.app.backup.BackupRestoreEventLogger.BackupRestoreError
import android.content.Context
import android.os.UserHandle
import androidx.annotation.VisibleForTesting
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger
import com.android.launcher3.backuprestore.toAccountTypeString
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.FileLog
import com.android.launcher3.pm.UserCache
import com.android.launcher3.provider.RestoreStateManager
import javax.inject.Inject

/**
 * Concrete implementation for wrapper to log Restore event metrics for both success and failure to
 * restore Launcher workspace from a backup. This implementation accesses SystemApis so is only
 * available to QuickStep/NexusLauncher.
 */
class LauncherRestoreEventLoggerImpl
@Inject
constructor(
    @ApplicationContext context: Context,
    userCache: UserCache,
    private val restoreStateManager: RestoreStateManager,
) : LauncherRestoreEventLogger(context, userCache) {
    companion object {
        const val TAG = "LauncherRestoreEventLoggerImpl"

        // Generic type for any possible workspace items, when specific type is not known.
        @BackupRestoreDataType private const val DATA_TYPE_LAUNCHER_ITEM = "launcher_item"
        // Specific workspace item types, based off of Favorites Table.
        @BackupRestoreDataType private const val DATA_TYPE_APPLICATION = "application"
        @BackupRestoreDataType private const val DATA_TYPE_FOLDER = "folder"
        @BackupRestoreDataType private const val DATA_TYPE_APPWIDGET = "widget"
        @BackupRestoreDataType private const val DATA_TYPE_CUSTOM_APPWIDGET = "custom_widget"
        @BackupRestoreDataType private const val DATA_TYPE_DEEP_SHORTCUT = "deep_shortcut"
        @BackupRestoreDataType private const val DATA_TYPE_APP_PAIR = "app_pair"
        @BackupRestoreDataType private const val DATA_TYPE_GENERIC_ERROR = "generic_error"
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    val restoreEventLogger: BackupRestoreEventLogger = BackupManager(context).delayedRestoreLogger

    @VisibleForTesting
    fun getMetadataPrefix(
        user: UserHandle? = null,
        isManagedProfile: Boolean = false,
        isArchived: Boolean = false,
    ): String {
        val type =
            when {
                user != null -> {
                    val info = userCache.getUserInfo(user)
                    info?.type?.toAccountTypeString() ?: "UNKNOWN"
                }
                isManagedProfile -> "MANAGED"
                else -> "MAIN"
            }
        return "[isDeferred=${restoreStateManager.isDeferred()}, accountType=$type, isArchived=$isArchived] "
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
    override fun logLauncherItemsRestoreFailed(
        @BackupRestoreDataType dataType: String,
        count: Int,
        @BackupRestoreError error: String?,
        user: UserHandle?,
        isManagedProfile: Boolean,
        isArchived: Boolean,
    ) {
        FileLog.e(
            TAG,
            "${getMetadataPrefix(user, isManagedProfile, isArchived)}Failed to restore $count $dataType: $error",
        )
        restoreEventLogger.logItemsRestoreFailed(dataType, count, error)
    }

    /**
     * For logging when multiple items of a given data type were successfully restored.
     *
     * @param dataType The data type that was restored.
     * @param count the number of data items restored.
     */
    override fun logLauncherItemsRestored(@BackupRestoreDataType dataType: String, count: Int) {
        FileLog.d(TAG, "${getMetadataPrefix()}Successfully restored $count $dataType")
        restoreEventLogger.logItemsRestored(dataType, count)
    }

    /**
     * Helper to log successfully restoring a single item from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was restored.
     */
    override fun logSingleFavoritesItemRestored(favoritesId: Int) {
        restoreEventLogger.logItemsRestored(favoritesIdToDataType(favoritesId), 1)
    }

    /**
     * Helper to log successfully restoring multiple items from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was restored.
     * @param count number of items that restored.
     */
    override fun logFavoritesItemsRestored(favoritesId: Int, count: Int) {
        FileLog.d(
            TAG,
            "${getMetadataPrefix()}Successfully restored $count items of type $favoritesId",
        )
        restoreEventLogger.logItemsRestored(favoritesIdToDataType(favoritesId), count)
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
    override fun logSingleFavoritesItemRestoreFailed(
        favoritesId: Int,
        @BackupRestoreError error: String?,
        user: UserHandle?,
        isManagedProfile: Boolean,
        isArchived: Boolean,
    ) {
        FileLog.e(
            TAG,
            "${getMetadataPrefix(user, isManagedProfile, isArchived)}Failed to restore item type " +
                "${Favorites.itemTypeToString(favoritesId)}: $error",
        )
        restoreEventLogger.logItemsRestoreFailed(favoritesIdToDataType(favoritesId), 1, error)
    }

    /**
     * Helper to log a failure to restore items from the Favorites table.
     *
     * @param favoritesId The id of the item type from [Favorites] that was not restored.
     * @param count number of items that failed to restore.
     * @param error error type for why the data was not restored.
     * @param user The user handle for the items that failed to restore.
     * @param isManagedProfile Manual override to indicate if the items belong to a work profile.
     * @param isArchived Manual override to indicate if the items are pre-archived.
     */
    override fun logFavoritesItemsRestoreFailed(
        favoritesId: Int,
        count: Int,
        @BackupRestoreError error: String?,
        user: UserHandle?,
        isManagedProfile: Boolean,
        isArchived: Boolean,
    ) {
        FileLog.e(
            TAG,
            "${getMetadataPrefix(user, isManagedProfile, isArchived)}Failed to restore $count items of type " +
                "${Favorites.itemTypeToString(favoritesId)}: $error",
        )
        restoreEventLogger.logItemsRestoreFailed(favoritesIdToDataType(favoritesId), count, error)
    }

    /** {@inheritDoc} */
    override fun logGenericRestoreError(@BackupRestoreError error: String?) {
        FileLog.e(TAG, "${getMetadataPrefix()}Generic restore error: $error")
        restoreEventLogger.logItemsRestoreFailed(DATA_TYPE_GENERIC_ERROR, 1, error)
    }

    /**
     * Uses the current [restoreEventLogger] to report its results to the [backupManager]. Use when
     * done restoring items for Launcher.
     */
    override fun reportLauncherRestoreResults() {
        BackupManager(context).reportDelayedRestoreResult(restoreEventLogger)
    }

    /**
     * Helper method to convert item types from [Favorites] to B&R data types for logging. Also to
     * avoid direct usage of @BackupRestoreDataType which is protected under @SystemApi.
     */
    @BackupRestoreDataType
    private fun favoritesIdToDataType(favoritesId: Int): String =
        when (favoritesId) {
            Favorites.ITEM_TYPE_APPLICATION -> DATA_TYPE_APPLICATION
            Favorites.ITEM_TYPE_FOLDER -> DATA_TYPE_FOLDER
            Favorites.ITEM_TYPE_APPWIDGET -> DATA_TYPE_APPWIDGET
            Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> DATA_TYPE_CUSTOM_APPWIDGET
            Favorites.ITEM_TYPE_DEEP_SHORTCUT -> DATA_TYPE_DEEP_SHORTCUT
            Favorites.ITEM_TYPE_APP_GROUP -> DATA_TYPE_APP_PAIR
            else -> DATA_TYPE_LAUNCHER_ITEM
        }
}
