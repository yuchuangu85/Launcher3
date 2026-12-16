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
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import com.android.launcher3.Flags
import com.android.launcher3.R
import com.android.launcher3.composelib.components.DotStyle
import com.android.launcher3.composelib.components.HorizontalPagerDotsCompose
import com.android.launcher3.composelib.components.PageIndicatorDotsMath
import com.android.launcher3.composelib.components.PagerState
import com.android.launcher3.config.FeatureFlags.FOLDABLE_SINGLE_PAGE
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Themes
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

open class HorizontalPagerDotsView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    AbstractComposeView(context, attrs, defStyleAttr), PageIndicator {

    private var numPages by mutableIntStateOf(0)
    private var targetPosition by mutableFloatStateOf(0f)
    private var isAnimating by mutableStateOf(false)
    private var pagerState by mutableStateOf(PagerState())
    private var activePage by mutableIntStateOf(0)
    private var isTwoPanels by mutableStateOf(false)
    private var paintColor by
        mutableStateOf(Color(Themes.getAttrColor(context, R.attr.pageIndicatorDotColor)))

    private var activeDotBounds by mutableStateOf(Rect.Zero)

    // Auto-hide support
    private var mShouldAutoHide by mutableStateOf(false)
    private var targetAlpha by mutableFloatStateOf(1f)
    private val hideHandler = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { runOnMainThread { targetAlpha = 0f } }

    // Entry animation support
    private var isEntryAnimationPrepared by mutableStateOf(false)
    private var isEntryAnimationRunning by mutableStateOf(false)

    /**
     * Whether arrows should be shown regardless of mouse interaction settings. This is useful for
     * folders where arrows are always visible when there are multiple pages.
     */
    var showArrowsByDefault by mutableStateOf(false)

