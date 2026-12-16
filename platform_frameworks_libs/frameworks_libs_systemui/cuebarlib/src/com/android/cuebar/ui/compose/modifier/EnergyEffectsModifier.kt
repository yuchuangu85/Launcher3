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

package com.android.cuebar.ui.compose.modifier

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * An interface to provide energy visual effects.
 */
interface EnergyEffectsProvider {
    fun applyEffects(isDarkTheme: Boolean, width: Dp, visible: Boolean): Modifier
}

/** A default implementation that clips and apply a background. */
class DefaultEnergyEffectsProvider : EnergyEffectsProvider {
    override fun applyEffects(isDarkTheme: Boolean, width: Dp, visible: Boolean): Modifier =
        Modifier.composed {
            this.clip(RoundedCornerShape(24.dp))
                .background(if (isDarkTheme) Color.Black else Color.White)
        }
}

/** Holder for the global energy effects provider. */
object EnergyEffects {
    var provider: EnergyEffectsProvider = DefaultEnergyEffectsProvider()
}

/** A modifier that applies energy effects if a provider is set. */
fun Modifier.energyEffects(width: Dp, visible: Boolean): Modifier =
    this.composed { EnergyEffects.provider.applyEffects(isSystemInDarkTheme(), width, visible) }
