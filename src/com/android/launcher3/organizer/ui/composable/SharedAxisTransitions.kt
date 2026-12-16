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

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.integerResource
import androidx.compose.ui.unit.IntOffset
import com.google.android.material.R as material
import kotlin.math.roundToInt

private const val FADE_THROUGH_THRESHOLD = 0.35f

/**
 * Holds transitions for horizontal Material Shared Axis navigation.
 *
 * @property enter Animation for the incoming screen during forward navigation.
 * @property exit Animation for the outgoing screen during forward navigation.
 * @property popEnter Animation for the returning screen during back navigation.
 * @property popExit Animation for the dismissed screen during back navigation.
 */
data class SharedAxisTransitions(
    val enter: EnterTransition,
    val exit: ExitTransition,
    val popEnter: EnterTransition,
    val popExit: ExitTransition,
)

/**
 * Remembers Material Shared Axis X transitions configured via theme resource tokens.
 *
 * Pattern behavior:
 * - **Forward**: Slides left (enter from right, exit to left).
 * - **Backward (Pop)**: Slides right (enter from left, exit to right).
 * - **Fade-Through**: Outgoing screen fades out first (35% threshold); incoming screen fades in
 *   after.
 *
 * @see <a href="https://m3.material.io/styles/motion/transitions/transition-patterns">Material 3
 *   Motion Specs</a>
 * @see <a
 *   href="https://github.com/material-components/material-components-android/blob/master/docs/theming/Motion.md#shared-axis">MDC
 *   Guidelines</a>
 */
@Composable
fun rememberSharedAxisXTransitions(): SharedAxisTransitions {
    val slideDistancePx =
        with(LocalDensity.current) {
            dimensionResource(id = material.dimen.mtrl_transition_shared_axis_slide_distance)
                .roundToPx()
        }

    val totalDurationMillis = integerResource(id = material.integer.m3_sys_motion_duration_medium1)

    val fadeOutMillis = (totalDurationMillis * FADE_THROUGH_THRESHOLD).roundToInt()
    val fadeInMillis = totalDurationMillis - fadeOutMillis

    val slideSpec =
        remember(totalDurationMillis) {
            tween<IntOffset>(durationMillis = totalDurationMillis, easing = FastOutSlowInEasing)
        }
    val fadeOutSpec =
        remember(fadeOutMillis) {
            tween<Float>(durationMillis = fadeOutMillis, easing = LinearEasing)
        }
    val fadeInSpec =
        remember(fadeInMillis, fadeOutMillis) {
            tween<Float>(
                durationMillis = fadeInMillis,
                delayMillis = fadeOutMillis,
                easing = LinearEasing,
            )
        }

    return remember(slideDistancePx, slideSpec, fadeInSpec, fadeOutSpec) {
        SharedAxisTransitions(
            enter =
                slideInHorizontally(animationSpec = slideSpec) { slideDistancePx } +
                    fadeIn(animationSpec = fadeInSpec),
            exit =
                slideOutHorizontally(animationSpec = slideSpec) { -slideDistancePx } +
                    fadeOut(animationSpec = fadeOutSpec),
            popEnter =
                slideInHorizontally(animationSpec = slideSpec) { -slideDistancePx } +
                    fadeIn(animationSpec = fadeInSpec),
            popExit =
                slideOutHorizontally(animationSpec = slideSpec) { slideDistancePx } +
                    fadeOut(animationSpec = fadeOutSpec),
        )
    }
}
