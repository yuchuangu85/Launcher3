package com.android.launcher3.mx.settings

import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.LinearGradient
import android.graphics.Paint as AndroidPaint
import android.graphics.Path as AndroidPath
import android.graphics.Rect as AndroidRect
import android.graphics.RectF as AndroidRectF
import android.graphics.Shader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.mx.effects.MxRemovalAction
import com.android.launcher3.mx.effects.MxRemovalAnimation
import com.android.launcher3.mx.effects.MxRemovalEffect
import com.android.launcher3.mx.effects.MxRemovalRenderers
import kotlin.math.roundToInt

/** Picks particle effects independently or together for removing icons and uninstalling apps. */
@Composable
internal fun MxRemovalEffectScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var activeAction by remember(repo) { mutableStateOf(repo.lastRemovalEditAction) }
    var deleteEffect by remember(repo) { mutableStateOf(repo.deleteEffect) }
    var uninstallEffect by remember(repo) { mutableStateOf(repo.uninstallEffect) }
    var applyToBoth by remember(repo) { mutableStateOf(deleteEffect == uninstallEffect) }
    var undoRewindEnabled by remember(repo) { mutableStateOf(repo.undoRewindEnabled) }

    SettingsScaffold(title = stringResource(R.string.mx_removal_effect_title), onBack = onBack) {
        padding ->
        RemovalEffectContent(
            activeAction = activeAction,
            applyToBoth = applyToBoth,
            undoRewindEnabled = undoRewindEnabled,
            deleteEffect = deleteEffect,
            uninstallEffect = uninstallEffect,
            onActionSelected = {
                activeAction = it
                repo.lastRemovalEditAction = it
            },
            onApplyToBothChanged = { sync ->
                applyToBoth = sync
                if (sync) {
                    val current = when (activeAction) {
                        MxRemovalAction.DELETE -> deleteEffect
                        MxRemovalAction.UNINSTALL -> uninstallEffect
                    }
                    deleteEffect = current
                    uninstallEffect = current
                    repo.setBothRemovalEffects(current)
                }
            },
            onUndoRewindChanged = { enabled ->
                undoRewindEnabled = enabled
                repo.undoRewindEnabled = enabled
            },
            onEffectSelected = { effect ->
                if (applyToBoth) {
                    deleteEffect = effect
                    uninstallEffect = effect
                    repo.setBothRemovalEffects(effect)
                } else {
                    when (activeAction) {
                        MxRemovalAction.DELETE -> {
                            deleteEffect = effect
                            repo.deleteEffect = effect
                        }
                        MxRemovalAction.UNINSTALL -> {
                            uninstallEffect = effect
                            repo.uninstallEffect = effect
                        }
                    }
                }
            },
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
private fun RemovalEffectContent(
    activeAction: MxRemovalAction,
    applyToBoth: Boolean,
    undoRewindEnabled: Boolean,
    deleteEffect: MxRemovalEffect,
    uninstallEffect: MxRemovalEffect,
    onActionSelected: (MxRemovalAction) -> Unit,
    onApplyToBothChanged: (Boolean) -> Unit,
    onUndoRewindChanged: (Boolean) -> Unit,
    onEffectSelected: (MxRemovalEffect) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selectedEffect = if (applyToBoth) {
        deleteEffect
    } else {
        when (activeAction) {
            MxRemovalAction.DELETE -> deleteEffect
            MxRemovalAction.UNINSTALL -> uninstallEffect
        }
    }
    val sampleBitmap = remember { createPreviewIconBitmap() }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val previewAspectRatio = if (maxWidth >= 560.dp) 1.02f else 0.84f
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 148.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MxSettingsColors.card,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SwitchItem(
                            title = stringResource(R.string.mx_removal_sync_both_title),
                            summary = stringResource(R.string.mx_removal_sync_both_summary),
                            checked = applyToBoth,
                            onCheckedChange = onApplyToBothChanged,
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MxSettingsColors.card,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        SwitchItem(
                            title = stringResource(R.string.mx_removal_undo_rewind_title),
                            summary = stringResource(R.string.mx_removal_undo_rewind_summary),
                            checked = undoRewindEnabled,
                            onCheckedChange = onUndoRewindChanged,
                        )
                    }
                    if (!applyToBoth) {
                        ActionModeSelector(
                            activeAction = activeAction,
                            deleteEffect = deleteEffect,
                            uninstallEffect = uninstallEffect,
                            onActionSelected = onActionSelected,
                        )
                        Text(
                            text = stringResource(
                                if (activeAction == MxRemovalAction.DELETE) {
                                    R.string.mx_removal_editing_delete
                                } else {
                                    R.string.mx_removal_editing_uninstall
                                },
                            ),
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp, top = 2.dp),
                        )
                    }
                }
            }

            items(MxRemovalEffect.entries, key = { it.key }) { effect ->
                RemovalEffectCard(
                    effect = effect,
                    selected = effect == selectedEffect,
                    sampleBitmap = sampleBitmap,
                    previewAspectRatio = previewAspectRatio,
                    onClick = { onEffectSelected(effect) },
                )
            }

            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = stringResource(R.string.mx_removal_effect_replay),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun ActionModeSelector(
    activeAction: MxRemovalAction,
    deleteEffect: MxRemovalEffect,
    uninstallEffect: MxRemovalEffect,
    onActionSelected: (MxRemovalAction) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier
                .fillMaxWidth()
                .padding(6.dp)
                .selectableGroup(),
        ) {
            ActionTab(
                title = stringResource(R.string.mx_removal_tab_delete),
                currentLabel = stringResource(deleteEffect.label),
                selected = activeAction == MxRemovalAction.DELETE,
                onClick = { onActionSelected(MxRemovalAction.DELETE) },
                modifier = Modifier.weight(1f),
            )
            ActionTab(
                title = stringResource(R.string.mx_removal_tab_uninstall),
                currentLabel = stringResource(uninstallEffect.label),
                selected = activeAction == MxRemovalAction.UNINSTALL,
                onClick = { onActionSelected(MxRemovalAction.UNINSTALL) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun ActionTab(
    title: String,
    currentLabel: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val container by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "actionTabBg",
    )
    val titleColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary
        else MaterialTheme.colorScheme.onSurface,
        label = "actionTabTitle",
    )
    val subColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.86f)
        else MaterialTheme.colorScheme.onSurfaceVariant,
        label = "actionTabSub",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = container,
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = currentLabel,
                style = MaterialTheme.typography.labelMedium,
                color = subColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RemovalEffectCard(
    effect: MxRemovalEffect,
    selected: Boolean,
    sampleBitmap: Bitmap,
    previewAspectRatio: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var replayCount by remember { mutableIntStateOf(0) }
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "removalBorder",
    )

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
        border = BorderStroke(2.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clickable {
                replayCount++
                onClick()
            }
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        Column(Modifier.padding(12.dp)) {
            RemovalEffectPreview(
                effect = effect,
                sampleBitmap = sampleBitmap,
                replayCount = replayCount,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(previewAspectRatio)
                    .clip(RoundedCornerShape(16.dp)),
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 10.dp, start = 4.dp, end = 2.dp),
            ) {
                Text(
                    text = stringResource(effect.label),
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selected) {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.mx_page_effect_selected),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
            Text(
                text = stringResource(effect.description),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 2.dp, start = 4.dp, end = 2.dp),
            )
        }
    }
}

