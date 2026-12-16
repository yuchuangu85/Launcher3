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

package com.android.launcher3.composelib.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class DragModifiersTest {

    @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun mouseDrag_initiatesAfterSlop() {
        var dragStarted = false
        var isMouseDrag = false
        var dragAmount = Offset.Zero
        var dragEnded = false
        var lastChange: PointerInputChange? = null

        composeTestRule.setContent {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGesturesByPointerType(
                        onDragStart = { _, isMouse ->
                            dragStarted = true
                            isMouseDrag = isMouse
                        },
                        onDrag = { change, amount ->
                            dragAmount += amount
                            lastChange = change
                        },
                        onDragEnd = { dragEnded = true },
                    )
                }
            )
        }

        // Verify it doesn't start before touch slop
        composeTestRule.onRoot().performMouseInput {
            moveTo(Offset(10f, 10f))
            press()
            moveTo(Offset(11f, 11f))
        }
        assertFalse(dragStarted)

        // Verify it starts, consumes, and updates after slop
        composeTestRule.onRoot().performMouseInput {
            moveTo(Offset(100f, 100f))
            moveTo(Offset(110f, 120f))
            release()
        }

        assertTrue(dragStarted)
        assertTrue(isMouseDrag)
        assertTrue(dragEnded)
        assertTrue(lastChange?.isConsumed ?: false)
        assertEquals(Offset(10f, 20f), dragAmount)
    }

    @Test
    fun touchDrag_requiresLongPress() {
        var dragStarted = false
        var isMouseDrag = true
        var dragEnded = false

        composeTestRule.setContent {
            Box(
                Modifier.fillMaxSize().pointerInput(Unit) {
                    detectDragGesturesByPointerType(
                        onDragStart = { _, isMouse ->
                            dragStarted = true
                            isMouseDrag = isMouse
                        },
                        onDragEnd = { dragEnded = true },
                    )
                }
            )
        }

        // Verify touch doesn't start without long press
        composeTestRule.onRoot().performTouchInput {
            down(center)
            moveBy(Offset(50f, 50f))
        }
        assertFalse(dragStarted)

        // Verify it starts after long press
        composeTestRule.onRoot().performTouchInput {
            advanceEventTime(2000)
            up()
        }
        assertTrue(dragStarted)
        assertFalse(isMouseDrag)
        assertTrue(dragEnded)
    }

    @Test
    fun drag_onEventsConsumptionAndCancel() {
        var wasCancelled = false
        var lastChange: PointerInputChange? = null

        composeTestRule.setContent {
            Box(
                Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown()
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.changes.any { it.position.x > 150f }) {
                                    event.changes.forEach { it.consume() }
                                }
                                if (event.changes.all { !it.pressed }) break
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectDragGesturesByPointerType(
                            onDragStart = { _, _ -> },
                            onDrag = { change, _ -> lastChange = change },
                            onDragCancel = { wasCancelled = true },
                            shouldConsumeEvents = false,
                        )
                    }
            )
        }

        // Verify shouldConsumeEvents false case
        composeTestRule.onRoot().performMouseInput {
            moveTo(Offset(10f, 10f))
            press()
            moveTo(Offset(100f, 100f))
        }
        assertFalse(lastChange?.isConsumed ?: true)

        // Verify cancellation when event is consumed externally
        composeTestRule.onRoot().performMouseInput {
            moveTo(Offset(160f, 160f))
            release()
        }
        assertTrue(wasCancelled)
    }
}
