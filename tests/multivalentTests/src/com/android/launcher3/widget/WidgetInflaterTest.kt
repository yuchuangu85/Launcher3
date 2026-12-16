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

package com.android.launcher3.widget

import android.content.ComponentName
import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger.RestoreError
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetInflaterTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
    }

    @Test
    fun inflateAppWidget_whenInvalidIdAndProviderNull_returnsDeleteWithMissingProviderError() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                restoreStatus = LauncherAppWidgetInfo.FLAG_ID_NOT_VALID
                providerName = ComponentName("com.nonexistent.package", "com.nonexistent.Provider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_DELETE)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.MISSING_WIDGET_PROVIDER)
        assertThat(result.reason).contains("WidgetManagerHelper cannot find a provider")
    }

    @Test
    fun inflateAppWidget_whenValidIdAndProviderNull_returnsDeleteWithInvalidWidgetIdError() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                providerName = ComponentName("com.nonexistent.package", "com.nonexistent.Provider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_DELETE)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.INVALID_WIDGET_ID)
        assertThat(result.reason).contains("AppWidgetManager cannot find provider")
    }

    @Test
    fun inflateAppWidget_whenRestoreCompletedAndProviderNull_returnsDeleteWithRestoreError() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                restoreStatus = LauncherAppWidgetInfo.RESTORE_COMPLETED
                providerName = ComponentName("com.nonexistent.package", "com.nonexistent.Provider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_DELETE)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.INVALID_WIDGET_ID)
        assertThat(result.reason).contains("AppWidgetManager cannot find provider")
    }

    @Test
    fun inflateAppWidget_whenInstalledPackageAndProviderNull_returnsZombieWidgetError() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                providerName =
                    ComponentName(context.packageName, "com.example.NonExistentWidgetProvider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_DELETE)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.ZOMBIE_WIDGET)
        assertThat(result.reason).contains("Zombie Widget")
    }

    @Test
    fun inflateAppWidget_whenPendingStatusWithUninstalledPackage_returnsPendingTypeWithInvalidWidgetId() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                restoreStatus = LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY
                providerName = ComponentName("com.nonexistent.package", "com.nonexistent.Provider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_PENDING)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.INVALID_WIDGET_ID)
        assertThat(result.reason).contains("AppWidgetManager cannot find provider")
    }

    @Test
    fun inflateAppWidget_whenPendingStatusWithInstalledPackage_returnsPendingTypeWithZombieWidget() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = false)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                restoreStatus = LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY
                providerName =
                    ComponentName(context.packageName, "com.example.NonExistentWidgetProvider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_PENDING)
        assertThat(result.restoreErrorType).isEqualTo(RestoreError.ZOMBIE_WIDGET)
        assertThat(result.reason).contains("Zombie Widget")
    }

    @Test
    fun inflateAppWidget_whenSafeModeEnabled_returnsPendingWithDefaultError() {
        val widgetInflater = WidgetInflater(context, isSafeModeEnabled = true)
        val info =
            LauncherAppWidgetInfo().apply {
                appWidgetId = 99999
                providerName = ComponentName("com.nonexistent.package", "com.nonexistent.Provider")
            }

        val result = widgetInflater.inflateAppWidget(info)

        assertThat(result.type).isEqualTo(WidgetInflater.TYPE_PENDING)
        assertThat(result.restoreErrorType)
            .isEqualTo(RestoreError.UNSPECIFIED_WIDGET_INFLATION_RESULT)
        assertThat(result.reason).isNull()
    }
}
