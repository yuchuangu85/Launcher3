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

package com.android.launcher3.allapps

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.WORK_EDU_STEP
import com.android.launcher3.R
import com.android.launcher3.model.StringCache
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class WorkEduCardTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val context = TestActivityContext(app)

    private lateinit var launcherPrefs: LauncherPrefs

    @Before
    fun setUp() {
        launcherPrefs = LauncherPrefs.get(context)
        launcherPrefs.remove(WORK_EDU_STEP)
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_desktop_setsLinkMovementMethodOnTitle() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu_desktop, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        assertNotNull("Title view should exist in desktop layout", titleView)
        assertTrue(
            "Title view movement method should be LinkMovementMethod in desktop mode",
            titleView.movementMethod is LinkMovementMethod,
        )
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_phone_doesNotSetLinkMovementMethodOnTitle() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_PHONE
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        assertNotNull("Title view should exist", titleView)
        assertNull(
            "Title view movement method should not be set in phone mode",
            titleView.movementMethod,
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_badgeProviderFallback_setsFallbackDrawable() {
        context.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu_desktop, null, false) as WorkEduCard

        card.updateStringFromCache()

        val iconView = card.findViewById<ImageView>(R.id.work_apps_edu_icon)
        assertNotNull("Icon view should exist in desktop layout", iconView)
        assertNotNull("Icon view should have a drawable set (badge or fallback)", iconView.drawable)
    }

    @Test
    fun onClick_updatesWorkEduStepPrefTo1() {
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard
        val actionBtn = card.findViewById<View>(R.id.action_btn)

        card.onClick(actionBtn)

        val eduStep = launcherPrefs.get(WORK_EDU_STEP)
        assertEquals("WORK_EDU_STEP should be updated to 1 upon click", 1, eduStep)
    }

    @Test
    fun onMeasure_adjustsWrapperWidthToTabWidth() {
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard
        card.measure(
            View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(500, View.MeasureSpec.UNSPECIFIED),
        )
        val wrapper = card.findViewById<View>(R.id.wrapper)
        assertNotNull("Wrapper view should exist", wrapper)
        assertTrue("Wrapper width should be set", wrapper.layoutParams.width > 0)
    }

    @Test
    fun removeCard_withDefaultPosition_removesViewFromParent() {
        val inflater = LayoutInflater.from(context)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard
        val parent = FrameLayout(context)
        parent.addView(card)

        card.onAnimationEnd(card.mDismissAnim)

        assertEquals(
            "Card should be removed from parent when mPosition is -1",
            0,
            parent.childCount,
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_desktop_withCustomStringCache_setsCustomTitleAndSubtext() {
        val customCache =
            StringCache(
                workProfileEdu = "Custom Desktop Title",
                workProfileEduSubtext = "Custom Desktop Subtext",
            )
        val customContext =
            object : TestActivityContext(app) {
                override fun getStringCache(): StringCache = customCache
            }
        customContext.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP
        val inflater = LayoutInflater.from(customContext)
        val card = inflater.inflate(R.layout.work_apps_edu_desktop, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        val subtextView = card.findViewById<TextView>(R.id.work_apps_edu_subtext)
        assertNotNull("Title view should exist in desktop layout", titleView)
        assertNotNull("Subtext view should exist in desktop layout", subtextView)
        assertEquals("Custom Desktop Title", titleView.text.toString())
        assertEquals("Custom Desktop Subtext", subtextView.text.toString())
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_phone_withCustomStringCache_setsCustomTitle() {
        val customCache = StringCache(workProfileEdu = "Custom Phone Title")
        val customContext =
            object : TestActivityContext(app) {
                override fun getStringCache(): StringCache = customCache
            }
        customContext.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_PHONE
        val inflater = LayoutInflater.from(customContext)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        assertNotNull("Title view should exist", titleView)
        assertEquals("Custom Phone Title", titleView.text.toString())
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_desktop_nullCache_usesFallbackStrings() {
        val nullCacheContext =
            object : TestActivityContext(app) {
                override fun getStringCache(): StringCache? = null
            }
        nullCacheContext.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_DESKTOP
        val inflater = LayoutInflater.from(nullCacheContext)
        val card = inflater.inflate(R.layout.work_apps_edu_desktop, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        val subtextView = card.findViewById<TextView>(R.id.work_apps_edu_subtext)
        assertNotNull("Title view should exist in desktop layout", titleView)
        assertNotNull("Subtext view should exist in desktop layout", subtextView)
        assertEquals(
            nullCacheContext.getString(R.string.work_profile_edu_desktop_title),
            titleView.text.toString(),
        )
        assertEquals(
            nullCacheContext.getString(R.string.work_profile_edu_subtext),
            subtextView.text.toString(),
        )
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun updateStringFromCache_phone_nullCache_usesFallbackTitle() {
        val nullCacheContext =
            object : TestActivityContext(app) {
                override fun getStringCache(): StringCache? = null
            }
        nullCacheContext.deviceProfile.inv.deviceType = InvariantDeviceProfile.TYPE_PHONE
        val inflater = LayoutInflater.from(nullCacheContext)
        val card = inflater.inflate(R.layout.work_apps_edu, null, false) as WorkEduCard

        card.updateStringFromCache()

        val titleView = card.findViewById<TextView>(R.id.work_apps_paused_title)
        assertNotNull("Title view should exist", titleView)
        assertEquals(
            nullCacheContext.getString(R.string.work_profile_edu_work_apps),
            titleView.text.toString(),
        )
    }
}
