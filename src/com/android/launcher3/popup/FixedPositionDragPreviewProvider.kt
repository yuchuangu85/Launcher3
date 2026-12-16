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

package com.android.launcher3.popup

import android.graphics.drawable.Drawable
import android.view.View
import com.android.launcher3.BubbleTextView
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.icons.BitmapRenderer
import com.android.launcher3.icons.FastBitmapDrawable

class FixedPositionDragPreviewProvider(
    private val view: BubbleTextView,
    private val iconSize: Int,
    private val iconPos: IntArray,
) : DragPreviewProvider(view) {

    override fun createDrawable(): Drawable {
        return FastBitmapDrawable(
            BitmapRenderer.createHardwareBitmap(
                iconSize + blurSizeOutline,
                iconSize + blurSizeOutline,
            ) {
                val d = view.icon.constantState.newDrawable()
                d.setBounds(0, 0, iconSize, iconSize)
                it.translate((blurSizeOutline / 2).toFloat(), (blurSizeOutline / 2).toFloat())
                d.draw(it)
            }
        )
    }

    override fun getScaleAndPosition(preview: Drawable?, outPos: IntArray): Float {
        outPos[0] = iconPos[0]
        outPos[1] = iconPos[1]
        return 1f
    }

    override fun getScaleAndPosition(view: View?, outPos: IntArray): Float =
        getScaleAndPosition(null as Drawable?, outPos)
}
