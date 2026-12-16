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

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.Flags
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.testutil.Wait
import com.android.launcher3.util.Executors
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import java.util.function.IntConsumer
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify

@SmallTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(LauncherAppComponent::class)
class ListenableAppWidgetHostTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val app = SandboxApplication()
    @get:Rule(order = 2) val context = TestActivityContext(app)

    private var underTest = ListenableAppWidgetHost(context, HOST_ID)
    @BindValue
    val hostProvider: WidgetHostProvider =
        object : WidgetHostProvider() {
            override val host: ListenableAppWidgetHost = underTest
        }

    @Before
    fun setup() {
        app.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    fun `Runnable called when app widget removed`() {
        val holder = LauncherWidgetHolder.newInstance(context)
        holder.appWidgetRemovedCallback = mock(IntConsumer::class.java)
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {}

        underTest.onAppWidgetRemoved(WIDGET_ID)

        Executors.MODEL_EXECUTOR.submit {}.get()
        getInstrumentation().waitForIdleSync()

        verify(holder.appWidgetRemovedCallback!!).accept(WIDGET_ID)
    }

    @Test
    @DisableFlags(Flags.FLAG_DEBOUNCE_WIDGET_PROVIDER_CHANGES)
    fun `onProvidersChanged notifies registered listeners immediately when flag is disabled`() {
        val holder = LauncherWidgetHolder.newInstance(context)
        var callCount = 0
        holder.addProviderChangeListener { callCount++ }
        getInstrumentation().waitForIdleSync()

        underTest.onProvidersChanged()
        underTest.onProvidersChanged()
        getInstrumentation().waitForIdleSync()

        assertEquals(2, callCount)
    }

    @Test
    @EnableFlags(Flags.FLAG_DEBOUNCE_WIDGET_PROVIDER_CHANGES)
    fun `onProvidersChanged debounces notifications when flag is enabled`() {
        val holder = LauncherWidgetHolder.newInstance(context)
        var callCount = 0
        holder.addProviderChangeListener { callCount++ }
        getInstrumentation().waitForIdleSync()

        repeat(10) { underTest.onProvidersChanged() }

        Wait.atMost("Listener callback should be triggered after delay", 3000) { callCount > 0 }
        getInstrumentation().waitForIdleSync()

        assertEquals(1, callCount)
    }

    companion object {
        const val HOST_ID = 2233
        const val WIDGET_ID = 10001
    }
}
