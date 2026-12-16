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

import android.graphics.Rect
import android.graphics.Region
import android.graphics.RegionIterator
import androidx.annotation.VisibleForTesting
import com.android.launcher3.util.Executors
import com.android.quickstep.util.GestureExclusionManager.Companion.EMPTY_REGION
import com.android.quickstep.util.GestureExclusionManager.ExclusionListener

/**
 * Utility class to restrict a region's <a
 * href="http://go/acetone-v2?tab=t.0#heading=h.2f804k8z4bp3">vertical spread</a> to a provided
 * limit
 */
class RegionLimiter(private val maxHeight: Int) : ExclusionListener {

    private var requestedExclusionRegion = EMPTY_REGION
    private var exclusionDirty = false

    var exclusionRegion = EMPTY_REGION
        private set

    var active = false
        set(value) {
            field = value
            if (value && exclusionDirty) {
                triggerRegionUpdate()
            }
        }

    private val intervals = mutableListOf<IntInterval>()
    private val tempRect = Rect()

    override fun onGestureExclusionChanged(exclusionRegion: Region?, unrestrictedOrNull: Region?) {
        requestedExclusionRegion = unrestrictedOrNull ?: exclusionRegion ?: EMPTY_REGION
        exclusionDirty = true
        if (active) {
            triggerRegionUpdate()
        }
    }

    private fun triggerRegionUpdate() {
        exclusionDirty = false
        Executors.UI_HELPER_EXECUTOR.execute {
            exclusionRegion = limitRegion(requestedExclusionRegion)
        }
    }

    /**
     * Limits the region such that the total <a
     * href="http://go/acetone-v2?tab=t.0#heading=h.2f804k8z4bp3">vertical spread</a> is restricted
     * to maxHeight
     *
     * To limit the region, we need to find the bottom most point where the maxHeight limit is
     * reached, and then intersect the source Region with a large Rect bottom-aligned at this point.
     * Step 1) Convert the Region into a list of vertical intervals Step 2) Sort by start point
     * Step 3) Merge overlapping intervals Step 4) Iterate over the intervals taking into account
     * their length, until summation of lengths hit maxHeight Step 5) Intersect the region with
     * large rect up to this end-point.
     */
    @VisibleForTesting
    fun limitRegion(source: Region): Region {
        var maxRight = 0

        // step 1
        val iterator = RegionIterator(source)
        intervals.clear()
        while (iterator.next(tempRect)) {
            if (!tempRect.isEmpty) {
                intervals.add(IntInterval(tempRect.top, tempRect.bottom))
                maxRight = maxRight.coerceAtLeast(tempRect.right)
            }
        }

        // Step 2
        intervals.sort()
        if (intervals.isEmpty()) {
            return EMPTY_REGION
        }

        // We merge step 3 & 4 in a single iteration to avoid unnecessary computation
        var remainingLimit = maxHeight
        var lastBottom = 0

        intervals.forEach { r ->
            // Skip if we have already hit the required limit
            if (remainingLimit <= 0) return@forEach

            // Skip intervals which are completely within the already counted region
            if (r.end <= lastBottom) return@forEach

            // If there is an overlap, count from last bottom
            val effectiveStart = if (r.start < lastBottom) lastBottom else r.start
            val rangeAddition = (r.end - effectiveStart).coerceAtMost(remainingLimit)
            remainingLimit -= rangeAddition
            lastBottom = effectiveStart + rangeAddition
        }

        // Step 5: intersect the source with the bottom limit. Since the region is supposed to
        // represent the display, we restrict the left and top edges to 0
        val result = Region(source)
        result.op(0, 0, maxRight, lastBottom, Region.Op.INTERSECT)
        return result
    }

    private data class IntInterval(val start: Int, val end: Int) : Comparable<IntInterval> {

        override fun compareTo(other: IntInterval) = start.compareTo(other.start)
    }
}
