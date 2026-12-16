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

import android.view.ContextThemeWrapper
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.composelib.components.DotStyle
import com.android.launcher3.composelib.components.HorizontalPagerDotsWithArrows
import com.android.launcher3.composelib.components.PagerState
import com.android.launcher3.imagecomparison.ComposableBasedImageTest
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

@RunWith(ParameterizedAndroidJunit4::class)
class HorizontalPagerDotsWithArrowsScreenshotTest(emulationSpec: DeviceEmulationSpec) :
    ComposableBasedImageTest(emulationSpec) {

    @Test
    fun first_page_idle() =
        screenshotRule.screenshotTest("first_page_idle") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 0, finalPosition = 0, currentPosition = 0f),
            )
        }

    @Test
    fun middle_page_idle() =
        screenshotRule.screenshotTest("middle_page_idle") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 1, finalPosition = 1, currentPosition = 1f),
            )
        }

    @Test
    fun last_page_idle() =
        screenshotRule.screenshotTest("last_page_idle") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 2, finalPosition = 2, currentPosition = 2f),
            )
        }

    @Test
    fun custom_colors() =
        screenshotRule.screenshotTest("custom_colors") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 1, finalPosition = 1, currentPosition = 1f),
                arrowColor = Color.Magenta,
                arrowBgColor = Color.Cyan.copy(alpha = 0.3f),
            )
        }

    @Test
    fun arrows_hidden() =
        screenshotRule.screenshotTest("arrows_hidden") {
            TestContent(
                numPages = 3,
                pagerState =
                    PagerState(previousPosition = 1, finalPosition = 1, currentPosition = 1f),
                showArrows = false,
            )
        }

    @Composable
    private fun TestContent(
        numPages: Int,
        pagerState: PagerState,
        showArrows: Boolean = true,
        arrowColor: Color? = null,
        arrowBgColor: Color? = null,
    ) {
        val isDark = isSystemInDarkTheme()

        // Use colors that match production surfaces (e.g. Folders)
        // We provide hardcoded fallbacks because theme attributes might not resolve in tests.
        val backgroundColor = if (isDark) Color(0xFF1F2020) else Color.White
        val contentColor = if (isDark) Color.White else Color.Black

        val dotStyle = DotStyle(dotRadius = 4.dp, gapWidth = 8.dp, dotColor = contentColor)
        val defaultArrowBgColor = Color.Transparent

        val context = LocalContext.current
        val themedContext =
            remember(context, isDark) {
                ContextThemeWrapper(
                    context,
                    if (isDark) R.style.AppTheme_Dark else R.style.AppTheme,
                )
            }

        CompositionLocalProvider(LocalContext provides themedContext) {
            Box(modifier = Modifier.background(backgroundColor).padding(48.dp)) {
                HorizontalPagerDotsWithArrows(
                    numPages = numPages,
                    pagerState = pagerState,
                    onPrevClick = {},
                    onNextClick = {},
                    dotStyle = dotStyle,
                    showArrows = showArrows,
                    arrowColor = arrowColor ?: contentColor,
                    arrowBgColor = arrowBgColor ?: defaultArrowBgColor,
                )
            }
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
