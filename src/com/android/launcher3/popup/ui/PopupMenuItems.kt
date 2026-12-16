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

package com.android.launcher3.popup.ui

import android.graphics.Rect
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Indication
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.composelib.components.detectDragGesturesByPointerType
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.popup.ui.PopupMenuItemDimens.deepShortcutAddButtonSize
import com.android.launcher3.popup.ui.PopupMenuItemDimens.deepShortcutIconSize
import com.android.launcher3.popup.ui.PopupMenuItemDimens.iconOnlyButtonSize
import com.android.launcher3.popup.ui.PopupMenuItemDimens.popupMenuItemHeight
import com.android.launcher3.popup.ui.PopupMenuItemDimens.popupMenuItemHorizontalPadding
import com.android.launcher3.popup.ui.PopupMenuItemDimens.popupMenuItemIconSpacerWidth
import com.android.launcher3.popup.ui.PopupMenuItemDimens.popupMenuItemWidth
import com.android.launcher3.popup.ui.PopupMenuItemDimens.systemShortcutIconPadding
import com.android.launcher3.util.compose.testTag
import com.android.launcher3.util.compose.textStyleFromResource

/**
 * A Composable for displaying a shortcut item with an icon, title, and optional trailing content.
 *
 * @param modifier Optional [Modifier] for this composable.
 * @param icon A Composable function that renders the leading icon.
 * @param title The primary text to display.
 * @param itemContentDescription Content description for the entire clickable item and the main
 *   icon.
 * @param onClick The click listener for the main item area.
 * @param onLongClick An optional long click listener for the main item area.
 * @param trailingContent An optional Composable function for content aligned to the end of the
 *   item.
 * @param isSingleTouchableTarget If true, the entire menu item act as a single touchable target.
 * @param pressIndication Optional [Indication] to draw on interaction (e.g. ripple). Defaults to
 *   null.
 */
