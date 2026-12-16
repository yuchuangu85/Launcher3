/*
 * Copyright 2024 The Android Open Source Project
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

import android.graphics.PointF
import android.hardware.display.DisplayManager
import android.hardware.display.DisplayManagerGlobal
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.Display
import android.view.Display.DEFAULT_DISPLAY
import android.view.DisplayAdjustments.DEFAULT_DISPLAY_ADJUSTMENTS
import android.view.DisplayInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.R
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppModule
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.util.Executors
import com.android.launcher3.util.MSDLPlayerWrapper
import com.android.launcher3.util.SandboxApplication
import com.android.systemui.contextualeducation.GestureType
import com.android.systemui.shared.system.InputConsumerController
import dagger.BindsInstance
import dagger.Component
import java.util.concurrent.ExecutionException
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers.RETURNS_DEEP_STUBS
import org.mockito.Mock
import org.mockito.Mockito.spy
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherSwipeHandlerV2Test {

    @Mock private lateinit var taskAnimationManager: TaskAnimationManager

    @Mock private lateinit var deviceState: RecentsAnimationDeviceState

    private lateinit var gestureState: GestureState
    @Mock private lateinit var inputConsumerController: InputConsumerController

    @Mock(answer = RETURNS_DEEP_STUBS) private lateinit var systemUiProxy: SystemUiProxy

    @Mock(answer = RETURNS_DEEP_STUBS) private lateinit var recentsModel: RecentsModel

    @Mock private lateinit var msdlPlayerWrapper: MSDLPlayerWrapper

    @Mock private lateinit var rotationTouchHelper: RotationTouchHelper
    @Mock private lateinit var taskViewUtils: TaskViewUtils

    private lateinit var underTest: LauncherSwipeHandlerV2

    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val sandboxContext = SandboxApplication()
    @get:Rule val setFlagsRule: SetFlagsRule = SetFlagsRule()

    private val flingSpeed =
        -(sandboxContext.resources.getDimension(R.dimen.quickstep_fling_threshold_speed) + 1)

    private lateinit var displayManager: DisplayManager

    @Before
    fun setup() {
        val display =
            Display(
                DisplayManagerGlobal.getInstance(),
                DEFAULT_DISPLAY,
                DisplayInfo(),
                DEFAULT_DISPLAY_ADJUSTMENTS,
            )
        displayManager = sandboxContext.spyService(DisplayManager::class.java)
        whenever(displayManager.getDisplay(eq(DEFAULT_DISPLAY))).thenReturn(display)
        whenever(displayManager.displays).thenReturn(arrayOf(display))

        sandboxContext.initDaggerComponent(
            DaggerTestComponent.builder()
                .bindSystemUiProxy(systemUiProxy)
                .bindRecentsModel(recentsModel)
        )
        gestureState =
            spy(
                GestureState(
                    OverviewComponentObserver.INSTANCE.get(sandboxContext),
                    DEFAULT_DISPLAY,
                    0,
                )
            )
        try {
            Executors.MAIN_EXECUTOR.submit {
                    underTest =
                        LauncherSwipeHandlerV2(
                            sandboxContext,
                            taskAnimationManager,
                            deviceState,
                            rotationTouchHelper,
                            gestureState,
                            false,
                            inputConsumerController,
                            msdlPlayerWrapper,
                            sandboxContext.displayId,
                            DesktopVisibilityController.INSTANCE[sandboxContext],
                            taskViewUtils,
                        )
                    underTest.onGestureStarted(/* isLikelyToStartNewTask= */ false)
                }
                .get()
        } catch (e: InterruptedException) {
            throw RuntimeException(e)
        } catch (e: ExecutionException) {
            throw RuntimeException(e)
        }
    }

    @Test
    @DisableFlags(
        Flags.FLAG_ENABLE_NEW_TOUCHPAD_GESTURES,
        Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION,
    )
    fun goHomeFromAppByTrackpad_legacyTrackpadGesture_updateEduStats() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.THREE_FINGER)
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(systemUiProxy)
            .updateContextualEduStats(/* isTrackpadGesture= */ eq(true), eq(GestureType.HOME))
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_NEW_TOUCHPAD_GESTURES)
    fun goOverviewFromAppByTrackpad_updateEduStats() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.THREE_FINGER)
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(systemUiProxy)
            .updateContextualEduStats(/* isTrackpadGesture= */ eq(true), eq(GestureType.OVERVIEW))
    }

    @Test
    fun goHomeFromAppByTouch_updateEduStats() {
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(systemUiProxy)
            .updateContextualEduStats(/* isTrackpadGesture= */ eq(false), eq(GestureType.HOME))
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    fun onGestureEnded_trackpadThreeFingerFling_flagEnabled_setsHandlingAtomicEvent() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.THREE_FINGER)
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(gestureState).setHandlingAtomicEvent(GestureState.GestureEndTarget.RECENTS)
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    fun onGestureEnded_trackpadThreeFingerNonFling_flagEnabled_doesNotSetHandlingAtomicEvent() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.THREE_FINGER)
        underTest.onGestureEnded(
            /* endVelocityPxPerMs= */ 0f,
            PointF(),
            /* horizontalTouchSlopPassed= */ false,
        )
        verify(gestureState, never()).setHandlingAtomicEvent(any())
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    fun onGestureEnded_touchGestureFling_flagEnabled_doesNotSetHandlingAtomicEvent() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.NONE)
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(gestureState, never()).setHandlingAtomicEvent(any())
    }

    @Test
    @DisableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    fun onGestureEnded_trackpadThreeFingerFling_flagDisabled_doesNotSetHandlingAtomicEvent() {
        gestureState.setTrackpadGestureType(GestureState.TrackpadGestureType.THREE_FINGER)
        underTest.onGestureEnded(flingSpeed, PointF(), /* horizontalTouchSlopPassed= */ false)
        verify(gestureState, never()).setHandlingAtomicEvent(any())
    }
}

@LauncherAppSingleton
@Component(modules = [LauncherAppModule::class])
interface TestComponent : LauncherAppComponent {
    @Component.Builder
    interface Builder : LauncherAppComponent.Builder {
        @BindsInstance fun bindSystemUiProxy(systemUiProxy: SystemUiProxy): Builder

        @BindsInstance fun bindRecentsModel(recentsModel: RecentsModel): Builder

        override fun build(): TestComponent
    }
}
