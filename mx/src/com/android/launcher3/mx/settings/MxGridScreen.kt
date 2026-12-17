package com.android.launcher3.mx.settings

import android.widget.Toast
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.mx.grid.MxGridSettings
import com.android.launcher3.mx.grid.MxGridSettings.GridSize
import kotlin.math.ceil

/** Lets the user pick workspace columns and rows with swipe wheels and a live preview. */
@Composable
internal fun MxGridScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val current = repo.currentGrid
    val default = repo.defaultGrid
    var columns by rememberSaveable { mutableIntStateOf(current.columns) }
    var rows by rememberSaveable { mutableIntStateOf(current.rows) }
    val pending = GridSize(columns, rows)

    SettingsScaffold(
        title = stringResource(R.string.mx_grid_title),
        onBack = onBack,
        bottomBar = {
            GridActions(
                canReset = default != null && pending != default,
                canApply = pending != current,
                onReset = {
                    if (default != null) {
                        columns = default.columns
                        rows = default.rows
                    }
                },
                onApply = {
                    repo.applyGrid(pending)
                    Toast.makeText(context, R.string.mx_grid_applied, Toast.LENGTH_SHORT).show()
                    onBack()
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            GridPreview(
                columns = columns,
                rows = rows,
                hotseat = repo.hotseatCount,
                modifier = Modifier.widthIn(max = 200.dp).fillMaxWidth(0.5f),
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.mx_grid_summary, columns, rows),
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(20.dp))

            MxGridSlider(
                label = stringResource(R.string.mx_grid_columns),
                value = columns,
                range = MxGridSettings.MIN_COLUMNS..MxGridSettings.MAX_COLUMNS,
                onValueChange = { columns = it },
            )
            Spacer(Modifier.height(12.dp))
            MxGridSlider(
                label = stringResource(R.string.mx_grid_rows),
                value = rows,
                range = MxGridSettings.MIN_ROWS..MxGridSettings.MAX_ROWS,
                onValueChange = { rows = it },
            )

            Spacer(Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.mx_grid_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun GridActions(
    canReset: Boolean,
    canApply: Boolean,
    onReset: () -> Unit,
    onApply: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedButton(
                enabled = canReset,
                onClick = onReset,
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Text(stringResource(R.string.mx_grid_reset))
            }
            Button(
                enabled = canApply,
                onClick = onApply,
                modifier = Modifier.weight(1f).height(52.dp),
            ) {
                Text(stringResource(R.string.mx_grid_apply))
            }
        }
    }
}

/**
 * Phone-shaped preview with one rounded square per workspace cell. Column and row counts animate
 * as floats, so the cell that is being added or removed fades and slides in or out.
 */
@Composable
private fun GridPreview(columns: Int, rows: Int, hotseat: Int, modifier: Modifier = Modifier) {
    val config = LocalConfiguration.current
    val aspect = config.screenWidthDp.toFloat() / config.screenHeightDp.coerceAtLeast(1)
    val cellColor = MaterialTheme.colorScheme.primary
    val hotseatColor = MaterialTheme.colorScheme.tertiary
    val dockColor = MaterialTheme.colorScheme.surfaceContainerLow
    val description = stringResource(R.string.mx_grid_summary, columns, rows)
    val animSpec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 400f)
    val animColumns by animateFloatAsState(columns.toFloat(), animSpec, label = "columns")
    val animRows by animateFloatAsState(rows.toFloat(), animSpec, label = "rows")

    Surface(
        modifier = modifier.aspectRatio(aspect.coerceIn(0.3f, 1f)),
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
    ) {
        Box(Modifier.padding(horizontal = 12.dp, vertical = 24.dp)) {
            Canvas(Modifier.fillMaxSize().semantics { contentDescription = description }) {
                val cols = animColumns.coerceAtLeast(1f)
                val rws = animRows.coerceAtLeast(1f)
                // Workspace on top, then a divider and the hotseat dock.
                val dockH = size.height * 0.14f
                val gridH = size.height - dockH - 8.dp.toPx()
                val cellW = size.width / cols
                val cellH = gridH / rws
                val icon = minOf(cellW, cellH) * 0.62f
                val radius = CornerRadius(icon * 0.32f)
                for (r in 0 until ceil(rws).toInt()) {
                    val rowAlpha = (rws - r).coerceIn(0f, 1f)
                    for (c in 0 until ceil(cols).toInt()) {
                        val alpha = rowAlpha * (cols - c).coerceIn(0f, 1f)
                        if (alpha <= 0f) continue
                        drawRoundRect(
                            color = cellColor,
                            alpha = alpha,
                            topLeft = Offset(
                                c * cellW + (cellW - icon) / 2,
                                r * cellH + (cellH - icon) / 2,
                            ),
                            size = Size(icon, icon),
                            cornerRadius = radius,
                        )
                    }
                }

                val dockTop = size.height - dockH
                drawRoundRect(
                    color = dockColor,
                    topLeft = Offset(0f, dockTop),
                    size = Size(size.width, dockH),
                    cornerRadius = CornerRadius(dockH / 2),
                )
                if (hotseat > 0) {
                    val slotW = size.width / hotseat
                    val dockIcon = minOf(slotW, dockH) * 0.6f
                    for (i in 0 until hotseat) {
                        drawRoundRect(
                            color = hotseatColor,
                            topLeft = Offset(
                                i * slotW + (slotW - dockIcon) / 2,
                                dockTop + (dockH - dockIcon) / 2,
                            ),
                            size = Size(dockIcon, dockIcon),
                            cornerRadius = CornerRadius(dockIcon * 0.32f),
                        )
                    }
                }
            }
        }
    }
}
