/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Canvas
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup.LayoutParams
import androidx.annotation.VisibleForTesting
import com.android.launcher3.InsettableFrameLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherAnimUtils.VIEW_TRANSLATE_X
import com.android.launcher3.Utilities
import com.android.launcher3.util.Executors
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.MultiPropertyFactory
import com.android.launcher3.util.Themes
import com.android.systemui.plugins.shared.LauncherOverlayManager.LauncherOverlayCallbacks

/**
 * A view which represent the starting window window for the overlay. It draws the window background
 * as a flat color to mask any delays in actually loading the overlay activity
 */
@SuppressLint("ViewConstructor")
class StartingWindowView
@JvmOverloads
constructor(private val overlayHost: OverlayHost, viewContext: Context = overlayHost.asContext()) :
    View(viewContext), LauncherOverlayCallbacks {

    @VisibleForTesting
    val translate = MultiPropertyFactory(this, VIEW_TRANSLATE_X, 2, java.lang.Float::sum)
    private var backgroundColor = Themes.getColorBackground(context)
    private var backgroundColorLoaded = false

    init {
        layoutParams =
            InsettableFrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)
                .apply { ignoreInsets = true }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        translate[INDEX_LAYOUT].value =
            if (Utilities.isRtl(resources)) width.toFloat() else -width.toFloat()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        onOverlayScrollChanged(0f)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
    }

    override fun onOverlayScrollChanged(progress: Float) {
        translate[INDEX_OVERLAY].value = overlayHost.getOverlayTransitionView().translationX
    }

    /** Loads the background colors as defined by in the overlay's activity theme */
    fun loadBackgroundColor(activityInfo: ActivityInfo) {
        if (!backgroundColorLoaded) {
            backgroundColorLoaded = true
            val theme = activityInfo.themeResource
            if (theme == 0) return

            UI_HELPER_EXECUTOR.execute {
                try {
                    val c =
                        ContextThemeWrapper(
                            context.createPackageContext(activityInfo.packageName, 0),
                            theme
                        )

                    val ta =
                        c.obtainStyledAttributes(
                            intArrayOf(
                                android.R.attr.windowBackground,
                                android.R.attr.colorBackground
                            )
                        )

                    var color = 0
                    try {
                        color = ta.getColor(0, 0)
                    } catch (e: UnsupportedOperationException) {
                        Log.d(TAG, "windowBackground is a color", e)
                    }
                    if (color == 0) {
                        try {
                            color = ta.getColor(1, 0)
                        } catch (e: UnsupportedOperationException) {
                            Log.d(TAG, "colorBackground is a color", e)
                        }
                    }
                    if (color != 0) {
                        backgroundColor = color
                        Executors.MAIN_EXECUTOR.execute(this::invalidate)
                    }
                    ta.recycle()
                } catch (e: Exception) {
                    Log.e(TAG, "Error loading starting window theme", e)
                }
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(backgroundColor)
    }

    companion object {

        private const val TAG = "StartingWindowView"

        const val INDEX_LAYOUT = 0
        const val INDEX_OVERLAY = 1
    }
}
