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

package com.android.launcher3.organizer.ui.composable

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateOffsetAsState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridItemScope
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FabPosition
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.core.view.size
import com.android.launcher3.CellLayout
import com.android.launcher3.Flags
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.composelib.components.detectDragGesturesByPointerType
import com.android.launcher3.organizer.ui.view.WorkspacePageSynchronizer
import com.android.launcher3.organizer.ui.viewmodel.AutoScrollZone
import com.android.launcher3.organizer.ui.viewmodel.DragAndDropWorkspaceState
import com.android.launcher3.organizer.ui.viewmodel.WorkspaceOrganizerUiState
import com.android.launcher3.organizer.ui.viewmodel.WorkspacePage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun WorkspaceOrganizer(
    uiState: WorkspaceOrganizerUiState,
    onTransitionProgress: (Float) -> Unit = {},
    onArrowBack: () -> Unit,
    onNavigateToSpaceCreator: () -> Unit,
    onLoadPagePreview: (Int) -> Unit,
    onSelectPage: (Int) -> Unit,
    onMoveWorkspacePage: (Int, Int) -> Unit,
    onMoveSelectedWorkspacePage: (Int) -> Unit,
    onRemoveSelectedWorkspacePage: () -> Unit,
    onUndo: () -> Unit,
) {
    val pageSynchronizer = remember { WorkspacePageSynchronizer() }

    LaunchedEffect(uiState.selectedPageId, uiState.pages) {
        pageSynchronizer.syncCurrentPage(uiState.selectedPageId, uiState.pages)
    }

    val selectedPageIndex =
        remember(uiState.selectedPageId, uiState.pages) {
            uiState.pages.indexOfFirst { it.pageId == uiState.selectedPageId }.coerceAtLeast(0)
        }
    val gridState =
        remember(uiState.pages.isNotEmpty()) {
            LazyGridState(
                firstVisibleItemIndex =
                    (selectedPageIndex / WorkspaceOrganizerDimens.gridColumns) *
                        WorkspaceOrganizerDimens.gridColumns
            )
        }
    val density = LocalDensity.current
    val maxOffsetPx = with(density) { WorkspaceOrganizerDimens.contentVerticalPadding.toPx() }

    val baseColor = colorResource(R.color.materialColorOnPrimaryFixedVariant)
    val topBarBackgroundColor by
        remember(baseColor) {
            derivedStateOf {
                if (gridState.firstVisibleItemIndex > 0) {
                    baseColor
                } else {
                    val offset = gridState.firstVisibleItemScrollOffset.toFloat()
                    val progress = (offset / maxOffsetPx).coerceIn(0f, 1f)
                    baseColor.copy(alpha = progress)
                }
            }
        }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val transitionState = remember {
        MutableTransitionState(initialState = false).apply { targetState = true }
    }
    val transition = rememberTransition(transitionState, label = "Organizer Entry")
    val transitionProgress by
        transition.animateFloat(
            transitionSpec = { organizerSpringSpec() },
            label = "Entry Progress",
        ) { state ->
            if (state) 1f else 0f
        }

    var predictiveBackProgress by remember { mutableFloatStateOf(0f) }
    val entryProgress = transitionProgress * (1f - predictiveBackProgress)

    SideEffect {
        onTransitionProgress(entryProgress)

        // Hide the Launcher's elements during the entry / exit animations according to progress,
        // and remain hidden while Organizer is on screen Drag layer linearly fades from 100%
        // visible at 0% progress, and 0% at 30% progress onwards. Workspace is invisible as soon
        // as home organizer entry animation begins until just before exit ends.
        Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()?.apply {
            dragLayer?.alpha =
                ((LAUNCHER_ELEMENTS_FADE_END_PROGRESS - entryProgress) /
                    LAUNCHER_ELEMENTS_FADE_DURATION)
            workspace?.alpha = if (entryProgress <= 0.01) 1f else 0f
        }
    }

    fun runExitAnimation() {
        transitionState.targetState = false
    }

    PredictiveBackHandler(enabled = transitionState.currentState) { progressFlow ->
        try {
            progressFlow.collect { backEvent -> predictiveBackProgress = backEvent.progress }
            runExitAnimation()
        } catch (e: CancellationException) {
            predictiveBackProgress = 0f
        }
    }

    // Finish OrganizerActivity after the exit animation finishes running.
    if (!transitionState.targetState && !transitionState.currentState) {
        SideEffect { onArrowBack() }
    }

    val organizerChromeAlpha = {
        if (entryProgress < ORGANIZER_CHROME_FADE_START_PROGRESS) {
            0f
        } else {
            (entryProgress - ORGANIZER_CHROME_FADE_START_PROGRESS) / ORGANIZER_CHROME_FADE_DURATION
        }
    }

    Scaffold(
        containerColor = Color.Transparent,
        modifier = Modifier.fillMaxSize(),
        floatingActionButton = {
            if (uiState.pages.size > 1) {
                Box(modifier = Modifier.graphicsLayer { alpha = organizerChromeAlpha() }) {
                    FloatingMenu(
                        pages = uiState.pages,
                        selectedPageId = uiState.selectedPageId,
                        onMoveSelectedWorkspacePage = onMoveSelectedWorkspacePage,
                        onRemoveSelectedWorkspacePage = { showDeleteDialog = true },
                    )
                }
            }
        },
        floatingActionButtonPosition = FabPosition.Center,
        topBar = {
            Box(
                modifier =
                    Modifier.fillMaxWidth().background(topBarBackgroundColor).graphicsLayer {
                        alpha = organizerChromeAlpha()
                    }
            ) {
                CenterAlignedTopAppBar(
                    modifier =
                        Modifier.padding(
                            start = WorkspaceOrganizerDimens.contentHorizontalPadding,
                            top = 0.dp,
                            end = WorkspaceOrganizerDimens.contentHorizontalPadding,
                            bottom = 0.dp,
                        ),
                    colors =
                        TopAppBarDefaults.topAppBarColors(
                            containerColor = Color.Transparent,
                            scrolledContainerColor = Color.Transparent,
                        ),
                    title = {},
                    navigationIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            OrganizerCloseButton(::runExitAnimation)
                            if (uiState.hasPendingAction) {
                                Spacer(modifier = Modifier.width(24.dp))
                                OrganizerUndoButton(onUndo)
                            }
                        }
                    },
                    actions = {
                        if (Flags.condoPlanner()) {
                            OrganizerAddScreenButton(onNavigateToSpaceCreator)
                        }
                    },
                )
            }
        },
    ) { padding ->
        WorkspaceOrganizerContent(
            uiState = uiState,
            padding = padding,
            selectedPageIndex = selectedPageIndex,
            onNavigateToSpaceCreator = onNavigateToSpaceCreator,
            gridState = gridState,
            onLoadPagePreview = onLoadPagePreview,
            onSelectPage = onSelectPage,
            onMoveWorkspacePage = onMoveWorkspacePage,
            progress = { entryProgress },
            organizerChromeAlpha = organizerChromeAlpha,
        )
    }

    if (showDeleteDialog) {
        DeleteConfirmationOverlay(
            onConfirm = {
                onRemoveSelectedWorkspacePage()
                showDeleteDialog = false
            },
            onCancel = { showDeleteDialog = false },
        )
    }
}

