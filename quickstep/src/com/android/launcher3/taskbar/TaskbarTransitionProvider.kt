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

package com.android.launcher3.taskbar

import android.animation.Animator
import android.animation.Animator.AnimatorListener
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.transition.ChangeBounds
import android.transition.Transition
import android.transition.TransitionSet
import android.transition.TransitionValues
import android.transition.Visibility
import android.util.FloatProperty
import android.view.View
import android.view.View.ALPHA
import android.view.ViewGroup
import com.android.app.animation.Interpolators
import com.android.app.animation.Interpolators.EMPHASIZED
import com.android.app.animation.Interpolators.LINEAR
import com.android.internal.jank.Cuj
import com.android.launcher3.LauncherAnimUtils.getScaleProperty
import com.android.launcher3.Reorderable
import com.android.launcher3.util.MultiPropertyFactory
import com.android.launcher3.util.MultiTranslateDelegate.INDEX_TASKBAR_PINNING_ANIM
import com.android.systemui.shared.system.InteractionJankMonitorWrapper

/**
 * Provides a [Transition] for Taskbar to animate view additions, removals, and changes.
 *
 * We use `TransitionManager` for animating Taskbar changes, because a single [Transition] can
 * handle nested views. When applied to `TaskbarView`, its icons, its group containers and group
 * containers' icons will transition.
 */
class TaskbarTransitionProvider {

    /** The [Transition] for Taskbar containers and icons. */
    val transition: Transition by
        lazy(LazyThreadSafetyMode.NONE) {
            TransitionSet().apply {
                addTransition(
                    ChangeBounds().apply {
                        interpolator = EMPHASIZED
                        duration = TRANSITION_DEFAULT_DURATION
                    }
                )
                addTransition(
                    PinningTranslationXTransition().apply {
                        interpolator = EMPHASIZED
                        duration = TRANSITION_DEFAULT_DURATION
                    }
                )
                addTransition(
                    TaskbarIconVisibilityTransition().apply {
                        duration = TRANSITION_DEFAULT_DURATION
                    }
                )
            }
        }

    /** [Transition] that only handles positioning of Taskbar elements. */
    val positionTransition: Transition by
        lazy(LazyThreadSafetyMode.NONE) {
            TransitionSet().apply {
                addTransition(
                    ChangeBounds().apply {
                        interpolator = EMPHASIZED
                        duration = TRANSITION_DEFAULT_DURATION
                    }
                )
                addTransition(
                    PinningTranslationXTransition().apply {
                        interpolator = EMPHASIZED
                        duration = TRANSITION_DEFAULT_DURATION
                    }
                )
            }
        }

    private class PinningTranslationXTransition : Transition() {

        override fun captureStartValues(values: TransitionValues) = captureValues(values)

        override fun captureEndValues(values: TransitionValues) = captureValues(values)

        private fun captureValues(transitionValues: TransitionValues) {
            val view = transitionValues.view
            if (view is Reorderable) {
                transitionValues.values[PINNING_TRANSLATION_X_PROP_KEY] =
                    view.pinningTranslationX.value
            }
        }

        override fun createAnimator(
            sceneRoot: ViewGroup,
            startValues: TransitionValues?,
            endValues: TransitionValues?,
        ): Animator? {
            if (startValues == null || endValues == null) return null
            val startVal = startValues.values[PINNING_TRANSLATION_X_PROP_KEY] as? Float
            val endVal = endValues.values[PINNING_TRANSLATION_X_PROP_KEY] as? Float
            return if (startVal != null && endVal != null && startVal != endVal) {
                createTranslationAnimator(endValues.view, startVal, endVal)
            } else {
                null
            }
        }

        private fun createTranslationAnimator(
            view: View,
            startVal: Float,
            endVal: Float,
        ): Animator = ObjectAnimator.ofFloat(view, TRANSLATE_X_PINNING_PROPERTY, startVal, endVal)
    }

    private class TaskbarIconVisibilityTransition : Visibility() {

