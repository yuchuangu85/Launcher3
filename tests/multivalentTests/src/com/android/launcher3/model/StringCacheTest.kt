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

package com.android.launcher3.model

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.R
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class StringCacheTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val context = TestActivityContext(app)

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun fromContext_desktop_flagEnabled_setsDesktopTitleAndSubtext() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP

        val cache = StringCache.fromContext(context)

        assertNotNull("StringCache should not be null", cache)
        assertEquals(
            "workProfileEdu should match desktop title string",
            context.getString(R.string.work_profile_edu_desktop_title),
            cache.workProfileEdu,
        )
        assertEquals(
            "workProfileEduSubtext should match subtext string",
            context.getString(R.string.work_profile_edu_subtext),
            cache.workProfileEduSubtext,
        )
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun fromContext_desktop_flagDisabled_setsDefaultTitle() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP

        val cache = StringCache.fromContext(context)

        assertNotNull("StringCache should not be null", cache)
        assertEquals(
            "workProfileEdu should match default title string when flag is disabled",
            context.getString(R.string.work_profile_edu_work_apps),
            cache.workProfileEdu,
        )
        assertNull(
            "workProfileEduSubtext should be null when flag is disabled on desktop",
            cache.workProfileEduSubtext,
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun fromContext_phone_flagEnabled_setsDefaultTitle() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_PHONE

        val cache = StringCache.fromContext(context)

        assertNotNull("StringCache should not be null", cache)
        assertEquals(
            "workProfileEdu should match default work apps title string when flag is enabled on phone",
            context.getString(R.string.work_profile_edu_work_apps),
            cache.workProfileEdu,
        )
        assertNull("workProfileEduSubtext should be null on phone", cache.workProfileEduSubtext)
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun fromContext_phone_flagDisabled_setsDefaultTitle() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_PHONE

        val cache = StringCache.fromContext(context)

        assertNotNull("StringCache should not be null", cache)
        assertEquals(
            "workProfileEdu should match default work apps title string",
            context.getString(R.string.work_profile_edu_work_apps),
            cache.workProfileEdu,
        )
        assertNull(
            "workProfileEduSubtext should be null when flag is disabled",
            cache.workProfileEduSubtext,
        )
    }

    @Test
    fun constructor_setsWorkProfileEduSubtext() {
        val cache = StringCache(workProfileEduSubtext = "test_subtext")
        assertEquals("test_subtext", cache.workProfileEduSubtext)
        assertNull(cache.workProfileEdu)
    }
}
