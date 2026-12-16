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

import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.fastFirstOrNull
import kotlin.math.abs

/** State used by the [OrganizerActivity] and its composables. */
data class WorkspaceOrganizerUiState(
    val pages: List<WorkspacePage> = emptyList(),
    val selectedPageId: Int = -1,
    val hasPendingAction: Boolean = false,
)

/** Direction/zone for edge auto-scrolling during drag and drop. */
enum class AutoScrollZone {
    NONE,
    TOP,
    BOTTOM,
}

/** State for the drag and drop reordering of workspace pages. */
class DragAndDropWorkspaceState {
    /** The stable ID of the item currently being dragged, or null if no drag is in progress. */
    var draggedItemPageId by mutableStateOf<Int?>(null)

    /** The current visual offset of the dragged item relative to its layout slot. */
    var dragOffset by mutableStateOf(Offset.Zero)

    /** The last recorded layout offset of the dragged item in the grid. */
    private var lastItemOffset: IntOffset? = null

    /** The active edge auto-scroll zone during a drag operation. */
    var autoScrollZone by mutableStateOf(AutoScrollZone.NONE)

    /** The current normalized speed fraction (0f to 1f) for edge auto-scrolling. */
    var autoScrollFraction by mutableFloatStateOf(0f)

    /** The local reordered list of pages for visual feedback. */
    private var internalReorderedPages by mutableStateOf<List<WorkspacePage>?>(null)

    /** The index of the item currently being dragged within the transient list. */
    private var currentDraggingIndex: Int = -1

    /**
     * Returns the list of pages to be displayed in the grid.
     *
     * If a drag is in progress, it returns the transient reordered list. Otherwise, it returns the
     * original list from the ViewModel.
     *
     * @param originalPages The current list of pages from the ViewModel's state.
     */
    fun getDisplayPages(originalPages: List<WorkspacePage>): List<WorkspacePage> {
        return if (draggedItemPageId != null) {
            internalReorderedPages ?: originalPages
        } else {
            originalPages
        }
    }

    /**
     * Synchronizes [dragOffset] by compensating for any layout position shifts (e.g. grid
     * auto-scrolling or index normalization) so the card remains visually stationary on screen.
     */
    private fun syncDragOffsetWithLayout(gridState: LazyGridState) {
        val currentItemInfo =
            gridState.layoutInfo.visibleItemsInfo.find { it.index == currentDraggingIndex }
        if (currentItemInfo != null) {
            val lastOffset = lastItemOffset
            if (lastOffset != null) {
                val shiftX = currentItemInfo.offset.x - lastOffset.x
                val shiftY = currentItemInfo.offset.y - lastOffset.y
                if (shiftX != 0 || shiftY != 0) {
                    dragOffset = Offset(dragOffset.x - shiftX, dragOffset.y - shiftY)
                }
            }
            lastItemOffset = currentItemInfo.offset
        }
    }

    /**
     * Checks if the current drag position warrants a reorder and performs it if so.
     *
     * @param gridState The state of the grid to calculate item positions.
     * @param originalPages The list of pages from the ViewModel.
     */
    fun reorderItemForDrag(gridState: LazyGridState, originalPages: List<WorkspacePage>) {
        if (draggedItemPageId == null || currentDraggingIndex == -1) return
        if (currentDraggingIndex == 0) return
        val pages = getDisplayPages(originalPages)

        val layoutInfo = gridState.layoutInfo
        val currentItemInfo =
            layoutInfo.visibleItemsInfo.find { it.index == currentDraggingIndex } ?: return

        syncDragOffsetWithLayout(gridState)

        val targetItem =
            getItemAtCurrentDragPosition(layoutInfo, currentItemInfo, pages.size) ?: return

        if (isThresholdExceeded(targetItem) && targetItem.index != currentDraggingIndex) {
            moveDraggedItem(targetItem, currentItemInfo, currentDraggingIndex, pages, originalPages)
        }
    }

    /**
     * Returns true if the current drag offset exceeds the overlap threshold for the target item.
     *
     * Hysteresis: Only swap if the drag has crossed a significant portion (60%) of the target.
     */
    private fun isThresholdExceeded(targetItem: LazyGridItemInfo): Boolean {
        val thresholdX = targetItem.size.width * 0.6f
        val thresholdY = targetItem.size.height * 0.6f
        return abs(dragOffset.x) > thresholdX || abs(dragOffset.y) > thresholdY
    }

