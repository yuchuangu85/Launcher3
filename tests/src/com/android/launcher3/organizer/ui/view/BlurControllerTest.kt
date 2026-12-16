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

package com.android.launcher3.organizer.ui.view

import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.LayerDrawable
import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.R
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.robolectric.Robolectric
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@SmallTest
@RunWith(AndroidJUnit4::class)
@Config(sdk = [31])
class BlurControllerTest {

    private lateinit var activity: ComponentActivity
    private lateinit var blurController: BlurController
    private lateinit var mockBlurDrawable: BackgroundBlurDrawable
    private var maxBlurRadius: Int = 0

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        maxBlurRadius =
            activity.resources.getDimensionPixelSize(R.dimen.home_organizer_background_blur_radius)
        blurController = BlurController(activity)

        // Flush deferred decorView.post runnables enqueued during BlurController.init
        ShadowLooper.runUiThreadTasks()

        // Inject mock BackgroundBlurDrawable via @VisibleForTesting field hook
        mockBlurDrawable = mock(BackgroundBlurDrawable::class.java)
        blurController.blurDrawable = mockBlurDrawable
    }

    @Test
    fun updateBlurAndDim_progressZero_alphaIsZeroAndBlurRadiusIsZero() {
        blurController.updateBlurAndDim(0.0f)

        assertThat(extractDimDrawable().alpha).isEqualTo(0)
        verify(mockBlurDrawable).setBlurRadius(0)
    }

    @Test
    fun updateBlurAndDim_progressBelowThreshold_alphaIsZeroAndBlurRadiusScaled() {
        blurController.updateBlurAndDim(0.008f)

        val expectedRadius = (maxBlurRadius * 0.008f).toInt()
        assertThat(extractDimDrawable().alpha).isEqualTo(0)
        verify(mockBlurDrawable).setBlurRadius(expectedRadius)
    }

    @Test
    fun updateBlurAndDim_progressHalfway_alphaAndBlurRadiusScaledCorrectly() {
        blurController.updateBlurAndDim(0.5f)

        val expectedRadius = (maxBlurRadius * 0.5f).toInt()
        assertThat(extractDimDrawable().alpha).isEqualTo(51)
        verify(mockBlurDrawable).setBlurRadius(expectedRadius)
    }

    @Test
    fun updateBlurAndDim_progressFull_alphaAndBlurRadiusAtMaximum() {
        blurController.updateBlurAndDim(1.0f)

        assertThat(extractDimDrawable().alpha).isEqualTo(102)
        verify(mockBlurDrawable).setBlurRadius(maxBlurRadius)
    }

    @Test
    fun updateBlurAndDim_progressOvershoot_blurRadiusClampedToMax() {
        blurController.updateBlurAndDim(1.25f)

        assertThat(extractDimDrawable().alpha).isEqualTo(127)
        verify(mockBlurDrawable).setBlurRadius(maxBlurRadius)
    }

    @Test
    fun updateBlurAndDim_progressNegative_alphaIsZeroAndBlurRadiusIsZero() {
        blurController.updateBlurAndDim(-0.1f)

        assertThat(extractDimDrawable().alpha).isEqualTo(0)
        verify(mockBlurDrawable).setBlurRadius(0)
    }

    private fun extractDimDrawable(): ColorDrawable =
        activity.window.decorView.background.let {
            (if (it is LayerDrawable) it.getDrawable(it.numberOfLayers - 1) else it)
                as ColorDrawable
        }
}
