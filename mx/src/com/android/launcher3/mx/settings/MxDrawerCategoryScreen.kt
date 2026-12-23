package com.android.launcher3.mx.settings

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.mx.drawer.MxDrawerCategoryMode

@Composable
internal fun MxDrawerCategoryScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var selectedMode by remember(repo) { mutableStateOf(repo.drawerCategoryMode) }
    DrawerCategoryPicker(
        selectedMode = selectedMode,
        onModeSelected = { mode ->
            if (mode != selectedMode) {
                repo.drawerCategoryMode = mode
                selectedMode = mode
            }
        },
        onBack = onBack,
    )
}

@Composable
private fun DrawerCategoryPicker(
    selectedMode: MxDrawerCategoryMode,
    onModeSelected: (MxDrawerCategoryMode) -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold(title = stringResource(R.string.mx_drawer_category_title), onBack = onBack) {
        padding ->
        Box(
            contentAlignment = Alignment.TopCenter,
            modifier = Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding),
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .selectableGroup()
                    .padding(top = 8.dp, bottom = 24.dp),
            ) {
                for (mode in MxDrawerCategoryMode.entries) {
                    val selected = mode == selectedMode
                    val colors = MaterialTheme.colorScheme
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 92.dp)
                            .background(
                                if (selected) colors.secondaryContainer.copy(alpha = 0.45f)
                                else MxSettingsColors.page,
                            )
                            .selectable(selected = selected, role = Role.RadioButton) {
                                onModeSelected(mode)
                            }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                    ) {
                        DrawerModePreviewSwatch(mode = mode, active = selected)
                        Column(
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text(
                                text = stringResource(mode.labelRes),
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface,
                            )
                            Text(
                                text = stringResource(mode.summaryRes),
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                            )
                        }
                        RadioButton(selected = selected, onClick = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerModePreviewSwatch(mode: MxDrawerCategoryMode, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Canvas(modifier = Modifier.size(width = 56.dp, height = 74.dp)) {
        val u = minOf(size.width / 56f, size.height / 74f)
        val ox = (size.width - 56f * u) / 2f
        val oy = (size.height - 74f * u) / 2f

        fun box(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float = 3f) {
            drawRoundRect(
                color = color,
                topLeft = Offset(ox + x * u, oy + y * u),
                size = Size(w * u, h * u),
                cornerRadius = CornerRadius(r * u),
            )
        }

        val frameBg = if (active) colors.primaryContainer else colors.surfaceContainerHighest
        val cardBg = colors.surfaceContainerHigh
        val ink = if (active) colors.primary else colors.onSurfaceVariant
        val mutedInk = ink.copy(alpha = 0.45f)

        // Outer mini phone sheet
        box(0f, 0f, 56f, 74f, frameBg, r = 10f)
        box(4f, 4f, 48f, 66f, colors.surface, r = 7f)
        // Mini search pill at top
        box(9f, 8f, 38f, 5f, colors.surfaceContainerHighest, r = 2.5f)

        when (mode) {
            MxDrawerCategoryMode.NONE -> {
                for (row in 0 until 4) {
                    for (col in 0 until 3) {
                        box(
                            x = 11f + col * 13f,
                            y = 18f + row * 12f,
                            w = 8f,
                            h = 8f,
                            color = ink,
                            r = 2.5f,
                        )
                    }
                }
            }
            MxDrawerCategoryMode.ALPHABETICAL -> {
                // Card A
                box(8f, 17f, 34f, 22f, cardBg, r = 5f)
                drawCircle(
                    color = ink,
                    radius = 3f * u,
                    center = Offset(ox + 14f * u, oy + 22f * u),
                )
                for (col in 0 until 3) {
                    box(11f + col * 10f, 28f, 7f, 7f, ink, r = 2f)
                }
                // Card B
                box(8f, 42f, 34f, 22f, cardBg, r = 5f)
                drawCircle(
                    color = ink,
                    radius = 3f * u,
                    center = Offset(ox + 14f * u, oy + 47f * u),
                )
                for (col in 0 until 2) {
                    box(11f + col * 10f, 53f, 7f, 7f, ink, r = 2f)
                }
                // Side A–Z index rail
                for (i in 0 until 7) {
                    drawCircle(
                        color = if (i == 0) ink else mutedInk,
                        radius = if (i == 0) 2.1f * u else 1.3f * u,
                        center = Offset(ox + 46.5f * u, oy + (21f + i * 6.5f) * u),
                    )
                }
            }
            MxDrawerCategoryMode.APP_CATEGORY -> {
                // Category card 1
                box(8f, 17f, 40f, 19f, cardBg, r = 5f)
                box(11f, 20f, 14f, 3f, ink, r = 1.5f)
                for (col in 0 until 3) {
                    box(11f + col * 12f, 26f, 7f, 7f, ink, r = 2f)
                }
                // Category card 2
                box(8f, 39f, 40f, 19f, cardBg, r = 5f)
                box(11f, 42f, 16f, 3f, ink, r = 1.5f)
                for (col in 0 until 3) {
                    box(11f + col * 12f, 48f, 7f, 7f, ink, r = 2f)
                }
                // Floating bottom search-styled pill with evenly spaced category icons
                box(8f, 60f, 40f, 7f, colors.surfaceContainerHighest, r = 3.5f)
                for (i in 0 until 5) {
                    drawCircle(
                        color = if (i == 0) ink else mutedInk,
                        radius = 1.9f * u,
                        center = Offset(ox + (13f + i * 7.5f) * u, oy + 63.5f * u),
                    )
                }
            }
        }
    }
}

@Preview(name = "Drawer category (light)", widthDp = 393, heightDp = 680)
@Preview(
    name = "Drawer category (dark)",
    widthDp = 393,
    heightDp = 680,
    locale = "zh-rCN",
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun DrawerCategoryPickerPreview() {
    MxSettingsTheme {
        DrawerCategoryPicker(
            selectedMode = MxDrawerCategoryMode.ALPHABETICAL,
            onModeSelected = {},
            onBack = {},
        )
    }
}