@Composable
private fun WorkspaceOrganizerContent(
    uiState: WorkspaceOrganizerUiState,
    padding: PaddingValues,
    selectedPageIndex: Int,
    onNavigateToSpaceCreator: () -> Unit,
    gridState: LazyGridState,
    onLoadPagePreview: (Int) -> Unit,
    onSelectPage: (Int) -> Unit,
    onMoveWorkspacePage: (Int, Int) -> Unit,
    progress: () -> Float,
    organizerChromeAlpha: () -> Float,
) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val containerSizePx = with(density) { Size(maxWidth.toPx(), maxHeight.toPx()) }
        val targetPageDimensions = calculateTargetPageDimensions(containerSizePx)
        val topPaddingPx = with(density) { padding.calculateTopPadding().toPx() }

        val pageWidth =
            remember(maxWidth) {
                val gridWidth = maxWidth - WorkspaceOrganizerDimens.contentHorizontalPadding * 2
                (gridWidth - WorkspaceOrganizerDimens.workspaceOrganizerSpacing) / 2
            }
        val pageHeight =
            remember(pageWidth, targetPageDimensions.aspectRatio) {
                pageWidth / targetPageDimensions.aspectRatio
            }
        val dragAndDropState = remember { DragAndDropWorkspaceState() }
        val autoScrollThresholdPx =
            with(density) { WorkspaceOrganizerDimens.dragAutoScrollThreshold.toPx() }
        val maxAutoScrollSpeedPxPerSec =
            with(density) { WorkspaceOrganizerDimens.dragAutoScrollMaxSpeed.toPx() }

        DragAutoScrollEffect(
            dragAndDropState = dragAndDropState,
            gridState = gridState,
            pages = uiState.pages,
            autoScrollThresholdPx = autoScrollThresholdPx,
            maxAutoScrollSpeedPxPerSec = maxAutoScrollSpeedPxPerSec,
        )

        ScrollToSelectedPageEffect(
            selectedPageIndex = selectedPageIndex,
            pages = uiState.pages,
            gridState = gridState,
            dragAndDropState = dragAndDropState,
        )

        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(WorkspaceOrganizerDimens.gridColumns),
            horizontalArrangement = spacedBy(WorkspaceOrganizerDimens.workspaceOrganizerSpacing),
            verticalArrangement = spacedBy(WorkspaceOrganizerDimens.workspaceOrganizerSpacing),
            contentPadding =
                PaddingValues(
                    start = WorkspaceOrganizerDimens.contentHorizontalPadding,
                    top =
                        padding.calculateTopPadding() +
                            WorkspaceOrganizerDimens.contentVerticalPadding,
                    end = WorkspaceOrganizerDimens.contentHorizontalPadding,
                    bottom =
                        padding.calculateBottomPadding() +
                            WorkspaceOrganizerDimens.floatingMenuHeight +
                            WorkspaceOrganizerDimens.contentVerticalPadding +
                            WorkspaceOrganizerDimens.floatingMenuPadding.calculateTopPadding() +
                            WorkspaceOrganizerDimens.floatingMenuPadding.calculateBottomPadding(),
                ),
            modifier = Modifier.fillMaxSize(),
        ) {
            val selectedPageId = uiState.selectedPageId
            val displayPages = dragAndDropState.getDisplayPages(uiState.pages)
            itemsIndexed(displayPages, key = { _, item -> item.pageId }) { index, item ->
                val focusedPageIndex = selectedPageIndex
                WorkspaceOrganizerPage(
                    page = item,
                    isSelected = item.pageId == selectedPageId,
                    isSelectable = index > 0,
                    onLoadPreview = { onLoadPagePreview(item.pageId) },
                    onClick = { onSelectPage(item.pageId) },
                    organizerChromeAlpha = organizerChromeAlpha,
                    pageWidth = pageWidth,
                    pageHeight = pageHeight,
                    modifier =
                        Modifier.graphicsLayer {
                                alpha = if (index == focusedPageIndex) 1f else progress()
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            }
                            .carouselToGridTransition(
                                index = index,
                                focusedPageIndex = { focusedPageIndex },
                                progress = progress,
                                containerSizePx = containerSizePx,
                                topPaddingPx = topPaddingPx,
                                targetPageDimensions = targetPageDimensions,
                            )
                            .then(
                                if (index == 0) {
                                    Modifier
                                } else {
                                    reorderableItem(
                                        state = dragAndDropState,
                                        gridState = gridState,
                                        page = item,
                                        originalPages = uiState.pages,
                                        autoScrollThresholdPx = autoScrollThresholdPx,
                                        onDragStart = { onSelectPage(item.pageId) },
                                        onDragEnd = { toIndex ->
                                            onMoveWorkspacePage(item.pageId, toIndex)
                                        },
                                    )
                                }
                            ),
                )
            }
            if (Flags.condoPlanner()) {
                item {
                    WorkspaceOrganizerAddPage(
                        progress = progress,
                        organizerChromeAlpha = organizerChromeAlpha,
                        onAddClick = onNavigateToSpaceCreator,
                        pageWidth = pageWidth,
                        pageHeight = pageHeight,
                    )
                }
            }
        }
    }
}

