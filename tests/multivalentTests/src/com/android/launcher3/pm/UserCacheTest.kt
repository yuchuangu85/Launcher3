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

package com.android.launcher3.pm

import android.os.Bundle
import android.os.Process.myUserHandle
import android.os.UserManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.UserIconInfo
import com.android.launcher3.util.rule.MockUsersRule
import com.android.launcher3.util.rule.MockUsersRule.MockUser
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class UserCacheTest {

    @get:Rule val sandboxContext = SandboxApplication().withModelDependency()
    @get:Rule val mockUsersRule = MockUsersRule(sandboxContext)

    private val userCache: UserCache by lazy { UserCache.getInstance(sandboxContext) }

    @MockUser(userType = UserType.WORK, preinstalledApps = ["Google"])
    @Test
    fun `getPreInstallApps returns list of pre installed apps given a user`() {
        // When
        val actualApps = userCache.getPreInstallApps(myUserHandle())
        // Then
        assertThat(actualApps).isEqualTo(setOf("Google"))
    }

    @Test
    @MockUser(userType = UserType.MAIN, userSerial = 42)
    fun `getUserForSerialNumber returns user key matching given entry serial number`() {
        // When
        val actualProfile = userCache.getUserForSerialNumber(42L)
        // Then
        assertThat(actualProfile).isEqualTo(myUserHandle())
    }

    @Test
    @MockUser(userType = UserType.WORK)
    fun `getUserInfo returns cached UserIconInfo given user key`() {
        // When
        val actualIconInfo = userCache.getUserInfo(myUserHandle())
        // Then
        assertThat(actualIconInfo).isEqualTo(UserIconInfo(myUserHandle(), UserType.WORK))
    }

    @Test
    @MockUser(userType = UserType.WORK, userSerial = 42)
    fun `getSerialNumberForUser returns cached UserIconInfo serial number given user key`() {
        // Given
        val expectedSerial = 42L

        // When
        val actualSerial = userCache.getSerialNumberForUser(myUserHandle())
        // Then
        assertThat(actualSerial).isEqualTo(expectedSerial)
    }

    @Test
    @MockUser(userType = UserType.MAIN)
    fun `isUninstallDisabled returns true for DISALLOW_APPS_CONTROL`() {
        val userManager = sandboxContext.spyService(UserManager::class.java)
        val restrictions = Bundle().apply { putBoolean(UserManager.DISALLOW_APPS_CONTROL, true) }
        doReturn(restrictions).whenever(userManager).getUserRestrictions(any())

        assertThat(userCache.isUninstallDisabled(myUserHandle())).isTrue()
    }

    @Test
    @MockUser(userType = UserType.MAIN)
    fun `isUninstallDisabled returns true for DISALLOW_UNINSTALL_APPS`() {
        val userManager = sandboxContext.spyService(UserManager::class.java)
        val restrictions = Bundle().apply { putBoolean(UserManager.DISALLOW_UNINSTALL_APPS, true) }
        doReturn(restrictions).whenever(userManager).getUserRestrictions(any())

        assertThat(userCache.isUninstallDisabled(myUserHandle())).isTrue()
    }
}
