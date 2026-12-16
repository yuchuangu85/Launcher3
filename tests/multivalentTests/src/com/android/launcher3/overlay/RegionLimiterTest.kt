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
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Tests for {@link RegionLimiter} */
@RunWith(AndroidJUnit4::class)
class RegionLimiterTest {

    @Test
    fun limitRegion_largeRegions() {
        val input = Region()
        input.union(Rect(0, 100, 100, 300))
        input.union(Rect(0, 400, 100, 800))
        input.union(Rect(0, 900, 100, 1100))

        val restricted = RegionLimiter(400).limitRegion(input)

        assertFalse(restricted.contains(50, 50))
        assertTrue(restricted.contains(50, 150))
        assertFalse(restricted.contains(50, 350))
        assertTrue(restricted.contains(50, 450))
        // Limit reached by this time
        assertFalse(restricted.contains(50, 601))
        assertFalse(restricted.contains(50, 950))
    }

    @Test
    fun limitRegion_overlappingRegions() {

        val input = Region()
        input.union(Rect(0, 0, 100, 200))
        input.union(Rect(200, 100, 300, 300))
        input.union(Rect(0, 400, 300, 800))
        input.union(Rect(0, 900, 300, 1100))

        val restricted = RegionLimiter(400).limitRegion(input)

        assertTrue(restricted.contains(50, 50))
        assertFalse(restricted.contains(250, 50))

        assertTrue(restricted.contains(250, 150))
        assertFalse(restricted.contains(150, 150))

        assertTrue(restricted.contains(50, 450))
        // Limit reached by this time
        assertFalse(restricted.contains(50, 501))
        assertFalse(restricted.contains(50, 950))
    }
}
