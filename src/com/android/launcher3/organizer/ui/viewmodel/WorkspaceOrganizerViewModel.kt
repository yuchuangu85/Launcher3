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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.launcher3.ModelReloader
import com.android.launcher3.R
import com.android.launcher3.concurrent.annotations.LightweightBackgroundContext
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE_FAILED
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.organizer.OrganizerScope
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.ui.view.WorkspacePreviewLoader
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** View model used by the [OrganizerActivity] and its composables. */
@OrganizerScope
class WorkspaceOrganizerViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory,
    private val sessionInstanceId: InstanceId,
    private val homeScreenRepository: HomeScreenRepository,
    private val modelWriter: IModelWriter,
    private val modelReloader: ModelReloader,
    private val organizerTransactionContextFactory: OrganizerTransactionContext.Factory,
    private val previewLoader: WorkspacePreviewLoader,
    @LightweightBackgroundContext(priority = UI)
    private val lightweightBackgroundContext: CoroutineContext,
) : ViewModel() {
    private val statsLogManager =
        statsLogManagerFactory.create(context).withDefaultInstanceId(sessionInstanceId)
    var uiState: WorkspaceOrganizerUiState by mutableStateOf(WorkspaceOrganizerUiState())
        private set

    private val pendingActions = ArrayDeque<PendingAction>()

    init {
        viewModelScope.launch { loadPages() }
    }

    /**
     * Loads the workspace pages from the [Launcher]'s workspace.
     *
     * This method initializes the [uiState.pages] with the current workspace screen IDs. Bitmaps
     * are loaded lazily as the user scrolls through the workspace.
     */
    private suspend fun loadPages() {
        val pages =
            withContext(lightweightBackgroundContext) {
                val screens = homeScreenRepository.workspaceState.value.collectWorkspaceScreens()
                screens.map { screenId -> WorkspacePage(screenId = screenId, pageId = screenId) }
            }

        val targetPageId =
            if (pages.indexOfFirst { it.pageId == uiState.selectedPageId } > 0) {
                uiState.selectedPageId
            } else {
                pages.getOrNull(1)?.pageId ?: -1
            }

        uiState = uiState.copy(pages = pages, selectedPageId = targetPageId)
    }

    /**
     * Loads the preview for the workspace page with the given [pageId]. Will not reload page if it
     * has already been loaded.
     */
    fun loadPagePreview(pageId: Int) {
        val page = uiState.pages.find { it.pageId == pageId } ?: return
        if (page.renderNode != null) return

        viewModelScope.launch {
            val renderNode = previewLoader.loadPagePreview(pageId) ?: return@launch
            val updatedPages = uiState.pages.toMutableList()
            val currentIndex = updatedPages.indexOfFirst { it.pageId == pageId }
            if (currentIndex != -1) {
                updatedPages[currentIndex] =
                    updatedPages[currentIndex].copy(renderNode = renderNode)
                uiState = uiState.copy(pages = updatedPages)
            }
        }
    }

    /**
     * Sets the currently selected workspace page to the page with the given [pageId].
     *
     * @param pageId The stable ID of the page to select.
     */
    fun selectPage(pageId: Int) {
        uiState = uiState.copy(selectedPageId = pageId)
    }

    /**
     * Moves the currently selected workspace page by the given [delta].
     *
     * @param delta The number of positions to move the page (positive for right, negative for
     *   left).
     */
    fun moveSelectedWorkspacePage(delta: Int) {
        val pages = uiState.pages
        val currentIndex = pages.indexOfFirst { it.pageId == uiState.selectedPageId }
        val targetIndex = currentIndex + delta
        if (currentIndex != -1 && targetIndex in pages.indices) {
            moveWorkspacePage(pages[currentIndex].pageId, targetIndex)
        }
    }

    /**
     * Moves the workspace page with [pageId] to [toIndex].
     *
     * @param pageId The stable ID of the page to move.
     * @param toIndex The target index to move the page to.
     */
    fun moveWorkspacePage(pageId: Int, toIndex: Int) {
        val originalPages = uiState.pages
        if (toIndex !in originalPages.indices) return
        if (toIndex == 0) return

        val fromIndex = originalPages.indexOfFirst { it.pageId == pageId }
        if (fromIndex == -1 || fromIndex == toIndex) return
        if (fromIndex == 0) return

        commitPendingAction()

        val slotIds = originalPages.map { it.screenId }
        uiState =
            uiState.copy(pages = originalPages.reorderedWithSlots(fromIndex, toIndex, slotIds))

        viewModelScope.launch {
            try {
                withContext(lightweightBackgroundContext) {
                    modelWriter.scheduleTransactionSuspending {
                        val context = organizerTransactionContextFactory.create(it)
                        context.moveScreen(fromIndex, toIndex, slotIds)
                    }
                }
                modelReloader.reloadIfActive()
                statsLogManager.logger().log(LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE)
            } catch (e: Exception) {
                uiState = uiState.copy(pages = originalPages)
                statsLogManager.logger().log(LAUNCHER_WORKSPACE_ORGANIZER_MOVE_PAGE_FAILED)
            }
        }
    }

    /**
     * Removes the currently selected workspace page from the workspace.
     *
     * This operation deletes the screen and all its items from the database.
     */
    fun removeSelectedWorkspacePage() {
        val originalPages = uiState.pages
        val currentIndex = originalPages.indexOfFirst { it.pageId == uiState.selectedPageId }
        if (currentIndex == -1 || currentIndex == 0) return

        val pageToRemove = originalPages[currentIndex]
        val originalSelectedPageId = uiState.selectedPageId

        // Calculate new selection before removing
        val newSelectedPageId =
            when {
                originalPages.size <= 2 -> -1
                currentIndex < originalPages.size - 1 -> originalPages[currentIndex + 1].pageId
                else -> {
                    val prevIndex = currentIndex - 1
                    if (prevIndex == 0) -1 else originalPages[prevIndex].pageId
                }
            }

        // Optimistically remove item and shift subsequent screenIds down.
        uiState =
            uiState.copy(
                pages =
                    originalPages
                        .filter { it.pageId != pageToRemove.pageId }
                        .map {
                            if (it.screenId > pageToRemove.screenId)
                                it.copy(screenId = it.screenId - 1)
                            else it
                        },
                selectedPageId = newSelectedPageId,
                hasPendingAction = true,
            )

        pendingActions.addLast(
            object : PendingAction {
                override fun revert() {
                    uiState =
                        uiState.copy(
                            pages = originalPages,
                            selectedPageId = originalSelectedPageId,
                        )
                }

                override fun executeInTransaction(context: OrganizerTransactionContext) {
                    context.deleteScreen(pageToRemove.screenId)
                }

                override fun logSuccess(statsLogManager: StatsLogManager) {
                    statsLogManager.logger().log(LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE)
                }

                override fun logFailure(statsLogManager: StatsLogManager) {
                    statsLogManager.logger().log(LAUNCHER_WORKSPACE_ORGANIZER_DELETE_PAGE_FAILED)
                }
            }
        )
    }

    fun undo() {
        val action = pendingActions.removeLastOrNull() ?: return
        action.revert()
        uiState = uiState.copy(hasPendingAction = pendingActions.isNotEmpty())
    }

    fun commitPendingAction() {
        if (pendingActions.isEmpty()) return
        val actions = pendingActions.toList()
        pendingActions.clear()
        uiState = uiState.copy(hasPendingAction = false)

        viewModelScope.launch {
            try {
                withContext(lightweightBackgroundContext) {
                    modelWriter.scheduleTransactionSuspending {
                        val context = organizerTransactionContextFactory.create(it)
                        for (action in actions) {
                            action.executeInTransaction(context)
                        }
                    }
                }
                modelReloader.reloadIfActive()
                for (action in actions) {
                    action.logSuccess(statsLogManager)
                }
            } catch (e: Exception) {
                for (action in actions) {
                    action.logFailure(statsLogManager)
                }
            }
        }
    }

    override fun onCleared() {
        // Force commit if there is any pending action
        if (pendingActions.isEmpty()) return
        val actions = pendingActions.toList()
        pendingActions.clear()
        modelWriter.scheduleTransaction(null) {
            val context = organizerTransactionContextFactory.create(it)
            for (action in actions) {
                action.executeInTransaction(context)
            }
        }
    }

    /**
     * Represents an in-memory undoable action that has been optimistically applied to the UI but
     * not yet committed to the database.
     */
    private interface PendingAction {
        /** Reverts the optimistic UI changes made by this action. */
        fun revert()

        /**
         * Executes the corresponding database operations within the given [context] transaction.
         */
        fun executeInTransaction(context: OrganizerTransactionContext)

        /** Logs telemetry metrics when this action is successfully committed to the database. */
        fun logSuccess(statsLogManager: StatsLogManager)

        /** Logs telemetry metrics when committing this action to the database fails. */
        fun logFailure(statsLogManager: StatsLogManager)
    }
}