/** Handles reordering interaction and visual effects for a workspace page item. */
@Composable
fun LazyGridItemScope.reorderableItem(
    state: DragAndDropWorkspaceState,
    gridState: LazyGridState,
    page: WorkspacePage,
    originalPages: List<WorkspacePage>,
    autoScrollThresholdPx: Float,
    onDragStart: () -> Unit,
    onDragEnd: (Int) -> Unit,
): Modifier {
    val currentPages by rememberUpdatedState(originalPages)
    val isDragging = state.draggedItemPageId == page.pageId
    val scale by animateFloatAsState(if (isDragging) 1.1f else 1f, label = "dragScale")

    val animatedOffset by
        animateOffsetAsState(
            targetValue = if (isDragging) state.dragOffset else Offset.Zero,
            animationSpec = organizerSpringSpec(),
            label = "dragOffset",
        )

    return Modifier.then(
            if (isDragging) {
                Modifier.zIndex(1f)
            } else {
                Modifier.animateItem(
                        fadeInSpec = null,
                        fadeOutSpec = null,
                        placementSpec = organizerSpringSpec(),
                    )
                    .zIndex(0f)
            }
        )
        .graphicsLayer {
            this.scaleX = scale
            this.scaleY = scale
            val currentOffset = if (isDragging) state.dragOffset else animatedOffset
            translationX = currentOffset.x
            translationY = currentOffset.y
        }
        .pointerInput(page.pageId, state) {
            val handleDragStart: (Offset) -> Unit = {
                onDragStart()
                state.onDragStart(page.pageId, currentPages)
            }
            val handleDragEnd: () -> Unit = {
                state.onDragEnd(onDragEnd)
            }
            val handleDragCancel: () -> Unit = {
                state.onDragCancel(onDragEnd)
            }
            val handleDrag: (PointerInputChange, Offset) -> Unit = { change, dragAmount ->
                if (state.draggedItemPageId == page.pageId) {
                    change.consume()
                    state.onDrag(
                        offset = dragAmount,
                        gridState = gridState,
                        originalPages = currentPages,
                        autoScrollThresholdPx = autoScrollThresholdPx,
                    )
                }
            }
            if (Flags.enableCursorDrivenWorkflows()) {
                detectDragGesturesByPointerType(
                    onDragStart = { offset, _ -> handleDragStart(offset) },
                    onDragEnd = handleDragEnd,
                    onDragCancel = handleDragCancel,
                    onDrag = handleDrag,
                )
            } else {
                detectDragGesturesAfterLongPress(
                    onDragStart = handleDragStart,
                    onDragEnd = handleDragEnd,
                    onDragCancel = handleDragCancel,
                    onDrag = { change, dragAmount -> handleDrag(change, dragAmount) },
                )
            }
        }
}

