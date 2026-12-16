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
package com.android.launcher3.widget

import androidx.test.annotation.UiThreadTest
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.R
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.WidgetUtils
import com.android.launcher3.widget.LauncherWidgetHolder.Companion.FLAG_ACTIVITY_STARTED
import com.android.launcher3.widget.LauncherWidgetHolder.Companion.FLAG_STATE_IS_NORMAL
import com.android.launcher3.widget.LauncherWidgetHolder.Companion.shouldListen
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
class LauncherWidgetHolderTest {
    @get:Rule val mContext = TestActivityContext()

    private lateinit var widgetHolder: LauncherWidgetHolder

    @Before
    fun setUp() {
        assertTrue(mContext.resources.getBoolean(R.bool.config_widgets_enabled))
        widgetHolder = LauncherWidgetHolder.newInstance(mContext)
    }

    @After
    fun tearDown() {
        widgetHolder.destroy()
    }

    @Test
    fun holder_start_listening_after_activity_start() {
        widgetHolder.setShouldListenFlag(FLAG_STATE_IS_NORMAL, true)
        widgetHolder.setActivityStarted(false)
        ListenableAppWidgetHost.widgetHolderExecutor.submit {}.get()
        assertFalse(shouldListen(widgetHolder.flags.get()))
        widgetHolder.setActivityStarted(true)
        ListenableAppWidgetHost.widgetHolderExecutor.submit {}.get()
        assertTrue(shouldListen(widgetHolder.flags.get()))
    }

    @Test
    fun holder_start_listening_after_state_normal() {
        widgetHolder.setShouldListenFlag(FLAG_ACTIVITY_STARTED, true)
        widgetHolder.setStateIsNormal(false)
        ListenableAppWidgetHost.widgetHolderExecutor.submit {}.get()
        assertFalse(shouldListen(widgetHolder.flags.get()))
        widgetHolder.setStateIsNormal(true)
        ListenableAppWidgetHost.widgetHolderExecutor.submit {}.get()
        assertTrue(shouldListen(widgetHolder.flags.get()))
    }

    @Test
    @UiThreadTest
    fun widget_holder_create_view() {
        val mockProviderInfo = WidgetUtils.findWidgetProvider(false)
        assertEquals(0, widgetHolder.views.size())
        widgetHolder.createView(APP_WIDGET_ID, mockProviderInfo)
        assertEquals(1, widgetHolder.views.size())
        assertEquals(APP_WIDGET_ID, widgetHolder.views.get(0).appWidgetId)
        widgetHolder.deleteAppWidgetId(APP_WIDGET_ID)
        assertEquals(0, widgetHolder.views.size())
    }

    @Test
    fun holder_add_provider_change_listener() {
        val listener = ListenableAppWidgetHost.ProviderChangedListener {}
        widgetHolder.addProviderChangeListener(listener)
        getInstrumentation().waitForIdleSync()
        assertEquals(1, widgetHolder.providerChangedListeners.size)
        assertSame(widgetHolder.providerChangedListeners.first(), listener)
        widgetHolder.removeProviderChangeListener(listener)
    }

    @Test
    fun holder_remove_provider_change_listener() {
        val listener = ListenableAppWidgetHost.ProviderChangedListener {}
        widgetHolder.addProviderChangeListener(listener)
        widgetHolder.removeProviderChangeListener(listener)
        getInstrumentation().waitForIdleSync()
        assertEquals(0, widgetHolder.providerChangedListeners.size)
    }

    companion object {
        private const val APP_WIDGET_ID = 0
    }
}