/**
 * Looping live preview driven by the exact same [MxRemovalRenderers] engine used on Home.
 * Progress is read only inside [Canvas] so frames never trigger Compose recomposition.
 */
@Composable
private fun RemovalEffectPreview(
    effect: MxRemovalEffect,
    sampleBitmap: Bitmap,
    replayCount: Int,
    modifier: Modifier = Modifier,
) {
    val cycleMs = when (effect) {
        MxRemovalEffect.FIREWORK -> 2600
        MxRemovalEffect.STARDUST -> 2250
        MxRemovalEffect.NONE -> 2200
        else -> 2100
    }
    val progress = remember(effect) { Animatable(0f) }

    LaunchedEffect(effect, replayCount) {
        while (true) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = cycleMs, easing = LinearEasing),
            )
        }
    }

    RemovalEffectPreviewFrame(
        effect = effect,
        sampleBitmap = sampleBitmap,
        progress = { progress.value },
        seed = PREVIEW_SEED_BASE + effect.ordinal * 997L + replayCount * 31L,
        modifier = modifier,
    )
}

private class CachedPreviewAnimation {
    var width = 0f
    var height = 0f
    var seed = 0L
    var effect: MxRemovalEffect? = null
    var iconRect = AndroidRectF()
    var animation: MxRemovalAnimation? = null
}

