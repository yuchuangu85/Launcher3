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

package com.android.launcher3.allapps.edu.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.unit.dp
import com.android.launcher3.R

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ShapedBackgroundWithGestureTrace(
    modifier: Modifier = Modifier,
    backgroundShapeRotation: Float,
    backgroundShapeAlpha: Float,
    backgroundShapeScale: Float,
    touchAlpha: Float,
    touchTranslationY: Float,
    traceAlpha: Float,
) {
    val surfaceColor = colorResource(R.color.materialColorSurfaceContainer)
    val accentColor = colorResource(R.color.materialColorOnPrimaryContainer)

    val traceWidthDp = ShapedBackgroundDimens.GestureTraceWidth
    val traceHeightDp = ShapedBackgroundDimens.GestureTraceHeight
    val traceOffsetDp = ShapedBackgroundDimens.GestureTraceOffset
    val touchMarginDp = ShapedBackgroundDimens.GestureTouchMargin

    Box(
        modifier =
            modifier
                .requiredSize(ShapedBackgroundDimens.Size)
                .graphicsLayer {
                    rotationZ = backgroundShapeRotation
                    alpha = backgroundShapeAlpha
                    scaleX = backgroundShapeScale
                    scaleY = backgroundShapeScale
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .background(surfaceColor, MaterialShapes.Cookie12Sided.toShape())
                .drawWithCache {
                    val tw = traceWidthDp.toPx()
                    val th = traceHeightDp.toPx()
                    val to = traceOffsetDp.toPx()
                    val tm = touchMarginDp.toPx()
                    val touchSize = tw - (tm * 2)

                    val path = Path()

                    onDrawWithContent {
                        drawContent()

                        if (size.width <= 0f) return@onDrawWithContent

                        val startY = size.height - touchSize - tm - to
                        val targetY = size.height - th + tm - to
                        val currentY = startY + (targetY - startY) * touchTranslationY

                        if (traceAlpha > 0f) {
                            drawGestureTrace(
                                path = path,
                                traceWidth = tw,
                                traceHeight = th,
                                bottomOffset = to,
                                currentClipTop = currentY - tm,
                                alpha = traceAlpha,
                                color = accentColor,
                            )
                        }

                        if (touchAlpha > 0f) {
                            drawTouchPoint(
                                touchSize = touchSize,
                                currentY = currentY,
                                alpha = touchAlpha,
                                color = accentColor,
                            )
                        }
                    }
                }
    )
}

private fun DrawScope.drawGestureTrace(
    path: Path,
    traceWidth: Float,
    traceHeight: Float,
    bottomOffset: Float,
    currentClipTop: Float,
    alpha: Float,
    color: Color,
) {
    val tLeft = (size.width - traceWidth) / 2f
    val tBottom = size.height - bottomOffset
    val tTop = tBottom - traceHeight

    path.reset()
    path.addRoundRect(
        RoundRect(
            rect = Rect(tLeft, currentClipTop, tLeft + traceWidth, tBottom + 100f),
            cornerRadius = CornerRadius(traceWidth / 2),
        )
    )

    clipPath(path) {
        drawRect(
            brush =
                Brush.verticalGradient(
                    colors = listOf(color.copy(alpha = 0.7f * alpha), color.copy(alpha = 0f)),
                    startY = tTop,
                    endY = tBottom,
                ),
            topLeft = Offset(tLeft, tTop),
            size = Size(traceWidth, traceHeight),
            blendMode = BlendMode.SrcAtop,
        )
    }
}

private fun DrawScope.drawTouchPoint(
    touchSize: Float,
    currentY: Float,
    alpha: Float,
    color: Color,
) {
    val radius = touchSize / 2f

    drawCircle(
        color = color.copy(alpha = alpha),
        radius = radius,
        center = Offset(size.width / 2f, currentY + radius),
    )
}

internal object ShapedBackgroundDimens {
    val Size = 400.dp
    val GestureTraceHeight = 142.dp
    val GestureTraceWidth = 72.dp
    val GestureTraceOffset = 6.dp
    val GestureTouchMargin = 9.dp
}
