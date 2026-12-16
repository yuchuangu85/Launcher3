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

package com.android.quickstep.task.thumbnail

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.test.requestFocus
import com.android.compose.theme.PlatformTheme
import com.android.launcher3.imagecomparison.ComposableBasedImageTest
import com.android.launcher3.imagecomparison.onNodeWithTag
import com.android.quickstep.task.thumbnail.SplashHelper.createSplash
import com.android.quickstep.views.composable.TaskHeader
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

/** Screenshot tests for Compose [TaskHeader]. */
@RunWith(ParameterizedAndroidJunit4::class)
class TaskHeaderScreenshotTest(emulationSpec: DeviceEmulationSpec) :
    ComposableBasedImageTest(emulationSpec) {

    @Composable
    private fun TestContent(widthPx: Int) {
        val resources = LocalResources.current
        val widthDp = with(LocalDensity.current) { widthPx.toDp() }
        PlatformTheme {
            TaskHeader(
                state =
                    TaskHeaderUiState.ThumbnailHeader(
                        BitmapDrawable(resources, createSplash()),
                        "Example",
                        "Example description",
                    ) {},
                modifier = Modifier.width(widthDp),
            )
        }
    }

    @Test
    fun showHeader() {
        screenshotRule.screenshotTest("showHeader") { TestContent(widthPx = CONTAINER_WIDTH) }
    }

    @Test
    fun narrowShowHeader() {
        screenshotRule.screenshotTest("narrowShowHeader") {
            TestContent(widthPx = CONTAINER_NARROW_WIDTH)
        }
    }

    @Test
    fun closeButtonFocusedState() {
        screenshotRule.screenshotTest(
            "focusedState",
            beforeScreenshot = {
                screenshotRule.composeRule
                    .onNodeWithTag("header_close_button")
                    .assertExists()
                    .requestFocus()
            },
        ) {
            CompositionLocalProvider(LocalInputModeManager provides keyboardMockManager) {
                TestContent(widthPx = CONTAINER_WIDTH)
            }
        }
    }

    companion object {
        private const val CONTAINER_WIDTH = 400
        private const val CONTAINER_NARROW_WIDTH = 200

        @Parameters(name = "{0}")
        @JvmStatic
        fun getTestSpecs() =
            DeviceEmulationSpec.forDisplays(
                Displays.Tablet,
                isDarkTheme = false,
                isLandscape = true,
            )

        private val keyboardMockManager =
            object : InputModeManager {
                override val inputMode = InputMode.Keyboard

                override fun requestInputMode(inputMode: InputMode) = true
            }
    }
}
