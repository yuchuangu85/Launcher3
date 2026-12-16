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
package com.android.launcher3.taskbar.bubbles

import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.LayoutInflater
import android.view.MotionEvent
import androidx.core.graphics.drawable.toBitmap
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.R
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.bubbles.model.BubbleIcon
import com.android.launcher3.taskbar.bubbles.scheduler.Scheduler
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.TRANSIENT
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.users.UserType
import com.android.wm.shell.Flags.FLAG_ENABLE_BUBBLE_TO_FULLSCREEN
import com.android.wm.shell.shared.animation.PhysicsAnimatorTestUtils
import com.android.wm.shell.shared.bubbles.BubbleBarLocation.Companion.isDifferentSides
import com.android.wm.shell.shared.bubbles.BubbleInfo
import com.android.wm.shell.shared.bubbles.DragZone
import com.android.wm.shell.shared.bubbles.DraggedObject
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

/** Unit tests for [BubbleDragController] */
@SmallTest
@RunWith(AndroidJUnit4::class)
class BubbleDragControllerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 4) val animatorTestRule = TaskbarAnimatorTestRule(this)

    private val bubbleDragController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleDragController
    }
    private val bubbleBarViewController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleBarViewController
    }
    private val bubbleStashController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleStashController
    }

    private val scheduler = TestScheduler()

    @Before
    fun setup() {
        PhysicsAnimatorTestUtils.prepareForTest()
        PhysicsAnimatorTestUtils.setLooper(getTaskbarUiThread().looper)
        bubbleDragController.setScheduler(scheduler)
        // use a different scheduler for BubbleBarViewAnimator so it doesn't interfere with the one
        // used for the drag controller
        bubbleBarViewController.bubbleBarViewAnimator.scheduler = TestScheduler()
    }

    @Test
    fun tapBubbleBar_whileAnimating_interruptsAnimationAndExpands() {
        val bubbleBarView =
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<BubbleBarView>(
                R.id.taskbar_bubbles
            )

        val downEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        val upEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 0f, 0f, 0)

        val bubbleView = BubbleView(taskbarUnitTestRule.activityContext)
        val mockBubble = mock<BubbleBarBubble>() { on { view } doReturn bubbleView }

        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleBarViewController.addBubble(mockBubble, false, false, mockBubble)
        }
        assertThat(bubbleBarViewController.isAnimatingNewBubble).isTrue()

        runOnTaskbarUiThreadSync {
            bubbleBarView.dispatchTouchEvent(downEvent)
            bubbleBarView.dispatchTouchEvent(upEvent)
        }

        assertThat(bubbleBarViewController.isAnimatingNewBubble).isFalse()
        assertThat(bubbleBarViewController.isExpanded).isTrue()
    }

    @Test
    fun dragBubbleBar_whileAnimating_interruptsAnimationAndStartsDragging() {
        val bubbleBarView =
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<BubbleBarView>(
                R.id.taskbar_bubbles
            )

        val downEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        val moveEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 100f, 100f, 0)
        val upEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 100f, 100f, 0)

        val bubbleView = BubbleView(taskbarUnitTestRule.activityContext)
        val mockBubble = mock<BubbleBarBubble>() { on { view } doReturn bubbleView }

        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleBarViewController.addBubble(mockBubble, false, false, mockBubble)
        }
        assertThat(bubbleBarViewController.isAnimatingNewBubble).isTrue()

        runOnTaskbarUiThreadSync { bubbleBarView.dispatchTouchEvent(downEvent) }
        assertThat(bubbleBarViewController.isAnimatingNewBubble).isFalse()
        assertThat(scheduler.runnable).isNotNull()
        runOnTaskbarUiThreadSync { scheduler.runnable!!.run() }
        assertThat(bubbleDragController.isDragging).isTrue()

        runOnTaskbarUiThreadSync {
            bubbleBarView.dispatchTouchEvent(moveEvent)
            bubbleBarView.dispatchTouchEvent(upEvent)
        }
        assertThat(bubbleDragController.isDragging).isFalse()
    }

    @TaskbarMode(TRANSIENT)
    @Ignore("b/503508252")
    fun dragBubbleBar_whileAnimating_stashesAtEnd() {
        val bubbleBarView =
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<BubbleBarView>(
                R.id.taskbar_bubbles
            )

        val downEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        val moveEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, 100f, 100f, 0)
        val upEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 100f, 100f, 0)

        val bubbleView = BubbleView(taskbarUnitTestRule.activityContext)
        val mockBubble = mock<BubbleBarBubble>() { on { view } doReturn bubbleView }

        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleBarViewController.addBubble(mockBubble, false, false, mockBubble)
            bubbleStashController.stashBubbleBarImmediate()
        }
        assertThat(bubbleBarViewController.isAnimatingNewBubble).isTrue()
        assertThat(bubbleStashController.isStashed).isTrue()

        runOnTaskbarUiThreadSync { bubbleBarView.dispatchTouchEvent(downEvent) }
        assertThat(bubbleBarViewController.isAnimatingNewBubble).isFalse()
        assertThat(bubbleStashController.isStashed).isFalse()
        assertThat(scheduler.runnable).isNotNull()
        runOnTaskbarUiThreadSync { scheduler.runnable!!.run() }
        assertThat(bubbleDragController.isDragging).isTrue()

        runOnTaskbarUiThreadSync {
            bubbleBarView.dispatchTouchEvent(moveEvent)
            bubbleBarView.dispatchTouchEvent(upEvent)
        }
        assertThat(bubbleDragController.isDragging).isFalse()

        getTaskbarUiThread().waitForIdleSync()
        // wait for the animation back to the resting location to finish
        PhysicsAnimatorTestUtils.blockUntilAnimationsEnd(
            DynamicAnimation.TRANSLATION_Y,
            BubbleDragController.DRAG_TRANSLATION_X,
            DynamicAnimation.SCALE_X,
            DynamicAnimation.SCALE_Y,
        )
        getTaskbarUiThread().waitForIdleSync()
        assertThat(bubbleStashController.isStashed).isTrue()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_BUBBLE_TO_FULLSCREEN)
    fun dragBubble_toOtherSideAndThenToFullscreen_resetsBubbleBarLocation() {
        val bubbleBarView =
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<BubbleBarView>(
                R.id.taskbar_bubbles
            )
        val bubble = setupBubble(bubbleBarView)
        val bubbleView = bubble.view

        runOnTaskbarUiThreadSync {
            bubbleBarViewController.setHiddenForBubbles(false)
            bubbleBarViewController.addBubble(
                bubble,
                /* isExpanding= */ false,
                /* suppressAnimation= */ true,
                bubble,
            )
        }

        val initialLocation = bubbleBarViewController.bubbleBarLocation
        // BubbleDragController creates the drag zones but these aren't exposed, so we create them
        // here to be able to dispatch touch events to specific zones
        val zones =
            bubbleDragController.dragZoneFactory.createSortedDragZones(
                DraggedObject.Bubble(initialLocation)
            )

        val (initialSide, otherSide) =
            if (initialLocation.isOnLeft(bubbleView.isLayoutRtl)) {
                zones.centerOf<DragZone.Bubble.Left>() to zones.centerOf<DragZone.Bubble.Right>()
            } else {
                zones.centerOf<DragZone.Bubble.Right>() to zones.centerOf<DragZone.Bubble.Left>()
            }

        // verify that the translation x is 0 before sending the move event
        assertThat(bubbleBarView.translationX).isEqualTo(0)

        val down =
            MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, initialSide.x, initialSide.y, 0)
        runOnTaskbarUiThreadSync { bubbleView.dispatchTouchEvent(down) }
        // execute the delayed runnable in order for the drag gesture to be recognized
        assertThat(scheduler.runnable).isNotNull()
        runOnTaskbarUiThreadSync { scheduler.runnable!!.run() }
        assertThat(bubbleDragController.isDragging).isTrue()

        val moveToOtherSide =
            MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, otherSide.x, otherSide.y, 0)
        runOnTaskbarUiThreadSync { bubbleView.dispatchTouchEvent(moveToOtherSide) }
        getTaskbarUiThread().waitForIdleSync()
        // we can't assert directly that the location was updated because the bubble bar only
        // animates over to the other side, so let the animation start and check the translation x
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(500) }
        assertThat(bubbleBarView.translationX).isNotEqualTo(0)

        val fullscreen = zones.centerOf<DragZone.FullScreen>()
        val moveToFullscreen =
            MotionEvent.obtain(0, 0, MotionEvent.ACTION_MOVE, fullscreen.x, fullscreen.y, 0)
        runOnTaskbarUiThreadSync { bubbleView.dispatchTouchEvent(moveToFullscreen) }
        getTaskbarUiThread().waitForIdleSync()
        // this should animate the bubble bar back to the other side. there are actually 2
        // animations that run sequentially - first the bar fades out, and then it fades in on the
        // other side, so we have to wait let the first animation run, wait and start the second
        // animation.
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(500) }
        getTaskbarUiThread().waitForIdleSync()
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(500) }
        assertThat(bubbleBarView.translationX).isEqualTo(0)

        val releaseInFullscreen =
            MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, fullscreen.x, fullscreen.y, 0)
        runOnTaskbarUiThreadSync { bubbleView.dispatchTouchEvent(releaseInFullscreen) }
        getTaskbarUiThread().waitForIdleSync()

        assertThat(bubbleDragController.isDragging).isFalse()
        assertThat(
                isDifferentSides(
                    bubbleBarViewController.bubbleBarLocation,
                    initialLocation,
                    bubbleView.isLayoutRtl,
                )
            )
            .isFalse()
    }

    private fun setupBubble(bubbleBarView: BubbleBarView): BubbleBarBubble {
        val inflater = LayoutInflater.from(context)
        val bitmap = ColorDrawable(Color.WHITE).toBitmap(width = 20, height = 20)

        val bubbleInfo =
            BubbleInfo(
                "key",
                0,
                null,
                null,
                0,
                context.packageName,
                null,
                null,
                false,
                null,
                false,
                false,
                UserType.MAIN,
            )
        val bubbleView =
            inflater.inflate(R.layout.bubblebar_item_view, bubbleBarView, false) as BubbleView
        val bubble =
            BubbleBarBubble(
                bubbleInfo,
                bubbleView,
                BitmapInfo.of(bitmap, Color.WHITE),
                BubbleIcon.Custom(bitmap),
                Color.WHITE,
                "",
                flyoutMessage = null,
            )
        bubbleView.setBubble(bubble)

        return bubble
    }

    private inline fun <reified Z : DragZone> List<DragZone>.centerOf() =
        filterIsInstance<Z>().first().bounds.center

    private class TestScheduler : Scheduler {

        var runnable: Runnable? = null

        override fun post(block: Runnable) {
            block.run()
        }

        override fun postDelayed(delayMillis: Long, block: Runnable) {
            runnable = block
        }

        override fun cancel(block: Runnable) {
            runnable = null
        }
    }
}
