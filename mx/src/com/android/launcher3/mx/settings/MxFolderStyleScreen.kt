package com.android.launcher3.mx.settings

import android.content.res.Configuration
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.folder.ClippedFolderIconLayoutRule
import com.android.launcher3.graphics.ShapeDelegate
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.mx.folder.MxFolderStyle
import kotlin.math.roundToInt

@Composable
internal fun MxFolderStyleScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var selectedStyle by remember(repo) { mutableStateOf(repo.folderStyle) }
    val context = LocalContext.current
    val folderShape = remember(context) { ThemeManager.INSTANCE.get(context).folderShape }
    FolderStylePicker(
        selectedStyle = selectedStyle,
        folderShape = folderShape,
        onStyleSelected = { style ->
            if (style != selectedStyle) {
                repo.folderStyle = style
                selectedStyle = style
            }
        },
        onBack = onBack,
    )
}

@Composable
private fun FolderStylePicker(
    selectedStyle: MxFolderStyle,
    folderShape: ShapeDelegate,
    onStyleSelected: (MxFolderStyle) -> Unit,
    onBack: () -> Unit,
) {
    SettingsScaffold(title = stringResource(R.string.mx_folder_style_title), onBack = onBack) {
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
                for (style in MxFolderStyle.entries) {
                    val selected = style == selectedStyle
                    val colors = MaterialTheme.colorScheme
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp)
                            .background(
                                if (selected) colors.secondaryContainer.copy(alpha = 0.45f)
                                else MxSettingsColors.page,
                            )
                            .selectable(selected = selected, role = Role.RadioButton) {
                                onStyleSelected(style)
                            }
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                    ) {
                        FolderStyleSwatch(style, folderShape)
                        Text(
                            text = stringResource(style.label),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        RadioButton(selected = selected, onClick = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderStyleSwatch(style: MxFolderStyle, folderShape: ShapeDelegate) {
    val colors = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val viewport = 56.dp
    val viewportPx = with(density) { viewport.roundToPx() }
    val tiles = remember(style, viewportPx, rtl) {
        val layout = ClippedFolderIconLayoutRule().apply {
            init(viewportPx, PREVIEW_ICON_INTRINSIC_SIZE, rtl, 3)
            setStyle(style)
        }
        List(style.capacity) { index ->
            layout.computePreviewItemDrawingParams(index, style.capacity, null)
        }
    }
    val backgroundPath = remember(style, folderShape, viewportPx) {
        val shape = if (style == MxFolderStyle.CIRCLE) ShapeDelegate.Circle() else folderShape
        shape.getPath(viewportPx.toFloat()).asComposePath()
    }
    val palette = listOf(
        colors.primaryContainer to colors.onPrimaryContainer,
        colors.secondaryContainer to colors.onSecondaryContainer,
        colors.tertiaryContainer to colors.onTertiaryContainer,
    )

    Box(Modifier.size(viewport)) {
        Canvas(Modifier.matchParentSize()) {
            drawPath(backgroundPath, colors.surfaceContainerHighest)
        }
        tiles.forEachIndexed { index, tile ->
            val tileSize = with(density) { (PREVIEW_ICON_INTRINSIC_SIZE * tile.getScale()).toDp() }
            val (background, foreground) = palette[index % palette.size]
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .absoluteOffset {
                        IntOffset(tile.getTransX().roundToInt(), tile.getTransY().roundToInt())
                    }
                    .size(tileSize)
                    .background(background, RoundedCornerShape(percent = 32)),
            ) {
                Icon(
                    painter = painterResource(PREVIEW_ICONS[index % PREVIEW_ICONS.size]),
                    contentDescription = null,
                    tint = foreground,
                    modifier = Modifier.size(tileSize * 0.67f),
                )
            }
        }
    }
}

private const val PREVIEW_ICON_INTRINSIC_SIZE = 100f
private val PREVIEW_ICONS = intArrayOf(
    R.drawable.ic_schedule,
    R.drawable.ic_conversations_widget_category,
    R.drawable.ic_setting,
    R.drawable.ic_note_taking_widget_category,
    R.drawable.ic_game,
    R.drawable.ic_palette,
    R.drawable.ic_apps,
    R.drawable.ic_translate,
    R.drawable.ic_pin,
)

@Preview(name = "Folder styles", widthDp = 393, heightDp = 851)
@Preview(
    name = "Folder styles (dark)",
    widthDp = 320,
    heightDp = 640,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun FolderStylePickerPreview() {
    MxSettingsTheme {
        FolderStylePicker(
            selectedStyle = MxFolderStyle.GRID_3X3,
            folderShape = ShapeDelegate.RoundedSquare(0.6f),
            onStyleSelected = {},
            onBack = {},
        )
    }
}
