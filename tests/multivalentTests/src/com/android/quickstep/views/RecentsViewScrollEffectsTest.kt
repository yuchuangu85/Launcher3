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

package com.android.quickstep.views

import android.content.Context
import android.os.SystemClock
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.Flags.FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD
import com.android.quickstep.views.RecentsViewScrollEffects.Companion.TASK_VIEW_MAX_SCALE
import com.android.quickstep.views.RecentsViewScrollEffects.Companion.TASK_VIEW_MIN_SCALE
import com.google.common.truth.Truth.assertThat
import kotlin.math.abs
import kotlin.test.Ignore
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.verify
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RecentsViewScrollEffectsTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val recentsView =
        mock<RecentsView<*, *>> {
            on { context } doReturn context
            on { taskWidth } doReturn TASK_WIDTH
            on { pageSpacing } doReturn PAGE_SPACING
        }
    private val mockUtils = mock<RecentsViewUtils>()
    private val scrollEffects = RecentsViewScrollEffects(recentsView)

    @Before
    fun setUp() {
        recentsView.mUtils = mockUtils
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_taskAtCenter_setsMaxScale() {
        val taskView = mock<TaskView>()
        val index = 0
        whenever(recentsView.getDisplacementFromScreenCenter(index)).thenReturn(0)

        scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))

        verify(taskView).curveScale = TASK_VIEW_MAX_SCALE
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_taskAtMaxDisplacement_setsMinScale() {
        val taskView = mock<TaskView>()
        val index = 0
        whenever(recentsView.getDisplacementFromScreenCenter(index))
            .thenReturn(SINGLE_PAGE_DISPLACEMENT)

        scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))

        verify(taskView).curveScale = TASK_VIEW_MIN_SCALE
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_taskAtInterpolatedDisplacement_setsInterpolatedScale() {
        val taskView = mock<TaskView>()
        val index = 0
        val displacement = (0.8 * SINGLE_PAGE_DISPLACEMENT).toInt()
        whenever(recentsView.getDisplacementFromScreenCenter(index)).thenReturn(displacement)

        scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))

        val scaleCaptor = argumentCaptor<Float>()
        verify(taskView).curveScale = scaleCaptor.capture()
        assertThat(scaleCaptor.firstValue).isGreaterThan(TASK_VIEW_MIN_SCALE)
        assertThat(scaleCaptor.firstValue).isLessThan(TASK_VIEW_MAX_SCALE)
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_isFlingingFastAndHandlingTouch_doesNotAnimate_zoomFactorRemainsZero() {
        val (_, taskView) = applyCurveScaleWhileFlingingFast(isHandlingTouch = true)

        assertThat(scrollEffects.pageZoomFactor).isEqualTo(0f)
        verify(taskView).curveScale = TASK_VIEW_MAX_SCALE
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_isFlingingFastAndNotHandlingTouch_animatesToZoomFactorOne() {
        val (_, taskView) = applyCurveScaleWhileFlingingFast(isHandlingTouch = false)

        waitForAnimationToSettle(1f)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isEqualTo(1f)
            val scaleCaptor = argumentCaptor<Float>()
            verify(taskView, atLeastOnce()).curveScale = scaleCaptor.capture()
            assertThat(scaleCaptor.lastValue).isEqualTo(TASK_VIEW_MIN_SCALE)
        }
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_settlingFromFlingFast_animatesToZoomFactorZero() {
        var isFlingingFast = true
        val (index, taskView) =
            applyCurveScaleWhileFlingingFast(
                isHandlingTouch = false,
                isFlingingFast = { isFlingingFast },
            )
        waitForAnimationToSettle(1f)

        isFlingingFast = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            scrollEffects.isFlingingFastToShrinkTaskView = isFlingingFast
            scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))
        }
        waitForAnimationToSettle(0f)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isEqualTo(0f)
            val scaleCaptor = argumentCaptor<Float>()
            verify(taskView, atLeastOnce()).curveScale = scaleCaptor.capture()
            assertThat(scaleCaptor.lastValue).isEqualTo(TASK_VIEW_MAX_SCALE)
        }
    }

    // TODO (b/544680216) Fix this flaky test
    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    @Ignore("Flaky under CPU load as relies on hardcoded sleep")
    fun applyCurveScale_isFlingingFastAndTouchStarts_cancelsAnimation() {
        val (index, taskView) = applyCurveScaleWhileFlingingFast(isHandlingTouch = false)

        // Wait a small amount of time so the animation starts and progress changes, but has not
        // settled yet
        SystemClock.sleep(50)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val intermediateZoom = scrollEffects.pageZoomFactor
            assertThat(intermediateZoom).isGreaterThan(0f)
            assertThat(intermediateZoom).isLessThan(1f)

            // Touch starts, so isHandlingTouch becomes true
            whenever(recentsView.isHandlingTouch).thenReturn(true)
            scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))
        }

        // Wait long enough that it would normally settle (e.g. 500ms)
        SystemClock.sleep(500)

        // Verify that the animation stopped and did not reach 1f
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isLessThan(1f)
        }
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_isFlingingFastAndTouchReleased_animatesToZoomFactorOne() {
        val (index, taskView) = applyCurveScaleWhileFlingingFast(isHandlingTouch = true)

        // Wait and verify zoom factor remains 0f
        SystemClock.sleep(100)
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isEqualTo(0f)

            // Touch is released, it should start animating
            whenever(recentsView.isHandlingTouch).thenReturn(false)
            scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))
        }

        waitForAnimationToSettle(1f)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isEqualTo(1f)
        }
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun applyCurveScale_settlingFromFlingFastAndTouchStarts_doesNotAnimateToZero() {
        var isFlingingFast = true
        val (index, taskView) =
            applyCurveScaleWhileFlingingFast(
                isHandlingTouch = false,
                isFlingingFast = { isFlingingFast },
            )
        waitForAnimationToSettle(1f)

        // Fling stops, but touch begins
        isFlingingFast = false
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            scrollEffects.isFlingingFastToShrinkTaskView = isFlingingFast
            whenever(recentsView.isHandlingTouch).thenReturn(true)
            scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))
        }

        // Wait to make sure it does NOT animate to 0f
        SystemClock.sleep(200)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            assertThat(scrollEffects.pageZoomFactor).isEqualTo(1f)
        }
    }

    /**
     * Sets up a mock [TaskView] at index 0 centered on the screen while flinging fast with touch
     * state specified by [isHandlingTouch] and fling state specified by [isFlingingFast], and
     * applies the curve scale.
     */
    private fun applyCurveScaleWhileFlingingFast(
        isHandlingTouch: Boolean = true,
        isFlingingFast: () -> Boolean = { true },
    ): Pair<Int, TaskView> {
        val taskView = mock<TaskView>()
        val index = 0
        whenever(recentsView.getDisplacementFromScreenCenter(index)).thenReturn(0)
        scrollEffects.isFlingingFastToShrinkTaskView = isFlingingFast()
        whenever(recentsView.isHandlingTouch).thenReturn(isHandlingTouch)
        whenever(recentsView.visibleTaskViewsWithIndex).thenReturn(sequenceOf(index to taskView))

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            scrollEffects.applyCurveScaleToTaskViews(sequenceOf(index to taskView))
        }
        return index to taskView
    }

    private fun waitForAnimationToSettle(targetZoomFactor: Float) {
        val startTime = System.currentTimeMillis()
        while (abs(scrollEffects.pageZoomFactor - targetZoomFactor) > 0.001f) {
            if (System.currentTimeMillis() - startTime > 2000) {
                throw AssertionError(
                    "Animation did not settle at $targetZoomFactor in 2 seconds. Current zoom: ${scrollEffects.pageZoomFactor}"
                )
            }
            SystemClock.sleep(16)
        }
    }

    companion object {
        private const val TASK_WIDTH = 800
        private const val PAGE_SPACING = 40
        private const val SINGLE_PAGE_DISPLACEMENT = TASK_WIDTH + PAGE_SPACING
    }
}
