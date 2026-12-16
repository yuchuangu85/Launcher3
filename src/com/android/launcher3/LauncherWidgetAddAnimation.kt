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

package com.android.launcher3

import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Utility functions for animating views on Launcher.
 */
object LauncherWidgetAddAnimation {

    // Motion tokens for newly added items: (Expressive theme) fast spatial & effects fast
    const val NEW_WIDGET_SCALE_DAMPING_RATIO = 0.6f
    const val NEW_WIDGET_SCALE_STIFFNESS = 800f
    const val NEW_WIDGET_ALPHA_DAMPING_RATIO = SpringForce.DAMPING_RATIO_NO_BOUNCY // 1.0f
    const val NEW_WIDGET_ALPHA_STIFFNESS = 3800f

    /**
     * Prepares a newly added launcher view for entrance animation by setting initial scale and
     * alpha to 0.
     */
    @JvmStatic
    fun prepareLauncherWidgetAddForAnimation(view: View?) {
        if (view == null) {
            return
        }
        view.scaleX = 0f
        view.scaleY = 0f
        view.alpha = 0f
    }

    /**
     * Animates a newly added launcher view onto the workspace using Material's spring tokens.
     */
    @JvmStatic
    fun animateLauncherWidgetAdded(view: View?) {
        if (view == null) {
            return
        }
        view.scaleX = 0f
        view.scaleY = 0f
        view.alpha = 0f

        val scaleXAnim = SpringAnimation(view, DynamicAnimation.SCALE_X, 1f).apply {
            spring = SpringForce(1f).apply {
                dampingRatio = NEW_WIDGET_SCALE_DAMPING_RATIO
                stiffness = NEW_WIDGET_SCALE_STIFFNESS
            }
            setStartValue(0f)
        }

        val scaleYAnim = SpringAnimation(view, DynamicAnimation.SCALE_Y, 1f).apply {
            spring = SpringForce(1f).apply {
                dampingRatio = NEW_WIDGET_SCALE_DAMPING_RATIO
                stiffness = NEW_WIDGET_SCALE_STIFFNESS
            }
            setStartValue(0f)
        }

        val alphaAnim = SpringAnimation(view, DynamicAnimation.ALPHA, 1f).apply {
            spring = SpringForce(1f).apply {
                dampingRatio = NEW_WIDGET_ALPHA_DAMPING_RATIO
                stiffness = NEW_WIDGET_ALPHA_STIFFNESS
            }
            setStartValue(0f)
        }

        scaleXAnim.start()
        scaleYAnim.start()
        alphaAnim.start()
    }
}
