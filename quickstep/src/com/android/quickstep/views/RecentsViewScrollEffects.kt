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

import android.view.animation.PathInterpolator
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.FloatPropertyCompat
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.android.app.animation.Interpolators.LINEAR
import com.android.launcher3.Utilities.mapToRange
import com.android.launcher3.util.KFloatProperty
import kotlin.math.abs

/**
 * Helper class for managing scrolling effects (scaling and translation) on [TaskView]s in
 * [RecentsView].
 */
class RecentsViewScrollEffects(private val recentsView: RecentsView<*, *>) {

    var isFlingingFastToShrinkTaskView = false

    /**
     * It goes from 0 to 1 when transitioning from normal scroll to fast fling, and from 1 to 0 when
     * settling from a fast fling.
     */
    var pageZoomFactor = 0f
        private set(value) {
            field = value
            applyCurveScaleToTaskViewsInternal(recentsView.visibleTaskViewsWithIndex)
        }

    private var zoomSpringAnimation: SpringAnimation? = null

    private fun animateZoomFactorTo(targetZoomFactor: Float) {
        if (pageZoomFactor == targetZoomFactor) {
            cancelZoomAnimation()
            return
        }
        var anim = zoomSpringAnimation
        if (anim?.isRunning == true && anim.spring.finalPosition == targetZoomFactor) {
            return
        }
        if (anim == null) {
            anim =
                SpringAnimation(
                        this,
                        FloatPropertyCompat.createFloatPropertyCompat(PAGE_ZOOM_FACTOR),
                    )
                    .apply {
                        minimumVisibleChange = DynamicAnimation.MIN_VISIBLE_CHANGE_SCALE
                        spring =
                            SpringForce().apply {
                                dampingRatio = TASK_VIEW_SCALE_ANIMATION_DAMPING_RATIO
                                stiffness = TASK_VIEW_SCALE_ANIMATION_STIFFNESS
                            }
                    }
            zoomSpringAnimation = anim
        }

        anim.spring.finalPosition = targetZoomFactor
        if (!anim.isRunning) {
            anim.start()
        }
    }

    private fun cancelZoomAnimation() {
        zoomSpringAnimation?.cancel()
    }

    /**
     * Calculates and applies curve scale to the visible [TaskView]s based on their normalized
     * distance from the screen center.
     */
    fun applyCurveScaleToTaskViews(tasksInRange: Sequence<Pair<Int, TaskView>>) {
        val targetZoomFactor = if (isFlingingFastToShrinkTaskView) 1f else 0f
        with(recentsView) {
            if (isHandlingTouch) {
                cancelZoomAnimation()
            } else {
                animateZoomFactorTo(targetZoomFactor)
            }

            applyCurveScaleToTaskViewsInternal(tasksInRange)
        }
    }

    /**
     * Applies the curve scale to the specified task views based on their distance from the screen
     * center and the current [pageZoomFactor].
     *
     * When [pageZoomFactor] is 1f (e.g., when shrunk due to flinging), all task views are scaled
     * down to [TASK_VIEW_MIN_SCALE]. When [pageZoomFactor] is 0f, the scale is determined purely by
     * the task view's distance from the center of the screen.
     *
     * This is called both during active scrolling and while animating [pageZoomFactor] to its
     * target value.
     */
    private fun applyCurveScaleToTaskViewsInternal(tasksInRange: Sequence<Pair<Int, TaskView>>) {
        with(recentsView) {
            val minScaleDisplacement = (taskWidth + pageSpacing).toFloat()
            tasksInRange.forEach { (index, taskView) ->
                val distanceFromCenter = abs(getDisplacementFromScreenCenter(index)).toFloat()
                val boundedDistanceFromCenter =
                    distanceFromCenter.coerceAtMost(minScaleDisplacement)
                val targetScale =
                    mapToRange(
                        boundedDistanceFromCenter,
                        0f,
                        minScaleDisplacement,
                        TASK_VIEW_MAX_SCALE,
                        TASK_VIEW_MIN_SCALE,
                        TASK_VIEW_SCALE_INTERPOLATOR,
                    )
                val taskViewCurveScale =
                    mapToRange(pageZoomFactor, 0f, 1f, targetScale, TASK_VIEW_MIN_SCALE, LINEAR)
                taskView.curveScale = taskViewCurveScale
            }
        }
    }

    companion object {
        @JvmField val PAGE_ZOOM_FACTOR = KFloatProperty(RecentsViewScrollEffects::pageZoomFactor)

        val TASK_VIEW_SCALE_INTERPOLATOR = PathInterpolator(0.45f, 0.20f, 0.80f, 0.55f)

        const val TASK_VIEW_MIN_SCALE = 0.85f
        const val TASK_VIEW_MAX_SCALE = 1.0f

        private const val TASK_VIEW_SCALE_ANIMATION_DAMPING_RATIO = 1f
        private const val TASK_VIEW_SCALE_ANIMATION_STIFFNESS = 300f
    }
}
