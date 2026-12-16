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

import android.content.Context
import android.database.Cursor
import android.os.UserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.pm.UserCache
import com.android.launcher3.util.UserIconInfo
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class LauncherRestoreEventLoggerTest {

    private val context = mock<Context>()
    private val userCache = mock<UserCache>()
    private val mainUser = UserHandle(0)
    private val workUser = UserHandle(10)
    private val cloneUser = UserHandle(11)
    private val privateUser = UserHandle(12)
    private lateinit var logger: LauncherRestoreEventLogger

    @Before
    fun setup() {
        logger = LauncherRestoreEventLogger(context, userCache)
    }

    @Test
    fun testGetRestoreFlagString_Completed() {
        val result =
            LauncherRestoreEventLogger.getRestoreFlagString(0, Favorites.ITEM_TYPE_APPLICATION)
        assertThat(result).isEqualTo("RESTORE_COMPLETED")
    }

    @Test
    fun testGetRestoreFlagString_AppFlags() {
        val flags = WorkspaceItemInfo.FLAG_RESTORED_ICON or WorkspaceItemInfo.FLAG_RESTORE_STARTED
        val result =
            LauncherRestoreEventLogger.getRestoreFlagString(flags, Favorites.ITEM_TYPE_APPLICATION)
        assertThat(result).contains("FLAG_RESTORED_ICON")
        assertThat(result).contains("FLAG_RESTORE_STARTED")
        assertThat(result).contains("($flags)")
    }

    @Test
    fun testGetRestoreFlagString_WidgetFlags() {
        val flags =
            LauncherAppWidgetInfo.FLAG_ID_NOT_VALID or LauncherAppWidgetInfo.FLAG_PROVIDER_NOT_READY
        val result =
            LauncherRestoreEventLogger.getRestoreFlagString(flags, Favorites.ITEM_TYPE_APPWIDGET)
        assertThat(result).contains("FLAG_ID_NOT_VALID")
        assertThat(result).contains("FLAG_PROVIDER_NOT_READY")
        assertThat(result).contains("($flags)")
    }

    @Test
    fun testGetColumnValueString_ItemType() {
        val cursor = mock<Cursor>()
        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.ITEM_TYPE,
                Favorites.ITEM_TYPE_APPLICATION,
                null,
            )
        assertThat(result).isEqualTo("APP")
    }

    @Test
    fun testGetColumnValueString_Container() {
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.CONTAINER) } doReturn 0
                on { getInt(0) } doReturn Favorites.CONTAINER_HOTSEAT
            }
        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.CONTAINER,
                Favorites.ITEM_TYPE_APPLICATION,
                null,
            )
        assertThat(result).isEqualTo("hotseat")
    }

    @Test
    fun testGetColumnValueString_Restored() {
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.RESTORED) } doReturn 0
                on { getInt(0) } doReturn 0
            }
        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.RESTORED,
                Favorites.ITEM_TYPE_APPLICATION,
                null,
            )
        assertThat(result).isEqualTo("RESTORE_COMPLETED")
    }

    @Test
    fun testGetColumnValueString_ProfileId_Personal() {
        val profileId = 10L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn profileId
            }
        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = profileId,
            )
        assertThat(result).isEqualTo("$profileId (MAIN)")
    }

    @Test
    fun testGetColumnValueString_ProfileId_ManagedOverride() {
        val personalId = 0L
        val managedId = 10L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn managedId
            }
        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = personalId,
                managedProfileIds = setOf(managedId),
            )
        assertThat(result).isEqualTo("$managedId (MANAGED)")
    }

    @Test
    fun testGetColumnValueString_ProfileId_CacheHit_Work() {
        val profileId = 10L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn profileId
            }
        whenever(userCache.getUserForSerialNumber(profileId)).doReturn(workUser)
        whenever(userCache.getSerialNumberForUser(workUser)).doReturn(profileId)
        whenever(userCache.getUserInfo(workUser)).doReturn(UserIconInfo(workUser, UserType.WORK))

        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = 0L,
            )
        assertThat(result).isEqualTo("$profileId (WORK)")
    }

    @Test
    fun testGetColumnValueString_ProfileId_CacheHit_Clone() {
        val profileId = 11L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn profileId
            }
        whenever(userCache.getUserForSerialNumber(profileId)).doReturn(cloneUser)
        whenever(userCache.getSerialNumberForUser(cloneUser)).doReturn(profileId)
        whenever(userCache.getUserInfo(cloneUser))
            .doReturn(UserIconInfo(cloneUser, UserType.CLONED))

        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = 0L,
            )
        assertThat(result).isEqualTo("$profileId (CLONE)")
    }

    @Test
    fun testGetColumnValueString_ProfileId_CacheHit_Private() {
        val profileId = 12L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn profileId
            }
        whenever(userCache.getUserForSerialNumber(profileId)).doReturn(privateUser)
        whenever(userCache.getSerialNumberForUser(privateUser)).doReturn(profileId)
        whenever(userCache.getUserInfo(privateUser))
            .doReturn(UserIconInfo(privateUser, UserType.PRIVATE))

        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = 0L,
            )
        assertThat(result).isEqualTo("$profileId (PRIVATE)")
    }

    @Test
    fun testGetColumnValueString_ProfileId_CacheMiss() {
        val profileId = 99L
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(Favorites.PROFILE_ID) } doReturn 0
                on { getLong(0) } doReturn profileId
            }
        // Cache says user 0 for any number, so serial mismatch
        whenever(userCache.getUserForSerialNumber(any())).doReturn(mainUser)
        whenever(userCache.getSerialNumberForUser(any())).doReturn(0L)

        val result =
            logger.getColumnValueString(
                cursor,
                Favorites.PROFILE_ID,
                Favorites.ITEM_TYPE_APPLICATION,
                mainProfileId = 0L,
            )
        assertThat(result).isEqualTo(profileId.toString())
    }

    @Test
    fun testGetColumnValueString_Other() {
        val columnName = "title"
        val columnValue = "My App"
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(columnName) } doReturn 0
                on { getString(0) } doReturn columnValue
            }
        val result =
            logger.getColumnValueString(cursor, columnName, Favorites.ITEM_TYPE_APPLICATION, null)
        assertThat(result).isEqualTo(columnValue)
    }

    @Test
    fun testGetColumnValueString_NullValue() {
        val columnName = "title"
        val cursor =
            mock<Cursor> {
                on { getColumnIndex(columnName) } doReturn 0
                on { isNull(0) } doReturn true
            }
        val result =
            logger.getColumnValueString(cursor, columnName, Favorites.ITEM_TYPE_APPLICATION, null)
        assertThat(result).isEqualTo("null")
    }

    @Test
    fun testGetColumnValueString_MissingColumn() {
        val columnName = "non_existent"
        val cursor = mock<Cursor> { on { getColumnIndex(columnName) } doReturn -1 }
        val result =
            logger.getColumnValueString(cursor, columnName, Favorites.ITEM_TYPE_APPLICATION, null)
        assertThat(result).isEqualTo("MISSING_COLUMN")
    }
}