        override fun onAppear(
            sceneRoot: ViewGroup,
            view: View,
            startValues: TransitionValues?,
            endValues: TransitionValues?,
        ): Animator {
            view.alpha = 0f
            view.scaleX = 0f
            view.scaleY = 0f

            val alphaAnimator =
                ObjectAnimator.ofFloat(view, ALPHA, 0f, 1f).apply {
                    interpolator = APPEARING_ALPHA_INTERPOLATOR
                }
            val scaleAnimator =
                ObjectAnimator.ofFloat(view, getScaleProperty(), 0f, 1f).apply {
                    interpolator = EMPHASIZED
                }

            return AnimatorSet().apply {
                playTogether(alphaAnimator, scaleAnimator)
                duration = TRANSITION_DEFAULT_DURATION
                startDelay = TRANSITION_DELAY
                addListener(createCujAnimatorListener(view))
            }
        }

        override fun onDisappear(
            sceneRoot: ViewGroup,
            view: View,
            startValues: TransitionValues?,
            endValues: TransitionValues?,
        ): Animator {
            view.translationX = 0f // Do not shift a view when it is disappearing.

            val alphaAnimator =
                ObjectAnimator.ofFloat(view, ALPHA, 1f, 0f).apply {
                    interpolator = DISAPPEARING_ALPHA_INTERPOLATOR
                }
            val scaleAnimator =
                ObjectAnimator.ofFloat(view, getScaleProperty(), 1f, 0f).apply {
                    interpolator = EMPHASIZED
                }

            return AnimatorSet().apply {
                playTogether(alphaAnimator, scaleAnimator)
                duration = TRANSITION_DEFAULT_DURATION
                addListener(createCujAnimatorListener(sceneRoot))
            }
        }

        private fun createCujAnimatorListener(view: View): AnimatorListener {
            return object : AnimatorListener {
                override fun onAnimationStart(animation: Animator) {
                    InteractionJankMonitorWrapper.begin(view, Cuj.CUJ_TASKBAR_ICON_APPEAR)
                }

                override fun onAnimationEnd(animation: Animator) {
                    InteractionJankMonitorWrapper.end(Cuj.CUJ_TASKBAR_ICON_APPEAR)
                }

                override fun onAnimationCancel(animation: Animator) {
                    InteractionJankMonitorWrapper.cancel(Cuj.CUJ_TASKBAR_ICON_APPEAR)
                }

                override fun onAnimationRepeat(animation: Animator) {}
            }
        }
    }

    companion object {
        private const val PINNING_TRANSLATION_X_PROP_KEY = "launcher3:pinningTranslationX"
        private const val TRANSITION_DELAY = 50L
        const val TRANSITION_DEFAULT_DURATION = 500L
        private const val TRANSITION_FADE_IN_DURATION = 167L
        private const val TRANSITION_FADE_OUT_DURATION = 83L

        private val TRANSLATE_X_PINNING_PROPERTY =
            object : FloatProperty<View>("translateXPinning") {
                override fun setValue(view: View, value: Float) {
                    if (view is Reorderable) view.pinningTranslationX.value = value
                }

                override fun get(view: View): Float {
                    return if (view is Reorderable) view.pinningTranslationX.value else 0f
                }
            }

        private val APPEARING_ALPHA_INTERPOLATOR =
            Interpolators.clampToProgress(
                LINEAR,
                0f,
                TRANSITION_FADE_IN_DURATION.toFloat() / TRANSITION_DEFAULT_DURATION,
            )
        private val DISAPPEARING_ALPHA_INTERPOLATOR =
            Interpolators.clampToProgress(
                LINEAR,
                TRANSITION_DELAY.toFloat() / TRANSITION_DEFAULT_DURATION,
                (TRANSITION_DELAY + TRANSITION_FADE_OUT_DURATION).toFloat() /
                    TRANSITION_DEFAULT_DURATION,
            )

        private val Reorderable.pinningTranslationX: MultiPropertyFactory<*>.MultiProperty
            get() = translateDelegate.getTranslationX(INDEX_TASKBAR_PINNING_ANIM)
    }
}
