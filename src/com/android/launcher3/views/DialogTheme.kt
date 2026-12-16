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

package com.android.launcher3.views

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.contextmenu.provider.LocalTextContextMenuDropdownProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuDataProvider
import androidx.compose.foundation.text.contextmenu.provider.TextContextMenuProvider
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleDefaults.InsetFocusRingRippleThemeConfiguration
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Theme for a [DialogView]. */
@Composable
fun DialogTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme =
            LocalContext.current.run {
                if (isSystemInDarkTheme()) dynamicDarkColorScheme(this)
                else dynamicLightColorScheme(this)
            }
    ) {
        CompositionLocalProvider(
            LocalRippleThemeConfiguration provides InsetFocusRingRippleThemeConfiguration,
            // TODO(b/505422435): Re-enable drop-down context menus once we can prevent them from
            //  closing the dialog. This requires APIs which are currently private to be made
            //  public which should be addressed as part of b/455589857#comment22. Those APIs will
            //  allow us to ignore window focus change events while a drop-down context menu is
            //  showing. Note that disabling drop-down context menus does not disable the analogous
            //  touch-based toolbar context menus which do not result in window focus change events.
            LocalTextContextMenuDropdownProvider provides
                object : TextContextMenuProvider {
                    override suspend fun showTextContextMenu(
                        dataProvider: TextContextMenuDataProvider
                    ) {}
                },
        ) {
            content()
        }
    }
}

/** Type alias used to abstract [MaterialTheme] away from [DialogView]. */
typealias DialogTheme = MaterialTheme

/** Background color for a [DialogView]. */
val ColorScheme.dialogBackground: Color
    get() = this.surfaceContainerHigh
