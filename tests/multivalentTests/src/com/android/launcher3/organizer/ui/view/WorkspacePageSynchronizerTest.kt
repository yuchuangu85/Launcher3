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
import com.android.launcher3.Launcher
import com.android.launcher3.Workspace
import com.android.launcher3.organizer.ui.viewmodel.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class WorkspacePageSynchronizerTest {

    private val mockLauncher: Launcher = mock()
    private val mockWorkspace: Workspace<*> = mock()
    private var currentPageIndex = 0
    private lateinit var synchronizer: WorkspacePageSynchronizer

    @Before
    fun setUp() {
        currentPageIndex = 0
        synchronizer = WorkspacePageSynchronizer()
        whenever(mockLauncher.workspace).thenReturn(mockWorkspace)
        whenever(mockWorkspace.currentPage).thenAnswer { currentPageIndex }
        whenever(mockWorkspace.setCurrentPage(any())).thenAnswer { invocation ->
            currentPageIndex = invocation.getArgument(0)
            Unit
        }
        whenever(mockWorkspace.getPageIndexForScreenId(any())).thenAnswer { invocation ->
            val screenId = invocation.getArgument<Int>(0)
            if (screenId >= 0) screenId else -1
        }
    }

    @Test
    fun selectedPageId_updatesWorkspaceCurrentPage() {
        val pages = createTestPages()

        synchronizer.syncCurrentPage(selectedPageId = 102, pages = pages, launcher = mockLauncher)
        assertEquals(2, mockWorkspace.currentPage)

        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = mockLauncher)
        assertEquals(1, mockWorkspace.currentPage)
    }

    @Test
    fun invalidSelectedPageId_doesNotUpdateWorkspaceCurrentPage() {
        val pages = createTestPages()

        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = mockLauncher)
        assertEquals(1, mockWorkspace.currentPage)

        synchronizer.syncCurrentPage(selectedPageId = -1, pages = pages, launcher = mockLauncher)
        assertEquals(1, mockWorkspace.currentPage)
    }

    @Test
    fun pageReordered_updatesWorkspaceCurrentPage() {
        val pages = createTestPages()

        synchronizer.syncCurrentPage(selectedPageId = 102, pages = pages, launcher = mockLauncher)
        assertEquals(2, mockWorkspace.currentPage)

        // Simulate reordering: page 102 now has screenId = 0
        val reorderedPages = pages.map { if (it.pageId == 102) it.copy(screenId = 0) else it }
        synchronizer.syncCurrentPage(
            selectedPageId = 102,
            pages = reorderedPages,
            launcher = mockLauncher,
        )

        assertEquals(0, mockWorkspace.currentPage)
    }

    @Test
    fun pageNotFoundInList_doesNotUpdateWorkspaceCurrentPage() {
        val pages = createTestPages()
        synchronizer.syncCurrentPage(selectedPageId = 999, pages = pages, launcher = mockLauncher)

        verify(mockWorkspace, never()).setCurrentPage(any())
    }

    @Test
    fun sameCurrentPage_doesNotCallSetCurrentPageAgain() {
        val pages = createTestPages()
        currentPageIndex = 1

        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = mockLauncher)

        verify(mockWorkspace, never()).setCurrentPage(1)
    }

    @Test
    fun launcherNull_doesNotThrow() {
        val pages = createTestPages()

        // Should return cleanly without exception
        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = null)
    }

    @Test
    fun workspaceNull_doesNotThrow() {
        whenever(mockLauncher.workspace).thenReturn(null)
        val pages = createTestPages()

        // Should return cleanly without exception
        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = mockLauncher)
    }

    @Test
    fun invalidScreenId_doesNotUpdate() {
        whenever(mockWorkspace.getPageIndexForScreenId(any())).thenReturn(-1)
        val pages = createTestPages()

        synchronizer.syncCurrentPage(selectedPageId = 101, pages = pages, launcher = mockLauncher)
        verify(mockWorkspace, never()).setCurrentPage(any())
    }

    private fun createTestPages(count: Int = 3): List<WorkspacePage> =
        List(count) { index -> WorkspacePage(screenId = index, pageId = 100 + index) }
}
