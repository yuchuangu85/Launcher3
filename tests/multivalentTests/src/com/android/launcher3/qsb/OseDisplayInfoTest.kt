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

package com.android.launcher3.qsb

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.pm.PackageManager.NameNotFoundException
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.qsb.OseDisplayInfo.getAppName
import com.android.launcher3.qsb.OseDisplayInfo.loadLabel
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class OseDisplayInfoTest {

    private val packageManager: PackageManager = mock()
    private val context: Context = mock { on { it.packageManager } doReturn packageManager }

    @Test
    fun loadLabel_nullPackage_returnsEmptyString() {
        val oseInfo = OSEInfo(pkg = null)
        assertEquals("", oseInfo.loadLabel(context))
    }

    @Test
    fun loadLabel_validPackage_returnsAppName() {
        val appInfo = ApplicationInfo()
        doReturn(appInfo).whenever(packageManager).getApplicationInfo("com.example.search", 0)
        doReturn("Search Engine").whenever(packageManager).getApplicationLabel(appInfo)

        val oseInfo = OSEInfo(pkg = "com.example.search")
        assertEquals("Search Engine", oseInfo.loadLabel(context))
    }

    @Test
    fun getAppName_packageFound_returnsLabel() {
        val appInfo = ApplicationInfo()
        doReturn(appInfo).whenever(packageManager).getApplicationInfo("com.example.search", 0)
        doReturn("Search Engine").whenever(packageManager).getApplicationLabel(appInfo)
        assertEquals("Search Engine", getAppName(context, "com.example.search"))
    }

    @Test
    fun getAppName_packageNotFound_returnsPackageName() {
        doThrow(NameNotFoundException())
            .whenever(packageManager)
            .getApplicationInfo("com.example.unknown", 0)
        assertEquals("com.example.unknown", getAppName(context, "com.example.unknown"))
    }
}
