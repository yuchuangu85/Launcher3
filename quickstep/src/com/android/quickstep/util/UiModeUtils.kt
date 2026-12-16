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

package com.android.quickstep.util

import android.content.res.Configuration
import android.graphics.Color
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.view.WindowInsetsController.Appearance
import androidx.annotation.ColorInt

object UiModeUtils {
    private const val DARK_BACKGROUND_LUMINANCE_THRESHOLD = 0.5f

    fun resolveTargetNightMode(
        config: Configuration,
        @ColorInt backgroundColor: Int,
        @Appearance appearance: Int?,
    ): Int {
        val currentNightMode = config.uiMode and Configuration.UI_MODE_NIGHT_MASK

        val hasLightSystemBars =
            appearance != null &&
                (appearance and
                    (APPEARANCE_LIGHT_NAVIGATION_BARS or APPEARANCE_LIGHT_STATUS_BARS)) != 0
        return when {
            hasLightSystemBars -> Configuration.UI_MODE_NIGHT_NO
            backgroundColor != 0 -> {
                if (Color.luminance(backgroundColor) < DARK_BACKGROUND_LUMINANCE_THRESHOLD) {
                    Configuration.UI_MODE_NIGHT_YES
                } else {
                    Configuration.UI_MODE_NIGHT_NO
                }
            }
            else -> currentNightMode
        }
    }
}
