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

package com.android.launcher3

import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.android.launcher3.celllayout.CellLayoutLayoutParams
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class FindSpaceOnWorkspaceTest {

    @get:Rule val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @Test
    fun findSpace_whenSpaceAvailableOnCurrentScreen_returnsCurrentScreenId() {
        launcherActivity.executeOnLauncher { launcher ->
            val outCoordinates = IntArray(2)
            val workspace = launcher.workspace
            val initialScreensCount = workspace.screenOrder.size()
            val currentScreenId = workspace.screenOrder.get(workspace.currentPage)

            val screenId = workspace.findSpace(outCoordinates, 1, 1)

            assertThat(screenId).isEqualTo(currentScreenId)
            assertThat(workspace.screenOrder.size()).isEqualTo(initialScreensCount)
        }
    }

    @Test
    fun findSpace_whenAllScreensFull_allocatesAndReturnsNewScreenId() {
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val workspace = launcher.workspace
            val currentScreenId = workspace.screenOrder.get(workspace.currentPage)
            val initialScreensCount = workspace.screenOrder.size()

            // Fill all existing screens completely
            val occupyingViews = mutableListOf<Pair<CellLayout, View>>()
            for (screenIndex in 0 until workspace.screenOrder.size()) {
                val screenId = workspace.screenOrder.get(screenIndex)
                val cellLayout = workspace.getScreenWithId(screenId)
                val fullScreenView = View(launcher)
                val layoutParams =
                    CellLayoutLayoutParams(
                        /* cellX = */ 0,
                        /* cellY = */ 0,
                        /* cellHSpan = */ cellLayout.countX,
                        /* cellVSpan = */ cellLayout.countY,
                    )
                cellLayout.shortcutsAndWidgets.addView(fullScreenView, layoutParams)
                cellLayout.markCellsAsOccupiedForView(fullScreenView)
                occupyingViews.add(cellLayout to fullScreenView)
            }

            val outCoordinates = IntArray(2)
            val allocatedScreenId = workspace.findSpace(outCoordinates, 1, 1)

            // Verifies that a new screen was created and returned
            assertThat(allocatedScreenId).isNotEqualTo(-1)
            assertThat(allocatedScreenId).isNotEqualTo(currentScreenId)
            assertThat(workspace.screenOrder.size()).isGreaterThan(initialScreensCount)

            // Cleanup occupying views
            for ((cellLayout, view) in occupyingViews) {
                cellLayout.shortcutsAndWidgets.removeView(view)
            }
        }
    }

    @Test
    fun findSpace_whenSpanExceedsGrid_allocatesAndReturnsNewScreenId() {
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val workspace = launcher.workspace
            val initialScreenIds = workspace.screenOrder.toArray().toSet()
            val outCoordinates = IntArray(2)
            val screenId = workspace.findSpace(outCoordinates, 100, 100)

            // Verifies that a new empty screen is created and its ID is returned
            assertThat(screenId).isNotEqualTo(-1)
            assertThat(screenId).isNotIn(initialScreenIds)
            assertThat(workspace.screenOrder.toArray().toList()).contains(screenId)
        }
    }
}
