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

package com.android.launcher3

import android.app.admin.DevicePolicyManager
import android.app.admin.DevicePolicyResourcesManager
import android.content.Context
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.BadgeProvider.BadgeType
import com.android.launcher3.BadgeProvider.DefaultBadgeProvider
import com.android.launcher3.icons.R
import com.android.launcher3.icons.UserBadgeDrawable
import com.android.systemui.shared.Flags.FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM
import com.google.common.truth.Truth.assertThat
import java.util.function.Supplier
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [BadgeProvider] */
@RunWith(AndroidJUnit4::class)
class BadgeProviderTest {
    @get:Rule val setFlagsRule = SetFlagsRule()

    private val mockContext = mock<Context>()
    private val mockDpm = mock<DevicePolicyManager>()
    private val mockResources = mock<DevicePolicyResourcesManager>()
    private val mockDrawable = mock<Drawable>()

    @Test
    @DisableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    fun workBadge_flagDisabled_returnsLocalDrawable() {
        whenever(mockContext.getDrawable(R.drawable.ic_work_app_badge)).thenReturn(mockDrawable)

        val drawable = DefaultBadgeProvider.getDrawable(mockContext, BadgeType.WORK, 0)

        assertThat(drawable).isNotNull()
        assertThat((drawable as? UserBadgeDrawable)?.drawable)
            .isNotInstanceOf(InsetDrawable::class.java)
        verify(mockContext, never()).getSystemService(DevicePolicyManager::class.java)
        verify(mockContext).getDrawable(R.drawable.ic_work_app_badge)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    fun workBadge_flagEnabled_queriesDpm() {
        whenever(mockContext.getSystemService(DevicePolicyManager::class.java)).thenReturn(mockDpm)
        whenever(mockDpm.resources).thenReturn(mockResources)
        whenever(mockContext.getDrawable(R.drawable.ic_work_app_badge_unscaled))
            .thenReturn(mockDrawable)
        whenever(mockResources.getDrawable(eq("WORK_PROFILE_ICON"), eq("SOLID_COLORED"), any()))
            .thenReturn(mockDrawable)

        val drawable = DefaultBadgeProvider.getDrawable(mockContext, BadgeType.WORK, 0)

        assertThat(drawable).isNotNull()
        assertThat((drawable as? UserBadgeDrawable)?.drawable)
            .isInstanceOf(InsetDrawable::class.java)
        verify(mockResources).getDrawable(eq("WORK_PROFILE_ICON"), eq("SOLID_COLORED"), any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    fun workBadge_flagEnabled_nullDpm_returnsFallback() {
        whenever(mockContext.getSystemService(DevicePolicyManager::class.java)).thenReturn(null)
        whenever(mockContext.getDrawable(R.drawable.ic_work_app_badge_unscaled))
            .thenReturn(mockDrawable)

        val drawable = DefaultBadgeProvider.getDrawable(mockContext, BadgeType.WORK, 0)

        assertThat(drawable).isNotNull()
        assertThat((drawable as? UserBadgeDrawable)?.drawable)
            .isInstanceOf(InsetDrawable::class.java)
        verify(mockContext).getDrawable(R.drawable.ic_work_app_badge_unscaled)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DYNAMIC_WORK_PROFILE_ICON_VIA_DPM)
    fun workBadge_flagEnabled_dpmFallback_returnsFallback() {
        whenever(mockContext.getSystemService(DevicePolicyManager::class.java)).thenReturn(mockDpm)
        whenever(mockDpm.resources).thenReturn(mockResources)
        whenever(mockContext.getDrawable(R.drawable.ic_work_app_badge_unscaled))
            .thenReturn(mockDrawable)
        whenever(mockResources.getDrawable(eq("WORK_PROFILE_ICON"), eq("SOLID_COLORED"), any()))
            .thenAnswer { invocation ->
                val fallback = invocation.getArgument<Supplier<Drawable>>(2)
                fallback.get()
            }

        val drawable = DefaultBadgeProvider.getDrawable(mockContext, BadgeType.WORK, 0)

        assertThat(drawable).isNotNull()
        assertThat((drawable as? UserBadgeDrawable)?.drawable)
            .isInstanceOf(InsetDrawable::class.java)
        verify(mockResources).getDrawable(eq("WORK_PROFILE_ICON"), eq("SOLID_COLORED"), any())
        verify(mockContext).getDrawable(R.drawable.ic_work_app_badge_unscaled)
    }
}
