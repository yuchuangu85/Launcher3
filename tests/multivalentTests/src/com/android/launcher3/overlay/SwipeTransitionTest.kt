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

package com.android.launcher3.overlay

import android.graphics.Rect
import android.graphics.Region
import android.os.SystemClock
import android.view.MotionEvent
import android.view.Surface
import android.view.SurfaceControl
import android.view.VelocityTracker
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.app.displaylib.PerDisplayRepository
import com.android.launcher3.Utilities
import com.android.launcher3.overlay.SwipeTransition.SwipeConfig
import com.android.launcher3.overlay.SwipeTransition.TargetInfo
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.Executors
import com.android.launcher3.util.NavigationMode.NO_BUTTON
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestUtil
import com.android.quickstep.RotationTouchHelper
import com.android.quickstep.util.GestureExclusionManager.Companion.EMPTY_REGION
import com.android.quickstep.util.NavBarPosition
import com.android.quickstep.util.RecordingSurfaceTransaction
import com.android.systemui.plugins.shared.LauncherOverlayManager.LauncherOverlayCallbacks
import com.android.systemui.shared.system.InputMonitorCompat
import java.util.function.Consumer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentCaptor
import org.mockito.Captor
import org.mockito.Mock
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.Mockito.`when`
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for SwipeTransition. */
@SmallTest
@RunWith(AndroidJUnit4::class)
class SwipeTransitionTest {

    @get:Rule val context = SandboxApplication()

    @get:Rule var mockitoRule: MockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var monitor: InputMonitorCompat
    @Mock private lateinit var callbacks: LauncherOverlayCallbacks
    @Mock private lateinit var vTracker: VelocityTracker
    @Mock private lateinit var negOneSurface: SurfaceControl
    @Mock private lateinit var onFinish: Consumer<Boolean>

    @Mock private lateinit var rotationTouchHelperRepo: PerDisplayRepository<RotationTouchHelper>
    @Mock private lateinit var rotationTouchHelper: RotationTouchHelper
    @Mock private lateinit var makeOverlayNonFocusableRequest: () -> RunnableList

    @Captor private lateinit var callbackCaptor: ArgumentCaptor<Float>
    private val transaction = MockTransaction()

    private lateinit var targetInfo: TargetInfo

    private lateinit var swipeConfig: SwipeConfig

    private var exclusionRegion = EMPTY_REGION
    private var isOpeningNegOne = true
    private var preparePending = false

    private lateinit var swipeTransition: SwipeTransition
    private var downTime = 0L
    private var motionX = TOUCH_START_X
    private var motionY = TOUCH_START_Y

    @Before
    fun setup() {
        targetInfo = spy(TargetInfo(WIDTH, negOneSurface, onFinish))
        doReturn(transaction).whenever(targetInfo).newTransaction()
        doReturn(rotationTouchHelper).whenever(rotationTouchHelperRepo).get(anyInt())
        doAnswer { (it.getArgument(0) as MotionEvent).y >= DEVICE_BOTTOM_EDGE }
            .whenever(rotationTouchHelper)
            .isInSwipeUpTouchRegion(any())

        swipeConfig = createSwipeConfig()
        `when`(makeOverlayNonFocusableRequest.invoke()).thenReturn(RunnableList())
    }

    @Test
    fun swipeCancelled_on_exclusion() {
        exclusionRegion = createExclusionRegion()
        isOpeningNegOne = false
        createSwipeTransition().startMove()
        verifyTransitionEnded(finishToNegOne = !isOpeningNegOne)
    }

    @Test
    fun swipeCancelled_on_exclusion_in_rtl() {
        swipeConfig = createSwipeConfig(isRtl = true)
        exclusionRegion = createExclusionRegion()
        isOpeningNegOne = false
        createSwipeTransition().startMove()
        verifyTransitionEnded(finishToNegOne = !isOpeningNegOne)
    }

    @Test
    fun exclusion_rect_ignored_when_opening() {
        exclusionRegion = createExclusionRegion()
        createSwipeTransition().startMove()
        // transition not finished
        verifyNoMoreInteractions(onFinish)
    }

    private fun createExclusionRegion() =
        Region().apply {
            union(
                Rect().apply {
                    offset(TOUCH_START_X.toInt(), TOUCH_START_Y.toInt())
                    inset(-20, -20)
                }
            )
        }

