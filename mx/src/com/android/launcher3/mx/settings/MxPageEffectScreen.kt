package com.android.launcher3.mx.settings

import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.mx.effects.MxPageEffect
import com.android.launcher3.mx.effects.MxPageSurfaceRenderer
import com.android.launcher3.mx.effects.MxPageTransforms

/** Picks the home screen page transition; each option plays a looping preview of the effect. */
@Composable
internal fun MxPageEffectScreen(repo: MxSettingsRepository, onBack: () -> Unit) {
    var selected by remember { mutableStateOf(repo.pageEffect) }
    var bounce by remember { mutableStateOf(repo.edgeBounce) }

    SettingsScaffold(title = stringResource(R.string.mx_page_effect_title), onBack = onBack) {
        padding ->
        PageEffectOptions(
            selected = selected,
            bounce = bounce,
            onEffectSelected = {
                selected = it
                repo.pageEffect = it
            },
            onBounceChanged = {
                bounce = it
                repo.edgeBounce = it
            },
            modifier = Modifier.padding(padding),
        )
    }
}

@Composable
private fun PageEffectOptions(
    selected: MxPageEffect,
    bounce: Boolean,
    onEffectSelected: (MxPageEffect) -> Unit,
    onBounceChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val surfaceRenderer = remember { MxPageSurfaceRenderer.createOrNull() }
    val effects = remember(surfaceRenderer) {
        MxPageEffect.entries.filter { !it.usesSurfaceProjection || surfaceRenderer?.supports(it) == true }
    }
    val displayedSelection = if (selected in effects) selected else MxPageEffect.CLASSIC

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val previewAspectRatio = if (maxWidth >= 560.dp) 0.88f else 0.66f
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 136.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.widthIn(max = 1100.dp).fillMaxSize(),
        ) {
            items(effects, key = { it.key }) { effect ->
                EffectCard(
                    effect = effect,
                    surfaceRenderer = surfaceRenderer.takeIf { effect.usesSurfaceProjection },
                    selected = effect == displayedSelection,
                    previewAspectRatio = previewAspectRatio,
                    onClick = { onEffectSelected(effect) },
                )
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MxSettingsColors.card,
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    SwitchItem(
                        title = stringResource(R.string.mx_page_bounce_title),
                        summary = stringResource(R.string.mx_page_bounce_summary),
                        checked = bounce,
                        onCheckedChange = onBounceChanged,
                    )
                }
            }
        }
    }
}

@Composable
private fun EffectCard(
    effect: MxPageEffect,
    surfaceRenderer: MxPageSurfaceRenderer?,
    selected: Boolean,
    previewAspectRatio: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor by animateColorAsState(
        if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        label = "effectBorder",
    )
    val label = stringResource(effect.label)
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
        border = BorderStroke(2.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .semantics {
                role = Role.RadioButton
                this.selected = selected
            },
    ) {
        Column(Modifier.padding(12.dp)) {
            EffectPreview(
                effect = effect,
                surfaceRenderer = surfaceRenderer,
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
                    text = label,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    style = MaterialTheme.typography.titleMedium,
                    color =
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurface,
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
        }
    }
}

/**
 * Two mini home pages that swipe forward and back in a loop, transformed with the same math the
 * workspace uses ([MxPageTransforms]).
 */
@Composable
private fun EffectPreview(
    effect: MxPageEffect,
    surfaceRenderer: MxPageSurfaceRenderer?,
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "effectPreview")
    // 0 = first page centered, 1 = second page centered.
    val scroll = transition.animateFloat(
        initialValue = 0f,
        // Must differ from initialValue, or the transition never runs; keyframes set the path.
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = keyframes {
                durationMillis = 3600
                0f at 0
                0f at 500
                1f at 1500 using FastOutSlowInEasing
                1f at 2300
                0f at 3300 using FastOutSlowInEasing
                0f at 3600
            },
            repeatMode = RepeatMode.Restart,
        ),
        label = "scroll",
    )
    EffectPreviewFrame(effect, { scroll.value }, surfaceRenderer, modifier)
}

/**
 * [scroll] is read only inside layer and draw blocks, so the looping preview redraws each frame
 * without recomposing or remeasuring the card.
 */
@Composable
private fun EffectPreviewFrame(
    effect: MxPageEffect,
    scroll: () -> Float,
    surfaceRenderer: MxPageSurfaceRenderer?,
    modifier: Modifier = Modifier,
) {
    val previewEffect = if (effect.usesSurfaceProjection && surfaceRenderer?.supports(effect) != true) {
        MxPageEffect.CLASSIC
    } else {
        effect
    }
    val cameraDistance = with(LocalDensity.current) { 8.dp.toPx() } * 8f
    val pageColors = listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.tertiary)
    val wallpaper = MaterialTheme.colorScheme.surfaceContainerHighest
    // Padding rounds to whole pixels; match it so blinds slats line up with the icon columns.
    val miniPageInset = with(LocalDensity.current) { MiniPageHorizontalPadding.roundToPx() }.toFloat()
    val blindsEnds = remember(previewEffect, miniPageInset) {
        if (previewEffect == MxPageEffect.BLINDS) BlindsEnds(miniPageInset) else null
    }

    Box(modifier.graphicsLayer { clip = true }) {
        Canvas(Modifier.fillMaxSize()) { drawRect(wallpaper) }
        for (index in 0..1) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val width = size.width
                        val height = size.height
                        if (width <= 0f || height <= 0f) return@graphicsLayer
                        val progress = scroll() - index
                        val t = MxPageTransforms.compute(
                            previewEffect, progress, width, height, stride = width,
                        )
                        this.cameraDistance = cameraDistance
                        transformOrigin = TransformOrigin(t.pivotX / width, t.pivotY / height)
                        // Base slide of a paged view, plus the effect's own offset.
                        translationX = -progress * width + t.translationX
                        rotationY = t.rotationY
                        rotationZ = t.rotation
                        scaleX = t.scale
                        scaleY = t.scale
                        alpha = t.alpha
                        renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            surfaceRenderer?.render(
                                previewEffect, progress, width, height, stride = width,
                                blindsEnds = blindsEnds?.forWidth(width),
                            )?.asComposeRenderEffect()
                        } else {
                            null
                        }
                    }
            ) {
                MiniPage(
                    color = pageColors[index],
                    waveProgress = if (previewEffect == MxPageEffect.WAVE) {
                        { scroll() - index }
                    } else null,
                    strideInset = miniPageInset,
                )
            }
        }
    }
}

