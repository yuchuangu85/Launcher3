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

package com.android.quickstep

import android.app.WindowConfiguration
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Rect
import android.view.Display
import android.view.RemoteAnimationTarget
import android.view.SurfaceControl
import android.view.View
import android.view.Window
import androidx.test.filters.SmallTest
import com.android.launcher3.Workspace
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.mutatedComponentBuilder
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
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class LauncherBackAnimationControllerTest {

    @get:Rule val appContext = SandboxApplication()
    @get:Rule val mockitoRule: MockitoRule = MockitoJUnit.rule()

    @BindValue @Mock lateinit var systemUiProxy: SystemUiProxy
    @Mock lateinit var launcher: QuickstepLauncher
    @Mock lateinit var workspace: Workspace<*>
    @Mock lateinit var window: Window
    @Mock lateinit var decorView: View
    @Mock lateinit var resources: Resources
    @Mock lateinit var display: Display

    private lateinit var controller: LauncherBackAnimationController

    @Before
    fun setup() {
        whenever(launcher.workspace).thenReturn(workspace)
        whenever(launcher.window).thenReturn(window)
        whenever(window.decorView).thenReturn(decorView)
        whenever(launcher.applicationContext).thenReturn(appContext)
        whenever(launcher.resources).thenReturn(resources)
        whenever(launcher.display).thenReturn(display)
        whenever(resources.getDimensionPixelSize(any())).thenReturn(10)
        whenever(resources.getBoolean(any())).thenReturn(false)
        whenever(resources.getIdentifier(any(), any(), any())).thenReturn(0)

        appContext.initDaggerComponent(mutatedComponentBuilder())

        controller = LauncherBackAnimationController(launcher, mock())
        val remoteAnimationTarget =
            RemoteAnimationTarget(
                1,
                RemoteAnimationTarget.MODE_CLOSING,
                SurfaceControl(),
                false,
                null,
                null,
                0,
                null,
                null,
                null,
                Configuration().windowConfiguration,
                false,
                null,
                null,
                null,
                false,
            )
        controller.mBackTarget = remoteAnimationTarget
    }

    @Test
    fun customizeStatusBarAppearance_whenOverlayShown_doesNotOverrideSystemUi() {
        whenever(workspace.isOverlayShown()).thenReturn(true)

        controller.customizeStatusBarAppearance(/* overridingStatusBarFlags= */ true)

        verify(systemUiProxy, never()).customizeStatusBarAppearance(anyOrNull())
    }

    @Test
    fun customizeStatusBarAppearance_whenOverlayNotShown_overridesSystemUi() {
        whenever(workspace.isOverlayShown()).thenReturn(false)

        controller.customizeStatusBarAppearance(/* overridingStatusBarFlags= */ true)

        verify(systemUiProxy).customizeStatusBarAppearance(anyOrNull())
    }
}
