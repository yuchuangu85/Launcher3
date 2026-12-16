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

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.font.DeviceFontFamilyName
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight

// Define GSF FontFamilies
private val GsfHeadlineSmall = FontFamily(
    Font(DeviceFontFamilyName("variable-headline-small"), FontWeight.Normal)
)
private val GsfHeadlineMediumEmphasized = FontFamily(
    Font(DeviceFontFamilyName("variable-headline-medium-emphasized"), FontWeight.Medium)
)
private val GsfHeadlineLargeEmphasized = FontFamily(
    Font(DeviceFontFamilyName("variable-headline-large-emphasized"), FontWeight.Medium)
)
private val GsfBodyMedium = FontFamily(
    Font(DeviceFontFamilyName("variable-body-medium"), FontWeight.Normal)
)
private val GsfTitleMedium = FontFamily(
    Font(DeviceFontFamilyName("variable-title-medium"), FontWeight.Medium)
)
private val GsfTitleSmall = FontFamily(
    Font(DeviceFontFamilyName("variable-title-small"), FontWeight.Medium)
)
private val GsfTitleSmallEmphasized = FontFamily(
    Font(DeviceFontFamilyName("variable-title-small-emphasized"), FontWeight.SemiBold)
)
private val GsfLabelLarge = FontFamily(
    Font(DeviceFontFamilyName("variable-label-large"), FontWeight.Medium)
)
private val GsfLabelMedium = FontFamily(
    Font(DeviceFontFamilyName("variable-label-medium"), FontWeight.Medium)
)

/** Custom theme for Organizer screens to apply Sans Flex font. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun OrganizerTheme(content: @Composable () -> Unit) {
    val defaultTypography = MaterialTheme.typography
    val customTypography = defaultTypography.copy(
        headlineSmall = defaultTypography.headlineSmall.copy(fontFamily = GsfHeadlineSmall),
        headlineMediumEmphasized = defaultTypography.headlineMediumEmphasized.copy(fontFamily = GsfHeadlineMediumEmphasized),
        headlineLargeEmphasized = defaultTypography.headlineLargeEmphasized.copy(fontFamily = GsfHeadlineLargeEmphasized),
        bodyMedium = defaultTypography.bodyMedium.copy(fontFamily = GsfBodyMedium),
        titleMedium = defaultTypography.titleMedium.copy(fontFamily = GsfTitleMedium),
        titleSmall = defaultTypography.titleSmall.copy(fontFamily = GsfTitleSmall),
        titleSmallEmphasized = defaultTypography.titleSmallEmphasized.copy(fontFamily = GsfTitleSmallEmphasized),
        labelLarge = defaultTypography.labelLarge.copy(fontFamily = GsfLabelLarge),
        labelMedium = defaultTypography.labelMedium.copy(fontFamily = GsfLabelMedium),
    )

    MaterialTheme(
        typography = customTypography,
        content = content
    )
}