/** Column ends of the mini page grid, recomputed only when the preview width changes. */
private class BlindsEnds(private val inset: Float) {
    private var width = Float.NaN
    private var ends = FloatArray(0)

    fun forWidth(width: Float): FloatArray {
        if (width != this.width) {
            this.width = width
            val cell = (width - 2 * inset) / MiniPageColumns
            ends = if (cell <= 0f) floatArrayOf(width) else FloatArray(MiniPageColumns) { index ->
                if (index == MiniPageColumns - 1) width else inset + (index + 1) * cell
            }
        }
        return ends
    }
}

/**
 * A 4×5 grid of rounded icons, as on a phone home page. [waveProgress] is read while drawing;
 * the page stride is the canvas width plus the horizontal [strideInset] on both sides.
 */
@Composable
private fun MiniPage(color: Color, waveProgress: (() -> Float)?, strideInset: Float) {
    Canvas(Modifier.fillMaxSize().padding(horizontal = MiniPageHorizontalPadding, vertical = 16.dp)) {
        val rows = 5
        val cellW = size.width / MiniPageColumns
        val cellH = size.height / rows
        val icon = minOf(cellW, cellH) * 0.6f
        val wave = waveProgress?.invoke() ?: 0f
        val stride = size.width + 2 * strideInset
        for (r in 0 until rows) {
            val rowFraction = (r + 0.5f) / rows
            val lag = MxPageTransforms.waveOffset(wave, stride, rowFraction)
            for (c in 0 until MiniPageColumns) {
                drawRoundRect(
                    color = color,
                    topLeft = Offset(
                        c * cellW + (cellW - icon) / 2 + lag,
                        r * cellH + (cellH - icon) / 2,
                    ),
                    size = Size(icon, icon),
                    cornerRadius = CornerRadius(icon * 0.3f),
                )
            }
        }
    }
}

private const val MiniPageColumns = 4
private val MiniPageHorizontalPadding = 10.dp

@Preview(name = "Blinds mid-swipe", widthDp = 180, heightDp = 272)
@Composable
private fun MxBlindsMidSwipePreview() {
    MxSettingsTheme {
        EffectPreviewFrame(
            effect = MxPageEffect.BLINDS,
            scroll = { 0.5f },
            surfaceRenderer = remember { MxPageSurfaceRenderer.createOrNull() },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
        )
    }
}

@Preview(name = "Cylinder mid-swipe", widthDp = 180, heightDp = 272)
@Composable
private fun MxCylinderMidSwipePreview() {
    MxSettingsTheme {
        EffectPreviewFrame(
            effect = MxPageEffect.CYLINDER,
            scroll = { 0.5f },
            surfaceRenderer = remember { MxPageSurfaceRenderer.createOrNull() },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
        )
    }
}

@Preview(name = "Sphere mid-swipe", widthDp = 180, heightDp = 272)
@Composable
private fun MxSphereMidSwipePreview() {
    MxSettingsTheme {
        EffectPreviewFrame(
            effect = MxPageEffect.SPHERE,
            scroll = { 0.5f },
            surfaceRenderer = remember { MxPageSurfaceRenderer.createOrNull() },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
        )
    }
}

@Preview(name = "Paper Curl mid-swipe", widthDp = 180, heightDp = 272)
@Composable
private fun MxPaperCurlMidSwipePreview() {
    MxSettingsTheme {
        EffectPreviewFrame(
            effect = MxPageEffect.PAPER_CURL,
            scroll = { 0.5f },
            surfaceRenderer = remember { MxPageSurfaceRenderer.createOrNull() },
            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
        )
    }
}

@Preview(name = "Phone portrait", widthDp = 360, heightDp = 780)
@Preview(name = "Phone landscape", widthDp = 780, heightDp = 360)
@Preview(name = "Tablet portrait", widthDp = 800, heightDp = 1280)
@Preview(name = "Tablet landscape", widthDp = 1280, heightDp = 800)
@Composable
private fun MxPageEffectSettingsPreview() {
    MxSettingsTheme {
        SettingsScaffold(title = stringResource(R.string.mx_page_effect_title), onBack = {}) { padding ->
            PageEffectOptions(
                selected = MxPageEffect.CLASSIC,
                bounce = false,
                onEffectSelected = {},
                onBounceChanged = {},
                modifier = Modifier.padding(padding),
            )
        }
    }
}
