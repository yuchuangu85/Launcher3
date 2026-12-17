package com.android.launcher3.mx.settings

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

/** Material 3 theme that follows the wallpaper colors and the system dark mode. */
@Composable
fun MxSettingsTheme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme =
        if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context)
    MaterialTheme(colorScheme = colorScheme, content = content)
}

/**
 * Page and card colors with clear contrast: in light mode white cards on a tinted gray page, in
 * dark mode raised cards on a near-black page.
 */
internal object MxSettingsColors {
    val page: Color
        @Composable get() =
            if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surface
            else MaterialTheme.colorScheme.surfaceContainerHigh

    val card: Color
        @Composable get() =
            if (isSystemInDarkTheme()) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.surfaceContainerLowest
}
