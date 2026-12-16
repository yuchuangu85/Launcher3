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

import android.graphics.Point
import android.graphics.Rect
import android.util.Size
import android.view.LayoutInflater
import android.widget.LinearLayout
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.organizer.ui.viewmodel.ChooseLayoutMath
import com.android.launcher3.organizer.ui.viewmodel.ChooseLayoutState
import com.android.launcher3.widget.DatabaseWidgetPreviewLoader
import com.android.launcher3.widget.util.WidgetSizes
import com.android.launcher3.widgetpicker.shared.model.WidgetId
import com.android.launcher3.widgetpicker.shared.model.WidgetSizeInfo

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ChooseLayout(
    state: ChooseLayoutState,
    onLayoutSelected: (Int) -> Unit,
    getWidgetPreviewInfo: suspend (WidgetId) -> DatabaseWidgetPreviewLoader.WidgetPreviewInfo?,
    onAdd: () -> Unit,
    onBack: () -> Unit,
) {
    Scaffold(
        containerColor = Color.Transparent,
        content = { padding ->
            val configuration = LocalConfiguration.current
            val screenWidth = configuration.screenWidthDp.dp
            val screenHeight = configuration.screenHeightDp.dp
            val isCompactLandscape = configuration.screenHeightDp < 480
            val renderConfig = if (isCompactLandscape) COMPACT_LANDSCAPE_CONFIG else STANDARD_CONFIG
            Column(
                modifier = Modifier.padding(padding).fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                TitleBar(
                    onBack = onBack,
                    onAdd = if (renderConfig.showAddButtonInTitleBar) onAdd else null,
                    addButtonHeight = renderConfig.addButtonHeight,
                )

                val gridSize =
                    CellLayoutComposeSize(
                        x = state.chooseLayoutGridSize.x,
                        y = state.chooseLayoutGridSize.y,
                    )

                val density = LocalDensity.current
                val (
                    topInsetDp,
                    bottomInsetDp,
                    cellLayoutBorderSpaceHorizontal,
                    cellLayoutBorderSpaceVertical,
                ) = remember(
                    density,
                    state.topInsetPx,
                    state.bottomInsetPx,
                    state.cellLayoutBorderSpacePxX,
                    state.cellLayoutBorderSpacePxY,
                ) {
                    with(density) {
                        listOf(
                            state.topInsetPx.toDp(),
                            state.bottomInsetPx.toDp(),
                            state.cellLayoutBorderSpacePxX.toDp(),
                            state.cellLayoutBorderSpacePxY.toDp(),
                        )
                    }
                }

                val cardSize =
                    remember(
                        screenWidth,
                        screenHeight,
                        topInsetDp,
                        bottomInsetDp,
                        state.cellAspectRatio,
                        state.chooseLayoutGridSize,
                        cellLayoutBorderSpaceHorizontal,
                        cellLayoutBorderSpaceVertical,
                    ) {
                        ChooseLayoutMath.calculateCardSize(
                            screenWidth = screenWidth,
                            screenHeight = screenHeight,
                            topInset = topInsetDp,
                            bottomInset = bottomInsetDp,
                            cellAspectRatio = state.cellAspectRatio,
                            gridColumns = state.chooseLayoutGridSize.x,
                            gridRows = state.chooseLayoutGridSize.y,
                            cellLayoutBorderSpaceHorizontal = cellLayoutBorderSpaceHorizontal,
                            cellLayoutBorderSpaceVertical = cellLayoutBorderSpaceVertical,
                        )
                    }

                val contentPadding = (screenWidth - cardSize.outerWidth) / 2
                val pagerState = rememberPagerState { state.layouts.size }

                LaunchedEffect(pagerState) {
                    snapshotFlow { pagerState.settledPage }
                        .collect { index -> onLayoutSelected(index) }
                }
                Column(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    HorizontalPager(
                        state = pagerState,
                        contentPadding = PaddingValues(horizontal = contentPadding),
                        pageSpacing = ChooseLayoutDimens.carouselItemSpacing,
                        beyondViewportPageCount = 1,
                    ) { i ->
                        LayoutPreview(
                            itemsInScreen = state.layouts[i],
                            gridSize = gridSize,
                            width = cardSize.innerWidth,
                            height = cardSize.innerHeight,
                            spacing =
                                CellLayoutComposeItemSpacing(
                                    cellLayoutBorderSpaceHorizontal,
                                    cellLayoutBorderSpaceVertical,
                                ),
                            state.cellLayoutBorderSpacePxX,
                            state.cellLayoutBorderSpacePxY,
                            state.cellSize,
                            state.widgetPadding,
                            getWidgetPreviewInfo = getWidgetPreviewInfo,
                            isTailored = state.tailoredPageIndices.contains(i),
                            wallpaper = state.wallpaper,
                        )
                    }
                    Spacer(modifier = Modifier.height(renderConfig.spacerBelowPager))
                    PaginationDots(pagerState, state.isWorkspaceDarkText)
                    if (renderConfig.showAddButtonAtBottom) {
                        Spacer(modifier = Modifier.height(ChooseLayoutDimens.spacerBelowDots))
                        AddButton(onAdd, height = renderConfig.addButtonHeight)
                    }
                }
            }
        },
    )
}

