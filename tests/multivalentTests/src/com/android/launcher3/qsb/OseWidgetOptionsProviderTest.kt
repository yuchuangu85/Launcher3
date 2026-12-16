/*
 * Copyright (C) 2025 The Android Open Source Project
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

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
import android.content.ComponentName
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.preference.Preference
import com.android.launcher3.Flags
import com.android.launcher3.InMemoryLauncherPrefs
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.WidgetUtils
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(LauncherAppComponent::class)
class OseWidgetOptionsProviderTest {

    @get:Rule(order = 1) val flags = SetFlagsRule()
    @get:Rule(order = 2) val mockitoRule = MockitoJUnit.rule()
    @get:Rule(order = 3) val sandboxContext = SandboxApplication()

    @BindValue @Mock lateinit var oseWidgetManager: OseWidgetManager
    @BindValue val prefs: LauncherPrefs = InMemoryLauncherPrefs(sandboxContext)
    @Mock lateinit var activity: Activity

    private val underTest: OseWidgetOptionsProvider
        get() = sandboxContext.appComponent.oseWidgetOptionsProvider

    private val testProviderInfo =
        MutableListenableRef<AppWidgetProviderInfo?>(WidgetUtils.findWidgetProvider(false))

    @Before
    fun setup() {
        doReturn(testProviderInfo).whenever(oseWidgetManager).providerInfo
        sandboxContext.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    fun `appWidgetSupportsReconfigure returns false when providerInfo value is null`() {
        testProviderInfo.dispatchValue(null)
        assertNull(underTest.getWidgetReconfigureAction())
    }

    @Test
    fun `appWidgetSupportsReconfigure returns false when configure is null`() {
        doReturn(testProviderInfo).whenever(oseWidgetManager).providerInfo

        assertNull(underTest.getWidgetReconfigureAction())
    }

    @Test
    fun `appWidgetSupportsReconfigure returns false when not reconfigurable`() {
        // Not reconfigurable
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(0))
        assertNull(underTest.getWidgetReconfigureAction())
    }

    @Test
    fun `appWidgetSupportsReconfigure returns true when reconfigurable and configure is not null`() {
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(WIDGET_FEATURE_RECONFIGURABLE))

        assertNotNull(underTest.getWidgetReconfigureAction())
    }

    @Test
    fun `appWidgetSupportsReconfigure handles other widget features correctly`() {
        // Other features present, but not reconfigurable
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(2))

        assertNull(underTest.getWidgetReconfigureAction())
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_FIXED_QSB_AT_BOTTOM)
    fun `getOptionItems returns empty list when reconfigure is NOT supported`() {
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(2))

        assertNull(underTest.getWidgetReconfigureAction())
        assertTrue(underTest.getOptionItems().isEmpty())
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_FIXED_QSB_AT_BOTTOM)
    fun `getOptionItems returns search settings item with correct eventId`() {
        val options = underTest.getOptionItems()
        assertTrue(options.isNotEmpty())
        assertEquals(
            StatsLogManager.LauncherEvent.LAUNCHER_QSB_SEARCH_SETTINGS_TAP,
            options[0].eventId,
        )
    }

    @Test
    fun bindWidgetReconfigureOption_updates_visibility_on_provider_change() {
        doReturn(MAIN_EXECUTOR).whenever(activity).mainExecutor

        val preference: Preference = mock()
        underTest.bindWidgetReconfigureOption(activity, preference)

        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(preference).isVisible = false

        // Visibility updated when providerInfo changes
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(WIDGET_FEATURE_RECONFIGURABLE))
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(preference).isVisible = true
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_FIXED_QSB_AT_BOTTOM)
    fun bindWidgetReconfigureOption_updates_visibility_on_pref_change() {
        doReturn(MAIN_EXECUTOR).whenever(activity).mainExecutor
        testProviderInfo.dispatchValue(getProviderInfoWithFeatures(WIDGET_FEATURE_RECONFIGURABLE))

        val preference: Preference = mock()
        underTest.bindWidgetReconfigureOption(activity, preference)

        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(preference).isVisible = true

        // Visibility updated when preference changes
        reset(preference)
        prefs.putSync(SHOW_QSB_ON_HOMESCREEN to false)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(preference).isVisible = false

        // Visibility updated when preference changes
        reset(preference)
        prefs.putSync(SHOW_QSB_ON_HOMESCREEN to true)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(preference).isVisible = true
    }

    private fun getProviderInfoWithFeatures(features: Int = 0) =
        WidgetUtils.findWidgetProvider(true).apply {
            configure = ComponentName("test", "test")
            widgetFeatures = features
        }
}
