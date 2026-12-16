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

import androidx.compose.foundation.lazy.grid.LazyGridItemInfo
import androidx.compose.foundation.lazy.grid.LazyGridLayoutInfo
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.test.ext.junit.runners.AndroidJUnit4

import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class DragAndDropWorkspaceStateTest {

    private lateinit var state: DragAndDropWorkspaceState
    private val originalPages =
        listOf(
            WorkspacePage(screenId = 0, pageId = 0),
            WorkspacePage(screenId = 1, pageId = 1),
            WorkspacePage(screenId = 2, pageId = 2),
        )

    @Before
    fun setUp() {
        state = DragAndDropWorkspaceState()
    }

    @Test
    fun reorderItemForDrag_belowHysteresisThreshold_doesNotTriggerMove() {
        state.onDragStart(1, originalPages)

        val gridState =
            mockGridState(currentIndex = 1, targetIndex = 2, itemSize = IntSize(100, 100))

        state.onDrag(Offset(20f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages[1].pageId).isEqualTo(1)
    }

    @Test
    fun reorderItemForDrag_aboveHysteresisThreshold_triggersMoveAndAdjustsOffset() {
        state.onDragStart(1, originalPages)

        val gridState =
            mockGridState(currentIndex = 1, targetIndex = 2, itemSize = IntSize(100, 100))

        state.onDrag(Offset(65f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages[0].pageId).isEqualTo(0)
        assertThat(displayPages[1].pageId).isEqualTo(2)
        assertThat(displayPages[2].pageId).isEqualTo(1)

        assertThat(state.dragOffset.x).isEqualTo(-35f)
    }

    @Test
    fun reorderItemForDrag_dragFixedFirstPage_doesNotTriggerMove() {
        state.onDragStart(0, originalPages)

        val gridState =
            mockGridState(currentIndex = 0, targetIndex = 1, itemSize = IntSize(100, 100))

        state.onDrag(Offset(70f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages.map { it.pageId }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun reorderItemForDrag_dragTargetIsIndex0_doesNotTriggerMove() {
        state.onDragStart(1, originalPages)

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(100, 0)
                on { size } doReturn IntSize(100, 100)
            }
        val targetItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 0
                on { offset } doReturn IntOffset(0, 0)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem, targetItem)
            }
        val gridState = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo }

        state.onDrag(Offset(-70f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages.map { it.pageId }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun reorderItemForDrag_draggingFromLaterPageOverFixedFirstPage_swapsIntoFirstReorderableSlot() {
        state.onDragStart(2, originalPages)

        val fixedFirstItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 0
                on { offset } doReturn IntOffset(0, 0)
                on { size } doReturn IntSize(100, 100)
            }
        val firstReorderableItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(100, 0)
                on { size } doReturn IntSize(100, 100)
            }
        val draggedItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 2
                on { offset } doReturn IntOffset(0, 100)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn
                    listOf(fixedFirstItem, firstReorderableItem, draggedItem)
            }
        val gridState = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo }

        // Drag from item 2 (offset y=100) up to item 0 (offset y=0, x=0)
        state.onDrag(Offset(0f, -80f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages.map { it.pageId }).containsExactly(0, 2, 1).inOrder()
    }

    @Test
    fun reorderItemForDrag_draggingIntoTopPadding_swapsIntoTopmostReorderableSlot() {
        state.onDragStart(2, originalPages)

        val fixedFirstItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 0
                on { offset } doReturn IntOffset(0, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val firstReorderableItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(100, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val draggedItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 2
                on { offset } doReturn IntOffset(0, 150)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn
                    listOf(fixedFirstItem, firstReorderableItem, draggedItem)
            }
        val gridState = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo }

        // Drag into top padding (above y=50)
        state.onDrag(Offset(0f, -140f))
        state.reorderItemForDrag(gridState, originalPages)

        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages.map { it.pageId }).containsExactly(0, 2, 1).inOrder()
    }

    @Test
    fun reorderItemForDrag_topmostItemIsOffScreen_doesNotSwapWithOffScreenItem() {
        state.onDragStart(2, originalPages)

        val offScreenRow0Item =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(100, -150)
                on { size } doReturn IntSize(100, 100)
            }
        val visibleDraggedItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 2
                on { offset } doReturn IntOffset(0, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { viewportStartOffset } doReturn 0
                on { viewportEndOffset } doReturn 500
                on { visibleItemsInfo } doReturn listOf(offScreenRow0Item, visibleDraggedItem)
            }
        val gridState = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo }

        // Drag up near top of viewport
        state.onDrag(Offset(0f, -60f))
        state.reorderItemForDrag(gridState, originalPages)

        // Item 2 should not swap with off-screen item 1
        val displayPages = state.getDisplayPages(originalPages)
        assertThat(displayPages.map { it.pageId }).containsExactly(0, 1, 2).inOrder()
    }

    @Test
    fun onDragEnd_invokesCallbackWithFinalIndex_andClearsTransientState() {
        state.onDragStart(1, originalPages)

        val gridState =
            mockGridState(currentIndex = 1, targetIndex = 2, itemSize = IntSize(100, 100))
        state.onDrag(Offset(70f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        // Capture result via callback
        var capturedIndex = -1
        state.onDragEnd { capturedIndex = it }

        assertThat(capturedIndex).isEqualTo(2)

        assertThat(state.draggedItemPageId).isNull()
        assertThat(state.dragOffset).isEqualTo(Offset.Zero)

        assertThat(state.getDisplayPages(originalPages)).isSameInstanceAs(originalPages)
    }

    @Test
    fun onDragCancel_returnsToOriginalOrder_immediately() {
        state.onDragStart(1, originalPages)

        val gridState = mockGridState(1, 2, IntSize(100, 100))
        state.onDrag(Offset(70f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        assertThat(state.getDisplayPages(originalPages).map { it.pageId })
            .containsExactly(0, 2, 1)
            .inOrder()

        state.onDragCancel()

        assertThat(state.getDisplayPages(originalPages).map { it.pageId })
            .containsExactly(0, 1, 2)
            .inOrder()
        assertThat(state.draggedItemPageId).isNull()
        assertThat(state.dragOffset).isEqualTo(Offset.Zero)
    }

    @Test
    fun onDragCancel_withCallback_invokesCallbackWithCurrentIndex() {
        state.onDragStart(1, originalPages)
        val gridState = mockGridState(1, 2, IntSize(100, 100))
        state.onDrag(Offset(70f, 0f))
        state.reorderItemForDrag(gridState, originalPages)

        var finalIndex = -1
        state.onDragCancel { finalIndex = it }

        assertThat(finalIndex).isEqualTo(2)
        assertThat(state.draggedItemPageId).isNull()
        assertThat(state.dragOffset).isEqualTo(Offset.Zero)
    }

    @Test
    fun calculateAutoScrollFraction_inTopHotzone_returnsPositiveFraction() {
        state.onDragStart(1, originalPages)
        // Item is at offset y=50, size=100. Top bound=100, threshold=100.
        // draggedItemTop = 50 + (-20) = 30 < 100 + 100 = 200 (in top hotzone)
        state.onDrag(Offset(0f, -20f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 3
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollBackward } doReturn true
            }

        val fraction =
            state.calculateAutoScrollFraction(
                gridState = gridState,
                topBound = 100f,
                bottomBound = 800f,
                threshold = 100f,
            )

        assertThat(fraction).isGreaterThan(0f)
    }

    @Test
    fun calculateAutoScrollFraction_inBottomHotzone_returnsNegativeFraction() {
        state.onDragStart(1, originalPages)
        // Item is at offset y=650, size=100. Bottom bound=800, threshold=100.
        // draggedItemBottom = (650 + 80) + 100 = 830 > 800 - 100 = 700 (in bottom hotzone)
        state.onDrag(Offset(0f, 80f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 650)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 5
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollForward } doReturn true
            }

        val fraction =
            state.calculateAutoScrollFraction(
                gridState = gridState,
                topBound = 100f,
                bottomBound = 800f,
                threshold = 100f,
            )

        assertThat(fraction).isLessThan(0f)
    }

    @Test
    fun calculateAutoScrollFraction_outsideHotzone_returnsZero() {
        state.onDragStart(1, originalPages)
        state.onDrag(Offset(0f, 0f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 400)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 5
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollForward } doReturn true
                on { canScrollBackward } doReturn true
            }

        val fraction =
            state.calculateAutoScrollFraction(
                gridState = gridState,
                topBound = 100f,
                bottomBound = 800f,
                threshold = 100f,
            )

        assertThat(fraction).isEqualTo(0f)
    }

    @Test
    fun onAutoScrolled_updatesDragOffsetY() {
        state.onDragStart(1, originalPages)
        state.onDrag(Offset(10f, 20f))

        state.onAutoScrolled(15f)

        assertThat(state.dragOffset).isEqualTo(Offset(10f, 35f))
    }

    @Test
    fun updateAutoScrollZone_inTopHotzone_setsTopZone() {
        state.onDragStart(1, originalPages)
        state.onDrag(Offset(0f, -20f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 3
                on { viewportStartOffset } doReturn 100
                on { beforeContentPadding } doReturn 0
                on { viewportEndOffset } doReturn 800
                on { afterContentPadding } doReturn 0
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollBackward } doReturn true
            }

        state.updateAutoScrollZone(gridState = gridState, threshold = 100f)

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.TOP)
        assertThat(state.autoScrollFraction).isGreaterThan(0f)
    }

    @Test
    fun updateAutoScrollZone_inBottomHotzone_setsBottomZone() {
        state.onDragStart(1, originalPages)
        state.onDrag(Offset(0f, 80f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 650)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 5
                on { viewportStartOffset } doReturn 100
                on { beforeContentPadding } doReturn 0
                on { viewportEndOffset } doReturn 800
                on { afterContentPadding } doReturn 0
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollForward } doReturn true
            }

        state.updateAutoScrollZone(gridState = gridState, threshold = 100f)

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.BOTTOM)
        assertThat(state.autoScrollFraction).isGreaterThan(0f)
    }

    @Test
    fun updateAutoScrollZone_outsideHotzone_setsNoneZone() {
        state.onDragStart(1, originalPages)
        state.onDrag(Offset(0f, 0f))

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 400)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 5
                on { viewportStartOffset } doReturn 100
                on { beforeContentPadding } doReturn 0
                on { viewportEndOffset } doReturn 800
                on { afterContentPadding } doReturn 0
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollForward } doReturn true
                on { canScrollBackward } doReturn true
            }

        state.updateAutoScrollZone(gridState = gridState, threshold = 100f)

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.NONE)
        assertThat(state.autoScrollFraction).isEqualTo(0f)
    }

    @Test
    fun onDrag_withGridState_automaticallyUpdatesAutoScrollZone() {
        state.onDragStart(1, originalPages)

        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 50)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem)
                on { totalItemsCount } doReturn 3
                on { viewportStartOffset } doReturn 100
                on { beforeContentPadding } doReturn 0
                on { viewportEndOffset } doReturn 800
                on { afterContentPadding } doReturn 0
            }
        val gridState =
            mock<LazyGridState> {
                on { this.layoutInfo } doReturn layoutInfo
                on { canScrollBackward } doReturn true
            }

        state.onDrag(
            offset = Offset(0f, -20f),
            gridState = gridState,
            originalPages = originalPages,
            autoScrollThresholdPx = 100f,
        )

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.TOP)
        assertThat(state.autoScrollFraction).isGreaterThan(0f)
    }

    @Test
    fun onDragCancel_resetsAutoScrollZone() {
        state.onDragStart(1, originalPages)
        state.autoScrollZone = AutoScrollZone.TOP
        state.autoScrollFraction = 0.5f

        state.onDragCancel()

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.NONE)
        assertThat(state.autoScrollFraction).isEqualTo(0f)
    }

    @Test
    fun onDragEnd_resetsAutoScrollZone() {
        state.onDragStart(1, originalPages)
        state.autoScrollZone = AutoScrollZone.BOTTOM
        state.autoScrollFraction = 0.8f

        state.onDragEnd {}

        assertThat(state.autoScrollZone).isEqualTo(AutoScrollZone.NONE)
        assertThat(state.autoScrollFraction).isEqualTo(0f)
    }

    @Test
    fun onAutoScrolled_layoutShifts_adjustsDragOffsetToMaintainScreenPosition() {
        state.onDragStart(1, originalPages)

        val itemAtOldOffset =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 500)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo1 =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(itemAtOldOffset)
                on { viewportStartOffset } doReturn 0
                on { viewportEndOffset } doReturn 1000
            }
        val gridState1 = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo1 }

        state.onDrag(Offset(0f, -50f), gridState = gridState1, originalPages = originalPages)
        assertThat(state.dragOffset).isEqualTo(Offset(0f, -50f))

        // Simulate layout shifting down by 200px (e.g. index normalization or grid scroll)
        val itemAtNewOffset =
            mock<LazyGridItemInfo> {
                on { index } doReturn 1
                on { offset } doReturn IntOffset(0, 700)
                on { size } doReturn IntSize(100, 100)
            }
        val layoutInfo2 =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(itemAtNewOffset)
                on { viewportStartOffset } doReturn 0
                on { viewportEndOffset } doReturn 1000
            }
        val gridState2 = mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo2 }

        state.onAutoScrolled(scrollDelta = 0f, gridState = gridState2, originalPages = originalPages)

        // dragOffset should be adjusted by -200px to maintain screen position at y = 450
        assertThat(state.dragOffset).isEqualTo(Offset(0f, -250f))
    }

    private fun mockGridState(
        currentIndex: Int,
        targetIndex: Int,
        itemSize: IntSize,
    ): LazyGridState {
        val currentItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn currentIndex
                on { offset } doReturn IntOffset(0, 0)
                on { size } doReturn itemSize
            }
        val targetItem =
            mock<LazyGridItemInfo> {
                on { index } doReturn targetIndex
                on { offset } doReturn IntOffset(itemSize.width, 0)
                on { size } doReturn itemSize
            }

        val layoutInfo =
            mock<LazyGridLayoutInfo> {
                on { visibleItemsInfo } doReturn listOf(currentItem, targetItem)
            }

        return mock<LazyGridState> { on { this.layoutInfo } doReturn layoutInfo }
    }
}
