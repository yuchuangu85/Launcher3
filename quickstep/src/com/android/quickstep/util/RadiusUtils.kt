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

@file:JvmName("RadiusUtils")

package com.android.quickstep.util

/**
 * Returns an 8-element array representing the corner radii, where each corner has separate X
 * and Y radii, after applying scale and offset. The order is [tlX, tlY, trX, trY, brX, brY, blX, blY].
 * This is not specific to split-screen and depends on the value in [cornerRadii].
 *
 * @param cornerRadii A 4-element array of floats representing the corner radii.
 * @param scaleX The X scale factor to divide by.
 * @param scaleY The Y scale factor to divide by.
 * @param offsetX The X offset to add before scaling.
 * @param offsetY The Y offset to add before scaling.
 * @return An 8-element array of floats representing the corner radii.
 */
fun get8FloatRadii(
    cornerRadii: FloatArray,
    scaleX: Float = 1f,
    scaleY: Float = 1f,
    offsetX: Float = 0f,
    offsetY: Float = 0f,
): FloatArray =
    FloatArray(8) { i ->
        val radius = cornerRadii[i / 2]
        val offset = if (i % 2 == 0) offsetX else offsetY
        val scale = if (i % 2 == 0) scaleX else scaleY
        (radius + offset) / scale
    }
