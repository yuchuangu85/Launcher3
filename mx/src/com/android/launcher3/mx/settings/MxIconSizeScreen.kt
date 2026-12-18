package com.android.launcher3.mx.settings

import android.content.Context
import android.content.pm.LauncherApps
import android.content.res.Configuration
import android.os.Process
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.android.launcher3.R
import com.android.launcher3.mx.icons.MxIconSize
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MxIconSizeScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var percent by remember(repo) { mutableIntStateOf(repo.iconSizePercent) }
    val context = LocalContext.current
    val icons by produceState(emptyList<ImageBitmap>(), context) {
        value = withContext(Dispatchers.IO) { loadPreviewIcons(context) }
    }
    MxIconSizeScreen(
        percent = percent,
        baseIconSizeDp = repo.baseIconSizeDp,
        icons = icons,
        onPercentChange = {
            if (it != percent) {
                repo.iconSizePercent = it
                percent = repo.iconSizePercent
            }
        },
        onBack = onBack,
    )
}

@Composable
internal fun MxIconSizeScreen(
    percent: Int,
    baseIconSizeDp: Float,
    icons: List<ImageBitmap>,
    onPercentChange: (Int) -> Unit,
    onBack: () -> Unit,
) {
    // The thumb previews while dragging; the launcher re-lays out only on release.
    var preview by remember(percent) { mutableFloatStateOf(percent.toFloat()) }
    val previewPercent = MxIconSize.sanitize(preview.roundToInt())
    val title = stringResource(R.string.mx_icon_size_title)
    val valueLabel = stringResource(R.string.mx_icon_size_value, previewPercent)

    SettingsScaffold(title = title, onBack = onBack) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = padding.calculateTopPadding() + 8.dp,
                bottom = padding.calculateBottomPadding() + 24.dp,
            ),
            modifier = Modifier.fillMaxSize().consumeWindowInsets(padding),
        ) {
            item {
                IconPreview(
                    icons = icons,
                    iconSizeDp = baseIconSizeDp * previewPercent / 100f,
                    maxIconSizeDp = baseIconSizeDp * MxIconSize.MAX_PERCENT / 100f,
                )
            }
            item {
                MxSliderCard(
                    label = title,
                    value = valueLabel,
                    modifier = Modifier.padding(top = 16.dp),
                ) {
                    MxSettingsSlider(
                        label = title,
                        value = preview,
                        range = MxIconSize.MIN_PERCENT.toFloat()..MxIconSize.MAX_PERCENT.toFloat(),
                        valueLabel = valueLabel,
                        intervals =
                            (MxIconSize.MAX_PERCENT - MxIconSize.MIN_PERCENT) /
                                MxIconSize.STEP_PERCENT,
                        onValueChange = { preview = it },
                        onValueChangeFinished = { onPercentChange(it.roundToInt()) },
                        onValueChangeCanceled = { preview = percent.toFloat() },
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.mx_icon_size_small),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = stringResource(R.string.mx_icon_size_large),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item {
                Text(
                    text = stringResource(R.string.mx_icon_size_note),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp),
                )
            }
            if (percent != MxIconSize.DEFAULT_PERCENT) {
                item {
                    TextButton(
                        onClick = { onPercentChange(MxIconSize.DEFAULT_PERCENT) },
                        modifier = Modifier.padding(horizontal = 4.dp),
                    ) {
                        Text(stringResource(R.string.mx_grid_reset))
                    }
                }
            }
        }
    }
}

@Composable
private fun IconPreview(icons: List<ImageBitmap>, iconSizeDp: Float, maxIconSizeDp: Float) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height((maxIconSizeDp + 48f).dp),
        ) {
            repeat(PREVIEW_ICON_COUNT) { i ->
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(maxIconSizeDp.dp)) {
                    val icon = icons.getOrNull(i)
                    if (icon != null) {
                        Image(
                            bitmap = icon,
                            contentDescription = null,
                            modifier = Modifier.size(iconSizeDp.dp),
                        )
                    } else {
                        Surface(
                            shape = RoundedCornerShape(percent = 50),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(iconSizeDp.dp),
                        ) {}
                    }
                }
            }
        }
    }
}

private fun loadPreviewIcons(context: Context): List<ImageBitmap> {
    val launcherApps = context.getSystemService(LauncherApps::class.java) ?: return emptyList()
    val density = context.resources.displayMetrics.densityDpi
    return try {
        launcherApps.getActivityList(null, Process.myUserHandle())
            .asSequence()
            .filter { it.componentName.packageName != context.packageName }
            .take(PREVIEW_ICON_COUNT)
            .map { it.getIcon(density).toBitmap().asImageBitmap() }
            .toList()
    } catch (e: SecurityException) {
        emptyList()
    }
}

private const val PREVIEW_ICON_COUNT = 4

@Preview(name = "Icon size - Light", widthDp = 393, heightDp = 851)
@Preview(
    name = "Icon size - Dark",
    widthDp = 393,
    heightDp = 851,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "Icon size - Narrow", widthDp = 320, heightDp = 640)
@Composable
private fun MxIconSizeScreenPreview() {
    MxSettingsTheme {
        MxIconSizeScreen(
            percent = 115,
            baseIconSizeDp = 52f,
            icons = emptyList(),
            onPercentChange = {},
            onBack = {},
        )
    }
}
