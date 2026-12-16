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

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.launcher3.R

/** Common back button for all organizer screens. */
@Composable
fun OrganizerBackButton(onClick: () -> Unit) {
    OrganizerActionButton(
        icon = Icons.AutoMirrored.Filled.ArrowBack,
        onClick = onClick,
        contentDescription = stringResource(R.string.organizer_back_button_content_description),
    )
}

/** Common back button for all organizer screens. */
@Composable
fun OrganizerCloseButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier =
            Modifier.size(OrganizerActionButtons.buttonSize)
                .background(
                    color = colorResource(R.color.materialColorSurfaceDim),
                    shape = OrganizerActionButtons.circleShape,
                ),
    ) {
        Icon(
            imageVector = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.organizer_close_button_text),
            modifier = Modifier.size(OrganizerActionButtons.iconSize),
            tint = colorResource(R.color.materialColorOnSurface),
        )
    }
}

/** Button to undo the last action in the Organizer space. */
@Composable
fun OrganizerUndoButton(onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        modifier =
            Modifier.size(OrganizerActionButtons.buttonSize)
                .background(
                    color = colorResource(R.color.materialColorPrimaryContainer),
                    shape = OrganizerActionButtons.circleShape,
                ),
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_undo),
            contentDescription = stringResource(R.string.undo),
            modifier = Modifier.size(OrganizerActionButtons.iconSize),
            tint = colorResource(R.color.materialColorOnPrimaryContainer),
        )
    }
}

/** Common button to add a screen in the Organizer space. */
@Composable
fun OrganizerAddScreenButton(onClick: () -> Unit) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            Modifier.border(
                    width = 1.dp,
                    color = colorResource(R.color.materialColorSecondaryFixed),
                    shape = OrganizerActionButtons.circleShape,
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .height(40.dp)
                .padding(horizontal = 16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                painter = painterResource(R.drawable.ic_create_screen_add_icon),
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.organizer_add_screen_button_text),
                color = Color.White,
                style = MaterialTheme.typography.labelLarge,
            )
        }
    }
}

/** Common composable for buttons used in action buttons in the Organizer space. */
@Composable
private fun OrganizerActionButton(
    icon: ImageVector,
    onClick: () -> Unit,
    contentDescription: String,
) {
    IconButton(
        onClick = onClick,
        modifier =
            Modifier.size(OrganizerActionButtons.buttonSize)
                .background(
                    colorResource(R.color.materialColorSecondaryFixed),
                    shape = OrganizerActionButtons.circleShape,
                ),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(OrganizerActionButtons.iconSize),
            tint = colorResource(R.color.materialColorOnSecondaryFixed),
        )
    }
}

private object OrganizerActionButtons {
    val buttonSize = 40.dp
    val iconSize = 24.dp
    val circleShape = RoundedCornerShape(size = 360.dp)
}
