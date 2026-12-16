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

import android.graphics.Color
import android.graphics.drawable.LayerDrawable
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.drawable.toDrawable
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.R
import com.android.systemui.shared.system.BlurUtils

/**
 * Controls window-level background blur and dimming for Home Organizer.
 *
 * ## Architecture Note: BackgroundBlurDrawable vs. Window.setBackgroundBlurRadius
 * We deliberately drive background blur via [BackgroundBlurDrawable] rather than calling
 * [android.view.Window.setBackgroundBlurRadius] dynamically on every frame.
 *
 * Calling [android.view.Window.setBackgroundBlurRadius] on every animation frame mutates
 * [android.view.WindowManager.LayoutParams], triggering synchronous 120Hz
 * [android.view.ViewRootImpl.relayoutWindow] Binder IPC calls to system_server. Inside
 * WindowManagerService, these continuous relayout passes force WallpaperController to repeatedly
 * recalculate the active wallpaper target during intermediate gesture states, momentarily unbinding
 * the wallpaper in SurfaceFlinger and causing black flashes and dropped frames.
 *
 * In contrast, driving blur via [BackgroundBlurDrawable] applies hardware blur transactions
 * directly to SurfaceFlinger on VSYNC, bypassing WindowManager relayout passes entirely for a
 * zero-IPC, flicker-free transition.
 */
class BlurController(private val activity: ComponentActivity) {

    private val blurRadius =
        activity.resources.getDimensionPixelSize(R.dimen.home_organizer_background_blur_radius)

    private val dimDrawable =
        Color.BLACK.toDrawable().apply {
            alpha = 0 // Start fully translucent
        }

    @VisibleForTesting internal var blurDrawable: BackgroundBlurDrawable? = null

    init {
        activity.window.setBackgroundDrawable(dimDrawable)

        if (BlurUtils.supportsBlursOnWindows()) {
            with(activity.window) {
                decorView.post {
                    decorView.viewRootImpl?.createBackgroundBlurDrawable()?.let { bg ->
                        blurDrawable = bg
                        setBackgroundDrawable(LayerDrawable(arrayOf(bg, dimDrawable)))
                    }
                }
            }
        }
    }

    fun updateBlurAndDim(progress: Float) {
        dimDrawable.alpha =
            if (progress <= DIM_ALPHA_ZERO_THRESHOLD) {
                0
            } else {
                (progress * MAX_ALPHA * TARGET_DIM_ALPHA_FRACTION).toInt().coerceIn(0, MAX_ALPHA)
            }

        val targetRadius = (blurRadius * progress.coerceIn(0f, 1f)).toInt()
        blurDrawable?.setBlurRadius(targetRadius)
    }

    companion object {
        private const val MAX_ALPHA = 255
        private const val TARGET_DIM_ALPHA_FRACTION = 0.4f
        private const val DIM_ALPHA_ZERO_THRESHOLD = 0.01f
    }
}
