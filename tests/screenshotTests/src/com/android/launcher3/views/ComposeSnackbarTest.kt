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

package com.android.launcher3.views

import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import kotlin.time.Duration.Companion.milliseconds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ComposeSnackbarTest {

    @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun testSnackbar_displaysText() {
        val request =
            SnackbarRequest(
                dismissTimeout = 3000.milliseconds,
                labelString = "Undo item removal",
                actionStringResId = 0,
                onActionClicked = null,
                onDismissed = null,
            )

        composeTestRule.setContent {
            SnackbarView(
                request = request,
                visible = true,
                onHoverChanged = {},
                onActionClicked = {},
                onDismissAnimationFinished = {},
            )
        }

        composeTestRule.onNodeWithTag("snackbar_surface").assertIsDisplayed()
        composeTestRule.onNodeWithText("Undo item removal").assertIsDisplayed()
    }

    @Test
    fun testSnackbar_actionClick_invokesCallback() {
        var actionClicked = false
        var dismissed = false
        val request =
            SnackbarRequest(
                dismissTimeout = 3000.milliseconds,
                labelString = "Item removed",
                actionStringResId = R.string.undo,
                onActionClicked = { actionClicked = true },
                onDismissed = { dismissed = true },
            )

        composeTestRule.setContent {
            SnackbarView(
                request = request,
                visible = true,
                onHoverChanged = {},
                onActionClicked = { request.onActionClicked?.run() },
                onDismissAnimationFinished = {},
            )
        }

        composeTestRule
            .onNodeWithText(composeTestRule.activity.getString(R.string.undo))
            .performClick()

        assertTrue(actionClicked)
        assertFalse(dismissed)
    }

    @Test
    fun testSnackbar_noAction_hidesButton() {
        val request =
            SnackbarRequest(
                dismissTimeout = 3000.milliseconds,
                labelString = "Item removed",
                actionStringResId = 0,
                onActionClicked = null,
                onDismissed = null,
            )

        composeTestRule.setContent {
            SnackbarView(
                request = request,
                visible = true,
                onHoverChanged = {},
                onActionClicked = {},
                onDismissAnimationFinished = {},
            )
        }

        composeTestRule.onNodeWithTag("snackbar_action_button").assertDoesNotExist()
    }

    @Test
    fun testSnackbar_hoverGesture_reportsStateChange() {
        val hoverStatesReceived = mutableListOf<Boolean>()
        val request =
            SnackbarRequest(
                dismissTimeout = 3000.milliseconds,
                labelString = "Item removed",
                actionStringResId = 0,
                onActionClicked = null,
                onDismissed = null,
            )

        composeTestRule.setContent {
            SnackbarView(
                request = request,
                visible = true,
                onHoverChanged = { hoverStatesReceived.add(it) },
                onActionClicked = {},
                onDismissAnimationFinished = {},
            )
        }

        composeTestRule.waitForIdle()
        assertEquals(listOf(false), hoverStatesReceived)

        // Force mouse enter boundary
        composeTestRule.onNodeWithTag("snackbar_surface").performMouseInput { enter(center) }
        composeTestRule.waitForIdle()
        assertEquals(listOf(false, true), hoverStatesReceived)

        // Force mouse exit boundary completely outside node coordinates
        composeTestRule.onNodeWithTag("snackbar_surface").performMouseInput {
            moveTo(Offset(-1f, -1f))
        }
        composeTestRule.waitForIdle()
        assertEquals(listOf(false, true, false), hoverStatesReceived)
    }
}
