package com.android.launcher3.mx.settings

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.R

@Composable
internal fun HomeOnlyModeCard(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SwitchItem(
            title = stringResource(R.string.mx_home_only_mode_title),
            summary = stringResource(R.string.mx_home_only_mode_summary),
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, bottom = 16.dp)
                .selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ModeIllustration(
                title = stringResource(R.string.mx_home_only_mode_drawer_label),
                description = stringResource(R.string.mx_home_only_mode_drawer_description),
                drawer = true,
                active = !checked,
                onClick = { if (checked) onCheckedChange(false) },
                modifier = Modifier.weight(1f),
            )
            ModeIllustration(
                title = stringResource(R.string.mx_home_only_mode_home_label),
                description = stringResource(R.string.mx_home_only_mode_home_description),
                drawer = false,
                active = checked,
                onClick = { if (!checked) onCheckedChange(true) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ModeIllustration(
    title: String,
    description: String,
    drawer: Boolean,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .selectable(
                selected = active,
                role = Role.RadioButton,
                onClick = onClick,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .semantics { contentDescription = description },
        ) {
            val unit = minOf(size.width / 100f, size.height / 88f)
            val left = (size.width - 100f * unit) / 2f
            val top = (size.height - 88f * unit) / 2f
            drawRoundRect(
                color = if (active) colors.primaryContainer else colors.surfaceContainerHighest,
                cornerRadius = CornerRadius(12.dp.toPx()),
            )

            fun tile(x: Int, y: Int, width: Int, height: Int, color: Color, radius: Int = 3) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(left + x * unit, top + y * unit),
                    size = Size(width * unit, height * unit),
                    cornerRadius = CornerRadius(radius * unit),
                )
            }

            val ink = if (active) colors.primary else colors.onSurfaceVariant
            tile(22, 6, 56, 76, colors.surface, radius = 6)
            if (drawer) {
                // Show the drawer over the Home page rather than as another Home page.
                tile(29, 14, 8, 8, ink)
                tile(41, 14, 8, 8, ink)
                tile(27, 30, 46, 45, colors.surfaceContainerHigh, radius = 5)
                tile(44, 34, 12, 2, ink)
            }
            repeat(if (drawer) 9 else 12) { index ->
                val x = 32 + (index % 3) * 14
                val y = (if (drawer) 41 else 13) + (index / 3) * 11
                tile(x, y, 8, 8, ink)
            }
            if (!drawer) {
                repeat(3) { index -> tile(43 + index * 6, 59, 3, 3, ink) }
                tile(28, 66, 44, 11, colors.surfaceContainerHigh)
                repeat(4) { index -> tile(31 + index * 10, 69, 6, 5, ink) }
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) colors.primary else colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 8.dp, end = 8.dp, bottom = 2.dp),
        )
    }
}

@Preview(name = "App drawer", widthDp = 361)
@Composable
private fun HomeOnlyModeCardPreview() {
    MxSettingsTheme {
        Surface(color = MxSettingsColors.card) {
            HomeOnlyModeCard(checked = false, onCheckedChange = {})
        }
    }
}

@Preview(
    name = "Home only (dark)",
    widthDp = 288,
    locale = "zh-rCN",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun ActiveHomeOnlyModeCardPreview() {
    MxSettingsTheme {
        Surface(color = MxSettingsColors.card) {
            HomeOnlyModeCard(checked = true, onCheckedChange = {})
        }
    }
}