/**
 * Automatically scrolls the grid when the selected page changes to keep it in view.
 */
@Composable
private fun ScrollToSelectedPageEffect(
    selectedPageIndex: Int,
    pages: List<WorkspacePage>,
    gridState: LazyGridState,
    dragAndDropState: DragAndDropWorkspaceState,
) {
    LaunchedEffect(selectedPageIndex, pages) {
        if (dragAndDropState.draggedItemPageId != null) return@LaunchedEffect
        if (pages.isEmpty() || selectedPageIndex !in pages.indices) {
            return@LaunchedEffect
        }

        val layoutInfo = gridState.layoutInfo
        val visibleItem =
            layoutInfo.visibleItemsInfo.firstOrNull { it.index == selectedPageIndex }

        val viewportTop = layoutInfo.viewportStartOffset + layoutInfo.beforeContentPadding
        val viewportBottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding

        if (visibleItem != null) {
            val itemTop = visibleItem.offset.y
            val itemBottom = itemTop + visibleItem.size.height

            if (itemTop < viewportTop) {
                val scrollDelta = (itemTop - viewportTop).toFloat()
                gridState.animateScrollBy(scrollDelta)
            } else if (itemBottom > viewportBottom) {
                val scrollDelta = (itemBottom - viewportBottom).toFloat()
                gridState.animateScrollBy(scrollDelta)
            }
        } else {
            val rowStartIndex =
                (selectedPageIndex / WorkspaceOrganizerDimens.gridColumns) *
                    WorkspaceOrganizerDimens.gridColumns
            gridState.animateScrollToItem(rowStartIndex)
        }
    }
}

/**
 * Automatically scrolls the grid when a page is dragged near the top or bottom viewport bounds.
 */
