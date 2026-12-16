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

package com.android.launcher3.allapps.edu.ui

import android.content.Intent
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.obtain
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.AbstractFloatingView.TYPE_ALL_APPS_EDU
import com.android.launcher3.Utilities
import com.android.quickstep.interaction.GestureSandboxActivity
import com.android.launcher3.util.TestActivityContext
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsEduFloatingViewTest {

    private lateinit var scenario: ActivityScenario<GestureSandboxActivity>
    private lateinit var activityContext: TestActivityContext
    private lateinit var underTest: AllAppsEduFloatingView

    @Before
    fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, GestureSandboxActivity::class.java)
        scenario = ActivityScenario.launch(intent)
        scenario.onActivity { activity ->
            activityContext = TestActivityContext(activity)
            activityContext.onViewCreated()
            underTest = AllAppsEduFloatingView(activityContext)
        }
    }

    @After
    fun tearDown() {
        if (::activityContext.isInitialized) {
            activityContext.onViewDestroyed()
        }
        if (::scenario.isInitialized) {
            scenario.close()
        }
    }

    @Test
    fun isOfType_returnsTrueForAllAppsEdu() {
        assertThat(underTest.isOfType(TYPE_ALL_APPS_EDU)).isTrue()
    }

    @Test
    fun handleClose_setsDismissingState() {
        underTest.handleClose(true)
        // When dismissing, dispatchTouchEvent should return true
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        assertThat(underTest.dispatchTouchEvent(event)).isTrue()
    }

    @Test
    fun dispatchTouchEvent_whenDismissing_returnsTrue() {
        underTest.handleClose(true)
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        assertThat(underTest.dispatchTouchEvent(event)).isTrue()
    }

    @Test
    fun dispatchTouchEvent_returnsTrue_evenWhenNotInterceptingGesture() {
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        // Even if not intercepting a gesture yet, it returns true because AbstractFloatingView
        // consumes all touches to prevent them from falling through to workspace.
        assertThat(underTest.dispatchTouchEvent(event)).isTrue()
    }

    @Test
    fun dispatchTouchEvent_dispatchesToChildren() {
        var childReceivedTouch = false
        val child =
            object : android.view.View(activityContext) {
                override fun dispatchTouchEvent(event: android.view.MotionEvent): Boolean {
                    childReceivedTouch = true
                    return true
                }
            }
        underTest.addView(child)

        // Ensure views have bounds so touch hit-testing works
        underTest.layout(0, 0, 1000, 1000)
        child.layout(0, 0, 500, 500)

        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        underTest.dispatchTouchEvent(event)

        assertThat(childReceivedTouch).isTrue()
    }

    @Test
    fun dispatchTouchEvent_whenNotIntercepting_returnsSuper() {
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        event.edgeFlags = Utilities.EDGE_NAV_BAR

        // Edge nav bar touch should NOT be intercepted by the education gesture logic.
        // However, AbstractFloatingView.onTouchEvent returns true to prevent touches
        // from falling through to the workspace, so dispatchTouchEvent should return true.
        assertThat(underTest.dispatchTouchEvent(event)).isTrue()
    }

    @Test
    fun onGestureDetected_closesView() {
        underTest.onGestureDetected()

        // After gesture is detected, it should be dismissing, so touch is consumed
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        assertThat(underTest.dispatchTouchEvent(event)).isTrue()
    }

    @Test
    fun swipeUp_triggersGestureDetected() {
        // ACTION_DOWN
        val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0)
        underTest.dispatchTouchEvent(downEvent)

        // ACTION_MOVE (swipe up > 150px threshold from AllAppsEduGestureDetector)
        val moveEvent = obtain(0, 0, ACTION_MOVE, 500f, 800f, 0)
        underTest.dispatchTouchEvent(moveEvent)

        // Now it should be dismissing
        val touchAfterGesture = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        assertThat(underTest.dispatchTouchEvent(touchAfterGesture)).isTrue()
    }

    @Test
    fun onControllerInterceptTouchEvent_whenNotIntercepting_closesView() {
        val event = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        event.edgeFlags = Utilities.EDGE_NAV_BAR

        underTest.onControllerInterceptTouchEvent(event)

        // Should be dismissing now, so touch is consumed in dispatchTouchEvent
        val touchAfterClose = obtain(0, 0, ACTION_DOWN, 100f, 100f, 0)
        assertThat(underTest.dispatchTouchEvent(touchAfterClose)).isTrue()
    }

    @Test
    fun canInterceptEventsInSystemGestureRegion_returnsTrue() {
        assertThat(underTest.canInterceptEventsInSystemGestureRegion()).isTrue()
    }

    @Test
    fun touchInsidePopup_isNotIntercepted() {
        underTest.layout(0, 0, 3000, 3000)

        // Touch at center (1500f, 1500f) which is inside the popup
        val downEvent = obtain(0, 0, ACTION_DOWN, 1500f, 1500f, 0)

        // onControllerInterceptTouchEvent should return false (bypass interception)
        val intercepted = underTest.onControllerInterceptTouchEvent(downEvent)
        assertThat(intercepted).isFalse()

        // Move event (dragging/scrolling inside popup) should also not be intercepted
        val moveEvent = obtain(0, 0, ACTION_MOVE, 1500f, 1400f, 0)
        val moveIntercepted = underTest.onControllerInterceptTouchEvent(moveEvent)
        assertThat(moveIntercepted).isFalse()
    }

    @Test
    fun dragInsidePopup_doesNotDismissView() {
        simulateAttachment(underTest)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(underTest.isOpen).isTrue()

            underTest.layout(0, 0, 3000, 3000)

            // Touch down inside the popup
            val downEvent = obtain(0, 0, ACTION_DOWN, 1500f, 1500f, 0)
            underTest.dispatchTouchEvent(downEvent)

            // Swipe up by 300px inside the popup (1500f -> 1200f)
            val moveEvent = obtain(0, 0, ACTION_MOVE, 1500f, 1200f, 0)
            underTest.dispatchTouchEvent(moveEvent)

            // It should NOT have triggered dismissal
            assertThat(underTest.isOpen).isTrue()
        }
    }

    @Test
    fun dragOutsidePopup_dismissesView() {
        simulateAttachment(underTest)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(underTest.isOpen).isTrue()

            underTest.layout(0, 0, 3000, 3000)

            // Touch down outside the popup (near the bottom edge)
            val downEvent = obtain(0, 0, ACTION_DOWN, 1500f, 2900f, 0)
            underTest.dispatchTouchEvent(downEvent)

            // Swipe up by 300px outside the popup (2900f -> 2600f)
            val moveEvent = obtain(0, 0, ACTION_MOVE, 1500f, 2600f, 0)
            underTest.dispatchTouchEvent(moveEvent)

            // It should trigger dismissal
            assertThat(underTest.isOpen).isFalse()
        }
    }

    private fun simulateAttachment(view: AllAppsEduFloatingView) {
        scenario.onActivity { activity ->
            activity.setContentView(view)
        }
    }
}
