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

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import com.android.launcher3.R
import com.android.launcher3.composelib.components.DotStyle
import com.android.launcher3.composelib.components.HorizontalPagerDotsWithArrows
import com.android.launcher3.composelib.components.PagerState as LibPagerState
import kotlinx.coroutines.launch

@Composable
fun PaginationDots(pagerState: PagerState, isWorkspaceDarkText: Boolean) {
    val scope = rememberCoroutineScope()
    val composelibPagerState =
        remember(
            pagerState.currentPage,
            pagerState.currentPageOffsetFraction,
            pagerState.settledPage,
            pagerState.targetPage,
        ) {
            LibPagerState(
                previousPosition = pagerState.settledPage,
                finalPosition = pagerState.targetPage,
                currentPosition = pagerState.currentPage + pagerState.currentPageOffsetFraction,
            )
        }

    val pageIndicatorColor =
        colorResource(
            if (isWorkspaceDarkText) R.color.workspace_page_indicator_color_dark_text
            else R.color.workspace_page_indicator_color_light_text
        )

    HorizontalPagerDotsWithArrows(
        numPages = pagerState.pageCount,
        pagerState = composelibPagerState,
        onPrevClick = {
            scope.launch {
                if (pagerState.currentPage > 0) {
                    pagerState.animateScrollToPage(pagerState.currentPage - 1)
                }
            }
        },
        onNextClick = {
            scope.launch {
                if (pagerState.currentPage < pagerState.pageCount - 1) {
                    pagerState.animateScrollToPage(pagerState.currentPage + 1)
                }
            }
        },
        dotStyle = DotStyle.default().copy(dotColor = pageIndicatorColor),
        arrowColor = pageIndicatorColor,
        showArrows = pagerState.pageCount > 1,
        modifier = Modifier.wrapContentSize().height(ChooseLayoutDimens.paginationDotsHeight),
    )
}