@Composable
private fun DragAutoScrollEffect(
    dragAndDropState: DragAndDropWorkspaceState,
    gridState: LazyGridState,
    pages: List<WorkspacePage>,
    autoScrollThresholdPx: Float,
    maxAutoScrollSpeedPxPerSec: Float,
) {
    val currentPages by rememberUpdatedState(pages)
    LaunchedEffect(dragAndDropState.autoScrollZone) {
        if (dragAndDropState.autoScrollZone == AutoScrollZone.NONE) return@LaunchedEffect

        gridState.scroll(MutatePriority.UserInput) {
            var lastFrameTimeNanos = 0L
            while (dragAndDropState.autoScrollZone != AutoScrollZone.NONE) {
                withFrameNanos { frameTimeNanos ->
                    val dtNanos =
                        if (lastFrameTimeNanos == 0L) {
                            16_000_000L
                        } else {
                            (frameTimeNanos - lastFrameTimeNanos).coerceAtMost(32_000_000L)
                        }
                    lastFrameTimeNanos = frameTimeNanos
                    val dtSeconds = dtNanos / 1_000_000_000f

                    val speedFraction = dragAndDropState.autoScrollFraction
                    val directionDelta =
                        when (dragAndDropState.autoScrollZone) {
                            AutoScrollZone.TOP ->
                                -maxAutoScrollSpeedPxPerSec * speedFraction * dtSeconds
                            AutoScrollZone.BOTTOM ->
                                maxAutoScrollSpeedPxPerSec * speedFraction * dtSeconds
                            AutoScrollZone.NONE -> 0f
                        }

                    if (directionDelta != 0f) {
                        val consumed = scrollBy(directionDelta)
                        if (consumed != 0f) {
                            dragAndDropState.onAutoScrolled(
                                scrollDelta = consumed,
                                gridState = gridState,
                                originalPages = currentPages,
                                autoScrollThresholdPx = autoScrollThresholdPx,
                            )
                        } else {
                            dragAndDropState.autoScrollZone = AutoScrollZone.NONE
                            dragAndDropState.autoScrollFraction = 0f
                        }
                    }
                }
            }
        }
    }
}
/** Consolidates layout and visual styling for a workspace page container. */
private fun Modifier.workspacePageContainer(
    pageWidth: Dp,
    pageHeight: Dp,
    backgroundColor: Color,
    organizerChromeAlpha: () -> Float = { 1f },
) =
    this.width(pageWidth)
        .height(pageHeight)
        .background(
            color = backgroundColor.copy(alpha = backgroundColor.alpha * organizerChromeAlpha()),
            shape = RoundedCornerShape(size = WorkspaceOrganizerDimens.workspaceCornerSize),
        )

// Custom Modifier extension for selection border with gap
private fun Modifier.selectionBorder(
    isSelected: Boolean,
    borderColor: Color,
    borderWidth: Dp,
    gap: Dp,
    cornerRadius: Dp,
    organizerChromeAlpha: () -> Float = { 1f },
): Modifier =
    if (isSelected) {
        this.drawBehind {
            val borderAndGapPx = (borderWidth + gap).toPx()
            val outerCornerRadiusPx = (cornerRadius + borderWidth + gap).toPx()

            drawRoundRect(
                color = borderColor.copy(alpha = borderColor.alpha * organizerChromeAlpha()),
                topLeft = Offset(-borderAndGapPx, -borderAndGapPx),
                size = Size(size.width + borderAndGapPx * 2, size.height + borderAndGapPx * 2),
                style = Stroke(width = borderWidth.toPx()),
                cornerRadius = CornerRadius(outerCornerRadiusPx),
            )
        }
    } else {
        this
    }

