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

import android.hardware.display.DisplayManager
import android.view.Display
import androidx.compose.runtime.snapshots.Snapshot
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.util.TestActivityContext
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class ComposeSnackbarViewModelTest {

    @get:Rule
    val testActivityContext =
        TestActivityContext(
            base =
                InstrumentationRegistry.getInstrumentation().targetContext.let { ctx ->
                    val dm = ctx.getSystemService(DisplayManager::class.java)!!
                    val display = dm.getDisplay(Display.DEFAULT_DISPLAY)
                    ctx.createDisplayContext(display)
                }
        )

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModel: ComposeSnackbarViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)

        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val testScope = CoroutineScope(testDispatcher + SupervisorJob())
        instrumentation.runOnMainSync {
            viewModel =
                ComposeSnackbarViewModel(
                    activity = testActivityContext,
                    themeRes = 12345,
                    viewModelScope = testScope,
                )
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun testShow_overwritesActiveSnackbarAndInvokesCallback() =
        runTest(testDispatcher) {
            var dismissedA = false
            var dismissedB = false

            val requestA =
                SnackbarRequest(
                    labelString = "Snackbar A",
                    actionStringResId = 0,
                    onActionClicked = null,
                    onDismissed = { dismissedA = true },
                    dismissTimeout = 1000.milliseconds,
                )
            val requestB =
                SnackbarRequest(
                    labelString = "Snackbar B",
                    actionStringResId = 100,
                    onActionClicked = null,
                    onDismissed = { dismissedB = true },
                    dismissTimeout = 2000.milliseconds,
                )

            // 1. Show Request A
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.show(requestA) }
            assertEquals(requestA, viewModel.currentRequest)
            assertTrue(viewModel.visible)

            // 2. Show Request B immediately -> should displace Request A and flush its callback
            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.show(requestB) }
            assertTrue(dismissedA) // A should be flushed synchronously
            assertEquals(requestB, viewModel.currentRequest)
            assertTrue(viewModel.visible)

            // 3. Advance virtual time past Request B timeout (2000ms)
            advanceTimeBy(2000.milliseconds)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertFalse(viewModel.visible)
            assertEquals(
                requestB,
                viewModel.currentRequest,
            ) // Still current until animation finishes
            assertFalse(dismissedB)

            // 4. Simulate Compose reporting hide animation finished for Request B
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.onDismissAnimationFinished()
            }
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertNull(viewModel.currentRequest)
            assertTrue(dismissedB)
        }

    @Test
    fun testTimer_hoverBoundary_pausesAndResetsTimeout() =
        runTest(testDispatcher) {
            var dismissed = false
            val request =
                SnackbarRequest(
                    labelString = "Snackbar Timeout",
                    actionStringResId = 0,
                    onActionClicked = null,
                    onDismissed = { dismissed = true },
                    dismissTimeout = 1000.milliseconds,
                )

            InstrumentationRegistry.getInstrumentation().runOnMainSync { viewModel.show(request) }
            assertTrue(viewModel.visible)

            // Advance time by 500ms
            advanceTimeBy(500.milliseconds)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertFalse(dismissed)
            assertTrue(viewModel.visible)

            // 1. Enter Hover state boundary
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.setHovered(true)
            }
            runCurrent()
            Snapshot.sendApplyNotifications()

            // Advance time by 2000ms (should be paused)
            advanceTimeBy(2000.milliseconds)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertTrue(viewModel.visible)
            assertFalse(dismissed)

            // 2. Exit Hover boundary
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.setHovered(false)
            }
            runCurrent()
            Snapshot.sendApplyNotifications()

            // Advance time by 500ms
            advanceTimeBy(500.milliseconds)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertTrue(viewModel.visible)
            assertFalse(dismissed)

            // Advance time by remaining 500ms to trigger auto-dismiss
            advanceTimeBy(500.milliseconds)
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertFalse(viewModel.visible)

            // Simulate Compose reporting hide animation finished
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                viewModel.onDismissAnimationFinished()
            }
            runCurrent()
            Snapshot.sendApplyNotifications()
            assertTrue(dismissed)
            assertNull(viewModel.currentRequest)
        }
}
