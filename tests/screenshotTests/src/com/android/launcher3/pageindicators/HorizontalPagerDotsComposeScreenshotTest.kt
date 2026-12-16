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

package com.android.launcher3.pageindicators

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.android.launcher3.composelib.components.DotStyle
import com.android.launcher3.composelib.components.HorizontalPagerDotsCompose
import com.android.launcher3.composelib.components.PagerState
import com.android.launcher3.imagecomparison.ComposableBasedImageTest
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

@RunWith(ParameterizedAndroidJunit4::class)
class HorizontalPagerDotsComposeScreenshotTest(emulationSpec: DeviceEmulationSpec) :
    ComposableBasedImageTest(emulationSpec) {

    @Test
    fun page0_idle() =
        screenshotRule.screenshotTest("page0_idle") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 0, finalPosition = 0, currentPosition = 0f),
            )
        }

    @Test
    fun page1_idle() =
        screenshotRule.screenshotTest("page1_idle") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 1, finalPosition = 1, currentPosition = 1f),
            )
        }

    @Test
    fun transitioning_0_to_1_halfway() =
        screenshotRule.screenshotTest("transitioning_0_to_1_halfway") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 0, finalPosition = 1, currentPosition = 0.5f),
            )
        }

    @Test
    fun transitioning_0_to_1_overshoot() =
        screenshotRule.screenshotTest("transitioning_0_to_1_overshoot") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 0, finalPosition = 1, currentPosition = 1.2f),
            )
        }

    @Test
    fun entry_animation_scaling() =
        screenshotRule.screenshotTest("entry_animation_scaling") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 0, finalPosition = 0, currentPosition = 0f),
                getScalingFactor = { index -> if (index == 0) 1.2f else 0.5f },
            )
        }

    @Composable
    private fun TestContent(
        numPages: Int,
        pagerState: PagerState,
        getScalingFactor: ((Int) -> Float)? = null,
    ) {
        Box(modifier = Modifier.padding(24.dp)) {
            HorizontalPagerDotsCompose(
                numPages = numPages,
                pagerState = pagerState,
                dotStyle = DotStyle.default().copy(dotColor = Color.Gray),
                getScalingFactor = getScalingFactor,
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
