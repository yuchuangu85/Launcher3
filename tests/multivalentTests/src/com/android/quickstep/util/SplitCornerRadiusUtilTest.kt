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
import android.content.res.Resources
import android.graphics.Rect
import android.platform.test.flag.junit.SetFlagsRule
import android.view.SurfaceControl
import android.window.TransitionInfo.Change
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SplitCornerRadiusUtilTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    @Test
    fun getDividerInnerCornerRadius_returnsDimension() {
        setFlagsRule.enableFlags(com.android.wm.shell.Flags.FLAG_SPLIT_TIGHTER_INNER_CORNER_RADIUS)
        val mockResources: Resources = mock()
        whenever(mockResources.getDimension(R.dimen.split_divider_inner_corner_radius))
            .thenReturn(10f)

        val mockContext: Context = mock()
        whenever(mockContext.resources).thenReturn(mockResources)

        val result = SplitCornerRadiusUtil.getDividerInnerCornerRadius(mockContext)

        assertEquals(10f, result)
    }

    @Test
    fun getSplitCornerRadii_leftRight_topLeft() {
        val result =
            SplitCornerRadiusUtil.getSplitCornerRadii(
                isLeftRightSplit = true,
                isTopLeft = true,
                taskRadius = 20f,
                dividerRadius = 10f,
            )
        // Order: [Top-Left, Top-Right, Bottom-Right, Bottom-Left]
        assertEquals(20f, result[0])
        assertEquals(10f, result[1])
        assertEquals(10f, result[2])
        assertEquals(20f, result[3])
    }

    @Test
    fun getSplitCornerRadii_leftRight_bottomRight() {
        val result =
            SplitCornerRadiusUtil.getSplitCornerRadii(
                isLeftRightSplit = true,
                isTopLeft = false,
                taskRadius = 20f,
                dividerRadius = 10f,
            )
        assertEquals(10f, result[0])
        assertEquals(20f, result[1])
        assertEquals(20f, result[2])
        assertEquals(10f, result[3])
    }

    @Test
    fun getSplitCornerRadii_topBottom_topLeft() {
        val result =
            SplitCornerRadiusUtil.getSplitCornerRadii(
                isLeftRightSplit = false,
                isTopLeft = true,
                taskRadius = 20f,
                dividerRadius = 10f,
            )
        assertEquals(20f, result[0])
        assertEquals(20f, result[1])
        assertEquals(10f, result[2])
        assertEquals(10f, result[3])
    }

    @Test
    fun getSplitCornerRadii_topBottom_bottomRight() {
        val result =
            SplitCornerRadiusUtil.getSplitCornerRadii(
                isLeftRightSplit = false,
                isTopLeft = false,
                taskRadius = 20f,
                dividerRadius = 10f,
            )
        assertEquals(10f, result[0])
        assertEquals(10f, result[1])
        assertEquals(20f, result[2])
        assertEquals(20f, result[3])
    }

    @Test
    fun getSplitCornerRadii_6Floats_returns8Floats() {
        val result =
            SplitCornerRadiusUtil.getSplitCornerRadii(
                isLeftRightSplit = true,
                isTopLeft = true,
                taskRadiusX = 20f,
                taskRadiusY = 30f,
                dividerRadiusX = 10f,
                dividerRadiusY = 15f,
            )
        // Order: [tlX, tlY, trX, trY, brX, brY, blX, blY]
        // Expected for LeftRight + TopLeft:
        // tl: task (20, 30)
        // tr: divider (10, 15)
        // br: divider (10, 15)
        // bl: task (20, 30)
        assertEquals(20f, result[0])
        assertEquals(30f, result[1])
        assertEquals(10f, result[2])
        assertEquals(15f, result[3])
        assertEquals(10f, result[4])
        assertEquals(15f, result[5])
        assertEquals(20f, result[6])
        assertEquals(30f, result[7])
    }

    @Test
    fun getGroupedTaskCornerRadii_returnsPair() {
        val (topLeft, bottomRight) =
            SplitCornerRadiusUtil.getGroupedTaskCornerRadii(
                isLeftRightSplit = true,
                taskRadius = 20f,
                dividerRadius = 10f,
            )

        // TopLeft should be [20, 10, 10, 20]
        assertEquals(20f, topLeft[0])
        assertEquals(10f, topLeft[1])

        // BottomRight should be [10, 20, 20, 10]
        assertEquals(10f, bottomRight[0])
        assertEquals(20f, bottomRight[1])
    }

    @Test
    fun getSplitCornerRadiiForTesting_returnsCorrectRadii() {
        val leash1 = SurfaceControl()
        val mockChange1 = Change(null, leash1)

        val rect1 = Rect(0, 0, 100, 100)
        mockChange1.setEndAbsBounds(rect1)

        val result1 =
            SplitCornerRadiusUtil.getSplitCornerRadiiForTesting(
                change = mockChange1,
                windowRadius = 20f,
                dividerRadius = 10f,
                isLeftRightSplit = true,
            )

        // For rect1 (left): isLeftTop = true -> radii [20, 10, 10, 20] (TL, TR, BR, BL)
        // getSplitCornerRadiiForTesting returns in framework order [TL, TR, BL, BR]
        // So: TL (20), TR (10), BL (20), BR (10)
        assertEquals(20f, result1[0])
        assertEquals(10f, result1[1])
        assertEquals(20f, result1[2])
        assertEquals(10f, result1[3])

        val leash2 = SurfaceControl()
        val mockChange2 = Change(null, leash2)
        val rect2 = Rect(100, 0, 200, 100) // Right task
        mockChange2.setEndAbsBounds(rect2)

        val result2 =
            SplitCornerRadiusUtil.getSplitCornerRadiiForTesting(
                change = mockChange2,
                windowRadius = 20f,
                dividerRadius = 10f,
                isLeftRightSplit = true,
            )

        // For rect2 (right): isLeftTop = false -> radii [10, 20, 20, 10] (TL, TR, BR, BL)
        // So: TL (10), TR (20), BL (10), BR (20)
        assertEquals(10f, result2[0])
        assertEquals(20f, result2[1])
        assertEquals(10f, result2[2])
        assertEquals(20f, result2[3])
    }
}
