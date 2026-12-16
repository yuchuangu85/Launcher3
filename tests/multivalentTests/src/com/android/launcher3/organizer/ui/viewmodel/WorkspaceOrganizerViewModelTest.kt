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

package com.android.launcher3.organizer.ui.viewmodel

import android.content.Context
import android.graphics.RenderNode
import android.util.SparseArray
import androidx.lifecycle.ViewModelStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.ModelReloader
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.TransactionContext
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.ui.view.WorkspacePreviewLoader
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WorkspaceOrganizerViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val homeScreenRepository = HomeScreenRepository()
    private val fakeModelWriter = FakeModelWriter()
    private val modelReloader: ModelReloader = mock()
    private val previewLoader: WorkspacePreviewLoader = mock()
    private val context: Context = mock()
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory = mock()
    private val statsLogManager: StatsLogManager = mock()
    private val statsLogger: StatsLogManager.StatsLogger = mock()

    private val organizerTransactionContextFactory =
        object : OrganizerTransactionContext.Factory {
            override fun create(delegate: TransactionContext): OrganizerTransactionContext {
                return OrganizerTransactionContext(
                    delegate,
                    mock<BgDataModel>(),
                    mock<WorkspaceItemSpaceFinder>(),
                    homeScreenRepository,
                    mock<Context>(),
                    mock<WidgetHolderFactory>(),
                )
            }
        }

    private lateinit var viewModel: WorkspaceOrganizerViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        whenever(statsLogManagerFactory.create(any())).thenReturn(statsLogManager)
        whenever(statsLogManager.withDefaultInstanceId(any())).thenReturn(statsLogManager)
        whenever(statsLogManager.logger()).thenReturn(statsLogger)

        val items = SparseArray<ItemInfo>()
        items.put(1, createItem(1, 0))
        items.put(2, createItem(2, 1))
        items.put(3, createItem(3, 2))

        homeScreenRepository.dispatchWorkspaceDataChange(
            ImmutableWorkspaceData(1, 0, items),
            WorkspaceChangeEvent.FullRefresh("Initial load"),
        )

        viewModel =
            WorkspaceOrganizerViewModel(
                context,
                statsLogManagerFactory,
                InstanceId.fakeInstanceId(0),
                homeScreenRepository,
                fakeModelWriter,
                modelReloader,
                organizerTransactionContextFactory,
                previewLoader,
                testDispatcher,
            )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun createItem(id: Int, screenId: Int): ItemInfo {
        val item = object : ItemInfo() {}
        item.id = id
        item.screenId = screenId
        item.container = CONTAINER_DESKTOP
        return item
    }

    @Test
    fun init_loadsPagesFromRepository() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val pages = viewModel.uiState.pages
            assertThat(pages).hasSize(3)
            assertThat(pages[0].screenId).isEqualTo(0)
            assertThat(pages[1].screenId).isEqualTo(1)
            assertThat(pages[2].screenId).isEqualTo(2)
            // Check stable pageId (initialized to screenId)
            assertThat(pages[0].pageId).isEqualTo(0)
            assertThat(pages[1].pageId).isEqualTo(1)
            assertThat(pages[2].pageId).isEqualTo(2)
        }

    @Test
    fun selectPage_updatesSelectedPageIndex() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)

            viewModel.selectPage(2)
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(2)
        }

    @Test
    fun moveWorkspacePage_optimisticallyUpdatesListAndSlots() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.moveWorkspacePage(1, 2)
            advanceUntilIdle()

            verify(statsLogger)
                .log(StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE)

            val pages = viewModel.uiState.pages
            assertThat(pages[0].pageId).isEqualTo(0)
            assertThat(pages[1].pageId).isEqualTo(2)
            assertThat(pages[2].pageId).isEqualTo(1)

            assertThat(pages[0].screenId).isEqualTo(0)
            assertThat(pages[1].screenId).isEqualTo(1)
            assertThat(pages[2].screenId).isEqualTo(2)
        }

    @Test
    fun moveWorkspacePage_moveFirstPage_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages

            viewModel.moveWorkspacePage(0, 2)

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
        }

    @Test
    fun moveWorkspacePage_moveToFirstPosition_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages

            viewModel.moveWorkspacePage(2, 0)

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
        }

    @Test
    fun moveWorkspacePage_updatesSelectionIfPageWasMoved() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.selectPage(1)

            viewModel.moveWorkspacePage(1, 2)

            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
        }

    @Test
    fun moveWorkspacePage_invalidPageId_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages

            viewModel.moveWorkspacePage(999, 1)

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
        }

    @Test
    fun moveWorkspacePage_invalidToIndex_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages

            viewModel.moveWorkspacePage(1, 5)

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
        }

    @Test
    fun moveWorkspacePage_sameIndex_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages

            viewModel.moveWorkspacePage(1, 1)

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
        }

    @Test
    fun moveSelectedWorkspacePage_updatesPositions() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.selectPage(1)

            viewModel.moveSelectedWorkspacePage(1) // Move page 1 to index 2

            val pages = viewModel.uiState.pages
            assertThat(pages[0].pageId).isEqualTo(0)
            assertThat(pages[1].pageId).isEqualTo(2)
            assertThat(pages[2].pageId).isEqualTo(1)
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
        }

    @Test
    fun removeSelectedWorkspacePage_buffersDeleteAndUpdatesUI() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            // Select page 1 (screenId 1, pageId 1)
            viewModel.selectPage(1)

            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()

            verifyNoInteractions(statsLogger)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            val pages = viewModel.uiState.pages
            assertThat(pages).hasSize(2)
            assertThat(pages[0].pageId).isEqualTo(0)
            assertThat(pages[1].pageId).isEqualTo(2)

            // screenId should shift down for subsequent pages
            assertThat(pages[0].screenId).isEqualTo(0)
            assertThat(pages[1].screenId).isEqualTo(1) // was screenId 2

            // Now commit
            viewModel.commitPendingAction()
            advanceUntilIdle()

            assertThat(viewModel.uiState.hasPendingAction).isFalse()
            verify(statsLogger)
                .log(StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE)
        }

    @Test
    fun removeSelectedWorkspacePage_middlePage_selectsNextPage() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.selectPage(1) // Middle page

            viewModel.removeSelectedWorkspacePage()

            // Should now select what was page 2 (index 2), which is now at index 1
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(2)
        }

    @Test
    fun removeSelectedWorkspacePage_endPage_selectsPreviousPage() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.selectPage(2) // End page

            viewModel.removeSelectedWorkspacePage()

            // Should now select page 1
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
        }

    @Test
    fun removeSelectedWorkspacePage_firstPageSelected_doesNothing() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            viewModel.selectPage(0)

            val originalPages = viewModel.uiState.pages

            viewModel.removeSelectedWorkspacePage()

            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(0)
        }

    @Test
    fun init_onePage_selectsNothing() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("1 page load"),
            )

            val onePageViewModel =
                WorkspaceOrganizerViewModel(
                    context,
                    statsLogManagerFactory,
                    InstanceId.fakeInstanceId(0),
                    homeScreenRepository,
                    fakeModelWriter,
                    modelReloader,
                    organizerTransactionContextFactory,
                    previewLoader,
                    testDispatcher,
                )

            advanceUntilIdle()
            assertThat(onePageViewModel.uiState.pages).hasSize(1)
            assertThat(onePageViewModel.uiState.selectedPageId).isEqualTo(-1)
        }

    @Test
    fun removeSelectedWorkspacePage_onlyOneSelectablePageLeft_selectsNothing() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            items.put(2, createItem(2, 1))
            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("2 pages load"),
            )

            val twoPageViewModel =
                WorkspaceOrganizerViewModel(
                    context,
                    statsLogManagerFactory,
                    InstanceId.fakeInstanceId(0),
                    homeScreenRepository,
                    fakeModelWriter,
                    modelReloader,
                    organizerTransactionContextFactory,
                    previewLoader,
                    testDispatcher,
                )

            advanceUntilIdle()
            twoPageViewModel.selectPage(1)

            twoPageViewModel.removeSelectedWorkspacePage()

            assertThat(twoPageViewModel.uiState.pages).hasSize(1)
            assertThat(twoPageViewModel.uiState.pages[0].pageId).isEqualTo(0)
            assertThat(twoPageViewModel.uiState.selectedPageId).isEqualTo(-1)
        }

    @Test
    fun init_withPreSelectedPage_preservesSelection() =
        runTest(testDispatcher) {
            // Select page 2 (index 2) before loadPages() finishes
            viewModel.selectPage(2)

            // Let loadPages() run to completion
            advanceUntilIdle()

            // The selectedPageId should remain 2
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(2)
        }

    @Test
    fun init_withPreSelectedFirstPage_defaultsToSecondPage() =
        runTest(testDispatcher) {
            // Select page 0 (index 0, fixed page)
            viewModel.selectPage(0)

            // Let loadPages() run to completion
            advanceUntilIdle()

            // Should default to page 1
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
        }

    @Test
    fun init_withPreSelectedNonExistentPage_defaultsToSecondPage() =
        runTest(testDispatcher) {
            // Select page 999 (non-existent)
            viewModel.selectPage(999)

            // Let loadPages() run to completion
            advanceUntilIdle()

            // Should default to page 1
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
        }

    @Test
    fun init_onePage_withPreSelectedPage_defaultsToMinusOne() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("1 page load"),
            )

            val onePageViewModel =
                WorkspaceOrganizerViewModel(
                    context,
                    statsLogManagerFactory,
                    InstanceId.fakeInstanceId(0),
                    homeScreenRepository,
                    fakeModelWriter,
                    modelReloader,
                    organizerTransactionContextFactory,
                    previewLoader,
                    testDispatcher,
                )

            onePageViewModel.selectPage(0)

            advanceUntilIdle()
            assertThat(onePageViewModel.uiState.selectedPageId).isEqualTo(-1)
        }

    @Test
    fun loadPagePreview_validPage_updatesStateWithRenderNode() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val mockRenderNode: RenderNode = mock()
            whenever(previewLoader.loadPagePreview(0)).thenReturn(mockRenderNode)

            viewModel.loadPagePreview(0)
            advanceUntilIdle()

            val page = viewModel.uiState.pages.find { it.pageId == 0 }
            assertThat(page?.renderNode).isEqualTo(mockRenderNode)
        }

    @Test
    fun loadPagePreview_alreadyLoaded_skipsDuplicateLoaderCall() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val mockRenderNode: RenderNode = mock()
            whenever(previewLoader.loadPagePreview(0)).thenReturn(mockRenderNode)

            viewModel.loadPagePreview(0)
            advanceUntilIdle()

            viewModel.loadPagePreview(0)
            advanceUntilIdle()

            verify(previewLoader).loadPagePreview(0)
        }

    @Test
    fun loadPagePreview_nullResult_leavesStateUnchanged() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            whenever(previewLoader.loadPagePreview(0)).thenReturn(null)

            viewModel.loadPagePreview(0)
            advanceUntilIdle()

            val page = viewModel.uiState.pages.find { it.pageId == 0 }
            assertThat(page?.renderNode).isNull()
        }

    @Test
    fun loadPagePreview_nonExistentPageId_doesNotCrashOrUpdateState() =
        runTest(testDispatcher) {
            advanceUntilIdle()

            viewModel.loadPagePreview(9999)
            advanceUntilIdle()

            org.mockito.kotlin.verifyNoInteractions(previewLoader)
        }

    @Test
    fun removeSelectedWorkspacePage_undo_revertsChanges() =
        runTest(testDispatcher) {
            advanceUntilIdle()
            val originalPages = viewModel.uiState.pages
            viewModel.selectPage(1)

            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()

            // Verify it was removed in UI
            assertThat(viewModel.uiState.pages).hasSize(2)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // Undo
            viewModel.undo()
            advanceUntilIdle()

            // Verify restored
            assertThat(viewModel.uiState.pages).isEqualTo(originalPages)
            assertThat(viewModel.uiState.selectedPageId).isEqualTo(1)
            assertThat(viewModel.uiState.hasPendingAction).isFalse()
            verifyNoInteractions(statsLogger)
        }

    @Test
    fun newAction_commitsPendingAction() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            items.put(2, createItem(2, 1))
            items.put(3, createItem(3, 2))
            items.put(4, createItem(4, 3))

            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("4 pages load"),
            )
            viewModel = WorkspaceOrganizerViewModel(
                context,
                statsLogManagerFactory,
                InstanceId.fakeInstanceId(0),
                homeScreenRepository,
                fakeModelWriter,
                modelReloader,
                organizerTransactionContextFactory,
                previewLoader,
                testDispatcher,
            )
            advanceUntilIdle()
            viewModel.selectPage(1)

            // 1. Delete page 1 (buffered)
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()
            verifyNoInteractions(statsLogger)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // 2. Move page 3 (should auto-commit delete)
            viewModel.moveWorkspacePage(3, 1)
            advanceUntilIdle()

            assertThat(viewModel.uiState.hasPendingAction).isFalse()

            // Verify delete was committed and logged
            verify(statsLogger)
                .log(StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE)
            // Verify move IS committed immediately and logged
            verify(statsLogger)
                .log(StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE)
        }

    @Test
    fun onCleared_commitsPendingActions() =
        runTest(testDispatcher) {
            val store = ViewModelStore()
            store.put("key", viewModel)

            advanceUntilIdle()
            viewModel.selectPage(1)
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()

            // Verify no actions in fakeModelWriter yet (delete is pending)
            assertThat(fakeModelWriter.actions).isEmpty()

            // Clear the store to trigger onCleared
            store.clear()
            advanceUntilIdle()

            // Verify delete was committed to DB (fakeModelWriter has actions)
            assertThat(fakeModelWriter.actions).isNotEmpty()
            // Specifically, it should have DeleteItem action for item on screen 1 (which has ID 2)
            val deleteActions = fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>()
            assertThat(deleteActions.any { it.item.id == 2 }).isTrue()
        }

    @Test
    fun removeSelectedWorkspacePage_multipleDeletes_undoStacksBackToOriginalState() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            items.put(2, createItem(2, 1))
            items.put(3, createItem(3, 2))
            items.put(4, createItem(4, 3))

            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("4 pages load"),
            )
            viewModel = WorkspaceOrganizerViewModel(
                context,
                statsLogManagerFactory,
                InstanceId.fakeInstanceId(0),
                homeScreenRepository,
                fakeModelWriter,
                modelReloader,
                organizerTransactionContextFactory,
                previewLoader,
                testDispatcher,
            )
            advanceUntilIdle()
            val initialPages = viewModel.uiState.pages
            assertThat(initialPages).hasSize(4)

            // 1. Delete page 1
            viewModel.selectPage(1)
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).hasSize(3)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // 2. Delete page 2 (which is now selected)
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).hasSize(2)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // 3. Delete page 3
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).hasSize(1)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // Undo 3rd deletion (restore page 3)
            viewModel.undo()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).hasSize(2)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // Undo 2nd deletion (restore page 2)
            viewModel.undo()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).hasSize(3)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()

            // Undo 1st deletion (restore page 1 - original state)
            viewModel.undo()
            advanceUntilIdle()
            assertThat(viewModel.uiState.pages).isEqualTo(initialPages)
            assertThat(viewModel.uiState.hasPendingAction).isFalse()

            // No DB writes occurred during the entire delete/undo cycle
            verifyNoInteractions(statsLogger)
            assertThat(fakeModelWriter.actions).isEmpty()
        }

    @Test
    fun removeSelectedWorkspacePage_multipleDeletes_commitsAllInBatch() =
        runTest(testDispatcher) {
            val items = SparseArray<ItemInfo>()
            items.put(1, createItem(1, 0))
            items.put(2, createItem(2, 1))
            items.put(3, createItem(3, 2))
            items.put(4, createItem(4, 3))

            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("4 pages load"),
            )
            viewModel = WorkspaceOrganizerViewModel(
                context,
                statsLogManagerFactory,
                InstanceId.fakeInstanceId(0),
                homeScreenRepository,
                fakeModelWriter,
                modelReloader,
                organizerTransactionContextFactory,
                previewLoader,
                testDispatcher,
            )
            advanceUntilIdle()

            // 1. Delete page 1
            viewModel.selectPage(1)
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()

            // 2. Delete page 2
            viewModel.removeSelectedWorkspacePage()
            advanceUntilIdle()

            assertThat(viewModel.uiState.pages).hasSize(2)
            assertThat(viewModel.uiState.hasPendingAction).isTrue()
            assertThat(fakeModelWriter.actions).isEmpty()

            // Commit all
            viewModel.commitPendingAction()
            advanceUntilIdle()

            assertThat(viewModel.uiState.hasPendingAction).isFalse()
            assertThat(fakeModelWriter.actions).isNotEmpty()
            // Verify 2 delete events were logged
            verify(statsLogger, org.mockito.kotlin.times(2))
                .log(StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE)
        }
}
