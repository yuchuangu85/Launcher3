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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.android.launcher3.R

@Composable
fun DeleteConfirmationOverlay(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler(onBack = onCancel)

    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCancel, // Click outside to dismiss
                )
                .padding(horizontal = 24.dp),
    ) {
        Box(
            modifier =
                Modifier.background(
                        color = colorResource(R.color.materialColorSurfaceContainerHighest),
                        shape = RoundedCornerShape(28.dp),
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(24.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(24.dp)) {
                DeleteConfirmationHeader()

                DeleteConfirmationButtonContainer(onConfirm = onConfirm, onCancel = onCancel)
            }
        }
    }
}

@Composable
fun DeleteConfirmationHeader(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = stringResource(R.string.delete_screen_title),
            style = MaterialTheme.typography.headlineSmall,
            color = colorResource(R.color.materialColorOnSurface),
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.delete_screen_body_question),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
            color = colorResource(R.color.materialColorOnSurfaceVariant),
            textAlign = TextAlign.Start,
        )
        Text(
            text = stringResource(R.string.delete_screen_body_confirmation),
            modifier = Modifier.fillMaxWidth(),
            style = MaterialTheme.typography.bodyMedium,
            color = colorResource(R.color.materialColorOnSurfaceVariant),
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
fun DeleteConfirmationButtonContainer(
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        DeleteConfirmationButton(
            text = stringResource(R.string.delete_screen_cancel),
            onClick = onCancel,
            isPrimary = false,
        )

        DeleteConfirmationButton(
            text = stringResource(R.string.delete_screen_confirm),
            onClick = onConfirm,
            isPrimary = true,
        )
    }
}

@Composable
fun DeleteConfirmationButton(
    text: String,
    onClick: () -> Unit,
    isPrimary: Boolean,
    modifier: Modifier = Modifier,
    shape: Shape = if (isPrimary) RoundedCornerShape(100.dp) else RectangleShape,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .let {
                    if (isPrimary) {
                        it.background(
                            color = colorResource(R.color.materialColorPrimary),
                            shape = shape,
                        )
                    } else {
                        it // No background, no border (text button)
                    }
                }
                .clip(shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onClick,
                )
                .padding(horizontal = 16.dp, vertical = 10.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            color =
                if (isPrimary) {
                    colorResource(R.color.materialColorOnPrimary)
                } else {
                    colorResource(R.color.materialColorPrimary)
                },
        )
    }
}
