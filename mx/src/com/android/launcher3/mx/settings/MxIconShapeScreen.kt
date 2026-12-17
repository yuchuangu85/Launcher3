package com.android.launcher3.mx.settings

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.graphics.PathParser
import com.android.launcher3.R
import com.android.launcher3.graphics.ShapeDelegate
import com.android.launcher3.mx.icons.MxIconShapes
import com.android.launcher3.shapes.IconShapeModel
import kotlin.math.roundToInt

@Composable
internal fun MxIconShapeScreen(
    repo: MxSettingsRepository,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var selectedKey by remember(repo) { mutableStateOf(repo.iconShapeKey) }

    MxIconShapeScreen(
        options = repo.iconShapeOptions,
        selectedKey = selectedKey,
        onShapeSelected = { key ->
            if (key != selectedKey) {
                if (key != repo.iconShapeKey) repo.iconShapeKey = key
                selectedKey = repo.iconShapeKey
            }
        },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
internal fun MxIconShapeScreen(
    options: List<IconShapeModel>,
    selectedKey: String,
    onShapeSelected: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        SettingsScaffold(
            title = stringResource(R.string.mx_icon_shape_title),
            onBack = onBack,
        ) { padding ->
            LazyColumn(
                contentPadding = PaddingValues(
                    top = padding.calculateTopPadding() + 8.dp,
                    bottom = padding.calculateBottomPadding() + 24.dp,
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(padding),
            ) {
                if (MxIconShapes.supportsRoundness) {
                    item {
                        IconRoundnessSlider(selectedKey, onShapeSelected)
                    }
                }
                item {
                    Column(modifier = Modifier.selectableGroup()) {
                        options.forEach { shape ->
                            IconShapeRow(
                                shape = shape,
                                selected = shape.key == selectedKey,
                                onClick = { onShapeSelected(shape.key) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IconRoundnessSlider(
    selectedKey: String,
    onShapeSelected: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val savedProgress = MxIconShapes.roundnessForKey(selectedKey) ?: 0.5f
    var progress by remember(selectedKey) { mutableFloatStateOf(savedProgress) }
    val path = remember(progress) { MxIconShapes.roundnessPreviewPath(progress).asComposePath() }
    val title = stringResource(R.string.mx_icon_shape_roundness)
    val value = stringResource(
        R.string.mx_icon_shape_roundness_value,
        (progress * 100).roundToInt(),
    )
    val colorScheme = MaterialTheme.colorScheme

    MxSliderCard(
        label = title,
        value = value,
        modifier = modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        leading = { IconShapeSwatch(path = path, selected = true) },
    ) {
        MxSettingsSlider(
            label = title,
            value = progress,
            range = 0f..1f,
            valueLabel = value,
            onValueChange = { progress = it },
            onValueChangeFinished = { finalValue ->
                val key = MxIconShapes.keyForRoundness(finalValue)
                progress = MxIconShapes.roundnessForKey(key) ?: savedProgress
                if (key != selectedKey) onShapeSelected(key)
            },
            onValueChangeCanceled = { progress = savedProgress },
            modifier = Modifier.padding(top = 8.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.square_shape_title),
                style = MaterialTheme.typography.labelLarge,
                color = colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = stringResource(R.string.circle_shape_title),
                style = MaterialTheme.typography.labelLarge,
                color = colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun IconShapeRow(
    shape: IconShapeModel,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    Row(
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 80.dp)
            .background(
                if (selected) colorScheme.secondaryContainer.copy(alpha = 0.45f)
                else MxSettingsColors.page,
            )
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 16.dp),
    ) {
        IconShapeSwatch(shape = shape, selected = selected)
        Text(
            text = stringResource(shape.titleId),
            style = MaterialTheme.typography.titleMedium,
            color = colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        RadioButton(selected = selected, onClick = null)
    }
}

@Composable
private fun IconShapeSwatch(
    shape: IconShapeModel,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val path = remember(shape.pathString) {
        val androidPath =
            if (shape.pathString.isEmpty()) ShapeDelegate.pickBestShape("").getPath()
            else requireNotNull(PathParser.createPathFromPathData(shape.pathString))
        androidPath.asComposePath()
    }
    IconShapeSwatch(path = path, selected = selected, modifier = modifier)
}

@Composable
private fun IconShapeSwatch(
    path: Path,
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val colors = remember(colorScheme, selected) {
        if (selected) colorScheme.primaryContainer to colorScheme.primary
        else colorScheme.secondaryContainer to colorScheme.outline
    }
    Canvas(modifier = modifier.size(48.dp)) {
        val outlineWidth = (1.dp.toPx() * 100f) / size.width
        scale(scaleX = size.width / 100f, scaleY = size.height / 100f, pivot = Offset.Zero) {
            drawPath(path = path, color = colors.first)
            drawPath(path = path, color = colors.second, style = Stroke(width = outlineWidth))
        }
    }
}

@Preview(name = "Icon shapes - Light", widthDp = 393, heightDp = 851)
@Preview(
    name = "Icon shapes - Dark",
    widthDp = 393,
    heightDp = 851,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "Icon shapes - Narrow", widthDp = 320, heightDp = 640)
@Preview(
    name = "Icon shapes - Narrow dark",
    widthDp = 320,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun MxIconShapeScreenPreview() {
    MxSettingsTheme {
        MxIconShapeScreen(
            options = MxIconShapes.options,
            selectedKey = MxIconShapes.SYSTEM_KEY,
            onShapeSelected = {},
            onBack = {},
        )
    }
}

@Preview(name = "Icon shapes - Custom roundness", widthDp = 393, heightDp = 851)
@Composable
private fun MxIconShapeRoundnessPreview() {
    MxSettingsTheme {
        MxIconShapeScreen(
            options = MxIconShapes.options,
            selectedKey = if (MxIconShapes.supportsRoundness) {
                MxIconShapes.keyForRoundness(0.7f)
            } else {
                MxIconShapes.SYSTEM_KEY
            },
            onShapeSelected = {},
            onBack = {},
        )
    }
}
