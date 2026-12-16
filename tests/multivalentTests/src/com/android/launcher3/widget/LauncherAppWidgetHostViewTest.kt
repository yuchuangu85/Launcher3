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

package com.android.launcher3.widget

import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS
import com.android.launcher3.touch.CustomActionsListener
import com.android.launcher3.util.TestActivityContext
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock

@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherAppWidgetHostViewTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val context = TestActivityContext()

    private val mockCustomActionsListener = mock(CustomActionsListener::class.java)

    private val view by lazy {
        LauncherAppWidgetHostView(context).apply {
            customActionsListener = mockCustomActionsListener
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS)
    fun onInterceptTouchEvent_rightClick_returnsTrue() {
        val event = obtainMouseEvent(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_SECONDARY)
        assertTrue(view.onInterceptTouchEvent(event))
    }

    @Test
    @EnableFlags(FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS)
    fun onInterceptTouchEvent_leftClick_returnsFalse() {
        val event = obtainMouseEvent(MotionEvent.ACTION_DOWN, MotionEvent.BUTTON_PRIMARY)
        assertFalse(view.onInterceptTouchEvent(event))
    }

    @Test
    @EnableFlags(FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS)
    fun onInterceptTouchEvent_normalTouch_returnsFalse() {
        val event = obtainTouchEvent(MotionEvent.ACTION_DOWN)
        assertFalse(view.onInterceptTouchEvent(event))
    }

    private fun obtainMouseEvent(
        action: Int,
        buttonState: Int,
        x: Float = 0f,
        y: Float = 0f,
    ): MotionEvent {
        return MotionEvent.obtain(0, 0, action, x, y, 0).apply {
            source = InputDevice.SOURCE_MOUSE
            setButtonState(buttonState)
        }
    }

    private fun obtainTouchEvent(action: Int, x: Float = 0f, y: Float = 0f): MotionEvent {
        return MotionEvent.obtain(0, 0, action, x, y, 0).apply {
            source = InputDevice.SOURCE_TOUCHSCREEN
        }
    }
}