    init {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        outlineProvider =
            object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    if (activeDotBounds != Rect.Zero) {
                        val dotRadius =
                            context.resources.getDimension(R.dimen.page_indicator_dot_size) / 2f
                        outline.setRoundRect(
                            activeDotBounds.left.toInt(),
                            activeDotBounds.top.toInt(),
                            activeDotBounds.right.toInt(),
                            activeDotBounds.bottom.toInt(),
                            dotRadius,
                        )
                    }
                }
            }
    }

    private fun runOnMainThread(runnable: Runnable) {
        MAIN_EXECUTOR.execute(runnable)
    }

    override fun setScroll(currentScroll: Int, totalScroll: Int) {
        runOnMainThread {
            if (numPages <= 1) return@runOnMainThread

            if (mShouldAutoHide) {
                showPagination()
            }

            val scrollPerPage = if (totalScroll == 0) 0f else totalScroll.toFloat() / (numPages - 1)
            val position = if (scrollPerPage == 0f) 0f else currentScroll / scrollPerPage

            if (!isAnimating) {
                var prevPos = pagerState.previousPosition
                if (abs(prevPos - position) > 1) {
                    prevPos = position.roundToInt()
                }
                val finalPos = prevPos + (if (position > prevPos) 1 else -1)
                pagerState =
                    PagerState(
                        previousPosition = prevPos,
                        finalPosition = finalPos,
                        currentPosition = position,
                    )
                targetPosition = position
            }
            invalidate()

            if (mShouldAutoHide && currentScroll == 0) {
                hideAfterDelay()
            }
        }
    }

    private fun showPagination() {
        hideHandler.removeCallbacks(hideRunnable)
        targetAlpha = 1f
    }

    private fun hideAfterDelay() {
        hideHandler.removeCallbacks(hideRunnable)
        hideHandler.postDelayed(hideRunnable, ViewConfiguration.getScrollDefaultDelay().toLong())
    }

    override fun setActiveMarker(activePage: Int) {
        runOnMainThread {
            var adjustedActivePage = activePage
            if (isTwoPanels && !FOLDABLE_SINGLE_PAGE.get()) {
                adjustedActivePage = activePage / 2
            }

            if (this.activePage != adjustedActivePage) {
                val prevPage = this.activePage
                this.activePage = adjustedActivePage
                pagerState =
                    PagerState(
                        previousPosition = prevPage,
                        finalPosition = adjustedActivePage,
                        currentPosition = pagerState.currentPosition,
                    )
                this.targetPosition = adjustedActivePage.toFloat()
                this.isAnimating = true
            }
        }
    }

    override fun setPauseScroll(pause: Boolean, isTwoPanels: Boolean) {
        runOnMainThread { this.isTwoPanels = isTwoPanels }
    }

    override fun setMarkersCount(numMarkers: Int) {
        runOnMainThread {
            if (this.numPages != numMarkers) {
                this.numPages = numMarkers
                requestLayout()
            }
        }
    }

    override fun setPaintColor(color: Int) {
        runOnMainThread { paintColor = Color(color) }
    }

    override fun setShouldAutoHide(shouldAutoHide: Boolean) {
        runOnMainThread {
            this.mShouldAutoHide = shouldAutoHide
            if (shouldAutoHide && targetPosition == 0f) {
                hideAfterDelay()
            } else {
                showPagination()
            }
        }
    }

    override fun prepareEntryAnimation() {
        runOnMainThread {
            isEntryAnimationPrepared = true
            isEntryAnimationRunning = false
            invalidate()
        }
    }

    override fun playEntryAnimation() {
        runOnMainThread {
            isEntryAnimationRunning = true
            invalidate()
        }
    }

    override fun stopAllAnimations() {
        runOnMainThread {
            isAnimating = false
            isEntryAnimationPrepared = false
            isEntryAnimationRunning = false
            targetPosition = activePage.toFloat()
            pagerState =
                PagerState(
                    previousPosition = activePage,
                    finalPosition = activePage,
                    currentPosition = activePage.toFloat(),
                )
        }
    }

    @Composable
    override fun Content() {
        val currentPositionAnimatable = remember { Animatable(targetPosition) }

        LaunchedEffect(targetPosition, isAnimating) {
            if (isAnimating) {
                currentPositionAnimatable.animateTo(
                    targetPosition,
                    animationSpec =
                        spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessLow,
                        ),
                )
                isAnimating = false
            } else {
                currentPositionAnimatable.snapTo(targetPosition)
            }
        }

        val alpha = remember { Animatable(targetAlpha) }
        LaunchedEffect(targetAlpha) {
            if (targetAlpha > alpha.value) {
                alpha.animateTo(targetAlpha, tween(83))
            } else if (targetAlpha < alpha.value) {
                alpha.animateTo(targetAlpha, tween(167))
            } else {
                alpha.snapTo(targetAlpha)
            }
        }

        val entryFactors = remember(numPages) { List(numPages) { Animatable(0f) } }

        LaunchedEffect(isEntryAnimationPrepared, isEntryAnimationRunning) {
            if (isEntryAnimationPrepared) {
                if (isEntryAnimationRunning) {
                    entryFactors.forEachIndexed { i, animatable ->
                        launch {
                            delay(
                                PageIndicatorDotsMath.ENTER_ANIMATION_START_DELAY.toLong() +
                                    PageIndicatorDotsMath.ENTER_ANIMATION_STAGGERED_DELAY.toLong() *
                                        i
                            )
                            animatable.animateTo(
                                1f,
                                animationSpec =
                                    tween(
                                        durationMillis =
                                            PageIndicatorDotsMath.ENTER_ANIMATION_DURATION,
                                        easing = { fraction ->
                                            OvershootInterpolator(
                                                    PageIndicatorDotsMath
                                                        .ENTER_ANIMATION_OVERSHOOT_TENSION
                                                )
                                                .getInterpolation(fraction)
                                        },
                                    ),
                            )
                        }
                    }
                } else {
                    entryFactors.forEach { it.snapTo(0f) }
                }
            } else {
                entryFactors.forEach { it.snapTo(1f) }
            }
        }

        DrawContent(
            numPages = numPages,
            pagerState = pagerState.copy(currentPosition = currentPositionAnimatable.value),
            paintColor = paintColor,
            alpha = alpha.value,
            entryFactors = if (isEntryAnimationPrepared) entryFactors.map { it.value } else null,
            showArrowsByDefault = showArrowsByDefault,
        )
    }

    @Composable
    protected open fun DrawContent(
        numPages: Int,
        pagerState: PagerState,
        paintColor: Color,
        alpha: Float,
        entryFactors: List<Float>?,
        showArrowsByDefault: Boolean,
    ) {
        HorizontalPagerDotsCompose(
            numPages = numPages,
            pagerState = pagerState,
            dotStyle = DotStyle.default().copy(dotColor = paintColor),
            getScalingFactor = entryFactors?.let { { i -> it[i] } },
            alpha = alpha,
            onActiveDotBoundsChanged = { updateActiveDotBounds(it) },
            modifier = Modifier,
        )
    }

    protected fun updateActiveDotBounds(bounds: Rect) {
        activeDotBounds = bounds
        invalidateOutline()
    }

    companion object {
        /**
         * Replaces the [oldView] with a [HorizontalPagerDotsView] if the feature flag is enabled.
         *
         * @return the new [HorizontalPagerDotsView] if replaced, otherwise the [oldView].
         */
        @JvmStatic
        @JvmOverloads
        fun replaceWithComposeIfNeeded(oldView: View, forceArrows: Boolean = false): PageIndicator {
            val pageIndicator =
                oldView as? PageIndicator
                    ?: object : PageIndicator {
                        override fun setScroll(currentScroll: Int, totalScroll: Int) {}

                        override fun setActiveMarker(activePage: Int) {}

                        override fun setMarkersCount(numMarkers: Int) {}

                        override fun setVisibility(visibility: Int) {
                            oldView.visibility = visibility
                        }

                        override fun getVisibility(): Int = oldView.visibility
                    }

            if (!Flags.enableComposePageIndicator()) {
                return pageIndicator
            }

            if (oldView is HorizontalPagerDotsWithArrowsView) {
                if (forceArrows) {
                    oldView.showArrowsByDefault = true
                }
                return oldView
            }

            if (oldView is HorizontalPagerDotsView && !forceArrows) {
                return oldView
            }

            val parent = oldView.parent as? ViewGroup ?: return pageIndicator
            val context = oldView.context
            val index = parent.indexOfChild(oldView)

            val shouldShowArrows = forceArrows
            val composeView =
                if (shouldShowArrows || oldView is PageIndicatorDotsWithArrows) {
                    HorizontalPagerDotsWithArrowsView(context).apply {
                        if (shouldShowArrows) {
                            showArrowsByDefault = true
                        }
                    }
                } else {
                    HorizontalPagerDotsView(context)
                }
            composeView.id = oldView.id
            composeView.layoutParams = oldView.layoutParams
            composeView.elevation = oldView.elevation
            composeView.translationZ = oldView.translationZ
            composeView.visibility = oldView.visibility
            composeView.alpha = oldView.alpha

            parent.removeViewAt(index)
            parent.addView(composeView, index)
            return composeView
        }
    }
}