    /**
     * Performs a visual swap of the dragged item and updates the transient state.
     *
     * This method recalculates the reordered list and adjusts the [dragOffset] to maintain visual
     * continuity (ensuring the item stays under the finger after the swap).
     */
    private fun moveDraggedItem(
        targetItem: LazyGridItemInfo,
        currentItemInfo: LazyGridItemInfo,
        currentIndex: Int,
        currentPages: List<WorkspacePage>,
        originalPages: List<WorkspacePage>,
    ) {
        val targetIndex = targetItem.index
        val slotIds = originalPages.map { it.screenId }
        internalReorderedPages =
            currentPages.reorderedWithSlots(currentIndex, targetIndex, slotIds)
        currentDraggingIndex = targetIndex

        val currentCardLeft = currentItemInfo.offset.x + dragOffset.x
        val currentCardTop = currentItemInfo.offset.y + dragOffset.y
        dragOffset =
            Offset(currentCardLeft - targetItem.offset.x, currentCardTop - targetItem.offset.y)
        lastItemOffset = targetItem.offset
    }

    /**
     * Finds the item currently positioned under the dragged center point.
     *
     * If the pointer is over a non-reorderable item (e.g. index 0, the fixed first page) or in the
     * top/bottom padding hotzones, it maps to the nearest valid reorderable item (e.g. index 1) to
     * ensure the dragged item is kept within the visible viewport.
     *
     * @param layoutInfo Information about the current grid layout.
     * @param currentItemInfo Information about the item being dragged.
     * @param maxIndex The maximum valid index for reordering (excludes "Add Page").
     * @return The item under the drag point, or null if no valid target is found.
     */
    private fun getItemAtCurrentDragPosition(
        layoutInfo: LazyGridLayoutInfo,
        currentItemInfo: LazyGridItemInfo,
        maxIndex: Int,
    ): LazyGridItemInfo? {
        val currentCenterX =
            currentItemInfo.offset.x + currentItemInfo.size.width / 2 + dragOffset.x
        val currentCenterY =
            currentItemInfo.offset.y + currentItemInfo.size.height / 2 + dragOffset.y

        val viewportTop = layoutInfo.viewportStartOffset
        val viewportBottom =
            if (layoutInfo.viewportEndOffset > layoutInfo.viewportStartOffset) {
                layoutInfo.viewportEndOffset
            } else {
                Int.MAX_VALUE
            }

        val visibleReorderable =
            layoutInfo.visibleItemsInfo.filter { item ->
                item.index in 1 until maxIndex &&
                    item.offset.y + item.size.height > viewportTop &&
                    item.offset.y < viewportBottom
            }
        if (visibleReorderable.isEmpty()) return null

        val hitItem =
            layoutInfo.visibleItemsInfo.find { item ->
                item.offset.y + item.size.height > viewportTop &&
                    item.offset.y < viewportBottom &&
                    item.isPointWithinItemBounds(currentCenterX, currentCenterY)
            }

        // If dragging over index 0 (fixed top-left page), route to index 1 (first
        // reorderable slot).
        if (hitItem != null && hitItem.index == 0) {
            return visibleReorderable.find { it.index == 1 }
        }

        if (hitItem != null && hitItem.index in 1 until maxIndex) {
            return hitItem
        }

        // If dragging into top padding / above items, target the topmost reorderable item.
        val topItem = visibleReorderable.minByOrNull { it.offset.y }
        if (topItem != null && currentCenterY <= topItem.offset.y + topItem.size.height / 2) {
            return topItem
        }

        // If dragging into bottom padding / below items, target the bottommost reorderable item.
        val bottomItem = visibleReorderable.maxByOrNull { it.offset.y }
        if (bottomItem != null &&
            currentCenterY >= bottomItem.offset.y + bottomItem.size.height / 2
        ) {
            return bottomItem
        }

        return null
    }

    /** Returns true if the given [x], [y] coordinates are within this item's bounds. */
    private fun LazyGridItemInfo.isPointWithinItemBounds(x: Float, y: Float): Boolean {
        val itemLeft = offset.x
        val itemTop = offset.y
        val itemRight = itemLeft + size.width
        val itemBottom = itemTop + size.height

        return x > itemLeft && x < itemRight && y > itemTop && y < itemBottom
    }

    /** Initializes the drag interaction state. */
    fun onDragStart(
        pageId: Int,
        originalPages: List<WorkspacePage>,
    ) {
        draggedItemPageId = pageId
        dragOffset = Offset.Zero
        internalReorderedPages = originalPages
        currentDraggingIndex = originalPages.indexOfFirst { it.pageId == pageId }
    }

    /**
     * Updates the visual offset as the user moves their finger.
     *
     * When [gridState], [originalPages], and [autoScrollThresholdPx] are provided, it also
     * updates the active [autoScrollZone] and triggers transient reordering.
     */
    fun onDrag(
        offset: Offset,
        gridState: LazyGridState? = null,
        originalPages: List<WorkspacePage> = emptyList(),
        autoScrollThresholdPx: Float = 0f,
    ) {
        if (draggedItemPageId == null) return
        dragOffset += offset
        if (gridState != null) {
            syncDragOffsetWithLayout(gridState)
            updateAutoScrollZone(gridState, autoScrollThresholdPx)
            reorderItemForDrag(gridState, originalPages)
        }
    }

