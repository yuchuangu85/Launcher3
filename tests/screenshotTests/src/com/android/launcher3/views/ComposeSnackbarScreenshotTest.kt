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

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.imagecomparison.ComposableBasedImageTest
import kotlin.time.Duration.Companion.milliseconds
import org.junit.Ignore
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

@RunWith(ParameterizedAndroidJunit4::class)
class ComposeSnackbarScreenshotTest(emulationSpec: DeviceEmulationSpec) :
    ComposableBasedImageTest(emulationSpec) {

    @Test
    fun defaultSnackbar() =
        screenshotRule.screenshotTest("default") {
            val request =
                SnackbarRequest(
                    dismissTimeout = 3000.milliseconds,
                    labelString = "Item removed",
                    actionStringResId = 0,
                    onActionClicked = null,
                    onDismissed = null,
                )
            SnackbarTestContent(request = request)
        }

    @Ignore("b/508208670")
    @Test
    fun snackbarWithAction() =
        screenshotRule.screenshotTest("withAction") {
            val request =
                SnackbarRequest(
                    dismissTimeout = 3000.milliseconds,
                    labelString = "Item removed",
                    actionStringResId = R.string.undo,
                    onActionClicked = null,
                    onDismissed = null,
                )
            SnackbarTestContent(request = request)
        }

    @Ignore("b/508208670")
    @Test
    fun snackbarWithLongText() =
        screenshotRule.screenshotTest("longText") {
            val request =
                SnackbarRequest(
                    dismissTimeout = 3000.milliseconds,
                    labelString =
                        "This is a very long text that should definitely not fit in a single line and should trigger wrapping or ellipsis behavior to be verified in this screenshot test.",
                    actionStringResId = R.string.undo,
                    onActionClicked = null,
                    onDismissed = null,
                )
            SnackbarTestContent(request = request)
        }

    @Composable
    private fun SnackbarTestContent(request: SnackbarRequest) {
        val testBackground = if (isSystemInDarkTheme()) Color.LightGray else Color.DarkGray
        Surface(color = testBackground, modifier = Modifier.padding(24.dp)) {
            SnackbarView(
                request = request,
                visible = true,
                onHoverChanged = {},
                onActionClicked = {},
                onDismissAnimationFinished = {},
            )
        }
    }

    private companion object {
        @Parameters(name = "{0}")
        @JvmStatic
        fun getTestSpecs(): List<DeviceEmulationSpec> {
            return DeviceEmulationSpec.forDisplays(Displays.Desktop, isLandscape = true)
        }
    }
}
