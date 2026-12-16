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

package com.android.launcher3.widget.util

import android.animation.Animator
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.PropertyValuesHolder
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import com.android.app.animation.Interpolators
import com.android.launcher3.anim.AnimatorListeners.forEndCallback

object WidgetAnimations {

    /**
     * Animates the transition from the old widget state (captured as a snapshot) to the new widget
     * layout.
     *
     * @param hostView the host container view (e.g. LauncherAppWidgetHostView)
     * @param newView the new view being bound
     * @param snapshot a snapshot of the previous layout/state
     * @param onComplete callback executed when the animation finishes
     * @return the Animator set representing the transition animation
     */
    @JvmStatic
    fun animateCrossFadeToNewWidget(
        hostView: ViewGroup,
        newView: View,
        snapshot: Drawable,
        onComplete: Runnable?,
    ): Animator {
        if (snapshot.bounds.isEmpty) {
            snapshot.setBounds(0, 0, hostView.width, hostView.height)
        }
        snapshot.alpha = 255
        hostView.getOverlay().add(snapshot)

        val initialScaleDuringRevealAnim = 0.8f
        newView.setAlpha(0f)
        newView.scaleX = initialScaleDuringRevealAnim
        newView.scaleY = initialScaleDuringRevealAnim

        // 1. Fade out the snapshot of the old layout
        val fadeOut = ObjectAnimator.ofInt(snapshot, "alpha", 255, 0)
        fadeOut.setDuration(200)
        fadeOut.interpolator = Interpolators.STANDARD_ACCELERATE
        fadeOut.addUpdateListener { _ -> hostView.invalidate() }
        fadeOut.addListener(forEndCallback(Runnable { hostView.getOverlay().remove(snapshot) }))

        // 2. Fade in and scale up the new view
        val alphaIn = ObjectAnimator.ofFloat(newView, View.ALPHA, 0f, 1f)
        alphaIn!!.setDuration(200)
        val scaleX = PropertyValuesHolder.ofFloat(View.SCALE_X, initialScaleDuringRevealAnim, 1f)
        val scaleY = PropertyValuesHolder.ofFloat(View.SCALE_Y, initialScaleDuringRevealAnim, 1f)
        val scaleIn = ObjectAnimator.ofPropertyValuesHolder(newView, scaleX, scaleY)
        scaleIn.setDuration(300)

        val widgetInSet = AnimatorSet()
        widgetInSet.playTogether(alphaIn, scaleIn)
        widgetInSet.interpolator = Interpolators.STANDARD_DECELERATE

        val animSet = AnimatorSet()
        animSet.playSequentially(fadeOut, widgetInSet)
        onComplete?.let { animSet.addListener(forEndCallback(it)) }
        animSet.start()
        return animSet
    }
}
