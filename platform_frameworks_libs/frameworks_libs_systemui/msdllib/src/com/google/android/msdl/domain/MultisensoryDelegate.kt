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

package com.google.android.msdl.domain

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.multisensory.MultisensoryManager
import com.google.android.msdl.data.model.FeedbackLevel
import com.google.android.msdl.data.model.MSDLToken
import com.google.android.msdl.logging.MSDLEvent
import com.google.android.msdl.logging.MSDLHistoryLogger
import java.util.concurrent.Executor

open class MultisensoryDelegate(
    protected val multisensoryManager: MultisensoryManager,
    protected val vibrator: Vibrator,
    protected val executor: Executor,
) : MSDLPlayer {
    protected val logger = MSDLHistoryLogger.createLogger()
    private val useHapticFallbackForToken = mutableMapOf<MSDLToken, Boolean?>()

    init {
        createPrimitiveSupportMap()
    }

    private fun createPrimitiveSupportMap() {
        DYNAMIC_TOKEN_PRIMITIVES.forEach { (token, primitiveId) ->
            val supported = vibrator.arePrimitivesSupported(primitiveId).first()
            useHapticFallbackForToken[token] = !supported
        }
    }

    override fun getSystemFeedbackLevel(): FeedbackLevel = MSDLPlayer.SYSTEM_FEEDBACK_LEVEL

    override fun playToken(token: MSDLToken, properties: InteractionProperties?) {
        if (properties is InteractionProperties.DynamicVibrationScale) {
            playDynamicHaptics(token, properties)
        } else {
            executor.execute { multisensoryManager.playToken(token.toMultisensoryTokenConstant()) }
            logger.addEvent(MSDLEvent(token, properties))
        }
    }

    protected fun playDynamicHaptics(
        token: MSDLToken,
        properties: InteractionProperties.DynamicVibrationScale,
    ) {
        val effect =
            if (useHapticFallbackForToken[token] == true) {
                createFallbackVibrationEffect(token)
            } else {
                createVibrationEffect(token, properties.scale)
            }

        if (effect == null || !vibrator.hasVibrator()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val attributes = properties.vibrationAttributes
            executor.execute { vibrator.vibrate(effect, attributes) }
        } else {
            executor.execute { vibrator.vibrate(effect) }
        }
        logger.addEvent(MSDLEvent(token, properties))
    }

    private fun createVibrationEffect(token: MSDLToken, scaleOverride: Float): VibrationEffect? {
        when (token) {
            MSDLToken.DRAG_INDICATOR_CONTINUOUS -> {
                val composition = VibrationEffect.startComposition()
                repeat(5) {
                    composition.addPrimitive(
                        VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                        scaleOverride,
                        0,
                    )
                }
                return composition.compose()
            }
            MSDLToken.DRAG_INDICATOR_DISCRETE -> {
                val composition = VibrationEffect.startComposition()
                composition.addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    scaleOverride,
                    0,
                )
                return composition.compose()
            }
            MSDLToken.SWIPE_THRESHOLD_INDICATOR,
            MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT -> {
                val composition = VibrationEffect.startComposition()
                composition.addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    scaleOverride,
                    0,
                )
                return composition.compose()
            }
            else -> return null
        }
    }

    private fun createFallbackVibrationEffect(token: MSDLToken): VibrationEffect? =
        when (token) {
            MSDLToken.DRAG_INDICATOR_CONTINUOUS -> {
                VibrationEffect.createWaveform(
                    longArrayOf(10, 20, 20, 10),
                    intArrayOf(10, 30, 50, 10),
                    -1,
                )
            }
            MSDLToken.DRAG_INDICATOR_DISCRETE,
            MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
            MSDLToken.SWIPE_THRESHOLD_INDICATOR ->
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            else -> null
        }

    override fun getHistory(): List<MSDLEvent> = logger.getHistory()

    override fun toString(): String =
        """
            MultisensoryDelegate implementation of the MSDLPlayer.
            MultisensoryManager: $multisensoryManager
            Vibrator: $vibrator
        """
            .trimIndent()

    protected fun MSDLToken.toMultisensoryTokenConstant(): Int =
        when (this) {
            MSDLToken.FAILURE_HIGH_EMPHASIS -> MultisensoryManager.TOKEN_FAILURE_HIGH_EMPHASIS
            MSDLToken.FAILURE -> MultisensoryManager.TOKEN_FAILURE
            MSDLToken.SUCCESS -> MultisensoryManager.TOKEN_SUCCESS
            MSDLToken.START -> MultisensoryManager.TOKEN_START
            MSDLToken.PAUSE -> MultisensoryManager.TOKEN_PAUSE
            MSDLToken.STOP -> MultisensoryManager.TOKEN_STOP
            MSDLToken.CANCEL -> MultisensoryManager.TOKEN_CANCEL
            MSDLToken.SWITCH_ON -> MultisensoryManager.TOKEN_SWITCH_ON
            MSDLToken.SWITCH_OFF -> MultisensoryManager.TOKEN_SWITCH_OFF
            MSDLToken.UNLOCK -> MultisensoryManager.TOKEN_UNLOCK
            MSDLToken.LOCK -> MultisensoryManager.TOKEN_LOCK
            MSDLToken.LONG_PRESS -> MultisensoryManager.TOKEN_LONG_PRESS
            MSDLToken.SWIPE_THRESHOLD_INDICATOR ->
                MultisensoryManager.TOKEN_SWIPE_INDICATOR_THRESHOLD_LIMIT
            MSDLToken.TAP_HIGH_EMPHASIS -> MultisensoryManager.TOKEN_TAP_HIGH_EMPHASIS
            MSDLToken.TAP_MEDIUM_EMPHASIS -> MultisensoryManager.TOKEN_TAP_MEDIUM_EMPHASIS
            MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT ->
                MultisensoryManager.TOKEN_DRAG_INDICATOR_THRESHOLD_LIMIT
            MSDLToken.DRAG_INDICATOR_CONTINUOUS ->
                MultisensoryManager.TOKEN_DRAG_INDICATOR_CONTINUOUS
            MSDLToken.DRAG_INDICATOR_DISCRETE -> MultisensoryManager.TOKEN_DRAG_INDICATOR_DISCRETE
            MSDLToken.TAP_LOW_EMPHASIS -> MultisensoryManager.TOKEN_TAP_LOW_EMPHASIS
            MSDLToken.KEYPRESS_STANDARD -> MultisensoryManager.TOKEN_KEYPRESS_STANDARD
            MSDLToken.KEYPRESS_SPACEBAR -> MultisensoryManager.TOKEN_KEYPRESS_SPACEBAR
            MSDLToken.KEYPRESS_RETURN -> MultisensoryManager.TOKEN_KEYPRESS_RETURN
            MSDLToken.KEYPRESS_DELETE -> MultisensoryManager.TOKEN_KEYPRESS_DELETE
        }

    companion object {
        val DYNAMIC_TOKEN_PRIMITIVES =
            mapOf(
                MSDLToken.DRAG_INDICATOR_CONTINUOUS to
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                MSDLToken.DRAG_THRESHOLD_INDICATOR_LIMIT to
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                MSDLToken.SWIPE_THRESHOLD_INDICATOR to VibrationEffect.Composition.PRIMITIVE_CLICK,
                MSDLToken.DRAG_INDICATOR_DISCRETE to VibrationEffect.Composition.PRIMITIVE_TICK,
            )

        val DYNAMIC_TOKENS = DYNAMIC_TOKEN_PRIMITIVES.keys
    }
}