@Composable
fun TitleBar(
    onBack: () -> Unit,
    onAdd: (() -> Unit)? = null,
    addButtonHeight: Dp = ChooseLayoutDimens.compactAddButtonHeight,
) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .padding(horizontal = ChooseLayoutDimens.contentSidePadding)
                .padding(top = ChooseLayoutDimens.titleBarTopPadding)
                .height(ChooseLayoutDimens.titleBarHeight)
    ) {
        Box(modifier = Modifier.align(Alignment.CenterStart)) { OrganizerBackButton(onBack) }
        Text(
            text = stringResource(R.string.organizer_choose_layout_title),
            color = Color.White,
            style = MaterialTheme.typography.headlineLargeEmphasized,
            modifier = Modifier.align(Alignment.Center),
        )
        if (onAdd != null) {
            AddButton(
                onClick = onAdd,
                modifier = Modifier.align(Alignment.CenterEnd),
                height = addButtonHeight,
            )
        }
    }
}

@Composable
fun LayoutPreview(
    itemsInScreen: List<ItemInfo>,
    gridSize: CellLayoutComposeSize,
    width: Dp,
    height: Dp,
    spacing: CellLayoutComposeItemSpacing,
    cellLayoutBorderSpacePxX: Int,
    cellLayoutBorderSpacePxY: Int,
    cellSize: Point,
    widgetPadding: Rect,
    getWidgetPreviewInfo: suspend (WidgetId) -> DatabaseWidgetPreviewLoader.WidgetPreviewInfo?,
    isTailored: Boolean = false,
    wallpaper: ImageBitmap? = null,
) {
    Row(
        Modifier.wrapContentSize()
            .clip(RoundedCornerShape(size = ChooseLayoutDimens.previewCornerSize))
            .background(Color(ChooseLayoutDimens.previewPageBackgroundColor))
    ) {
        Box(contentAlignment = Alignment.TopStart) {
            if (wallpaper != null) {
                Image(
                    bitmap = wallpaper,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
            }
            CellLayoutCompose(
                width = width,
                height = height,
                gridSize = gridSize,
                spacing = spacing,
                modifier = Modifier.padding(horizontal = spacing.x, vertical = spacing.y),
            ) {
                for (itemInfo in itemsInScreen) {
                    when (itemInfo) {
                        is LauncherAppWidgetInfo -> {
                            item(
                                cellAndSpan =
                                    ItemLocation(
                                        itemInfo.cellX,
                                        itemInfo.cellY,
                                        spanX = itemInfo.spanX,
                                        spanY = itemInfo.spanY,
                                    )
                            ) { size ->
                                Box(
                                    Modifier.width(size.width).height(size.height),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val idealSize =
                                        remember(
                                            cellLayoutBorderSpacePxX,
                                            cellLayoutBorderSpacePxY,
                                            cellSize,
                                            widgetPadding,
                                            itemInfo.spanX,
                                            itemInfo.spanY,
                                        ) {
                                            WidgetSizes.getWidgetSizePx(
                                                cellLayoutBorderSpacePxX,
                                                cellLayoutBorderSpacePxY,
                                                cellSize,
                                                widgetPadding,
                                                itemInfo.spanX,
                                                itemInfo.spanY,
                                            )
                                        }
                                    WidgetItemPreview(
                                        itemInfo,
                                        cardSize = DpSize(size.width, size.height),
                                        idealSize = idealSize,
                                        getWidgetPreviewInfo,
                                    )
                                }
                            }
                        }
                        is WorkspaceItemInfo -> {
                            item(cellAndSpan = ItemLocation(itemInfo.cellX, itemInfo.cellY)) { size
                                ->
                                Box(
                                    Modifier.width(size.width).height(size.height),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    AppIcon(itemInfo, size.width, size.height)
                                }
                            }
                        }
                        is FolderInfo -> {
                            item(cellAndSpan = ItemLocation(itemInfo.cellX, itemInfo.cellY)) { size
                                ->
                                Box(
                                    Modifier.width(size.width).height(size.height),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    FolderPreviewIcon(itemInfo, size.width, size.height)
                                }
                            }
                        }
                    }
                }
            }
            if (isTailored) {
                val contentColor = colorResource(R.color.materialColorOnPrimaryContainer)
                Box(
                    modifier =
                        Modifier.padding(ChooseLayoutDimens.tailoredBadgeOuterPadding)
                            .background(
                                colorResource(R.color.materialColorPrimaryContainer),
                                RoundedCornerShape(ChooseLayoutDimens.tailoredBadgeCornerRadius),
                            )
                            .padding(
                                horizontal = ChooseLayoutDimens.tailoredBadgeHorizontalPadding,
                                vertical = ChooseLayoutDimens.tailoredBadgeVerticalPadding,
                            )
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_sparkle),
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(ChooseLayoutDimens.tailoredBadgeIconSize),
                        )
                        Spacer(modifier = Modifier.width(ChooseLayoutDimens.tailoredBadgeSpacing))
                        Text(
                            text = stringResource(R.string.organizer_tailored_badge_text),
                            color = contentColor,
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WidgetItemPreview(
    widgetItemInfo: LauncherAppWidgetInfo,
    cardSize: DpSize,
    idealSize: Size,
    getWidgetPreviewInfo: suspend (WidgetId) -> DatabaseWidgetPreviewLoader.WidgetPreviewInfo?,
) {
    val widgetId = WidgetId(widgetItemInfo.targetComponent!!, widgetItemInfo.user)
    val widgetPreviewInfo =
        produceState<DatabaseWidgetPreviewLoader.WidgetPreviewInfo?>(
            initialValue = null,
            widgetId,
        ) {
            value = getWidgetPreviewInfo(widgetId)
        }

    WidgetPreview(
        sizeInfo =
            WidgetSizeInfo(
                spanX = widgetItemInfo.spanX,
                spanY = widgetItemInfo.spanY,
                widthPx = idealSize.width,
                heightPx = idealSize.height,
                containerSpanX = 0,
                containerSpanY = 0,
                containerWidthPx = 0,
                containerHeightPx = 0,
            ),
        widgetInfoPreview = widgetPreviewInfo.value,
        cardSize = cardSize,
    )
}

@Composable
fun AppIcon(item: WorkspaceItemInfo, width: Dp, height: Dp) {
    AndroidView(
        modifier = Modifier.scaleToFit(width, height),
        factory = { context ->
            (LayoutInflater.from(Launcher.ACTIVITY_TRACKER.getCreatedContext())
                    .inflate(R.layout.app_icon, LinearLayout(context), false) as BubbleTextView)
                .apply { applyFromWorkspaceItem(item) }
        },
    )
}

@Composable
fun FolderPreviewIcon(item: FolderInfo, width: Dp, height: Dp) {
    AndroidView(
        modifier = Modifier.scaleToFit(width, height),
        factory = { _ ->
            val launcher = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()
            FolderIcon.inflateFolderAndIcon(R.layout.folder_icon, launcher, null, item)
        },
    )
}

@Composable
fun AddButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = ChooseLayoutDimens.addButtonHeight,
) {
    Button(
        onClick = onClick,
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colorResource(R.color.materialColorSecondaryContainer),
                contentColor = colorResource(R.color.materialColorOnSecondaryContainer),
            ),
        modifier = modifier.height(height),
        shape = ChooseLayoutDimens.addButtonShape,
        contentPadding = PaddingValues(horizontal = 16.dp),
    ) {
        Text(
            text = stringResource(R.string.organizer_add_layout_button_text),
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

object ChooseLayoutDimens {
    val previewInsetHorizontal = 16.dp
    val previewInsetVertical = 28.dp
    val carouselItemSpacing = 16.dp
    val contentSidePadding = 24.dp
    val addButtonHeight = 56.dp
    val addButtonShape = RoundedCornerShape(size = 100.dp)
    val paginationDotsHeight = 48.dp
    val previewPageBackgroundColor = 0x52FFFFFF
    val previewCornerSize = 28.dp
    val outerCardWidthRatio = 0.757f
    val spacerBelowPager = 24.dp
    val spacerBelowDots = 32.dp
    val compactAddButtonHeight = 40.dp
    val landscapeSpacerBelowPager = 8.dp
    val titleBarHeight = 64.dp
    val titleBarTopPadding = 8.dp
    val tailoredBadgeOuterPadding = 16.dp
    val tailoredBadgeHorizontalPadding = 12.dp
    val tailoredBadgeVerticalPadding = 6.dp
    val tailoredBadgeIconSize = 12.dp
    val tailoredBadgeSpacing = 4.dp
    val tailoredBadgeCornerRadius = 100.dp
}

/**
 * A custom layout modifier that measures the child at its natural size, scales its visual
 * representation to fit inside target dimensions, and reports the scaled boundaries to the parent
 * in a single layout pass.
 */
fun Modifier.scaleToFit(targetWidth: Dp, targetHeight: Dp): Modifier =
    this.layout { measurable, constraints ->
        // 1. Measure the child view at its natural, unconstrained bounds
        val placeable = measurable.measure(Constraints())
        if (placeable.width == 0 || placeable.height == 0) {
            return@layout layout(0, 0) {}
        }

        // 2. Calculate the required uniform scale factor to fit within target bounds
        val targetWidthPx = targetWidth.toPx()
        val targetHeightPx = targetHeight.toPx()

        val scaleX = targetWidthPx / placeable.width
        val scaleY = targetHeightPx / placeable.height
        val scale = minOf(scaleX, scaleY)

        val finalWidth = (placeable.width * scale).toInt()
        val finalHeight = (placeable.height * scale).toInt()

        // 3. Report the scaled layout dimensions to parent and place with graphics layer scale
        layout(finalWidth, finalHeight) {
            placeable.placeWithLayer(0, 0) {
                this.scaleX = scale
                this.scaleY = scale
                this.transformOrigin = TransformOrigin(0f, 0f) // Scale from top-left origin
            }
        }
    }

private data class RenderConfig(
    val spacerBelowPager: Dp,
    val showAddButtonInTitleBar: Boolean,
    val showAddButtonAtBottom: Boolean,
    val addButtonHeight: Dp,
)

private val STANDARD_CONFIG =
    RenderConfig(
        spacerBelowPager = ChooseLayoutDimens.spacerBelowPager,
        showAddButtonInTitleBar = false,
        showAddButtonAtBottom = true,
        addButtonHeight = ChooseLayoutDimens.addButtonHeight,
    )

private val COMPACT_LANDSCAPE_CONFIG =
    RenderConfig(
        spacerBelowPager = ChooseLayoutDimens.landscapeSpacerBelowPager,
        showAddButtonInTitleBar = true,
        showAddButtonAtBottom = false,
        addButtonHeight = ChooseLayoutDimens.compactAddButtonHeight,
    )