    /**
     * Finalizes the drag interaction and notifies the listener of the new index.
     *
     * @param onResult Callback invoked with the final target index if a valid move occurred.
     */
    fun onDragEnd(onResult: (Int) -> Unit) {
        val finalIndex = currentDraggingIndex
        val pageId = draggedItemPageId
        clearInteractionState()
        if (finalIndex != -1) {
            onResult(finalIndex)
        }
    }

    /**
     * Cancels the drag interaction.
     *
     * When [onResult] is provided, it commits the item to its current transient position so that
     * progress is preserved if the gesture is interrupted (e.g. by a system gesture).
     *
     * @param onResult Optional callback invoked with the final target index.
     */
    fun onDragCancel(onResult: ((Int) -> Unit)? = null) {
        val finalIndex = currentDraggingIndex
        val pageId = draggedItemPageId
        clearInteractionState()
        if (finalIndex != -1 && onResult != null) {
            onResult(finalIndex)
        }
    }

    /**
     * Calculates the auto-scroll fraction in range [-1f, 1f] when dragging near top/bottom viewport
     * bounds.
     *
     * @param gridState The state of the grid to inspect visible item bounds and scroll limits.
     * @param topBound The top boundary (in pixels) of the visible scrollable area.
     * @param bottomBound The bottom boundary (in pixels) of the visible scrollable area.
     * @param threshold The distance from the boundary that activates auto-scrolling.
     * @return Positive fraction for scrolling down, negative for scrolling up, or 0f if outside
     *   hotzones.
     */
    @VisibleForTesting
    fun calculateAutoScrollFraction(
        gridState: LazyGridState,
        topBound: Float,
        bottomBound: Float,
        threshold: Float,
    ): Float {
        if (draggedItemPageId == null || currentDraggingIndex == -1) return 0f
        val layoutInfo = gridState.layoutInfo
        val currentItemInfo =
            layoutInfo.visibleItemsInfo.fastFirstOrNull { it.index == currentDraggingIndex }
                ?: return 0f

        val draggedItemTop = currentItemInfo.offset.y + dragOffset.y
        val draggedItemBottom = draggedItemTop + currentItemInfo.size.height

        val canScrollUp = gridState.canScrollBackward
        val canScrollDown = gridState.canScrollForward

        // Top edge: scroll up / backward
        if (draggedItemTop < topBound + threshold && canScrollUp) {
            val distanceFromEdge = (topBound + threshold - draggedItemTop).coerceAtLeast(0f)
            val fraction = (distanceFromEdge / threshold).coerceIn(0f, 1f)
            return fraction
        }

        // Bottom edge: scroll down / forward
        if (draggedItemBottom > bottomBound - threshold && canScrollDown) {
            val distanceFromEdge = (draggedItemBottom - (bottomBound - threshold)).coerceAtLeast(0f)
            val fraction = (distanceFromEdge / threshold).coerceIn(0f, 1f)
            return -fraction
        }

        return 0f
    }

    /**
     * Adjusts the [dragOffset] after an auto-scroll step so the dragged item maintains its
     * screen position relative to the user's finger.
     *
     * When [gridState], [originalPages], and [autoScrollThresholdPx] are provided, it also
     * refreshes the active [autoScrollZone] and triggers transient reordering.
     */
    fun onAutoScrolled(
        scrollDelta: Float,
        gridState: LazyGridState? = null,
        originalPages: List<WorkspacePage> = emptyList(),
        autoScrollThresholdPx: Float = 0f,
    ) {
        if (draggedItemPageId != null) {
            if (gridState != null) {
                syncDragOffsetWithLayout(gridState)
                updateAutoScrollZone(gridState, autoScrollThresholdPx)
                reorderItemForDrag(gridState, originalPages)
            } else {
                dragOffset = Offset(dragOffset.x, dragOffset.y + scrollDelta)
            }
        }
    }

    /**
     * Updates the active [autoScrollZone] based on the current dragged item position and grid
     * viewport bounds.
     */
    @VisibleForTesting
    fun updateAutoScrollZone(
        gridState: LazyGridState,
        threshold: Float,
    ) {
        val layoutInfo = gridState.layoutInfo
        val viewportTop =
            (layoutInfo.viewportStartOffset + layoutInfo.beforeContentPadding).toFloat()
        val viewportBottom =
            (layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding).toFloat()
        val fraction =
            calculateAutoScrollFraction(gridState, viewportTop, viewportBottom, threshold)
        autoScrollFraction = abs(fraction)
        autoScrollZone =
            when {
                fraction > 0f -> AutoScrollZone.TOP
                fraction < 0f -> AutoScrollZone.BOTTOM
                else -> AutoScrollZone.NONE
            }
    }

    /** Resets all internal interaction variables to their baseline state. */
    private fun clearInteractionState() {
        draggedItemPageId = null
        dragOffset = Offset.Zero
        lastItemOffset = null
        internalReorderedPages = null
        currentDraggingIndex = -1
        autoScrollZone = AutoScrollZone.NONE
        autoScrollFraction = 0f
    }
}
