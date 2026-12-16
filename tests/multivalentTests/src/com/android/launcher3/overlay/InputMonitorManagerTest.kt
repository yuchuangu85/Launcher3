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

package com.android.launcher3.overlay

import androidx.test.annotation.UiThreadTest
import androidx.test.filters.SmallTest
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.SandboxApplication
import com.android.quickstep.SystemUiProxy
import com.android.systemui.shared.system.InputChannelCompat.InputEventListener
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class InputMonitorManagerTest {

    @get:Rule val appContext = SandboxApplication()
    @get:Rule val mockitoRule: MockitoRule = MockitoJUnit.rule()

    @BindValue @Mock lateinit var systemUiProxy: SystemUiProxy
    @Mock lateinit var overlayHost: OverlayHost
    @Mock lateinit var inputListener: InputEventListener

    @Before
    fun setup() {
        whenever(overlayHost.asContext()).thenReturn(appContext)
        appContext.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    @UiThreadTest
    fun constructor_registersStateChangeListener() {
        InputMonitorManager(overlayHost, inputListener)

        verify(systemUiProxy).addOnStateChangeListener(any())
    }

    @Test
    @UiThreadTest
    fun destroy_unregistersStateChangeListener() {
        val manager = InputMonitorManager(overlayHost, inputListener)

        manager.destroy()

        verify(systemUiProxy).removeOnStateChangeListener(any())
    }

    @Test
    @UiThreadTest
    fun setIsInTransition_updatesField() {
        val manager = InputMonitorManager(overlayHost, inputListener)

        manager.isInTransition = true
        assert(manager.isInTransition)

        manager.isInTransition = false
        assert(!manager.isInTransition)
    }

    @Test
    @UiThreadTest
    fun setFragmentSurface_updatesField() {
        val manager = InputMonitorManager(overlayHost, inputListener)

        manager.fragmentSurface = null
        assert(manager.fragmentSurface == null)
    }
}
