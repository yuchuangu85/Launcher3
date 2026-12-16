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
package com.android.launcher3.logging

import com.android.launcher3.backuprestore.LauncherRestoreEventLogger
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger.RestoreError
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.LauncherAppWidgetInfo

/**
 * Utility class to log information about known issues or recurring regressions. This provides a
 * single place to monitor specific bugs with a dedicated tag.
 */
object KnownIssuesLogger {
    private const val TAG = "KnownIssuesLogger"

    /**
     * Logs when a high-resolution icon was requested for a workspace item but a low-res blank pixel
     * was returned.
     *
     * This occurs when the icon cache fails to find a bitmap for an uninstalled app (common during
     * restore) and incorrectly defaults to a 1x1 low-res placeholder instead of the high-res
     * default logo. This triggers a "low-res feedback loop" where subsequent high-res updates from
     * the Play Store are downsampled to match the current low-res state.
     *
     * See b/506195905 for context.
     */
    fun logBlankIconRegression(
        info: ItemInfoWithIcon,
        restoreEventLogger: LauncherRestoreEventLogger?,
    ) {
        val identifier = info.targetPackage ?: "unknown"
        FileLog.e(
            TAG,
            "REGRESSION (b/506195905): High-res icon requested for $identifier " +
                "but received a low-res blank pixel!",
        )
        restoreEventLogger?.logSingleFavoritesItemRestoreFailed(
            info.itemType,
            RestoreError.BLANK_ICON_REGRESSION,
        )
    }

    /**
     * Logs when the widget ID mapping broadcast arrives but the Launcher restore process is no
     * longer pending.
     */
    fun logWidgetIdMapLate(restoreEventLogger: LauncherRestoreEventLogger?) {
        FileLog.w(
            TAG,
            "Restored App Widget Ids received but Launcher restore is not pending. " +
                "New widget Ids might have already been processed or might be lost.",
        )
        restoreEventLogger?.logGenericRestoreError(RestoreError.WIDGET_ID_MAP_LATE)
    }

    /**
     * Logs when the widget ID mapping broadcast contains duplicate old or new widget IDs.
     *
     * See b/540166925 for context.
     */
    fun logWidgetIdMapDuplicate(restoreEventLogger: LauncherRestoreEventLogger?) {
        FileLog.e(
            TAG,
            "Restored App Widget Ids broadcast contains duplicate widget IDs in old or new IDs mapping.",
        )
        restoreEventLogger?.logGenericRestoreError(RestoreError.WIDGET_ID_MAP_DUPLICATE)
    }

    /** Logs when Launcher fails to restore the database and falls back to a default layout. */
    fun logRestoreDbFallback(restoreEventLogger: LauncherRestoreEventLogger?) {
        FileLog.e(
            TAG,
            "Failed to verify or sanitize restored database. Falling back to default layout.",
        )
        restoreEventLogger?.logGenericRestoreError(RestoreError.RESTORE_DB_ERROR)
    }

    /**
     * Logs when a restored widget is determined to be in a "zombie" state. This occurs when the
     * provider app is installed and its widget receiver component exists, but AppWidgetManager
     * returns null AppWidgetInfo, causing Launcher to delete it.
     *
     * Note: Restore metrics logging for [RestoreError.ZOMBIE_WIDGET] is handled downstream when
     * [LoaderCursor.markDeleted] is invoked in [WorkspaceItemProcessor].
     *
     * See b/506381697 for context.
     */
    fun logZombieWidget(info: LauncherAppWidgetInfo) {
        val provider = info.providerName?.flattenToShortString() ?: "unknown"
        FileLog.e(TAG, "Restored widget is a zombie! ID=${info.appWidgetId}, Provider=$provider")
    }

    /**
     * Logs when a restored widget's provider component is disabled (either programmatically or by
     * default in the manifest), causing AppWidgetManager to return null AppWidgetInfo and Launcher
     * to delete it.
     *
     * Note: Restore metrics logging for [RestoreError.DISABLED_WIDGET] is handled downstream when
     * [LoaderCursor.markDeleted] is invoked in [WorkspaceItemProcessor].
     *
     * See b/492828038 for context.
     */
    fun logDisabledWidget(info: LauncherAppWidgetInfo) {
        val provider = info.providerName?.flattenToShortString() ?: "unknown"
        FileLog.e(
            TAG,
            "Restored widget provider component is disabled! " +
                "ID=${info.appWidgetId}, Provider=$provider",
        )
    }
}
