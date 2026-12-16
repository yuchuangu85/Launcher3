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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RadiusUtilsTest {

    @Test
    fun get8FloatRadii_scalesAndOffsets() {
        val cornerRadii = floatArrayOf(20f, 10f, 10f, 20f)
        val result =
            get8FloatRadii(
                cornerRadii = cornerRadii,
                scaleX = 2f,
                scaleY = 2f,
                offsetX = 0f,
                offsetY = 0f,
            )

        val expected = floatArrayOf(10f, 10f, 5f, 5f, 5f, 5f, 10f, 10f)
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun get8FloatRadii_differentXAndY() {
        val cornerRadii = floatArrayOf(20f, 10f, 10f, 20f)
        val result =
            get8FloatRadii(
                cornerRadii = cornerRadii,
                scaleX = 2f,
                scaleY = 4f,
                offsetX = 10f,
                offsetY = 20f,
            )

        // Expected:
        // TL: (20+10)/2=15, (20+20)/4=10
        // TR: (10+10)/2=10, (10+20)/4=7.5
        // BR: (10+10)/2=10, (10+20)/4=7.5
        // BL: (20+10)/2=15, (20+20)/4=10
        val expected = floatArrayOf(15f, 10f, 10f, 7.5f, 10f, 7.5f, 15f, 10f)
        assertThat(result).isEqualTo(expected)
    }
}
