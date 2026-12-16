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

import android.content.Context
import android.view.MotionEvent.ACTION_DOWN
import android.view.MotionEvent.ACTION_MOVE
import android.view.MotionEvent.obtain
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsEduGestureDetectorTest {

    private lateinit var context: Context
    private lateinit var listener: AllAppsEduGestureListener
    private lateinit var underTest: AllAppsEduGestureDetector

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        listener = mock()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            underTest = AllAppsEduGestureDetector(context, listener)
        }
    }

    @Test
    fun initial_shouldInterceptTouchIsFalse() {
        assertThat(underTest.shouldInterceptTouch()).isFalse()
    }

    @Test
    fun swipeUp_triggersGestureDetected() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_DOWN
            val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0)
            underTest.onTouchEvent(downEvent)

            // ACTION_MOVE (swipe up > 150px threshold)
            val moveEvent = obtain(0, 10, ACTION_MOVE, 500f, 800f, 0)
            underTest.onTouchEvent(moveEvent)
        }

        verify(listener).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isTrue()
    }

    @Test
    fun swipeDown_doesNotTriggerGestureDetected() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_DOWN
            val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 500f, 0)
            underTest.onTouchEvent(downEvent)

            // ACTION_MOVE (swipe down)
            val moveEvent = obtain(0, 10, ACTION_MOVE, 500f, 700f, 0)
            underTest.onTouchEvent(moveEvent)
        }

        verify(listener, never()).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isFalse()
    }

    @Test
    fun swipeHorizontal_doesNotTriggerGestureDetected() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_DOWN
            val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0)
            underTest.onTouchEvent(downEvent)

            // ACTION_MOVE (swipe horizontally)
            val moveEvent = obtain(0, 10, ACTION_MOVE, 700f, 1000f, 0)
            underTest.onTouchEvent(moveEvent)
        }

        verify(listener, never()).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isFalse()
    }

    @Test
    fun smallSwipeUp_doesNotTriggerGestureDetected() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_DOWN
            val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0)
            underTest.onTouchEvent(downEvent)

            // ACTION_MOVE (swipe up < 150px threshold, e.g., 50px)
            val moveEvent = obtain(0, 10, ACTION_MOVE, 500f, 950f, 0)
            underTest.onTouchEvent(moveEvent)
        }

        verify(listener, never()).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isFalse()
    }

    @Test
    fun multiStepSwipeUp_triggersGestureDetected() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_DOWN
            val downEvent = obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0)
            underTest.onTouchEvent(downEvent)

            // ACTION_MOVE (swipe up 100px)
            underTest.onTouchEvent(obtain(0, 10, ACTION_MOVE, 500f, 900f, 0))
        }
        verify(listener, never()).onGestureDetected()

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // ACTION_MOVE (swipe up another 100px, total 200px > 150px)
            underTest.onTouchEvent(obtain(0, 20, ACTION_MOVE, 500f, 800f, 0))
        }

        verify(listener).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isTrue()
    }

    @Test
    fun gestureAlreadyHandled_doesNotTriggerAgain() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            // Trigger first gesture
            underTest.onTouchEvent(obtain(0, 0, ACTION_DOWN, 500f, 1000f, 0))
            underTest.onTouchEvent(obtain(0, 10, ACTION_MOVE, 500f, 800f, 0))
        }
        verify(listener).onGestureDetected()
        assertThat(underTest.shouldInterceptTouch()).isTrue()

        // Try to trigger again
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            underTest.onTouchEvent(obtain(0, 20, ACTION_MOVE, 500f, 600f, 0))
        }
        verify(listener).onGestureDetected() // Still only called once from before
    }
}
