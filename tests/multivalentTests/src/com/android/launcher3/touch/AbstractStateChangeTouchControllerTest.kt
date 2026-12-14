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

package com.android.launcher3.touch

import android.animation.AnimatorTestRule
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.DeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherRootView
import com.android.launcher3.LauncherState
import com.android.launcher3.LauncherState.ALL_APPS
import com.android.launcher3.LauncherState.NORMAL
import com.android.launcher3.R
import com.android.launcher3.Workspace
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.anim.AnimatedFloat
import com.android.launcher3.deviceprofile.AllAppsProfile
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.graphics.SysUiScrim
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.states.StateAnimationConfig
import com.android.launcher3.util.RoboApiWrapper
import com.android.launcher3.util.SandboxApplication
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class AbstractStateChangeTouchControllerTest {

    @get:Rule(order = 0) val appContext = SandboxApplication()
    @get:Rule(order = 1) val mockitoRule: MockitoRule = MockitoJUnit.rule()
    @get:Rule(order = 2) val animatorTestRule = AnimatorTestRule(this)

    @Mock lateinit var launcher: TestLauncher
    @Mock lateinit var deviceProfile: DeviceProfile
    @Mock lateinit var deviceProperties: DeviceProperties
    @Mock lateinit var allAppsProfile: AllAppsProfile
    @Mock lateinit var appsView: ActivityAllAppsContainerView<Launcher>
    @Mock lateinit var rootView: LauncherRootView
    @Mock lateinit var sysUiScrim: SysUiScrim
    @Mock lateinit var statsLogManager: StatsLogManager
    @Mock(answer = Answers.RETURNS_SELF) lateinit var statsLogger: StatsLogManager.StatsLogger
    @Mock lateinit var workspace: Workspace<*>

    private val sysUiMultiplier = AnimatedFloat()
    private lateinit var stateManager: StateManager<LauncherState, Launcher>
    private lateinit var controller: AbstractStateChangeTouchController

    @Before
    fun setUp() {
        val resources = spy(appContext.resources)
        doReturn(false).whenever(resources).getBoolean(R.bool.reduce_workspace_blur_usage)
        doReturn(appContext).whenever(launcher).applicationContext
        doReturn(resources).whenever(launcher).resources
        doReturn(deviceProfile).whenever(launcher).deviceProfile
        doReturn(deviceProperties).whenever(deviceProfile).deviceProperties
        doReturn(allAppsProfile).whenever(deviceProfile).allAppsProfile
        doReturn(200).whenever(allAppsProfile).closeDuration
        doReturn(appsView).whenever(launcher).appsView
        doReturn(rootView).whenever(launcher).rootView
        doReturn(sysUiScrim).whenever(rootView).sysUiScrim
        doReturn(sysUiMultiplier).whenever(sysUiScrim).sysUIMultiplier
        doReturn(statsLogManager).whenever(launcher).statsLogManager
        doReturn(statsLogger).whenever(statsLogManager).logger()
        doReturn(workspace).whenever(launcher).workspace
        doReturn(StateManager.AtomicAnimationFactory<LauncherState>(0))
            .whenever(launcher)
            .createAtomicAnimationFactory()

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            stateManager = StateManager(launcher, NORMAL)
            doReturn(stateManager).whenever(launcher).stateManager
            doAnswer { stateManager.state == it.getArgument<LauncherState>(0) }
                .whenever(launcher)
                .isInState(any())

            controller =
                object :
                    AbstractStateChangeTouchController(launcher, SingleAxisSwipeDetector.VERTICAL) {
                    override fun canInterceptTouch(ev: MotionEvent): Boolean = true

                    override fun getTargetState(
                        fromState: LauncherState,
                        isDragTowardPositive: Boolean,
                    ): LauncherState = if (fromState == NORMAL) ALL_APPS else NORMAL

                    override fun initCurrentAnimation(): Float {
                        val config = StateAnimationConfig()
                        config.duration = 200L
                        mCurrentAnimation =
                            stateManager.createAnimationToNewWorkspace(mToState, config).apply {
                                target.addListener(mClearStateOnCancelListener)
                            }
                        return -1f / 200f
                    }
                }
        }
    }

    @Test
    fun swipeToAllApps_afterSettleBackCancelled_settlesInAllAppsAndBlursWorkspace() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // Start a short swipe from NORMAL toward ALL_APPS and release below the commit
            // threshold so the controller settles back toward NORMAL.
            controller.onDragStart(/* start= */ true, /* startDisplacement= */ 0f)
            controller.onDrag(-20f)
            controller.onDragEnd(/* velocity= */ 0f)

            // Externally cancel the in-progress settle animation back to NORMAL (e.g. via a
            // workspace tap calling goToState(NORMAL)).
            stateManager.goToState(NORMAL, /* animated= */ true)
        }
        RoboApiWrapper.yieldToMainLooper()

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(stateManager.state).isEqualTo(NORMAL)

            // Swipe up and fling to settle in ALL_APPS.
            controller.onDragStart(/* start= */ true, /* startDisplacement= */ 0f)
            controller.onDrag(-150f)
            controller.onDragEnd(/* velocity= */ -10f)
            animatorTestRule.advanceTimeBy(500L)

            assertThat(stateManager.state).isEqualTo(ALL_APPS)
            assertThat(stateManager.currentStableState).isEqualTo(ALL_APPS)
            assertThat(
                    stateManager.currentStableState.shouldBlurWorkspace(
                        launcher,
                        stateManager.targetState ?: stateManager.state,
                    )
                )
                .isTrue()
        }
    }

    open class TestLauncher : Launcher() {
        override fun createAtomicAnimationFactory():
            StateManager.AtomicAnimationFactory<LauncherState> =
            super.createAtomicAnimationFactory()

        override fun isInState(state: LauncherState?): Boolean = super.isInState(state)
    }
}