/** Renders an individual workspace page preview item within the organizer grid. */
@Composable
private fun WorkspaceOrganizerPage(
    page: WorkspacePage,
    isSelected: Boolean,
    isSelectable: Boolean,
    onLoadPreview: () -> Unit,
    onClick: () -> Unit,
    organizerChromeAlpha: () -> Float,
    pageWidth: Dp,
    pageHeight: Dp,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    LaunchedEffect(page.pageId) { onLoadPreview() }

    val pageBackgroundColor = colorResource(R.color.materialColorPrimaryFixed).copy(alpha = 0.28f)
    val cornerShape = RoundedCornerShape(WorkspaceOrganizerDimens.workspaceCornerSize)

    Box(
        modifier =
            modifier
                .workspacePageContainer(
                    pageWidth = pageWidth,
                    pageHeight = pageHeight,
                    backgroundColor =
                        if (isSelectable) {
                            pageBackgroundColor
                        } else {
                            Color.Transparent
                        },
                    organizerChromeAlpha = organizerChromeAlpha,
                )
                .then(
                    if (!isSelectable) {
                        Modifier.border(
                            width = 1.dp,
                            color =
                                pageBackgroundColor.copy(
                                    alpha = pageBackgroundColor.alpha * organizerChromeAlpha()
                                ),
                            shape = cornerShape,
                        )
                    } else {
                        Modifier
                    }
                )
                .selectionBorder(
                    isSelected = isSelected && isSelectable,
                    borderColor = colorResource(R.color.materialColorSecondaryFixed),
                    borderWidth = 3.dp,
                    gap = 2.dp,
                    cornerRadius = WorkspaceOrganizerDimens.workspaceCornerSize,
                    organizerChromeAlpha = organizerChromeAlpha,
                )
                .then(
                    if (isSelectable) {
                        Modifier.clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick,
                        )
                    } else {
                        Modifier
                    }
                )
    ) {
        if (page.renderNode?.hasDisplayList() == true) {
            Canvas(
                modifier =
                    Modifier.fillMaxSize()
                        .clip(RoundedCornerShape(WorkspaceOrganizerDimens.workspaceCornerSize))
            ) {
                drawIntoCanvas { canvas ->
                    page.renderNode.apply {
                        if (width > 0 && height > 0) {
                            setPivotX(0f)
                            setPivotY(0f)
                            setScaleX(size.width / width.toFloat())
                            setScaleY(size.height / height.toFloat())
                            canvas.nativeCanvas.drawRenderNode(this)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceOrganizerAddPage(
    progress: () -> Float,
    organizerChromeAlpha: () -> Float,
    onAddClick: () -> Unit,
    pageWidth: Dp,
    pageHeight: Dp,
) {
    val addPageBackgroundColor =
        colorResource(R.color.materialColorPrimaryFixed).copy(alpha = 0.28f)
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.graphicsLayer {
                    val currentProgress = progress()
                    alpha = currentProgress
                }
                .workspacePageContainer(
                    pageWidth = pageWidth,
                    pageHeight = pageHeight,
                    backgroundColor = addPageBackgroundColor,
                    organizerChromeAlpha = organizerChromeAlpha,
                )
                .clickable { onAddClick() },
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_workspace_organizer_add_page_icon),
            contentDescription = "Create screen",
            tint = Color.White,
            modifier = Modifier.size(WorkspaceOrganizerDimens.workspaceAddButtonSize),
        )
    }
}

@Composable
private fun FloatingMenu(
    pages: List<WorkspacePage>,
    selectedPageId: Int,
    onMoveSelectedWorkspacePage: (Int) -> Unit,
    onRemoveSelectedWorkspacePage: () -> Unit,
) {
    val selectedPageIndex = pages.indexOfFirst { it.pageId == selectedPageId }

    val showArrows = selectedPageIndex != -1
    val isSecondPage = selectedPageIndex == 1
    val isLastPage = selectedPageIndex == pages.lastIndex

    Row(
        modifier =
            Modifier.wrapContentWidth()
                .height(WorkspaceOrganizerDimens.floatingMenuHeight)
                .background(
                    color = colorResource(R.color.materialColorSurfaceContainer),
                    shape =
                        RoundedCornerShape(
                            size = WorkspaceOrganizerDimens.IconButtonIconContainerRadius
                        ),
                )
                .padding(WorkspaceOrganizerDimens.floatingMenuPadding),
        horizontalArrangement = spacedBy(WorkspaceOrganizerDimens.SpaceExtraSmallNone),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showArrows) {
            NavigationArrows(
                isFirstPage = isSecondPage,
                isLastPage = isLastPage,
                onPrevClick = { onMoveSelectedWorkspacePage(-1) },
                onNextClick = { onMoveSelectedWorkspacePage(1) },
            )
        }
        DeleteWorkspace(onDeleteClick = onRemoveSelectedWorkspacePage)
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun DeleteWorkspace(onDeleteClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.width(96.dp)
                .height(40.dp)
                .background(
                    color = colorResource(R.color.materialColorPrimaryContainer),
                    shape = RoundedCornerShape(100.dp),
                )
                .clip(RoundedCornerShape(100.dp))
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onDeleteClick,
                ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_workspace_organizer_delete_icon),
                contentDescription = null,
                tint = colorResource(R.color.materialColorOnPrimaryContainer),
                modifier = Modifier.size(WorkspaceOrganizerDimens.floatingMenuIconSize),
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = "Delete",
                color = colorResource(R.color.materialColorOnPrimaryContainer),
                style = MaterialTheme.typography.titleSmallEmphasized,
            )
        }
    }
}

