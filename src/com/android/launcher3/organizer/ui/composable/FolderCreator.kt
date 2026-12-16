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

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import com.android.launcher3.R
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.ui.viewmodel.FolderCreatorViewModel
import com.android.launcher3.organizer.ui.viewmodel.FolderCreatorState
import com.android.launcher3.organizer.ui.viewmodel.FolderTopicData
import com.android.launcher3.util.SimpleBlurHelper

val LocalIsBlurEnabled = staticCompositionLocalOf { false }

/** Composable that displays a modal bottom sheet for folder creation. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderCreator(viewModel: FolderCreatorViewModel, onDismiss: () -> Unit) {
    val state by viewModel.state.collectAsState()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val view = LocalView.current
    val isBlurEnabled = remember(view) { viewModel.blurHelper.isBlurEnabled(view.context) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color.Transparent,
        scrimColor = Color.Transparent,
        dragHandle = null,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        CompositionLocalProvider(LocalIsBlurEnabled provides isBlurEnabled) {
            FolderCreatorContent(
                state = state,
                blurHelper = viewModel.blurHelper,
                onTopicClick = { topic -> viewModel.toggleSelection(topic) },
                onToggleRemoveDuplicates = { viewModel.toggleRemoveDuplicates() },
                onAddClick = { topics -> viewModel.generateFolders(topics) },
                onDismiss = onDismiss,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FolderCreatorContent(
    state: FolderCreatorState,
    blurHelper: SimpleBlurHelper,
    onTopicClick: (Topic) -> Unit,
    onToggleRemoveDuplicates: () -> Unit,
    onAddClick: (List<Topic>) -> Unit,
    onDismiss: () -> Unit,
    initialAttemptedAdd: Boolean = false,
) {
    var attemptedAdd by remember { mutableStateOf(initialAttemptedAdd) }
    val view = LocalView.current
    val density = LocalDensity.current
    val blurRadius = remember(density) { with(density) { 60.dp.roundToPx() } }
    val cornerRadiusPx = remember(density) { with(density) { 28.dp.roundToPx().toFloat() } }

    val isBlurEnabled = LocalIsBlurEnabled.current
    val blurDrawable =
        remember(view, isBlurEnabled) {
            if (isBlurEnabled) {
                blurHelper.createBlurDrawable(view, blurRadius, cornerRadiusPx)
            } else {
                null
            }
        }

    val se0Argb = colorResource(R.color.customColorSurfaceEffect0).toArgb()
    val se1Argb = colorResource(R.color.customColorSurfaceEffect1).toArgb()
    val noBlurFallback = colorResource(R.color.materialColorSurfaceContainerLow)
    val containerColor =
        remember(se0Argb, se1Argb, blurDrawable, noBlurFallback) {
            val composited = Color(ColorUtils.compositeColors(se0Argb, se1Argb))
            if (blurDrawable == null) {
                noBlurFallback
            } else {
                composited
            }
        }
    val shape = RoundedCornerShape(topStart = cornerRadiusPx, topEnd = cornerRadiusPx)

    Surface(
        modifier =
            Modifier.fillMaxWidth().clip(shape).drawBehind {
                blurDrawable?.let {
                    it.setBounds(0, 0, size.width.toInt(), size.height.toInt())
                    drawIntoCanvas { canvas -> it.draw(canvas.nativeCanvas) }
                }
            },
        color = containerColor,
        shape = shape,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(bottom = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            BottomSheetDefaults.DragHandle(color = colorResource(R.color.materialColorOutline))
            TitleSection(isLoading = state.isLoading)
            if (state.isLoading) {
                FolderLoadingRow()
            } else {
                if (state.topics.isEmpty()) {
                    FolderErrorState()
                } else {
                    FolderList(
                        state = state,
                        onFolderClick = { topic ->
                            attemptedAdd = false
                            onTopicClick(topic)
                        },
                    )
                    DuplicatesOption(state, onToggleRemoveDuplicates)
                    WarningText(
                        visible = attemptedAdd && state.selectedTopics.isEmpty(),
                        modifier = Modifier.align(Alignment.Start).padding(start = 24.dp),
                    )
                    BottomActions(
                        state = state,
                        onDismiss = onDismiss,
                        onAddClick = {
                            if (state.selectedTopics.isEmpty()) {
                                attemptedAdd = true
                            } else {
                                onAddClick(state.selectedTopics.toList())
                                onDismiss()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun DuplicatesOption(state: FolderCreatorState, onToggleRemoveDuplicates: () -> Unit) {
    val isBlurEnabled = LocalIsBlurEnabled.current
    val backgroundColor =
        if (isBlurEnabled) {
            colorResource(R.color.customColorSurfaceEffect1)
        } else {
            colorResource(R.color.materialColorSurfaceContainer)
        }
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    start = FolderCreatorDimens.ListHorizontalPadding,
                    end = FolderCreatorDimens.ListHorizontalPadding,
                    top = FolderCreatorDimens.RemoveDuplicatesContainerVerticalPadding,
                    bottom = FolderCreatorDimens.RemoveDuplicatesContainerVerticalPadding,
                )
                .clip(RoundedCornerShape(28.dp))
                .background(backgroundColor)
                .clickable { onToggleRemoveDuplicates() }
                .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = stringResource(R.string.folder_creator_remove_duplicates),
            color = colorResource(R.color.materialColorOnSurface),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
        Checkbox(
            checked = state.removeDuplicates,
            onCheckedChange = { onToggleRemoveDuplicates() },
            colors =
                CheckboxDefaults.colors(
                    checkedColor = colorResource(R.color.materialColorPrimary),
                    uncheckedColor = colorResource(R.color.materialColorPrimary),
                    checkmarkColor = colorResource(R.color.materialColorOnPrimary),
                ),
        )
    }
}

@Composable
private fun TitleSection(isLoading: Boolean) {
    val title = if (isLoading) {
        stringResource(R.string.folder_creator_loading_title)
    } else {
        stringResource(R.string.folder_creator_title)
    }
    Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = title,
            color = colorResource(R.color.materialColorOnSurface),
            style = MaterialTheme.typography.headlineSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun FolderList(state: FolderCreatorState, onFolderClick: (Topic) -> Unit) {
    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        FlowRow(
            modifier =
                Modifier.padding(
                    top = FolderCreatorDimens.ListTopPadding,
                    bottom = FolderCreatorDimens.ListBottomPadding,
                ),
            maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(FolderCreatorDimens.ListItemSpacing),
            verticalArrangement = Arrangement.spacedBy(FolderCreatorDimens.ListItemSpacing),
        ) {
            state.topics.forEach { topicData ->
                FolderPreview(
                    topicData = topicData,
                    isSelected = state.selectedTopics.contains(topicData.topic),
                    onFolderClick = { onFolderClick(topicData.topic) },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun FolderLoadingRow() {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    start = FolderCreatorDimens.ListHorizontalPadding,
                    end = FolderCreatorDimens.ListHorizontalPadding,
                    top = FolderCreatorDimens.ListTopPadding,
                    bottom = FolderCreatorDimens.ListBottomPadding,
                )
                .height(FolderCreatorDimens.CombinedLoadingHeight),
        contentAlignment = Alignment.Center,
    ) {
        LoadingIndicator(
            modifier = Modifier.size(FolderCreatorDimens.LoadingIndicatorSize),
            color = colorResource(R.color.materialColorPrimary),
        )
    }
}

@Composable
private fun FolderErrorState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.width(200.dp).height(FolderCreatorDimens.ErrorStateHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error_icon),
            contentDescription = null,
            tint = colorResource(R.color.materialColorOnSurface),
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = stringResource(R.string.folder_creator_error_title),
            color = colorResource(R.color.materialColorOnSurface),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = stringResource(R.string.folder_creator_error_subtitle),
            color = colorResource(R.color.materialColorOnSurfaceVariant),
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.padding(top = 8.dp),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun FolderPreview(
    modifier: Modifier = Modifier,
    topicData: FolderTopicData,
    isSelected: Boolean,
    onFolderClick: () -> Unit,
) {
    val shape = RoundedCornerShape(FolderCreatorDimens.PreviewCornerRadius)
    val isBlurEnabled = LocalIsBlurEnabled.current
    val backgroundColor =
        if (isBlurEnabled) {
            colorResource(R.color.customColorSurfaceEffect1)
        } else {
            colorResource(R.color.materialColorSurfaceContainer)
        }

    Column(
        modifier =
            modifier
                .width(FolderCreatorDimens.PreviewWidth)
                .height(FolderCreatorDimens.PreviewHeight)
                .clip(shape)
                .background(backgroundColor)
                .then(
                    if (isSelected) {
                        Modifier.border(3.dp, colorResource(R.color.materialColorPrimary), shape)
                    } else Modifier
                )
                .clickable { onFolderClick.invoke() }
                .padding(vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.padding(bottom = FolderCreatorDimens.ListItemSpacing),
            contentAlignment = Alignment.Center,
        ) {
            FolderItem(topicData)
        }
        Text(
            text = Topic.getLabel(LocalContext.current, topicData.topic),
            color = colorResource(R.color.materialColorOnSurface),
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
        )
    }
}

@Composable
private fun FolderItem(topicData: FolderTopicData) {
    Box(
        modifier =
            Modifier.size(50.dp)
                .background(colorResource(R.color.materialColorSurfaceDim), CircleShape)
    )
    FlowRow(
        maxItemsInEachRow = 2,
        horizontalArrangement = Arrangement.spacedBy(FolderCreatorDimens.PreviewIconInnerSpacing),
        verticalArrangement = Arrangement.spacedBy(FolderCreatorDimens.PreviewIconInnerSpacing),
    ) {
        topicData.icons.take(4).forEach { bitmap ->
            Image(
                modifier = Modifier.size(20.dp).clip(CircleShape),
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
            )
        }
    }
}

@Composable
private fun BottomActions(
    state: FolderCreatorState,
    onDismiss: () -> Unit,
    onAddClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CancelButton(onDismiss = onDismiss)
        AddButton(state = state, onAddClick = onAddClick)
    }
}

@Composable
private fun CancelButton(modifier: Modifier = Modifier, onDismiss: () -> Unit) {
    OutlinedButton(
        modifier = modifier,
        onClick = onDismiss,
        contentPadding =
            PaddingValues(
                horizontal = FolderCreatorDimens.ButtonHorizontalPadding,
                vertical = FolderCreatorDimens.ButtonVerticalPadding,
            ),
        border = BorderStroke(1.dp, colorResource(R.color.materialColorSecondary)),
        colors =
            ButtonDefaults.outlinedButtonColors(
                contentColor = colorResource(R.color.materialColorPrimary)
            ),
    ) {
        Text(
            text = stringResource(R.string.folder_creator_cancel),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun AddButton(
    modifier: Modifier = Modifier,
    state: FolderCreatorState,
    onAddClick: () -> Unit,
) {
    Button(
        modifier = modifier,
        onClick = onAddClick,
        enabled = !state.isLoading,
        contentPadding =
            PaddingValues(
                horizontal = FolderCreatorDimens.ButtonHorizontalPadding,
                vertical = FolderCreatorDimens.ButtonVerticalPadding,
            ),
        colors =
            ButtonDefaults.buttonColors(
                containerColor = colorResource(R.color.materialColorPrimary),
                contentColor = colorResource(R.color.materialColorOnPrimary),
            ),
    ) {
        Text(
            text = stringResource(R.string.folder_creator_add),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

@Composable
private fun WarningText(visible: Boolean, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.alpha(if (visible) 1f else 0f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_error_icon),
            contentDescription = null,
            tint = colorResource(R.color.materialColorError),
            modifier = Modifier.size(24.dp),
        )
        Text(
            text = stringResource(R.string.folder_creator_select_categories_warning),
            color = colorResource(R.color.materialColorError),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
        )
    }
}

private object FolderCreatorDimens {
    // Folder list
    val ListItemSpacing = 8.dp
    val ListTopPadding = 24.dp
    val ListBottomPadding = 0.dp
    val ListHorizontalPadding = 24.dp

    // Loading
    val LoadingIndicatorSize = 80.dp
    val CombinedLoadingHeight = 352.dp

    // No folders
    val ErrorStateHeight = 352.dp

    // Folder preview
    val PreviewWidth = 178.dp
    val PreviewHeight = 128.dp
    val PreviewCornerRadius = 24.dp
    val PreviewIconInnerSpacing = 5.dp

    // Remove duplicates checkbox
    val RemoveDuplicatesContainerVerticalPadding = 16.dp

    // Bottom bar buttons
    val ButtonHorizontalPadding = 16.dp
    val ButtonVerticalPadding = 10.dp
}
