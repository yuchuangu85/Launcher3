package com.android.quickstep

/*
 * Copyright (C) 2024 The Android Open Source Project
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

import android.os.UserHandle
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger.RestoreError
import com.android.launcher3.pm.UserCache
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.UserIconInfo
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherRestoreEventLoggerImplTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val mSandboxContext = SandboxApplication()

    private val userCache = mock<UserCache>()
    private val mainUser = UserHandle(0)
    private val workUser = UserHandle(10)
    private val cloneUser = UserHandle(11)
    private val privateUser = UserHandle(12)
    private lateinit var restoreStateManager: RestoreStateManager
    private lateinit var loggerUnderTest: LauncherRestoreEventLoggerImpl

    @Before
    fun setup() {
        restoreStateManager = mock { on { isDeferred() } doReturn false }
        loggerUnderTest = LauncherRestoreEventLoggerImpl(mSandboxContext, userCache, restoreStateManager)
    }

    @Test
    fun `getMetadataPrefix - returns MAIN for null user`() {
        val prefix = loggerUnderTest.getMetadataPrefix(user = null, isManagedProfile = false)
        assertThat(prefix).contains("accountType=MAIN")
    }

    @Test
    fun `getMetadataPrefix - returns MANAGED when isManagedProfile is true`() {
        val prefix = loggerUnderTest.getMetadataPrefix(user = null, isManagedProfile = true)
        assertThat(prefix).contains("accountType=MANAGED")
    }

    @Test
    fun `getMetadataPrefix - returns WORK for work user`() {
        whenever(userCache.getUserInfo(workUser)).doReturn(UserIconInfo(workUser, UserType.WORK))
        val prefix = loggerUnderTest.getMetadataPrefix(user = workUser)
        assertThat(prefix).contains("accountType=WORK")
    }

    @Test
    fun `getMetadataPrefix - returns CLONE for clone user`() {
        whenever(userCache.getUserInfo(cloneUser))
            .doReturn(UserIconInfo(cloneUser, UserType.CLONED))
        val prefix = loggerUnderTest.getMetadataPrefix(user = cloneUser)
        assertThat(prefix).contains("accountType=CLONE")
    }

    @Test
    fun `getMetadataPrefix - returns PRIVATE for private user`() {
        whenever(userCache.getUserInfo(privateUser))
            .doReturn(UserIconInfo(privateUser, UserType.PRIVATE))
        val prefix = loggerUnderTest.getMetadataPrefix(user = privateUser)
        assertThat(prefix).contains("accountType=PRIVATE")
    }

    @Test
    fun `getMetadataPrefix - returns UNKNOWN for user with null userInfo`() {
        whenever(userCache.getUserInfo(mainUser)).doAnswer { null }
        val prefix = loggerUnderTest.getMetadataPrefix(user = mainUser)
        assertThat(prefix).contains("accountType=UNKNOWN")
    }

    @Test
    fun `getMetadataPrefix - returns the user type name when it cannot be mapped to a user profile category`() {
        whenever(userCache.getUserInfo(mainUser))
            .doReturn(UserIconInfo(mainUser, UserType.SYSTEM_HEADLESS))
        val prefix = loggerUnderTest.getMetadataPrefix(user = mainUser)
        assertThat(prefix).contains("accountType=SYSTEM_HEADLESS")
    }

    @Test
    fun `getMetadataPrefix - reflects restoreStateManager isDeferred`() {
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        assertThat(loggerUnderTest.getMetadataPrefix()).contains("isDeferred=true")

        whenever(restoreStateManager.isDeferred()).thenReturn(false)
        assertThat(loggerUnderTest.getMetadataPrefix()).contains("isDeferred=false")
    }

    @Test
    fun `getMetadataPrefix - returns true for isArchived when specified`() {
        val prefix = loggerUnderTest.getMetadataPrefix(isArchived = true)
        assertThat(prefix).contains("isArchived=true")

        val falsePrefix = loggerUnderTest.getMetadataPrefix(isArchived = false)
        assertThat(falsePrefix).contains("isArchived=false")
    }

    @Test
    fun `logLauncherItemsRestoreFailed logs multiple items as failing restore`() {
        // Given
        val expectedDataType = "application"
        val expectedError = "test_failure"
        // When
        loggerUnderTest.logLauncherItemsRestoreFailed(
            dataType = expectedDataType,
            count = 5,
            error = expectedError,
        )
        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(0)
        assertThat(actualResult.failCount).isEqualTo(5)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }

    @Test
    fun `logLauncherItemsRestored logs multiple items as restored`() {
        // Given
        val expectedDataType = "application"
        // When
        loggerUnderTest.logLauncherItemsRestored(dataType = expectedDataType, count = 5)
        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(5)
        assertThat(actualResult.failCount).isEqualTo(0)
        assertThat(actualResult.errors.keys).isEmpty()
    }

    @Test
    fun `logSingleFavoritesItemRestored logs a single Favorites Item as restored`() {
        // Given
        val expectedDataType = "widget"
        // When
        loggerUnderTest.logSingleFavoritesItemRestored(favoritesId = Favorites.ITEM_TYPE_APPWIDGET)
        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(1)
        assertThat(actualResult.failCount).isEqualTo(0)
        assertThat(actualResult.errors.keys).isEmpty()
    }

    @Test
    fun `logSingleFavoritesItemRestoreFailed logs a single Favorites Item as failing restore`() {
        // Given
        val expectedDataType = "widget"
        val expectedError = "test_failure"
        // When
        loggerUnderTest.logSingleFavoritesItemRestoreFailed(
            favoritesId = Favorites.ITEM_TYPE_APPWIDGET,
            error = expectedError,
        )
        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(0)
        assertThat(actualResult.failCount).isEqualTo(1)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }

    @Test
    fun `logSingleFavoritesItemRestoreFailed logs Blank Icon Regression`() {
        // Given
        val expectedDataType = "application"
        val expectedError = RestoreError.BLANK_ICON_REGRESSION

        // When
        loggerUnderTest.logSingleFavoritesItemRestoreFailed(
            favoritesId = Favorites.ITEM_TYPE_APPLICATION,
            error = expectedError,
        )

        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }

    @Test
    fun `logGenericRestoreError logs a generic error`() {
        // Given
        val expectedDataType = "generic_error"
        val expectedError = RestoreError.WIDGET_ID_MAP_LATE

        // When
        loggerUnderTest.logGenericRestoreError(error = expectedError)

        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(0)
        assertThat(actualResult.failCount).isEqualTo(1)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }

    @Test
    fun `logFavoritesItemsRestoreFailed logs multiple Favorites Items as failing restore`() {
        // Given
        val expectedDataType = "deep_shortcut"
        val expectedError = "test_failure"
        // When
        loggerUnderTest.logFavoritesItemsRestoreFailed(
            favoritesId = Favorites.ITEM_TYPE_DEEP_SHORTCUT,
            count = 5,
            error = expectedError,
        )
        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.successCount).isEqualTo(0)
        assertThat(actualResult.failCount).isEqualTo(5)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }

    @Test
    fun `logSingleFavoritesItemRestoreFailed logs Zombie Widget`() {
        // Given
        val expectedDataType = "widget"
        val expectedError = RestoreError.ZOMBIE_WIDGET

        // When
        loggerUnderTest.logSingleFavoritesItemRestoreFailed(
            favoritesId = Favorites.ITEM_TYPE_APPWIDGET,
            error = expectedError,
        )

        // Then
        val actualResult = loggerUnderTest.restoreEventLogger.loggingResults.first()
        assertThat(actualResult.dataType).isEqualTo(expectedDataType)
        assertThat(actualResult.errors.keys).containsExactly(expectedError)
    }
}