@Composable
private fun NavigationArrows(
    isFirstPage: Boolean,
    isLastPage: Boolean,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
) {
    if (isFirstPage && isLastPage) {
        return
    }
    val tint = colorResource(R.color.materialColorOnPrimaryContainer)
    val iconBackground = colorResource(R.color.materialColorPrimaryContainer)

    if (isFirstPage) {
        SingleArrowButton(
            iconRes = R.drawable.ic_workspace_organizer_end_arrow,
            contentDescription = "Next workspace",
            onClick = onNextClick,
            tint = tint,
            background = iconBackground,
        )
    } else if (isLastPage) {
        SingleArrowButton(
            iconRes = R.drawable.ic_workspace_organizer_start_arrow,
            contentDescription = "Previous workspace",
            onClick = onPrevClick,
            tint = tint,
            background = iconBackground,
        )
    } else {
        DoubleArrowButtons(
            onPrevClick = onPrevClick,
            onNextClick = onNextClick,
            tint = tint,
            background = iconBackground,
        )
    }
}

@Composable
private fun SingleArrowButton(
    iconRes: Int,
    contentDescription: String,
    onClick: () -> Unit,
    tint: Color,
    background: Color,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.width(96.dp)
                .height(40.dp)
                .background(color = background, shape = RoundedCornerShape(100.dp))
                .clip(RoundedCornerShape(100.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                ),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(WorkspaceOrganizerDimens.floatingMenuIconSize),
        )
    }
}

@Composable
private fun DoubleArrowButtons(
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    tint: Color,
    background: Color,
) {
    val leftShape =
        RoundedCornerShape(topStart = 24.dp, topEnd = 8.dp, bottomStart = 24.dp, bottomEnd = 8.dp)
    val rightShape =
        RoundedCornerShape(topStart = 8.dp, topEnd = 24.dp, bottomStart = 8.dp, bottomEnd = 24.dp)
    Row(
        Modifier.wrapContentSize().padding(all = 0.dp),
        horizontalArrangement =
            spacedBy(WorkspaceOrganizerDimens.navigationArrowsSpacing, Alignment.Start),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.width(46.dp)
                    .height(40.dp)
                    .background(color = background, shape = leftShape)
                    .clip(leftShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onPrevClick,
                    ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_workspace_organizer_start_arrow),
                contentDescription = "Previous workspace",
                tint = tint,
                modifier = Modifier.size(WorkspaceOrganizerDimens.floatingMenuIconSize),
            )
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.width(46.dp)
                    .height(40.dp)
                    .background(color = background, shape = rightShape)
                    .clip(rightShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onNextClick,
                    ),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_workspace_organizer_end_arrow),
                contentDescription = "Next workspace",
                tint = tint,
                modifier = Modifier.size(WorkspaceOrganizerDimens.floatingMenuIconSize),
            )
        }
    }
}

object WorkspaceOrganizerDimens {
    val gridColumns = 2
    val workspaceCornerSize = 24.dp
    val IconButtonIconContainerRadius: Dp = 360.dp
    val SpaceExtraSmallNone: Dp = 12.dp
    val contentHorizontalPadding = 28.dp
    val contentVerticalPadding = 24.dp
    val workspacePageHeight = 278.dp
    val workspacePageWidth = 170.dp
    val workspaceOrganizerSpacing = 16.dp
    val workspaceAddButtonSize = 24.dp
    val floatingMenuIconSize = 24.dp
    val floatingMenuHeight = 64.dp
    val floatingMenuPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 8.dp)
    val navigationArrowsSpacing = 4.dp
    val dragAutoScrollThreshold = 64.dp
    val dragAutoScrollMaxSpeed = 600.dp
}

/**
 * Custom layout modifier to calculate and apply spatial coordinates mapping for the transition.
 * Interpolates size scale, translation offsets, and alpha curves between horizontal carousel
 * layouts (start) and vertical grid slots (end) without triggering recompositions.
 */
