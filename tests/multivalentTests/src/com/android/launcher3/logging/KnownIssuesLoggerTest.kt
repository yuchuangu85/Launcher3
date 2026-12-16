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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger.RestoreError
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify

@RunWith(AndroidJUnit4::class)
class KnownIssuesLoggerTest {

    @Test
    fun logBlankIconRegression_callsRestoreEventLogger() {
        val restoreEventLogger = mock<LauncherRestoreEventLogger>()
        val info = WorkspaceItemInfo().apply { itemType = Favorites.ITEM_TYPE_APPLICATION }

        KnownIssuesLogger.logBlankIconRegression(info, restoreEventLogger)

        verify(restoreEventLogger)
            .logSingleFavoritesItemRestoreFailed(
                Favorites.ITEM_TYPE_APPLICATION,
                RestoreError.BLANK_ICON_REGRESSION,
            )
    }

    @Test
    fun logWidgetIdMapLate_callsRestoreEventLogger() {
        val restoreEventLogger = mock<LauncherRestoreEventLogger>()

        KnownIssuesLogger.logWidgetIdMapLate(restoreEventLogger)

        verify(restoreEventLogger).logGenericRestoreError(RestoreError.WIDGET_ID_MAP_LATE)
    }

    @Test
    fun logWidgetIdMapDuplicate_callsRestoreEventLogger() {
        val restoreEventLogger = mock<LauncherRestoreEventLogger>()

        KnownIssuesLogger.logWidgetIdMapDuplicate(restoreEventLogger)

        verify(restoreEventLogger).logGenericRestoreError(RestoreError.WIDGET_ID_MAP_DUPLICATE)
    }

    @Test
    fun logRestoreDbFallback_callsRestoreEventLogger() {
        val restoreEventLogger = mock<LauncherRestoreEventLogger>()

        KnownIssuesLogger.logRestoreDbFallback(restoreEventLogger)

        verify(restoreEventLogger).logGenericRestoreError(RestoreError.RESTORE_DB_ERROR)
    }

    @Test
    fun logZombieWidget_handlesNullProvider_withoutError() {
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 10
                providerName = null
            }

        KnownIssuesLogger.logZombieWidget(info)
    }

    @Test
    fun logDisabledWidget_handlesNullProvider_withoutError() {
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 12
                providerName = null
            }

        KnownIssuesLogger.logDisabledWidget(info)
    }
}
