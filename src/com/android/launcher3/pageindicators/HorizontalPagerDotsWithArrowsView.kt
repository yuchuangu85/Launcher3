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

import android.content.Context
import android.util.AttributeSet
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.composelib.components.Direction
import com.android.launcher3.composelib.components.DotStyle
import com.android.launcher3.composelib.components.HorizontalPagerDotsWithArrows
import com.android.launcher3.composelib.components.PageIndicatorArrowClickListener
import com.android.launcher3.composelib.components.PagerState
import com.android.launcher3.util.Themes

/**
 * A Jetpack Compose View that implements [PageIndicator] and includes pagination arrows. This class
 * mirrors [HorizontalPagerDotsView] but adds arrow support.
 */
class HorizontalPagerDotsWithArrowsView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    HorizontalPagerDotsView(context, attrs, defStyleAttr) {

    private var arrowClickListener: PageIndicatorArrowClickListener? = null
    private var arrowBgColor by
        mutableStateOf(Color(Themes.getAttrColor(context, R.attr.pageIndicatorArrowBgColor)))

    // Tracks the offset of the dots section within the Row to correctly align the outline.
    private var dotsOffset by mutableStateOf(Offset.Zero)

    override fun setArrowClickListener(listener: PageIndicatorArrowClickListener?) {
        this.arrowClickListener = listener
    }

    @Composable
    override fun DrawContent(
        numPages: Int,
        pagerState: PagerState,
        paintColor: Color,
        alpha: Float,
        entryFactors: List<Float>?,
        showArrowsByDefault: Boolean,
    ) {
        val showArrows =
            numPages > 1 &&
                (showArrowsByDefault || Utilities.shouldEnableMouseInteractionChanges(context))

        HorizontalPagerDotsWithArrows(
            numPages = numPages,
            pagerState = pagerState,
            onPrevClick = { arrowClickListener?.onArrowClick(Direction.START) },
            onNextClick = { arrowClickListener?.onArrowClick(Direction.END) },
            dotStyle = DotStyle.default().copy(dotColor = paintColor),
            arrowColor = paintColor,
            alpha = alpha,
            getScalingFactor = entryFactors?.let { { i -> it[i] } },
            onActiveDotBoundsChanged = { rect: Rect ->
                updateActiveDotBounds(rect.translate(dotsOffset))
            },
            arrowBgColor = arrowBgColor,
            showArrows = showArrows,
            dotsModifier =
                Modifier.onGloballyPositioned { coordinates ->
                    dotsOffset = coordinates.positionInParent()
                },
            modifier = Modifier,
        )
    }
}
