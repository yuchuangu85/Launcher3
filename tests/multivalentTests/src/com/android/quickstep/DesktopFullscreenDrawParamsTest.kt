/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.quickstep

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Test for [DesktopFullscreenDrawParams] class. */
@SmallTest
@RunWith(AndroidJUnit4::class)
class DesktopFullscreenDrawParamsTest() {
    private val params =
        DesktopFullscreenDrawParams(
            InstrumentationRegistry.getInstrumentation().targetContext,
            windowCornerRadiusProvider = { WINDOW_CORNER_RADIUS },
            taskCornerRadiusProvider = { TASK_CORNER_RADIUS },
        )

    @Test
    fun setMiddleProgress_cornerRadiusForDesktop() {
        params.setProgress(fullscreenProgress = 0f, parentScale = 1f, taskViewScale = 1f)
        assertThat(params.currentCornerRadius).isEqualTo(TASK_CORNER_RADIUS)

        val middleProgress = 0.67f
        params.setProgress(
            fullscreenProgress = middleProgress,
            parentScale = 1f,
            taskViewScale = 1f,
        )
        assertThat(params.currentCornerRadius)
            .isWithin(0.01f)
            .of(TASK_CORNER_RADIUS + (WINDOW_CORNER_RADIUS - TASK_CORNER_RADIUS) * middleProgress)

        params.setProgress(fullscreenProgress = 1f, parentScale = 1f, taskViewScale = 1f)
        assertThat(params.currentCornerRadius).isEqualTo(WINDOW_CORNER_RADIUS)
    }

    companion object {
        const val WINDOW_CORNER_RADIUS = 32f
        const val TASK_CORNER_RADIUS = 16f
    }
}
