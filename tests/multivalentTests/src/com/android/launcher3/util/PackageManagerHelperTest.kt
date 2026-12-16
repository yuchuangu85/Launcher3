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

package com.android.launcher3.util

import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import android.os.Process
import android.os.UserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class PackageManagerHelperTest {

    private val user: UserHandle = Process.myUserHandle()
    private val componentName = ComponentName("com.example.app", "com.example.app.WidgetProvider")

    private lateinit var context: Context
    private lateinit var packageManager: PackageManager

    @Before
    fun setup() {
        context = mock()
        packageManager = mock()
        whenever(context.user).thenReturn(user)
        whenever(context.packageManager).thenReturn(packageManager)
    }

    @Test
    fun isComponentDisabled_returnsTrue_whenSettingIsDisabled() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_DISABLED)

        assertTrue(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsTrue_whenSettingIsDisabledUser() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER)

        assertTrue(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsTrue_whenSettingIsDefaultAndManifestDisabled() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val info = ActivityInfo().apply { enabled = false }
        whenever(
                packageManager.getReceiverInfo(
                    eq(componentName),
                    eq(PackageManager.MATCH_DISABLED_COMPONENTS),
                )
            )
            .thenReturn(info)

        assertTrue(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsFalse_whenSettingIsDefaultAndManifestEnabled() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        val info = ActivityInfo().apply { enabled = true }
        whenever(
                packageManager.getReceiverInfo(
                    eq(componentName),
                    eq(PackageManager.MATCH_DISABLED_COMPONENTS),
                )
            )
            .thenReturn(info)

        assertFalse(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsFalse_whenSettingIsEnabled() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_ENABLED)

        assertFalse(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsFalse_whenComponentDoesNotExist() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .doThrow(IllegalArgumentException("Component not found"))

        assertFalse(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsFalse_whenReceiverNotFoundInManifest() {
        whenever(packageManager.getComponentEnabledSetting(eq(componentName)))
            .thenReturn(PackageManager.COMPONENT_ENABLED_STATE_DEFAULT)
        whenever(
                packageManager.getReceiverInfo(
                    eq(componentName),
                    eq(PackageManager.MATCH_DISABLED_COMPONENTS),
                )
            )
            .doThrow(NameNotFoundException("Receiver not found"))

        assertFalse(PackageManagerHelper.isComponentDisabled(context, componentName, user))
    }

    @Test
    fun isComponentDisabled_returnsFalse_whenComponentNameIsNull() {
        assertFalse(PackageManagerHelper.isComponentDisabled(context, null, user))
    }
}
