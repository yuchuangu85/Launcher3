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

package com.android.cuebar.ui.compose

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.cuebar.ui.compose.modifier.eduBalloon
import com.android.cuebarlib.R

@Composable
fun FirstTimeEducation(
    horizontalAlignment: Alignment.Horizontal,
    modifier: Modifier = Modifier,
    onCloseClick: () -> Unit,
) {
    val backgroundColor = MaterialTheme.colorScheme.surfaceBright
    val context = LocalContext.current
    val pkg = stringResource(R.string.ambientcue_settings_component_pkg)
    val paActivity = stringResource(R.string.ambientcue_settings_default_activity)
    val fallbackActivity = stringResource(R.string.ambientcue_settings_fallback_activity)
    val defaultComponent = ComponentName(pkg, paActivity)
    val isDefaultEnabled =
        try {
            val state = context.packageManager.getComponentEnabledSetting(defaultComponent)
            if (state == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT) {
                context.packageManager.getActivityInfo(defaultComponent, 0).enabled
            } else {
                state == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
        } catch (e: Exception) {
            false
        }

    Column(
        modifier = modifier.eduBalloon(backgroundColor, horizontalAlignment),
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f).widthIn(max = 204.dp),
            ) {
                Text(
                    text = stringResource(R.string.ambientcue_first_time_edu_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = stringResource(R.string.ambientcue_first_time_edu_text),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = onCloseClick, modifier = Modifier.size(24.dp)) {
                Icon(
                    painter = painterResource(R.drawable.ic_close_white),
                    contentDescription =
                        stringResource(id = R.string.underlay_close_button_content_description),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }
        TextButton(
            onClick = {
                val intent =
                    if (isDefaultEnabled) {
                        Intent().setComponent(defaultComponent)
                    } else {
                        Intent().apply { setClassName(pkg, fallbackActivity) }
                    }
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                try {
                    context.startActivity(intent)
                } catch (_: Exception) {}
            }
        ) {
            Text(
                text = stringResource(R.string.ambientcue_settings_button),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}
