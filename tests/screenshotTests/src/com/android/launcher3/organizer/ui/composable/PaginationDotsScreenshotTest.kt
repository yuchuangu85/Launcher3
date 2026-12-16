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

package com.android.launcher3.organizer.ui.composable

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.imagecomparison.ComposableBasedImageTest
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

@RunWith(AndroidJUnit4::class)
class PaginationDotsScreenshotTest :
    ComposableBasedImageTest(
        DeviceEmulationSpec.forDisplays(Displays.Phone, isLandscape = false).first()
    ) {

    @Test
    fun paginationDots_darkText() =
        screenshotRule.screenshotTest("paginationDots_darkText") {
            PaginationDotsPreviewBox(isWorkspaceDarkText = true)
        }

    @Test
    fun paginationDots_lightText() =
        screenshotRule.screenshotTest("paginationDots_lightText") {
            PaginationDotsPreviewBox(isWorkspaceDarkText = false)
        }

    @Composable
    private fun PaginationDotsPreviewBox(isWorkspaceDarkText: Boolean) {
        val pagerState = rememberPagerState(initialPage = 1, pageCount = { 3 })
        val backgroundColor = if (isWorkspaceDarkText) Color.White else Color.Black

        Box(modifier = Modifier.background(backgroundColor).padding(24.dp)) {
            PaginationDots(pagerState = pagerState, isWorkspaceDarkText = isWorkspaceDarkText)
        }
    }
}
