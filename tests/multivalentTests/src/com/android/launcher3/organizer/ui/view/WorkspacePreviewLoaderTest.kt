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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.Workspace
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WorkspacePreviewLoaderTest {

    private val testDispatcher = UnconfinedTestDispatcher()
    private val mockLauncher: Launcher = mock()
    private val mockWorkspace: Workspace<*> = mock()
    private val mockCellLayout: CellLayout = mock()

    private lateinit var previewLoader: WorkspacePreviewLoader

    @Before
    fun setUp() {
        Launcher.ACTIVITY_TRACKER.handleCreate(mockLauncher)
        whenever(mockLauncher.workspace).thenReturn(mockWorkspace)
        whenever(mockWorkspace.getScreenWithId(0)).thenReturn(mockCellLayout)

        previewLoader = WorkspacePreviewLoader(testDispatcher)
    }

    @After
    fun tearDown() {
        Launcher.ACTIVITY_TRACKER.onContextDestroyed(mockLauncher)
    }

    @Test
    fun loadPagePreview_returnsRenderNode() =
        runTest(testDispatcher) {
            whenever(mockCellLayout.width).thenReturn(1080)
            whenever(mockCellLayout.height).thenReturn(2400)

            val result = previewLoader.loadPagePreview(0)

            assertThat(result).isNotNull()
            assertThat(result?.width).isEqualTo(1080)
            assertThat(result?.height).isEqualTo(2400)
        }

    @Test
    fun loadPagePreview_invalidPageId_returnsNull() =
        runTest(testDispatcher) {
            whenever(mockWorkspace.getScreenWithId(999)).thenReturn(null)

            val result = previewLoader.loadPagePreview(999)

            assertThat(result).isNull()
        }

    @Test
    fun loadPagePreview_zeroDimensions_returnsNull() =
        runTest(testDispatcher) {
            whenever(mockCellLayout.width).thenReturn(0)
            whenever(mockCellLayout.height).thenReturn(0)

            val result = previewLoader.loadPagePreview(0)

            assertThat(result).isNull()
        }

    @Test
    fun loadPagePreview_nullLauncherContext_returnsNull() =
        runTest(testDispatcher) {
            Launcher.ACTIVITY_TRACKER.onContextDestroyed(mockLauncher)

            val result = previewLoader.loadPagePreview(0)

            assertThat(result).isNull()
        }
}
