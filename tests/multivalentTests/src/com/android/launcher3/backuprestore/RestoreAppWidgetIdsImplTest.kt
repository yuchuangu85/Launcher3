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
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.provider.IRestoreDbTaskWriteDao
import com.android.launcher3.provider.RestoreDbTaskWriteDao
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.provider.RestoreStateManager.Companion.setPending
import com.android.launcher3.util.IntArray.wrap
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.rule.MockUsersRule
import com.android.launcher3.util.rule.MockUsersRule.MockUser
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class RestoreAppWidgetIdsImplTest {

    @JvmField @Rule val context: SandboxApplication = SandboxApplication().withModelDependency()

    @JvmField @Rule val mMockUsers: MockUsersRule = MockUsersRule(context)

    private lateinit var controller: ModelDbController
    private lateinit var restoreStateManager: RestoreStateManager
    private lateinit var restoreEventLogger: LauncherRestoreEventLogger
    private lateinit var appWidgetHost: AppWidgetHost
    private lateinit var restoreDbTaskWriteDao: IRestoreDbTaskWriteDao

    @Before
    fun setup() {
        controller = context.getAppComponent().getTestableModelState().dbController
        restoreStateManager = RestoreStateManager(LauncherPrefs.get(context))
        restoreEventLogger = mock()
        appWidgetHost = AppWidgetHost(context, 1012)
        restoreDbTaskWriteDao = RestoreDbTaskWriteDao(controller)
    }

    @After
    fun teardown() {
        appWidgetHost.deleteHost()
        restoreStateManager.removeRestoreFlagSync()
    }

    @Test
    fun givenLauncherPrefsHasNoIds_whenRestoreAppWidgetIdsIfExists_thenIdsAreRemoved() {
        // When
        restoreAppWidgetIds().restore(controller, restoreDbTaskWriteDao)
        // Then
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isFalse()
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    fun givenNoPendingRestore_WhenRestoreAppWidgetIds_ThenRemoveNewWidgetIds() {
        // Given
        val expectedHost = AppWidgetHost(context, 1012)
        val expectedOldIds: IntArray = generateOldWidgetIds(expectedHost)
        val expectedNewIds: IntArray = generateNewWidgetIds(expectedHost, expectedOldIds)
        restoreStateManager.removeRestoreFlag()

        // When
        setRestoredAppWidgetIds(context, expectedOldIds, expectedNewIds)
        restoreAppWidgetIds().restore(controller, restoreDbTaskWriteDao)

        // Then
        assertThat(expectedHost.getAppWidgetIds()).isEqualTo(expectedOldIds)
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isFalse()
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    fun givenRestoreWithMissingWidgets_WhenRestoreAppWidgetIds_ThenRemoveNewIds() {
        // Given
        val expectedHost = AppWidgetHost(context, 1012)
        val expectedOldIds: IntArray = generateOldWidgetIds(expectedHost)
        val expectedNewIds: IntArray = generateNewWidgetIds(expectedHost, expectedOldIds)

        // Ensure no widgets exist in DB with these IDs
        setPending(context, false)

        // When
        setRestoredAppWidgetIds(context, expectedOldIds, expectedNewIds)
        restoreAppWidgetIds().restore(controller, restoreDbTaskWriteDao)

        // Then
        assertThat(expectedHost.getAppWidgetIds()).isEqualTo(expectedOldIds)
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isFalse()

        // Verify that the new IDs were NOT added to the database since old ones weren't there
        for (newId in expectedNewIds) {
            Assert.assertEquals(
                0,
                getCount(controller.db, "select * from favorites where appWidgetId = " + newId)
                    .toLong(),
            )
        }
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    fun givenRestore_WhenRestoreAppWidgetIds_ThenAddNewIds() {
        // Given
        val expectedHost = AppWidgetHost(context, 1012)
        val expectedOldIds: IntArray = generateOldWidgetIds(expectedHost)
        val expectedNewIds: IntArray = generateNewWidgetIds(expectedHost, expectedOldIds)

        // Add the OLD widgets to the database so they can be remapped
        for (oldId in expectedOldIds) {
            addWidgetToDb(controller, oldId)
        }
        setPending(context, false)

        // When
        setRestoredAppWidgetIds(context, expectedOldIds, expectedNewIds)
        restoreAppWidgetIds().restore(controller, restoreDbTaskWriteDao)

        // Then
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isFalse()
        for (newId in expectedNewIds) {
            Assert.assertEquals(
                1,
                getCount(controller.db, "select * from favorites where appWidgetId = " + newId)
                    .toLong(),
            )
        }
    }

    private fun restoreAppWidgetIds(): RestoreAppWidgetIdsImpl =
        RestoreAppWidgetIdsImpl(context, restoreStateManager, restoreEventLogger, appWidgetHost)

    private fun generateOldWidgetIds(host: AppWidgetHost): IntArray {
        // generate some widget ids in case there are none
        host.allocateAppWidgetId()
        host.allocateAppWidgetId()
        return host.getAppWidgetIds()
    }

    private fun generateNewWidgetIds(host: AppWidgetHost, oldWidgetIds: IntArray): IntArray {
        // map as many new ids as old ids
        return oldWidgetIds.map { host.allocateAppWidgetId() }.toIntArray()
    }

    private fun setRestoredAppWidgetIds(context: Context, oldIds: IntArray, newIds: IntArray) {
        LauncherPrefs.get(context)
            .putSync(
                LauncherPrefs.OLD_APP_WIDGET_IDS to wrap(*oldIds).toConcatString(),
                LauncherPrefs.APP_WIDGET_IDS to wrap(*newIds).toConcatString(),
            )
    }

    private fun getCount(db: SQLiteDatabase, sql: String): Int {
        db.rawQuery(sql, null).use { c ->
            return c.count
        }
    }

    private fun addWidgetToDb(controller: ModelDbController, widgetId: Int) {
        val profileId = 42L
        val values = ContentValues()
        values.put(Favorites._ID, controller.generateNewItemId())
        values.put(Favorites.ITEM_TYPE, Favorites.ITEM_TYPE_APPWIDGET)
        values.put(Favorites.APPWIDGET_ID, widgetId)
        values.put(Favorites.RESTORED, LauncherAppWidgetInfo.FLAG_ID_NOT_VALID)
        values.put(Favorites.PROFILE_ID, profileId)
        controller.insert(values)
    }
}