@Composable
private fun RemovalEffectPreviewFrame(
    effect: MxRemovalEffect,
    sampleBitmap: Bitmap,
    progress: () -> Float,
    seed: Long,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density
    val cache = remember { CachedPreviewAnimation() }
    val bitmapSrc = remember(sampleBitmap) { AndroidRect(0, 0, sampleBitmap.width, sampleBitmap.height) }
    val iconPaint = remember {
        AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG or AndroidPaint.FILTER_BITMAP_FLAG)
    }
    val tempRect = remember { AndroidRectF() }

    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f) return@Canvas

            // Deep twilight wallpaper backdrop so glowing sparks, stars and shards stand out clearly.
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF151A2D), Color(0xFF232B45), Color(0xFF1A2036)),
                ),
            )

            val iconSize = (minOf(w, h) * 0.28f).coerceIn(28f * density, 48f * density)
            val centerX = w * 0.5f
            val centerY = when (effect) {
                MxRemovalEffect.FIREWORK -> h * 0.75f
                MxRemovalEffect.SHATTER -> h * 0.34f
                else -> h * 0.48f
            }

            // Faint neighboring icons establish a Home-screen context without competing with particles.
            val ghostColor = Color.White.copy(alpha = 0.08f)
            val ghostSize = iconSize * 0.74f
            val ghostRadius = CornerRadius(ghostSize * 0.28f)
            val spacingX = iconSize * 1.48f
            val ghostY = if (effect == MxRemovalEffect.FIREWORK) centerY else h * 0.78f
            for (offset in listOf(-1f, 1f)) {
                val gx = centerX + offset * spacingX - ghostSize * 0.5f
                if (gx >= 6f && gx + ghostSize <= w - 6f) {
                    drawRoundRect(
                        color = ghostColor,
                        topLeft = Offset(gx, ghostY - ghostSize * 0.5f),
                        size = Size(ghostSize, ghostSize),
                        cornerRadius = ghostRadius,
                    )
                }
            }
            if (effect != MxRemovalEffect.FIREWORK) {
                drawRoundRect(
                    color = ghostColor,
                    topLeft = Offset(centerX - ghostSize * 0.5f, h * 0.78f - ghostSize * 0.5f),
                    size = Size(ghostSize, ghostSize),
                    cornerRadius = ghostRadius,
                )
            }

            if (cache.effect != effect || cache.width != w || cache.height != h || cache.seed != seed) {
                cache.effect = effect
                cache.width = w
                cache.height = h
                cache.seed = seed
                cache.iconRect = AndroidRectF(
                    centerX - iconSize * 0.5f,
                    centerY - iconSize * 0.5f,
                    centerX + iconSize * 0.5f,
                    centerY + iconSize * 0.5f,
                )
                cache.animation = MxRemovalRenderers.create(
                    effect = effect,
                    bitmap = sampleBitmap,
                    area = cache.iconRect,
                    viewportWidth = w,
                    viewportHeight = h,
                    density = density,
                    seed = seed,
                    fromTopDropTarget = false,
                )
            }

            val p = progress().coerceIn(0f, 1f)
            val animStart = 0.14f
            val animEnd = 0.84f

            drawIntoCanvas { composeCanvas ->
                val native = composeCanvas.nativeCanvas
                if (effect == MxRemovalEffect.NONE) {
                    // Clean fade-out / pop-in with no particles.
                    val alpha = when {
                        p < 0.08f -> p / 0.08f
                        p < 0.44f -> 1f
                        p < 0.62f -> 1f - (p - 0.44f) / 0.18f
                        else -> 0f
                    }
                    if (alpha > 0.01f) {
                        val pop = if (p < 0.08f) 0.78f + 0.22f * (p / 0.08f) else 1f
                        val half = iconSize * 0.5f * pop
                        tempRect.set(centerX - half, centerY - half, centerX + half, centerY + half)
                        iconPaint.alpha = (255f * alpha).roundToInt().coerceIn(0, 255)
                        native.drawBitmap(sampleBitmap, bitmapSrc, tempRect, iconPaint)
                    }
                } else if (p < animStart) {
                    // Intact icon briefly rests before removal starts.
                    val pop = (p / 0.06f).coerceIn(0f, 1f)
                    val scale = 0.78f + 0.22f * pop
                    val half = iconSize * 0.5f * scale
                    tempRect.set(centerX - half, centerY - half, centerX + half, centerY + half)
                    iconPaint.alpha = (255f * pop).roundToInt().coerceIn(0, 255)
                    native.drawBitmap(sampleBitmap, bitmapSrc, tempRect, iconPaint)
                } else if (p <= animEnd) {
                    val localT = ((p - animStart) / (animEnd - animStart)).coerceIn(0f, 1f)
                    cache.animation?.draw(native, localT)
                }
            }
        }
    }
}

