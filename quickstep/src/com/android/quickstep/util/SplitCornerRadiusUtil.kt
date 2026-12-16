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

import android.view.SurfaceControl.Transaction
import android.window.TransitionInfo.Change
import androidx.annotation.VisibleForTesting
import com.android.launcher3.R
import com.android.systemui.shared.system.QuickStepContract
import com.android.wm.shell.Flags.splitTighterInnerCornerRadius

/** Utility for calculating corner radii for split-screen tasks. */
object SplitCornerRadiusUtil {

    /** Returns the inner corner radius for the split divider. */
    fun getDividerInnerCornerRadius(context: android.content.Context): Float =
        if (splitTighterInnerCornerRadius()) {
            context.resources.getDimension(R.dimen.split_divider_inner_corner_radius)
        } else {
            QuickStepContract.getWindowCornerRadius(context)
        }

    /**
     * Returns a 4-element array representing the corner radii for a split task. The order is
     * [Top-Left, Top-Right, Bottom-Right, Bottom-Left].
     *
     * @param isLeftRightSplit Whether the split tasks are left and right split. {@code false} if
     *   they're stacked vertically.
     * @param isTopLeft Whether the task is the top or left task in the split configuration.
     * @param taskRadius The default corner radius for tasks.
     * @param dividerRadius The corner radius for the edges adjacent to the divider.
     * @return A 4-element array of floats representing the corner radii.
     * Note: We return the radii in clockwise order [TL, TR, BR, BL] because it is expected by
     * canvas drawing methods like `Path.addRoundRect` in Launcher3.
     */
    fun getSplitCornerRadii(
        isLeftRightSplit: Boolean,
        isTopLeft: Boolean,
        taskRadius: Float,
        dividerRadius: Float,
    ): FloatArray {
        val topLeft = if (isTopLeft) taskRadius else dividerRadius
        val topRight = if (isLeftRightSplit != isTopLeft) taskRadius else dividerRadius
        val bottomRight = if (!isTopLeft) taskRadius else dividerRadius
        val bottomLeft = if (isLeftRightSplit == isTopLeft) taskRadius else dividerRadius

        return floatArrayOf(topLeft, topRight, bottomRight, bottomLeft)
    }

    /**
     * Returns an 8-element array representing the corner radii for a split task, where each corner
     * has separate X and Y radii. The order is [tlX, tlY, trX, trY, brX, brY, blX, blY].
     * Note: We return the radii in clockwise order because it is expected by canvas drawing
     * methods like `Path.addRoundRect` in Launcher3.
     *
     * @param isLeftRightSplit Whether the split tasks are left and right split. {@code false} if
     *   they're stacked vertically.
     * @param isTopLeft Whether the task is the top or left task in the split configuration.
     * @param taskRadiusX The default X corner radius for tasks.
     * @param taskRadiusY The default Y corner radius for tasks.
     * @param dividerRadiusX The X corner radius for the edges adjacent to the divider.
     * @param dividerRadiusY The Y corner radius for the edges adjacent to the divider.
     * @return An 8-element array of floats representing the corner radii.
     */
    fun getSplitCornerRadii(
        isLeftRightSplit: Boolean,
        isTopLeft: Boolean,
        taskRadiusX: Float,
        taskRadiusY: Float,
        dividerRadiusX: Float,
        dividerRadiusY: Float,
    ): FloatArray {
        val xRadii = getSplitCornerRadii(isLeftRightSplit, isTopLeft, taskRadiusX, dividerRadiusX)
        val yRadii = getSplitCornerRadii(isLeftRightSplit, isTopLeft, taskRadiusY, dividerRadiusY)

        return floatArrayOf(
            xRadii[0],
            yRadii[0],
            xRadii[1],
            yRadii[1],
            xRadii[2],
            yRadii[2],
            xRadii[3],
            yRadii[3],
        )
    }

    /**
     * Returns a pair of 4-element arrays representing the corner radii for both tasks in a group.
     * The first array is for the top/left task, and the second is for the bottom/right task.
     *
     * @param isLeftRightSplit Whether the split tasks are left and right split.
     * @param taskRadius The default corner radius for tasks.
     * @param dividerRadius The corner radius for the edges adjacent to the divider.
     * @return A Pair of 4-element arrays representing the corner radii for the pair of tasks.
     */
    fun getGroupedTaskCornerRadii(
        isLeftRightSplit: Boolean,
        taskRadius: Float,
        dividerRadius: Float,
    ): Pair<FloatArray, FloatArray> {
        val topLeft = getSplitCornerRadii(isLeftRightSplit, true, taskRadius, dividerRadius)
        val bottomRight = getSplitCornerRadii(isLeftRightSplit, false, taskRadius, dividerRadius)
        return Pair(topLeft, bottomRight)
    }

    /**
     * Returns a 4-element array representing the corner radii for a split task based on its end bounds.
     * The order is [Top-Left, Top-Right, Bottom-Left, Bottom-Right].
     */
    @VisibleForTesting
    fun getSplitCornerRadiiForTesting(
        change: Change,
        windowRadius: Float,
        dividerRadius: Float,
        isLeftRightSplit: Boolean,
    ): FloatArray {
        val isLeftTop =
            if (isLeftRightSplit) change.endAbsBounds.left <= 0
            else change.endAbsBounds.top <= 0
        val radii = getSplitCornerRadii(isLeftRightSplit, isLeftTop, windowRadius, dividerRadius)
        // Return in framework order [TL, TR, BL, BR]
        return floatArrayOf(radii[0], radii[1], radii[3], radii[2])
    }

    /**
     * Sets the corner radii for split-screen tasks based on their end bounds.
     *
     * @param t The transaction to set corner radii on.
     * @param leafRoots The list of changes representing the tasks.
     * @param windowRadius The default window corner radius.
     * @param dividerRadius The divider inner corner radius.
     * @param isLeftRightSplit Whether the split is left-right or top-bottom.
     */
    fun setSplitCornerRadii(
        t: Transaction,
        leafRoots: List<Change>,
        windowRadius: Float,
        dividerRadius: Float,
        isLeftRightSplit: Boolean,
    ) {
        leafRoots.forEach { change ->
            val radii =
                getSplitCornerRadiiForTesting(change, windowRadius, dividerRadius, isLeftRightSplit)
            t.setCornerRadius(change.leash, radii[0], radii[1], radii[2], radii[3])
        }
    }


}
