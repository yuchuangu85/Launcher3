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

import android.content.res.TypedArray
import androidx.test.annotation.UiThreadTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.ALL_APPS
import com.android.launcher3.anim.PendingAnimation
import com.android.launcher3.deviceprofile.AllAppsProfile
import android.os.Looper
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.states.StateAnimationConfig
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.SystemUiController
import com.android.launcher3.views.ScrimView
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.whenever

@UiThreadTest
@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsTransitionControllerTest {

    @Before
    fun setUp() {
        if (Looper.myLooper() == null) {
            Looper.prepare()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun createLauncher(): QuickstepLauncher {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val typedArray = mock<TypedArray>()

        val mockAllAppsProfile = mock<AllAppsProfile> {
            on { shiftRange } doReturn 1000
        }
        val mockDp = mock<DeviceProfile> {
            on { allAppsProfile } doReturn mockAllAppsProfile
        }
        val mockStateManager = mock<StateManager<LauncherState, Launcher>> {
            on { currentStableState } doReturn LauncherState.NORMAL
        }
        val mockSystemUiController = mock<SystemUiController>()
        val mockAppsView = mock<ActivityAllAppsContainerView<Launcher>>()

        return mock<QuickstepLauncher> {
            on { applicationContext } doReturn context
            on { obtainStyledAttributes(any<IntArray>()) } doReturn typedArray
            on { deviceProfile } doReturn mockDp
            on { stateManager } doReturn mockStateManager
            on { systemUiController } doReturn mockSystemUiController
            on { appsView } doReturn mockAppsView
        }
    }

    @Test
    fun testSetStateWithAnimation_userControlled_onCancel_doesNotJumpToTarget() {
        val launcher = createLauncher()
        val controller = AllAppsTransitionController(launcher)
        val scrimView = mock<ScrimView>()
        controller.setupViews(scrimView, launcher.appsView)

        // Controller starts in NORMAL workspace state (progress = 1.0f)
        controller.progress = 1.0f

        val config = StateAnimationConfig().apply {
            animProps = animProps or StateAnimationConfig.USER_CONTROLLED
        }

        val builder = PendingAnimation(300)
        // Create transition from NORMAL (1.0f) to ALL_APPS (0.0f)
        controller.setStateWithAnimation(ALL_APPS, config, builder)

        val anim = builder.buildAnim()
        anim.start()

        // Simulate animation progressing mid-way (0.5f) before getting cancelled
        controller.progress = 0.5f
        anim.cancel()

        // Verify progress remains at 0.5f (where it was when cancelled) for user-controlled anims
        assertThat(controller.progress).isEqualTo(0.5f)
    }

    @Test
    fun testSetStateWithAnimation_nonUserControlled_onCancel_snapsToTarget() {
        val launcher = createLauncher()
        val controller = AllAppsTransitionController(launcher)
        val scrimView = mock<ScrimView>()
        controller.setupViews(scrimView, launcher.appsView)

        // Controller starts in NORMAL workspace state (progress = 1.0f)
        controller.progress = 1.0f

        val config = StateAnimationConfig().apply {
            animProps = animProps and StateAnimationConfig.USER_CONTROLLED.inv()
        }

        val builder = PendingAnimation(300)
        // Create transition from NORMAL (1.0f) to ALL_APPS (0.0f)
        controller.setStateWithAnimation(ALL_APPS, config, builder)

        val anim = builder.buildAnim()
        anim.start()

        // Simulate animation progressing mid-way (0.5f) before getting cancelled
        controller.progress = 0.5f
        anim.cancel()

        // Verify progress snaps to target (0.0f) when non-user-controlled atomic anim is cancelled
        assertThat(controller.progress).isEqualTo(0.0f)
    }
}