/** Synthesizes a colorful rounded-square sample launcher icon for the effect previews. */
private fun createPreviewIconBitmap(): Bitmap {
    val size = MxRemovalRenderers.SAMPLE_SIZE
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bitmap)
    val pad = size * 0.06f
    val rect = AndroidRectF(pad, pad, size - pad, size - pad)
    val radius = size * 0.24f

    val bgPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, size.toFloat(), size.toFloat(),
            intArrayOf(0xFFFF5E7E.toInt(), 0xFFFF9F43.toInt(), 0xFF7B61FF.toInt()),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
    }
    canvas.drawRoundRect(rect, radius, radius, bgPaint)

    // Bright cyan-white crystalline star emblem so extracted palettes include rich multi-hues.
    val accentPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF5CE1E6.toInt()
    }
    canvas.drawCircle(size * 0.70f, size * 0.30f, size * 0.14f, accentPaint)

    val starPath = AndroidPath().apply {
        val cx = size * 0.46f
        val cy = size * 0.54f
        val outer = size * 0.25f
        val inner = size * 0.09f
        moveTo(cx, cy - outer)
        lineTo(cx + inner, cy - inner)
        lineTo(cx + outer, cy)
        lineTo(cx + inner, cy + inner)
        lineTo(cx, cy + outer)
        lineTo(cx - inner, cy + inner)
        lineTo(cx - outer, cy)
        lineTo(cx - inner, cy - inner)
        close()
    }
    val emblemPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFBF2.toInt()
    }
    canvas.drawPath(starPath, emblemPaint)
    return bitmap
}

private const val PREVIEW_SEED_BASE = 20261223L

@Preview(name = "Phone portrait", widthDp = 393, heightDp = 851)
@Preview(
    name = "Phone portrait (dark)",
    widthDp = 393,
    heightDp = 851,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Preview(name = "Tablet landscape", widthDp = 1024, heightDp = 720)
@Composable
private fun MxRemovalEffectScreenPreview() {
    MxSettingsTheme {
        SettingsScaffold(title = stringResource(R.string.mx_removal_effect_title), onBack = {}) {
            padding ->
            RemovalEffectContent(
                activeAction = MxRemovalAction.DELETE,
                applyToBoth = false,
                undoRewindEnabled = true,
                deleteEffect = MxRemovalEffect.DISSOLVE,
                uninstallEffect = MxRemovalEffect.FIREWORK,
                onActionSelected = {},
                onApplyToBothChanged = {},
                onUndoRewindChanged = {},
                onEffectSelected = {},
                modifier = Modifier.padding(padding),
            )
        }
    }
}
