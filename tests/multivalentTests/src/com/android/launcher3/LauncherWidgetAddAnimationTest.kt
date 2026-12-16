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

import android.content.Context
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherWidgetAddAnimationTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun prepareLauncherWidgetAddForAnimation_setsScaleAndAlphaToZero() {
        val view = View(context).apply {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
        }

        LauncherWidgetAddAnimation.prepareLauncherWidgetAddForAnimation(view)

        assertThat(view.scaleX).isEqualTo(0f)
        assertThat(view.scaleY).isEqualTo(0f)
        assertThat(view.alpha).isEqualTo(0f)
    }

    @Test
    fun prepareLauncherWidgetAddForAnimation_withNull_doesNotThrow() {
        LauncherWidgetAddAnimation.prepareLauncherWidgetAddForAnimation(null)
    }

    @Test
    fun animateLauncherWidgetAdded_withNull_doesNotThrow() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            LauncherWidgetAddAnimation.animateLauncherWidgetAdded(null)
        }
    }

    @Test
    fun animateLauncherWidgetAdded_initializesScaleAndAlphaToZero() {
        val view = View(context).apply {
            scaleX = 1f
            scaleY = 1f
            alpha = 1f
        }

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            LauncherWidgetAddAnimation.animateLauncherWidgetAdded(view)
        }

        assertThat(view.scaleX).isEqualTo(0f)
        assertThat(view.scaleY).isEqualTo(0f)
        assertThat(view.alpha).isEqualTo(0f)
    }
}