fun Modifier.carouselToGridTransition(
    index: Int,
    focusedPageIndex: () -> Int,
    progress: () -> Float,
    containerSizePx: Size,
    topPaddingPx: Float,
    targetPageDimensions: TargetPageDimensions,
): Modifier =
    this.graphicsLayer {
        val currentProgress = progress()
        val remaining = 1f - currentProgress
        val currentFocusedPageIndex = focusedPageIndex()

        val screenWidth = containerSizePx.width

        val contentHorizontalPadding = WorkspaceOrganizerDimens.contentHorizontalPadding.toPx()
        val contentVerticalPadding = WorkspaceOrganizerDimens.contentVerticalPadding.toPx()
        val spacing = WorkspaceOrganizerDimens.workspaceOrganizerSpacing.toPx()

        val topPadding = topPaddingPx + contentVerticalPadding

        val col = index % 2
        val row = index / 2

        val gridWidth = screenWidth - contentHorizontalPadding * 2
        val columnWidth = (gridWidth - spacing) / 2

        val slotLeftX = contentHorizontalPadding + col * (columnWidth + spacing)
        val slotTopY = topPadding + row * (size.height + spacing)

        val slotCenterX = slotLeftX + size.width / 2
        val slotCenterY = slotTopY + size.height / 2

        val carouselCenterX =
            targetPageDimensions.centerX + (index - currentFocusedPageIndex) * screenWidth
        val carouselCenterY = targetPageDimensions.centerY

        scaleX = lerp(targetPageDimensions.width / size.width, 1f, currentProgress)
        scaleY = lerp(targetPageDimensions.height / size.height, 1f, currentProgress)
        translationX = (carouselCenterX - slotCenterX) * remaining
        translationY = (carouselCenterY - slotCenterY) * remaining
    }

private fun lerp(start: Float, stop: Float, fraction: Float): Float {
    return start + fraction * (stop - start)
}

// Private transition constants
private const val ORGANIZER_SPRING_DAMPING = 0.8f
private const val ORGANIZER_SPRING_STIFFNESS = 800f

private fun <T> organizerSpringSpec(): SpringSpec<T> =
    spring(dampingRatio = ORGANIZER_SPRING_DAMPING, stiffness = ORGANIZER_SPRING_STIFFNESS)

private const val ORGANIZER_CHROME_FADE_START_PROGRESS = 0.70f
private const val ORGANIZER_CHROME_FADE_DURATION = 0.30f
private const val LAUNCHER_ELEMENTS_FADE_END_PROGRESS = 0.30f
private const val LAUNCHER_ELEMENTS_FADE_DURATION = 0.30f

/**
 * Resolves the target size and screen-space center coordinates of the visible workspace page.
 *
 * Maps absolute screen coordinates from the active background CellLayout view to the local Compose
 * window coordinate space. This ensures pixel-perfect alignment of the transition card across
 * different screen layouts, split-screen bounds, and device form factors.
 *
 * If the background view is not yet initialized or laid out, it returns fallback default dimensions
 * centered inside the Compose container.
 */
@VisibleForTesting
@Composable
fun calculateTargetPageDimensions(containerSize: Size): TargetPageDimensions {
    val localView = LocalView.current
    val defaultPageDimensions =
        remember(containerSize) {
            TargetPageDimensions(
                width = containerSize.width,
                height = containerSize.height,
                centerX = containerSize.width / 2f,
                centerY = containerSize.height / 2f,
            )
        }

    return remember(localView, containerSize) {
        val workspace = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()?.workspace
        val cellLayout =
            workspace?.getChildAt(workspace.currentPage) as? CellLayout
                ?: return@remember defaultPageDimensions

        val cellLocation = IntArray(2).apply { cellLayout.getLocationOnScreen(this) }
        val organizerLocation = IntArray(2).apply { localView.getLocationOnScreen(this) }

        val relativeLeft = (cellLocation[0] - organizerLocation[0]).toFloat()
        val relativeTop = (cellLocation[1] - organizerLocation[1]).toFloat()

        val width = cellLayout.width.toFloat()
        val height = cellLayout.height.toFloat()

        TargetPageDimensions(
            width = width,
            height = height,
            centerX = relativeLeft + width / 2f,
            centerY = relativeTop + height / 2f,
        )
    }
}

data class TargetPageDimensions(
    val width: Float,
    val height: Float,
    val centerX: Float,
    val centerY: Float,
    val aspectRatio: Float = if (height > 0f) width / height else 1f,
)
