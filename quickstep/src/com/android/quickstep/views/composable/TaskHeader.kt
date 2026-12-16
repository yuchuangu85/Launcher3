/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.quickstep.views.composable

import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.times
import com.android.compose.modifiers.thenIf
import com.android.compose.ui.graphics.painter.rememberDrawablePainter
import com.android.launcher3.R
import com.android.launcher3.util.compose.testTag
import com.android.launcher3.util.compose.testTagContainer
import com.android.quickstep.task.thumbnail.TaskHeaderUiState

/**
 * Stateless Composable that renders the header of a task in Recents/Overview. Placed behind
 * enable_refactor_task_header_view feature flag.
 */
@Composable
fun TaskHeader(state: TaskHeaderUiState, modifier: Modifier = Modifier) {
    when (state) {
        is TaskHeaderUiState.ThumbnailHeader -> {
            Box(modifier.testTagContainer()) {
                TaskHeaderContent(
                    title = state.title,
                    description = state.contentDescription,
                    icon = state.icon,
                    onClickClose = state.onClickClose,
                    // required for TAPL, see [OverviewTask.getDesktopThumbnailViewHeader]
                    modifier = Modifier.testTag("task_header_view"),
                )
            }
        }
        is TaskHeaderUiState.HideHeader -> {
            // Renders nothing
        }
    }
}

@Composable
private fun TaskHeaderContent(
    title: String?,
    description: String?,
    icon: Drawable?,
    onClickClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val topCornerRadius = dimensionResource(R.dimen.task_thumbnail_header_round_corner_radius)
    Surface(
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(topStart = topCornerRadius, topEnd = topCornerRadius),
        modifier = modifier,
    ) {
        Row(
            modifier =
                Modifier.padding(
                    horizontal = dimensionResource(R.dimen.task_thumbnail_header_padding_start_end),
                    vertical = dimensionResource(R.dimen.task_thumbnail_header_padding_top_bottom),
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppIcon(icon)

            AppTitle(title, description)

            CloseButton(
                onClickClose = onClickClose,
                modifier =
                    Modifier.padding(
                        start =
                            dimensionResource(R.dimen.task_thumbnail_header_margin_between_views)
                    ),
            )
        }
    }
}

@Composable
private fun RowScope.AppTitle(title: String?, description: String?) {
    val defaultTitle = stringResource(R.string.header_default_app_title)
    Text(
        text = title ?: defaultTitle,
        modifier =
            Modifier.padding(
                    start = dimensionResource(R.dimen.task_thumbnail_header_margin_between_views)
                )
                .weight(1f)
                .fadingEdge()
                .semantics { contentDescription = description ?: defaultTitle },
        maxLines = 1,
        overflow = TextOverflow.Visible,
        softWrap = false,
        style =
            MaterialTheme.typography.labelLarge.copy(
                color = MaterialTheme.colorScheme.onSecondaryContainer
            ),
    )
}

@Composable
private fun AppIcon(icon: Drawable?) {
    if (icon != null) {
        Image(
            painter = rememberDrawablePainter(icon),
            contentDescription = null, // Handled by parent
            modifier = Modifier.size(dimensionResource(R.dimen.task_thumbnail_header_icon_size)),
        )
    }
}

@Composable
private fun CloseButton(onClickClose: () -> Unit, modifier: Modifier = Modifier) {
    val interactionSource = remember { MutableInteractionSource() }
    val isFocused by interactionSource.collectIsFocusedAsState()

    val focusBorderColor = MaterialTheme.colorScheme.secondary

    IconButton(
        onClick = onClickClose,
        interactionSource = interactionSource,
        modifier =
            modifier
                .size(closeButtonContainerSize)
                .testTag("header_close_button"), // Required for TAPL, see [OverviewTask]
    ) {
        Icon(
            painter = painterResource(id = R.drawable.task_header_close_button),
            contentDescription = stringResource(R.string.header_close_icon_description),
            tint = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier =
                Modifier.thenIf(isFocused) {
                        Modifier.border(2.dp, focusBorderColor, shape = CircleShape)
                            .padding(closeButtonIconPadding)
                    }
                    .size(closeButtonIconSize),
        )
    }
}

private fun Modifier.fadingEdge(): Modifier {
    val fade = Brush.horizontalGradient(0.8f to Color.Black, 1f to Color.Transparent)
    return this.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
        drawContent()
        drawRect(brush = fade, blendMode = BlendMode.DstIn)
    }
}

private val closeButtonIconSize = IconButtonDefaults.extraSmallIconSize
private val closeButtonIconPadding = 2.dp
private val closeButtonContainerSize = closeButtonIconSize + 2 * closeButtonIconPadding
