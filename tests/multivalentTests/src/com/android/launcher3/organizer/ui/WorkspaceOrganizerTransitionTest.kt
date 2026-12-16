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

package com.android.launcher3.organizer.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.GraphicsLayerScope
import com.android.launcher3.organizer.ui.composable.TargetPageDimensions
import com.android.launcher3.organizer.ui.composable.WorkspaceOrganizerDimens
import com.android.launcher3.organizer.ui.composable.carouselToGridTransition
import java.lang.reflect.InvocationHandler
import java.lang.reflect.Proxy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import org.junit.runners.Parameterized.Parameters

@RunWith(Parameterized::class)
class WorkspaceOrganizerTransitionTest(
    private val deviceLabel: String,
    private val containerWidth: Float,
    private val containerHeight: Float,
    private val topPadding: Float,
    private val targetPageDimensions: TargetPageDimensions,
) {

    private val containerSize = Size(containerWidth, containerHeight)

    private fun getTransitionValues(
        index: Int,
        focusedPageIndex: Int,
        progress: Float,
    ): TransitionValues {
        val modifier =
            Modifier.carouselToGridTransition(
                index = index,
                focusedPageIndex = { focusedPageIndex },
                progress = { progress },
                containerSizePx = containerSize,
                topPaddingPx = topPadding,
                targetPageDimensions = targetPageDimensions,
            )

        var block: (GraphicsLayerScope.() -> Unit)? = null
        modifier.foldIn(Unit) { _, element ->
            val className = element.javaClass.name
            if (
                className.contains("GraphicsLayerElement") ||
                    className.contains("BlockGraphicsLayerElement")
            ) {
                val blockField = element.javaClass.getDeclaredField("block")
                blockField.isAccessible = true
                block = blockField.get(element) as (GraphicsLayerScope.() -> Unit)
            }
        }

        if (block == null) {
            throw IllegalStateException("GraphicsLayer block not found in modifier")
        }

        val handler = TestGraphicsLayerScopeHandler()
        val scope =
            Proxy.newProxyInstance(
                GraphicsLayerScope::class.java.classLoader,
                arrayOf(GraphicsLayerScope::class.java),
                handler,
            ) as GraphicsLayerScope
        scope.block()
        return TransitionValues(
            scaleX = handler.scaleX,
            scaleY = handler.scaleY,
            translationX = handler.translationX,
            translationY = handler.translationY,
            alpha = handler.alpha,
        )
    }

    private fun getExpectedTranslationX(index: Int, focusedPageIndex: Int, progress: Float): Float {
        val col = index % 2
        val contentHorizontalPadding = WorkspaceOrganizerDimens.contentHorizontalPadding.value
        val spacing = WorkspaceOrganizerDimens.workspaceOrganizerSpacing.value
        val gridWidth = containerSize.width - contentHorizontalPadding * 2
        val columnWidth = (gridWidth - spacing) / 2
        val slotLeftX = contentHorizontalPadding + col * (columnWidth + spacing)
        val slotCenterX =
            if (col == 1) {
                targetPageDimensions.centerX
            } else {
                targetPageDimensions.centerX - containerSize.width / 2
            }

        val carouselCenterX =
            targetPageDimensions.centerX + (index - focusedPageIndex) * containerSize.width

        val targetCenterX = lerp(carouselCenterX, slotCenterX, progress)
        return targetCenterX - slotCenterX
    }

    private fun getExpectedTranslationY(index: Int, progress: Float): Float {
        val row = index / 2
        val spacing = WorkspaceOrganizerDimens.workspaceOrganizerSpacing.value
        val cardHeight = WorkspaceOrganizerDimens.workspacePageHeight.value
        val slotTopY = topPadding + row * (cardHeight + spacing)
        val slotCenterY = slotTopY + cardHeight / 2

        val carouselCenterY = targetPageDimensions.centerY

        val targetCenterY = lerp(carouselCenterY, slotCenterY, progress)
        return targetCenterY - slotCenterY
    }

    private fun getExpectedScaleX(progress: Float): Float {
        val contentHorizontalPadding = WorkspaceOrganizerDimens.contentHorizontalPadding.value
        val spacing = WorkspaceOrganizerDimens.workspaceOrganizerSpacing.value
        val gridWidth = containerSize.width - contentHorizontalPadding * 2
        val columnWidth = (gridWidth - spacing) / 2
        return lerp(targetPageDimensions.width / columnWidth, 1f, progress)
    }

    private fun getExpectedScaleY(progress: Float): Float {
        val cardHeight = WorkspaceOrganizerDimens.workspacePageHeight.value
        return lerp(targetPageDimensions.height / cardHeight, 1f, progress)
    }

    private fun getExpectedAlpha(index: Int, focusedPageIndex: Int, progress: Float): Float {
        if (index == focusedPageIndex) return 1f
        return progress
    }

    private fun lerp(start: Float, stop: Float, fraction: Float): Float {
        return start + fraction * (stop - start)
    }

    data class TransitionValues(
        val scaleX: Float,
        val scaleY: Float,
        val translationX: Float,
        val translationY: Float,
        val alpha: Float,
    )

    @Test
    fun transitionProgress_verifyIntermediates() {
        val testProgressPoints = floatArrayOf(0f, 0.15f, 0.3f, 0.5f, 0.75f, 1f)

        // Verify for focused page (index = 1, focusedPageIndex = 1)
        for (progress in testProgressPoints) {
            val values = getTransitionValues(index = 1, focusedPageIndex = 1, progress = progress)
            assertEquals(
                "TranslationX mismatch at progress $progress for $deviceLabel",
                getExpectedTranslationX(index = 1, focusedPageIndex = 1, progress = progress),
                values.translationX,
                0.01f,
            )
            assertEquals(
                "TranslationY mismatch at progress $progress for $deviceLabel",
                getExpectedTranslationY(index = 1, progress = progress),
                values.translationY,
                0.01f,
            )
            assertEquals(
                "ScaleX mismatch at progress $progress for $deviceLabel",
                getExpectedScaleX(progress = progress),
                values.scaleX,
                0.01f,
            )
            assertEquals(
                "ScaleY mismatch at progress $progress for $deviceLabel",
                getExpectedScaleY(progress = progress),
                values.scaleY,
                0.01f,
            )
        }

        // Verify for non-focused page (index = 0, focusedPageIndex = 1)
        for (progress in testProgressPoints) {
            val values = getTransitionValues(index = 0, focusedPageIndex = 1, progress = progress)
            assertEquals(
                "TranslationX mismatch at progress $progress for $deviceLabel",
                getExpectedTranslationX(index = 0, focusedPageIndex = 1, progress = progress),
                values.translationX,
                0.01f,
            )
            assertEquals(
                "TranslationY mismatch at progress $progress for $deviceLabel",
                getExpectedTranslationY(index = 0, progress = progress),
                values.translationY,
                0.01f,
            )
            assertEquals(
                "ScaleX mismatch at progress $progress for $deviceLabel",
                getExpectedScaleX(progress = progress),
                values.scaleX,
                0.01f,
            )
            assertEquals(
                "ScaleY mismatch at progress $progress for $deviceLabel",
                getExpectedScaleY(progress = progress),
                values.scaleY,
                0.01f,
            )
        }
    }

    @Test
    fun targetPageDimensions_fallbackDefaultValues_matchesContainerBounds() {
        val fallback =
            TargetPageDimensions(
                width = containerWidth,
                height = containerHeight,
                centerX = containerWidth / 2f,
                centerY = containerHeight / 2f,
            )

        assertEquals("Width mismatch", containerWidth, fallback.width, 0.01f)
        assertEquals("Height mismatch", containerHeight, fallback.height, 0.01f)
        assertEquals("CenterX mismatch", containerWidth / 2f, fallback.centerX, 0.01f)
        assertEquals("CenterY mismatch", containerHeight / 2f, fallback.centerY, 0.01f)
        assertEquals(
            "Aspect ratio mismatch",
            containerWidth / containerHeight,
            fallback.aspectRatio,
            0.01f,
        )
    }

    private inner class TestGraphicsLayerScopeHandler : InvocationHandler {
        var scaleX: Float = 1f
        var scaleY: Float = 1f
        var alpha: Float = 1f
        var translationX: Float = 0f
        var translationY: Float = 0f

        override fun invoke(
            proxy: Any,
            method: java.lang.reflect.Method,
            args: Array<out Any>?,
        ): Any? {
            val name = method.name
            return when {
                name == "getScaleX" -> scaleX
                name == "setScaleX" -> {
                    scaleX = args!![0] as Float
                    Unit
                }
                name == "getScaleY" -> scaleY
                name == "setScaleY" -> {
                    scaleY = args!![0] as Float
                    Unit
                }
                name == "getAlpha" -> alpha
                name == "setAlpha" -> {
                    alpha = args!![0] as Float
                    Unit
                }
                name == "getTranslationX" -> translationX
                name == "setTranslationX" -> {
                    translationX = args!![0] as Float
                    Unit
                }
                name == "getTranslationY" -> translationY
                name == "setTranslationY" -> {
                    translationY = args!![0] as Float
                    Unit
                }
                name == "getDensity" -> 1f
                name == "getFontScale" -> 1f
                name.startsWith("getSize") -> {
                    val contentHorizontalPadding =
                        WorkspaceOrganizerDimens.contentHorizontalPadding.value
                    val spacing = WorkspaceOrganizerDimens.workspaceOrganizerSpacing.value
                    val gridWidth = containerSize.width - contentHorizontalPadding * 2
                    val columnWidth = (gridWidth - spacing) / 2
                    val cardHeight = WorkspaceOrganizerDimens.workspacePageHeight.value
                    Size(columnWidth, cardHeight).packedValue
                }
                else -> {
                    val returnType = method.returnType
                    if (returnType == Float::class.javaPrimitiveType) 0f
                    else if (returnType == Boolean::class.javaPrimitiveType) false else null
                }
            }
        }
    }

    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun data(): Collection<Array<Any>> {
            return listOf(
                // 1. Phone Portrait
                arrayOf(
                    "Phone Portrait",
                    1080f,
                    2400f,
                    120f,
                    TargetPageDimensions(
                        width = 460f,
                        height = 920f,
                        centerX = 792f,
                        centerY = 1200f,
                    ),
                ),
                // 2. Phone Landscape
                arrayOf(
                    "Phone Landscape",
                    2400f,
                    1080f,
                    60f,
                    TargetPageDimensions(
                        width = 920f,
                        height = 460f,
                        centerX = 1782f,
                        centerY = 540f,
                    ),
                ),
                // 3. Tablet Portrait
                arrayOf(
                    "Tablet Portrait",
                    1600f,
                    2560f,
                    100f,
                    TargetPageDimensions(
                        width = 680f,
                        height = 1360f,
                        centerX = 1182f,
                        centerY = 1280f,
                    ),
                ),
            )
        }
    }
}