    @Test
    fun swipeCancelled_on_verticalScroll() {
        createSwipeTransition().startMove()
        verifyNoMoreInteractions(onFinish)

        swipeTransition.moveY(10).moveY(TOUCH_SLOP)
        verifyTransitionEnded(finishToNegOne = !isOpeningNegOne)
    }

    @Test
    fun swipeCancelled_on_long_press() {
        val shortLongPressTimeout = 100
        swipeConfig = createSwipeConfig(longPressTimeout = shortLongPressTimeout)
        createSwipeTransition().startMove()

        // Wait twice just to make sure
        SystemClock.sleep(shortLongPressTimeout.toLong())
        SystemClock.sleep(shortLongPressTimeout.toLong())

        swipeTransition.moveX(10).moveX(TOUCH_SLOP)
        verifyTransitionEnded(finishToNegOne = !isOpeningNegOne)
    }

    @Test
    fun swipeStarted_when_opening_from_left_to_right() {
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP)

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        // Verify that the callbacks was moved
        verify(callbacks, atLeastOnce()).onOverlayScrollChanged(callbackCaptor.capture())
        assertEquals(10f / WIDTH, callbackCaptor.value)
        verifySurfaceMoved(10f - WIDTH)
    }

    @Test
    fun swipeNotStarted_when_opening_from_right_to_left() {
        createSwipeTransition().startMove().moveX(-10).moveX(-TOUCH_SLOP)

        // Drag didn't start
        assertFalse(swipeTransition.dragStarted)
        verifyNoMoreInteractions(onFinish)
        verifyNoMoreInteractions(callbacks)
        verify(targetInfo, times(0)).newTransaction()
    }

    @Test
    fun swipeStarted_when_opening_from_right_to_left_in_rtl() {
        swipeConfig = createSwipeConfig(isRtl = true)
        createSwipeTransition().startMove().moveX(-10).moveX(-TOUCH_SLOP)

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        // Verify that the callbacks was moved
        verify(callbacks, atLeastOnce()).onOverlayScrollChanged(callbackCaptor.capture())
        assertEquals(10f / WIDTH, callbackCaptor.value)
        verifySurfaceMoved(WIDTH - 10f)
    }

    @Test
    fun swipeNotStarted_when_opening_from_left_to_right_in_rtl() {
        swipeConfig = createSwipeConfig(isRtl = true)
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP)

        // Drag didn't start
        assertFalse(swipeTransition.dragStarted)
        verifyNoMoreInteractions(onFinish)
        verifyNoMoreInteractions(callbacks)
        verify(targetInfo, times(0)).newTransaction()
    }

    @Test
    fun swipeStarted_when_closing_from_right_to_left() {
        isOpeningNegOne = false
        createSwipeTransition().startMove().moveX(-10).moveX(-TOUCH_SLOP)

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        // Verify that the callbacks was moved
        verify(callbacks, atLeastOnce()).onOverlayScrollChanged(callbackCaptor.capture())
        assertEquals((WIDTH - 10f) / WIDTH, callbackCaptor.value)
        verifySurfaceMoved(-10f)
    }

    @Test
    fun swipeNotStarted_when_closing_from_left_to_right() {
        isOpeningNegOne = false
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP)

        // Drag didn't start
        assertFalse(swipeTransition.dragStarted)
        verifyNoMoreInteractions(onFinish)
        verifyNoMoreInteractions(callbacks)
        verify(targetInfo, times(0)).newTransaction()
    }

    @Test
    fun swipeStarted_when_closing_from_right_to_left_in_rtl() {
        isOpeningNegOne = false
        swipeConfig = createSwipeConfig(isRtl = true)
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP)

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        // Verify that the callbacks was moved
        verify(callbacks, atLeastOnce()).onOverlayScrollChanged(callbackCaptor.capture())
        assertEquals((WIDTH - 10f) / WIDTH, callbackCaptor.value)
        verifySurfaceMoved(10f)
    }

    @Test
    fun swipeNotStarted_when_closing_from_left_to_right_in_rtl() {
        isOpeningNegOne = false
        swipeConfig = createSwipeConfig(isRtl = true)
        createSwipeTransition().startMove().moveX(-10).moveX(-TOUCH_SLOP)

        // Drag didn't start
        assertFalse(swipeTransition.dragStarted)
        verifyNoMoreInteractions(onFinish)
        verifyNoMoreInteractions(callbacks)
        verify(targetInfo, times(0)).newTransaction()
    }

    @Test
    fun swipeToHome_touchUp_stopInterception() {
        isOpeningNegOne = false
        swipeTransition = createSwipeTransition()

        swipeTransition.startMove().moveX(-WIDTH)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) { swipeTransition.endMove() }

        verify(makeOverlayNonFocusableRequest).invoke()
    }

    @Test
    fun verticalSwipe_accepted_on_bottomEdge_when_opening() {
        motionY = DEVICE_BOTTOM_EDGE + 2

        createSwipeTransition().startMove()
        verifyNoMoreInteractions(onFinish)

        swipeTransition.moveY(10).moveY(TOUCH_SLOP + Utilities.squaredTouchSlop(context).toInt())

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove()
            swipeTransition.taskDisplacement.finishAnimation()
        }
        assertEquals(0f, swipeTransition.taskDisplacement.value)
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = false)
    }

    @Test
    fun verticalSwipe_accepted_on_bottomEdge_when_closing() {
        isOpeningNegOne = false

        motionY = DEVICE_BOTTOM_EDGE + 2
        createSwipeTransition().startMove()
        verifyNoMoreInteractions(onFinish)

        swipeTransition.moveY(10).moveY(TOUCH_SLOP + Utilities.squaredTouchSlop(context).toInt())
        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove().taskDisplacement.finishAnimation()
        }
        assertEquals(WIDTH.toFloat(), swipeTransition.taskDisplacement.value)
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = false)
    }

    @Test
    fun horizontalSwipe_accepted_on_bottom_edge() {
        motionY = DEVICE_BOTTOM_EDGE + 2
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP)

        assertTrue(swipeTransition.dragStarted)
        verify(monitor).pilferPointers()
        verifyNoMoreInteractions(onFinish)

        // Verify that the callbacks was moved
        verify(callbacks, atLeastOnce()).onOverlayScrollChanged(callbackCaptor.capture())
        assertEquals(10f / WIDTH, callbackCaptor.value)
        verifySurfaceMoved(10f - WIDTH)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.moveX(WIDTH).endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = true)
    }

    @Test
    fun horizontalSwipe_intercepted_horizontally() {
        createSwipeTransition().startMove().moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove()
            assertTrue(swipeTransition.taskDisplacement.isAnimating)

            swipeTransition.startMove()
            assertFalse(swipeTransition.taskDisplacement.isAnimating)

            swipeTransition.moveX(WIDTH).endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = true)
    }

    @Test
    fun horizontalSwipe_intercepted_horizontally_and_moved_back() {
        createSwipeTransition().startMove().moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove()
            assertTrue(swipeTransition.taskDisplacement.isAnimating)

            swipeTransition.startMove()
            assertFalse(swipeTransition.taskDisplacement.isAnimating)

            swipeTransition.moveX(-WIDTH).endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = false)
    }

    @Test
    fun horizontalSwipe_intercepted_vertically() {
        createSwipeTransition().startMove().moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove()
            assertTrue(swipeTransition.taskDisplacement.isAnimating)

            motionY = DEVICE_BOTTOM_EDGE + 2
            swipeTransition.startMove()
            assertFalse(swipeTransition.taskDisplacement.isAnimating)

            swipeTransition
                .moveY(10)
                .moveY(TOUCH_SLOP + Utilities.squaredTouchSlop(context).toInt())
                .endMove()
                .taskDisplacement
                .finishAnimation()
        }
        assertEquals(0f, swipeTransition.taskDisplacement.value)
        getInstrumentation().waitForIdleSync()
        // Finishes on home in case of swipe up
        verifyTransitionEnded(finishToNegOne = false)
    }

    @Test
    fun swipeFinished_after_prepare_complete() {
        preparePending = true
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP).moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()

        // Swipe not yet finished, but drag finished
        verifyNoMoreInteractions(onFinish)
        assertFalse(swipeTransition.dragStarted)

        swipeTransition.onPreparationComplete()
        // Finishes on minus one
        verifyTransitionEnded(finishToNegOne = true)
    }

    @Test
    fun swipeFinished_after_prepare_and_touch() {
        preparePending = true
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP).moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()

        // Swipe not yet finished, but drag finished
        verifyNoMoreInteractions(onFinish)
        assertFalse(swipeTransition.dragStarted)

        // Start next touch
        swipeTransition.startMove().moveX(-10).moveX(-TOUCH_SLOP)
        assertTrue(swipeTransition.dragStarted)

        // On prepare does not finish swipe
        swipeTransition.onPreparationComplete()
        verifyNoMoreInteractions(onFinish)

        // Swipe finished when the touch interaction is complete
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.moveX(WIDTH / 2).endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = true)
    }

    @Test
    fun swipeFinishedToHome_after_prepare_and_touch() {
        preparePending = true
        createSwipeTransition().startMove().moveX(10).moveX(TOUCH_SLOP).moveX(WIDTH / 2)
        assertTrue(swipeTransition.dragStarted)
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()

        // Swipe not yet finished, but drag finished
        verifyNoMoreInteractions(onFinish)
        assertFalse(swipeTransition.dragStarted)

        // Start next touch
        swipeTransition.startMove().moveX(-10).moveX(-TOUCH_SLOP)
        assertTrue(swipeTransition.dragStarted)

        // On prepare does not finish swipe
        swipeTransition.onPreparationComplete()
        verifyNoMoreInteractions(onFinish)

        // Swipe finished when the touch interaction is complete
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {
            swipeTransition.moveX(-WIDTH / 2).endMove().taskDisplacement.finishAnimation()
        }
        getInstrumentation().waitForIdleSync()
        verifyTransitionEnded(finishToNegOne = false)
    }

    private fun verifyTransitionEnded(finishToNegOne: Boolean) {
        verify(vTracker).recycle()
        verify(onFinish).accept(eq(finishToNegOne))
    }

    private fun verifySurfaceMoved(dx: Float) {
        var testPoint = floatArrayOf(0f, 100f)
        transaction.mockProperties.matrix.mapPoints(testPoint)
        assertEquals(dx, testPoint[0])
    }

    // Helper methods for motion events
    private fun SwipeTransition.startMove() =
        this.also {
            downTime = SystemClock.uptimeMillis()
            dispatchEvent(MotionEvent.ACTION_DOWN)
        }

    private fun SwipeTransition.moveX(dx: Int) =
        this.also {
            motionX += dx
            dispatchEvent(MotionEvent.ACTION_MOVE)
        }

    private fun SwipeTransition.moveY(dy: Int) =
        this.also {
            motionY += dy
            dispatchEvent(MotionEvent.ACTION_MOVE)
        }

    private fun SwipeTransition.endMove() = this.dispatchEvent(MotionEvent.ACTION_UP)

    private fun SwipeTransition.dispatchEvent(action: Int) =
        this.also {
            MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, motionX, motionY, 0)
                .apply {
                    it.onMotionEvent(this)
                    recycle()
                }
        }

    private fun createSwipeTransition() =
        SwipeTransition(
                monitor = monitor,
                isOpeningNegOne = isOpeningNegOne,
                callbacks = callbacks,
                swipeConfig = swipeConfig,
                targetInfo = targetInfo,
                vTracker = vTracker,
                exclusionRegion = exclusionRegion,
                eventLog = EventLogArray("Test", 5),
                preparePending = preparePending,
                makeOverlayNonFocusableRequest = makeOverlayNonFocusableRequest,
                source = "test",
            )
            .also { swipeTransition = it }

    private fun createSwipeConfig(
        isRtl: Boolean = false,
        longPressTimeout: Int = LONG_PRESS_TIMEOUT,
    ) =
        SwipeConfig(
            context,
            isRtl,
            TOUCH_SLOP,
            MIN_SNAP_VELOCITY,
            FLING_THRESHOLD_VELOCITY,
            longPressTimeout,
            NavBarPosition(
                isLargeScreen = false,
                displayRotation = Surface.ROTATION_0,
                mode = NO_BUTTON,
            ),
            rotationTouchHelperRepo,
        )

    class MockTransaction : RecordingSurfaceTransaction() {

        override fun forSurface(surface: SurfaceControl?) = mockProperties
    }

    companion object {
        const val TOUCH_SLOP = 100
        const val MIN_SNAP_VELOCITY = 50f
        const val FLING_THRESHOLD_VELOCITY = 80f
        const val LONG_PRESS_TIMEOUT = 100000

        const val WIDTH = 500

        const val TOUCH_START_X = 100f
        const val TOUCH_START_Y = 100f
        const val DEVICE_BOTTOM_EDGE = 200f
    }
}