@Composable
fun PopupMenuItem(
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
    title: String,
    itemContentDescription: String,
    onClick: () -> Unit,
    onLongClick: ((DeepShortcutPressEvent) -> Unit)? = null,
    trailingContent: @Composable (() -> Unit)? = null,
    isSingleTouchableTarget: Boolean = false,
    pressIndication: Indication? = null,
) {
    val rowInteractionSource = remember { MutableInteractionSource() }
    val isRowHovered by rowInteractionSource.collectIsHoveredAsState()
    val isRowFocused by rowInteractionSource.collectIsFocusedAsState()

    var layoutCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var lastTouchOffset by remember { mutableStateOf(Offset.Zero) }
    var lastPointerType by remember { mutableStateOf(PointerType.Touch) }
    val haptic = LocalHapticFeedback.current

    // If isSingleTouchableTarget, the clickableModifier will be added to the whole Row.
    // Otherwise, it will only be added to the leading clickable Box.
    val clickableModifier =
        Modifier.onGloballyPositioned { layoutCoordinates = it }
            .hoverable(rowInteractionSource)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull()
                        if (change != null && change.pressed) {
                            lastTouchOffset = change.position
                            lastPointerType = change.type
                        }
                    }
                }
            }
            .combinedClickable(
                interactionSource = rowInteractionSource,
                indication = pressIndication,
                onClick = onClick,
                onLongClick = null,
            )
            .semantics { role = Role.Button }
            .then(
                if (onLongClick != null) {
                    Modifier.pointerInput(Unit) {
                        detectDragGesturesByPointerType(
                            onDragStart = { offset, isMouseDrag ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val position = layoutCoordinates?.positionInWindow() ?: Offset.Zero
                                onLongClick.invoke(
                                    DeepShortcutPressEvent(
                                        iconPosition = position,
                                        touchPosition = offset,
                                        isMouseDrag,
                                    )
                                )
                            },
                            shouldConsumeEvents = false,
                        )
                    }
                } else {
                    Modifier
                }
            )

    Surface(
        modifier = modifier.size(popupMenuItemWidth, popupMenuItemHeight),
        shape = RoundedCornerShape(ComposePopupStyles.popupCornerRadius),
        color =
            if (!isRowHovered) Color.Transparent
            else colorResource(R.color.materialColorSurfaceVariant),
        border =
            if (isRowFocused) {
                BorderStroke(3.dp, colorResource(R.color.materialColorSecondary))
            } else {
                null
            },
    ) {
        Row(
            modifier =
                Modifier.fillMaxSize()
                    .then(if (isSingleTouchableTarget) clickableModifier else Modifier),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier =
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .then(if (!isSingleTouchableTarget) clickableModifier else Modifier)
            ) {
                Row(
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(
                                start = popupMenuItemHorizontalPadding,
                                end =
                                    popupMenuItemHorizontalPadding.takeIf {
                                        trailingContent == null
                                    } ?: 0.dp,
                                top = 0.dp,
                                bottom = 0.dp,
                            ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    icon()
                    Spacer(modifier = Modifier.width(popupMenuItemIconSpacerWidth))
                    Text(
                        text = title,
                        color = colorResource(R.color.materialColorOnSurface),
                        style = PopupMenuStyles.popupMenuItemTextStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            trailingContent?.let {
                Box(
                    modifier = Modifier.fillMaxHeight().wrapContentWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    it()
                }
            }
        }
    }
}

/**
 * Composable for displaying a system shortcut item. This can render as an icon-only item or a full
 * menu item with text and an icon, based on [isIconOnly].
 *
 * @param shortcut The [SystemShortcut] data to display.
 * @param onClick The callback function to invoke when the shortcut item is clicked.
 * @param isIconOnly If true, renders only the icon; otherwise, renders the icon with text.
 */
@Composable
fun SystemShortcutMenuItem(
    shortcut: PopupItem,
    onClick: (PopupClickEvent) -> Unit,
    isIconOnly: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val title = shortcut.label.getText()
    val painter: Painter = painterResource(id = shortcut.iconResId)
    val interactionSource = remember { MutableInteractionSource() }
    val isHovered by interactionSource.collectIsHoveredAsState()
    val isFocused by interactionSource.collectIsFocusedAsState()

    if (isIconOnly) {
        Surface(
            onClick = { onClick(SystemShortcutClickEvent(shortcut)) },
            modifier =
                Modifier.size(iconOnlyButtonSize)
                    .semantics {
                        contentDescription = title
                        role = Role.Button
                    }
                    .then(modifier),
            shape = CircleShape,
            color =
                colorResource(
                    if (isHovered) R.color.materialColorSurfaceVariant
                    else R.color.materialColorSurfaceContainer
                ),
            border =
                if (isFocused) {
                    BorderStroke(3.dp, colorResource(R.color.materialColorSecondary))
                } else {
                    null
                },
            interactionSource = interactionSource,
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(systemShortcutIconPadding),
            ) {
                Icon(
                    painter = painter,
                    contentDescription = null,
                    tint = colorResource(R.color.materialColorOnSurface),
                    modifier = Modifier.size(dimensionResource(R.dimen.system_shortcut_icon_size)),
                )
            }
        }
    } else {
        val iconComposable: @Composable () -> Unit = {
            Spacer(modifier = Modifier.width(systemShortcutIconPadding))
            Icon(
                painter = painter,
                contentDescription = null,
                tint = colorResource(R.color.materialColorOnSurface),
                modifier = Modifier.size(dimensionResource(R.dimen.system_shortcut_icon_size)),
            )
        }

        PopupMenuItem(
            modifier = modifier.testTag(title),
            icon = iconComposable,
            title = title,
            itemContentDescription = title,
            onClick = { onClick(SystemShortcutClickEvent(shortcut)) },
            trailingContent = null,
        )
    }
}

/**
 * Composable for displaying a deep shortcut item.
 *
 * This composable displays a single deep shortcut, including its icon, title, and an "add to home
 * screen" button. It handles both the display of a valid shortcut and a placeholder state for when
 * the shortcut data is null (e.g., during loading).
 *
 * @param shortcut The [ItemInfoWithIcon] data for the deep shortcut. If null, a placeholder UI is
 *   shown.
 * @param onClick The callback function to invoke when the main body of the shortcut item is
 *   clicked.
 * @param onAddButtonClick The callback function to invoke when the "add to home screen" icon is
 *   clicked.
 * @param onLongClick The callback function to invoke when the shortcut item is long-pressed.
 */
@Composable
fun DeepShortcutMenuItem(
    shortcut: ItemInfoWithIcon?,
    onClick: (PopupClickEvent) -> Unit,
    onAddButtonClick: ((ItemInfoWithIcon) -> Unit)?,
    onLongClick: (ItemInfoWithIcon, DeepShortcutPressEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val iconComposable: @Composable () -> Unit
    val itemTitle: String
    val itemContentDescription: String
    val itemOnClick: () -> Unit
    val itemOnLongClick: ((DeepShortcutPressEvent) -> Unit)?
    val itemTrailingContent: @Composable (() -> Unit)?
    var iconWindowBounds by remember { mutableStateOf(Rect()) }

    val addInteractionSource =
        if (onAddButtonClick != null) remember { MutableInteractionSource() } else null

    if (shortcut != null) {
        itemTitle = shortcut.title.toString()
        itemContentDescription = itemTitle
        iconComposable = {
            Icon(
                bitmap = shortcut.bitmap.icon.asImageBitmap(),
                contentDescription = null,
                modifier =
                    Modifier.size(deepShortcutIconSize).clip(CircleShape).onGloballyPositioned {
                        coordinates ->
                        val position = coordinates.positionInWindow()
                        val size = coordinates.size
                        iconWindowBounds =
                            Rect(
                                position.x.toInt(),
                                position.y.toInt(),
                                (position.x + size.width).toInt(),
                                (position.y + size.height).toInt(),
                            )
                    },
                tint = Color.Unspecified,
            )
        }
        itemOnClick = { onClick(DeepShortcutClickEvent(shortcut, iconWindowBounds)) }
        itemOnLongClick = { event -> onLongClick(shortcut, event) }
        itemTrailingContent =
            if (onAddButtonClick != null && addInteractionSource != null) {
                {
                    val isAddHovered by addInteractionSource.collectIsHoveredAsState()
                    val isAddFocused by addInteractionSource.collectIsFocusedAsState()
                    val addButtonContentDesc =
                        stringResource(
                            R.string.action_add_shortcut_to_workspace,
                            shortcut.title.toString(),
                        )
                    Surface(
                        onClick = { onAddButtonClick(shortcut) },
                        modifier =
                            Modifier.size(deepShortcutAddButtonSize).semantics {
                                contentDescription = addButtonContentDesc
                                role = Role.Button
                            },
                        shape = CircleShape,
                        color =
                            if (isAddHovered) colorResource(R.color.materialColorSurfaceVariant)
                            else Color.Transparent,
                        border =
                            if (isAddFocused) {
                                BorderStroke(3.dp, colorResource(R.color.materialColorSecondary))
                            } else {
                                null
                            },
                        interactionSource = addInteractionSource,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_add_circle_filled),
                                tint = colorResource(R.color.materialColorSecondary),
                                contentDescription = null,
                            )
                        }
                    }
                }
            } else {
                null
            }
    } else {
        // When shortcut is null, render a generic item without title or drawable
        itemTitle = ""
        itemContentDescription = ""
        iconComposable = { Spacer(modifier = Modifier.size(deepShortcutIconSize)) }
        itemOnClick = { /* Do nothing */ }
        itemOnLongClick = null
        itemTrailingContent = null
    }

    PopupMenuItem(
        modifier = modifier,
        icon = iconComposable,
        title = itemTitle,
        itemContentDescription = itemContentDescription,
        onClick = itemOnClick,
        onLongClick = itemOnLongClick,
        trailingContent = itemTrailingContent,
    )
}

object PopupMenuItemDimens {
    val popupMenuItemHeight = 52.dp
    val popupMenuItemWidth = 216.dp
    val popupMenuItemHorizontalPadding = 12.dp
    val popupMenuItemIconSpacerWidth = 8.dp
    val systemShortcutIconPadding = 4.dp
    val deepShortcutIconSize = 32.dp
    val deepShortcutAddButtonSize = 48.dp
    val iconOnlyButtonSize = 48.dp
}

object PopupMenuStyles {
    val popupMenuItemTextStyle: TextStyle
        @Composable get() = textStyleFromResource(R.style.PopupMenuItemText)
}
