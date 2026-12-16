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

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo
import android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER
import android.content.ComponentName
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Flags
import com.android.launcher3.InMemoryLauncherPrefs
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.deviceprofile.HotseatProfile
import com.android.launcher3.deviceprofile.TaskbarConfiguration
import com.android.launcher3.display.DisplayController
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.graphics.theme.ThemePreference
import com.android.launcher3.qsb.OSEManager.Companion.OSE_LOOPER
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.MutableDiffAwareRef
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.RoboApiWrapper
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.WidgetUtils
import com.android.launcher3.widget.util.WidgetSizeHandler
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class OseWidgetManagerTest {

    @get:Rule val context = SandboxApplication()
    @get:Rule val widgetsPermission = RoboApiWrapper.grantShortcutsPermissionRule()
    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val limitDevicesRule: LimitDevicesRule = LimitDevicesRule()
    @get:Rule val flags = SetFlagsRule()

    @BindValue @Mock lateinit var oseManager: OSEManager
    @BindValue @Mock lateinit var widgetHost: QsbAppWidgetHost
    @BindValue @Mock lateinit var sizeHandler: WidgetSizeHandler
    @BindValue val prefs: LauncherPrefs = InMemoryLauncherPrefs(context)

    private val mockDisplayInfo: LauncherDisplayInfo = mock {
        on { showDesktopTaskbarForFreeformDisplay } doReturn false
    }
    private val mockDisplayInfoStream =
        MutableDiffAwareRef<LauncherDisplayInfo, Int>(mockDisplayInfo)

    @BindValue
    val displayController: DisplayController = mock {
        on { info } doReturn mockDisplayInfo
        on { listenable } doReturn mockDisplayInfoStream.asListenable()
    }

    @BindValue val idp: InvariantDeviceProfile = mock()

    private lateinit var widgetManager: AppWidgetManager

    private val mockOseInfo = MutableListenableRef(OSEInfo(TEST_PKG))
    private val executor = OSE_LOOPER

    @Before
    fun setup() {
        widgetManager = context.spyService(AppWidgetManager::class.java)
        doReturn(mockOseInfo).whenever(oseManager).oseInfo
        doReturn(true).whenever(widgetManager).bindAppWidgetIdIfAllowed(any(), any())
        doReturn(SafeCloseable {}).whenever(widgetHost).addCallbacks(any())

        context.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    /** Test returns the wrong value. */
    @SkipOnDeviceless
    fun findSearchWidgetForPackage_returns_non_config_widget() {
        val infoWithoutConfig = WidgetUtils.findWidgetProvider(false)
        val infoWithConfig = WidgetUtils.findWidgetProvider(true)

        doReturn(listOf(infoWithConfig, infoWithoutConfig))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(any(), any())

        assertEquals(
            infoWithoutConfig.provider,
            OseWidgetManager.findSearchWidgetForPackage(context, "test")?.provider,
        )
    }

    @Test
    fun findSearchWidgetForPackage_prefers_search_widget() {
        val infoWithoutConfig = WidgetUtils.findWidgetProvider(false)
        val infoWithConfig = WidgetUtils.findWidgetProvider(true)
        val infoSearch =
            WidgetUtils.findWidgetProvider(false).apply {
                provider = ComponentName("s", "d")
                widgetCategory = WIDGET_CATEGORY_SEARCHBOX
            }

        doReturn(listOf(infoWithConfig, infoWithoutConfig, infoSearch))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(any(), any())
        assertEquals(
            infoSearch.provider,
            OseWidgetManager.findSearchWidgetForPackage(context, "test")?.provider,
        )
    }

    @Test
    fun findSearchWidgetForPackage_multipleSearchWidgets_prefers_notHiddenSearchWidget() {
        val infoWithoutConfig = WidgetUtils.findWidgetProvider(false)
        val hiddenSearchWidget =
            WidgetUtils.findWidgetProvider(false).apply {
                provider = ComponentName("s", "d")
                widgetCategory = WIDGET_CATEGORY_SEARCHBOX
                widgetFeatures = WIDGET_FEATURE_HIDE_FROM_PICKER
            }
        val notHiddenSearchWidget =
            WidgetUtils.findWidgetProvider(false).apply {
                provider = ComponentName("s", "d")
                widgetCategory = WIDGET_CATEGORY_SEARCHBOX
            }

        doReturn(listOf(infoWithoutConfig, hiddenSearchWidget, notHiddenSearchWidget))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(any(), any())
        assertEquals(
            notHiddenSearchWidget.provider,
            OseWidgetManager.findSearchWidgetForPackage(context, "test")?.provider,
        )
    }

    @Test
    fun no_update_when_current_widget_is_same() {
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        val currentWidgetId = 1

        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(eq(currentWidgetId))
        doReturn(currentWidgetId).whenever(widgetHost).getBoundWidgetId()

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).setActiveWidget(eq(currentWidgetId), eq(widgetInfo))
    }

    @Test
    fun binds_widget_when_nothing_bound() {
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())

        val newWidgetId = 1

        doReturn(INVALID_APPWIDGET_ID).whenever(widgetHost).getBoundWidgetId()
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).setActiveWidget(eq(newWidgetId), eq(widgetInfo))
    }

    @Test
    fun nothing_active_when_no_search_widget() {
        doReturn(listOf<AppWidgetProviderInfo>())
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(INVALID_APPWIDGET_ID).whenever(widgetHost).getBoundWidgetId()

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).setActiveWidget(eq(INVALID_APPWIDGET_ID), isNull())
    }

    @Test
    fun recreates_widget_when_ose_changes() {
        Log.d("b/489294679", "test start")
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        Log.d("b/489294679", "found widget provider")
        val currentWidgetId = 1

        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(eq(currentWidgetId))
        doReturn(currentWidgetId).whenever(widgetHost).getBoundWidgetId()
        Log.d("b/489294679", "mocks set up")

        createOseWidgetManager()
        Log.d("b/489294679", "oseWidgetManager created")
        TestUtil.runOnExecutorSync(executor) {}
        Log.d("b/489294679", "executor sync 1 done")
        verify(widgetHost).setActiveWidget(eq(currentWidgetId), eq(widgetInfo))

        Log.d("b/489294679", "verified active widget")
        val newWidgetId = 2
        val newPackage = "something_new"
        val newWidgetInfo =
            WidgetUtils.findWidgetProvider(true).apply {
                widgetFeatures = WIDGET_FEATURE_CONFIGURATION_OPTIONAL
            }
        Log.d("b/489294679", "new widget info created")
        assertNotEquals(newWidgetInfo, widgetInfo)
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()
        doReturn(listOf(newWidgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(newPackage), any())

        Log.d("b/489294679", "more mocks set up")

        mockOseInfo.dispatchValue(OSEInfo(newPackage))
        Log.d("b/489294679", "dispatched value")
        TestUtil.runOnExecutorSync(executor) {}
        Log.d("b/489294679", "executor sync 2 done")
        verify(widgetHost).setActiveWidget(eq(newWidgetId), eq(newWidgetInfo))
        Log.d("b/489294679", "verified active widget 2")
    }

    @Test
    fun nothing_active_when_ose_changes_binding_fails() {
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        val currentWidgetId = 1

        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(eq(currentWidgetId))
        doReturn(currentWidgetId).whenever(widgetHost).getBoundWidgetId()

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).setActiveWidget(eq(currentWidgetId), eq(widgetInfo))

        val newWidgetId = 2
        val newPackage = "something_new"
        val newWidgetInfo =
            WidgetUtils.findWidgetProvider(true).apply {
                widgetFeatures = WIDGET_FEATURE_CONFIGURATION_OPTIONAL
            }
        assertNotEquals(newWidgetInfo, widgetInfo)
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()
        doReturn(listOf(newWidgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(newPackage), any())
        // bindAppWidgetIdIfAllowed fails.
        doReturn(false).whenever(widgetManager).bindAppWidgetIdIfAllowed(any(), any())

        mockOseInfo.dispatchValue(OSEInfo(newPackage))
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).deleteAppWidgetId(newWidgetId)
        verify(widgetHost).setActiveWidget(eq(INVALID_APPWIDGET_ID), isNull())
    }

    @Test
    fun onOseInfoUpdate_withSameWidget_updatesWidgetSize() {
        // Arrange: A widget is already bound and is the correct one for the OSE package.
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        val currentWidgetId = 1
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(eq(currentWidgetId))
        doReturn(currentWidgetId).whenever(widgetHost).getBoundWidgetId()
        doReturn(currentWidgetId).whenever(widgetHost).getActiveWidgetId()

        // Act: Initialize the manager, which triggers the OSE info update.
        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}

        // Assert: The widget size is updated.
        verify(sizeHandler, times(2))
            .updateHotseatQsbSizeRangesAsync(eq(currentWidgetId), eq(executor))
    }

    @Test
    fun onOseInfoUpdate_withNewWidget_updatesWidgetSize() {
        // Arrange: No widget is currently bound. A new widget needs to be allocated and bound.
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        val newWidgetId = 2
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(INVALID_APPWIDGET_ID).whenever(widgetHost).getBoundWidgetId()
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()
        doReturn(newWidgetId).whenever(widgetHost).getActiveWidgetId()

        // Act: Initialize the manager, which triggers the OSE info update.
        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}

        // Assert: The widget size is updated for the newly bound widget.
        verify(sizeHandler, times(2)).updateHotseatQsbSizeRangesAsync(eq(newWidgetId), eq(executor))
    }

    @Test
    fun onThemeChanged_updatesWidgetOptions() {
        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        val widgetId = 2
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(INVALID_APPWIDGET_ID).whenever(widgetHost).getBoundWidgetId()
        doReturn(widgetId).whenever(widgetHost).allocateAppWidgetId()
        doReturn(widgetId).whenever(widgetHost).getActiveWidgetId()

        val themePreference = context.appComponent.themePreference
        themePreference.setValue(null)
        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        // Once each for handleOseInfoUpdate, initial value of themePreference,
        verify(sizeHandler, times(2)).updateHotseatQsbSizeRangesAsync(eq(widgetId), eq(executor))
        themePreference.setValue(ThemePreference.MONO_THEME_VALUE)
        TestUtil.runOnExecutorSync(executor) {}

        // themePreference change triggers to update widget options.
        verify(sizeHandler, times(3)).updateHotseatQsbSizeRangesAsync(eq(widgetId), eq(executor))
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_FIXED_QSB_AT_BOTTOM)
    fun set_to_invalid_when_qsb_hidden() {
        prefs.putSync(SHOW_QSB_ON_HOMESCREEN to false)

        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(any())

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}
        verify(widgetHost).setActiveWidget(eq(INVALID_APPWIDGET_ID), isNull())

        // Setting the pref to true causes rebind
        val newWidgetId = 2
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()

        prefs.putSync(SHOW_QSB_ON_HOMESCREEN to true)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        TestUtil.runOnExecutorSync(executor) {}

        verify(widgetHost).setActiveWidget(eq(newWidgetId), any())
    }

    @Test
    fun set_to_invalid_when_taskbar_shown_on_home() {
        val mockDeviceProperties: DeviceProperties = mock {
            on { taskbarConfiguration } doReturn TaskbarConfiguration(true)
        }
        val mockHotseatProfile: HotseatProfile = mock { on { isQsbInline } doReturn true }
        val mockDeviceProfile: DeviceProfile = mock {
            on { deviceProperties } doReturn mockDeviceProperties
            on { hotseatProfile } doReturn mockHotseatProfile
        }
        whenever(idp.getDeviceProfile(anyOrNull())).doReturn(mockDeviceProfile)

        whenever(mockDisplayInfo.showDesktopTaskbarForFreeformDisplay).thenReturn(true)

        val widgetInfo = WidgetUtils.findWidgetProvider(false)
        doReturn(listOf(widgetInfo))
            .whenever(widgetManager)
            .getInstalledProvidersForPackage(eq(TEST_PKG), any())
        doReturn(widgetInfo).whenever(widgetManager).getAppWidgetInfo(any())

        createOseWidgetManager()
        TestUtil.runOnExecutorSync(executor) {}

        verify(widgetHost).setActiveWidget(eq(INVALID_APPWIDGET_ID), isNull())

        // Disabling taskbar on home causes rebind
        val newWidgetId = 2
        doReturn(newWidgetId).whenever(widgetHost).allocateAppWidgetId()

        whenever(mockDisplayInfo.showDesktopTaskbarForFreeformDisplay).thenReturn(false)
        mockDisplayInfoStream.dispatchValue(
            mockDisplayInfo,
            LauncherDisplayInfo.CHANGE_SHOW_DESKTOP_FIRST_TASKBAR,
        )

        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        TestUtil.runOnExecutorSync(executor) {}

        verify(widgetHost).setActiveWidget(eq(newWidgetId), any())
    }

    private fun createOseWidgetManager() = context.appComponent.oseWidgetManager

    companion object {
        private const val TEST_PKG = "test"
    }
}
