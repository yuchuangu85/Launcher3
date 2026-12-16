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

import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import android.view.WindowInsetsController.APPEARANCE_OPAQUE_STATUS_BARS
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiModeUtilsTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun resolveTargetNightMode_lightAppearance_inDarkMode_returnsLightMode() {
        val darkConfig = createConfiguration(Configuration.UI_MODE_NIGHT_YES)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = darkConfig,
                backgroundColor = 0,
                appearance = APPEARANCE_LIGHT_STATUS_BARS,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_NO)
    }

    @Test
    fun resolveTargetNightMode_lightNavBarAppearance_inDarkMode_returnsLightMode() {
        val darkConfig = createConfiguration(Configuration.UI_MODE_NIGHT_YES)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = darkConfig,
                backgroundColor = 0,
                appearance = APPEARANCE_LIGHT_NAVIGATION_BARS,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_NO)
    }

    @Test
    fun resolveTargetNightMode_opaqueBarsAppearance_inLightMode_retainsLightMode() {
        val lightConfig = createConfiguration(Configuration.UI_MODE_NIGHT_NO)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = lightConfig,
                backgroundColor = 0,
                appearance = APPEARANCE_OPAQUE_STATUS_BARS,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_NO)
    }

    @Test
    fun resolveTargetNightMode_darkBackgroundColor_inLightMode_returnsDarkMode() {
        val lightConfig = createConfiguration(Configuration.UI_MODE_NIGHT_NO)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = lightConfig,
                backgroundColor = Color.DKGRAY,
                appearance = null,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_YES)
    }

    @Test
    fun resolveTargetNightMode_lightBackgroundColor_inLightMode_returnsLightMode() {
        val lightConfig = createConfiguration(Configuration.UI_MODE_NIGHT_NO)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = lightConfig,
                backgroundColor = Color.LTGRAY,
                appearance = null,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_NO)
    }

    @Test
    fun resolveTargetNightMode_appearancePrecedesBackgroundColor_returnsLightMode() {
        val darkConfig = createConfiguration(Configuration.UI_MODE_NIGHT_YES)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = darkConfig,
                backgroundColor = Color.DKGRAY,
                appearance = APPEARANCE_LIGHT_STATUS_BARS,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_NO)
    }

    @Test
    fun resolveTargetNightMode_noParametersSet_returnsCurrentNightMode() {
        val darkConfig = createConfiguration(Configuration.UI_MODE_NIGHT_YES)
        val resolved =
            UiModeUtils.resolveTargetNightMode(
                config = darkConfig,
                backgroundColor = 0,
                appearance = null,
            )
        assertThat(resolved).isEqualTo(Configuration.UI_MODE_NIGHT_YES)
    }

    private fun createConfiguration(nightMode: Int): Configuration =
        Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
        }
}
