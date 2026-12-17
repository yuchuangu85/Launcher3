package com.android.launcher3.mx.settings

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val SLIDER_HEIGHT = 40.dp
private val TRACK_HEIGHT = 12.dp
private val THUMB_SIZE = 26.dp
private val THUMB_RING = 4.dp
private val STOP_DOT = 4.dp

/** Distance from the slider edge to its first and last stop: half the thumb, so it fits. */
private val TRACK_INSET = THUMB_SIZE / 2

/**
 * Card with a stepped slider for one grid dimension, and the possible values labelled below.
 *
 * The slider is drawn here instead of using material3 Slider: the app compiles against the
 * Compose copy inside SystemUI.jar, whose Slider overloads with a custom thumb do not exist in the
 * packaged material3, so they crash at runtime.
 */
@Composable
internal fun MxGridSlider(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    MxSliderCard(label = label, value = value.toString(), modifier = modifier) {
        MxSettingsSlider(
            label = label,
            value = value.toFloat(),
            range = range.first.toFloat()..range.last.toFloat(),
            valueLabel = value.toString(),
            intervals = range.last - range.first,
            onValueChange = { onValueChange(it.roundToInt()) },
            modifier = Modifier.padding(top = 8.dp),
        )
        StopLabels(range = range, value = value)
    }
}

@Composable
internal fun MxSliderCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) {
                    Box(Modifier.padding(end = 12.dp)) {
                        leading()
                    }
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            content()
        }
    }
}

/**
 * Shared track and thumb. Discrete sliders snap to their stops; continuous ones can preview
 * changes during a gesture and commit only on release.
 */
@Composable
internal fun MxSettingsSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueLabel: String,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    intervals: Int = 0,
    onValueChangeFinished: ((Float) -> Unit)? = null,
    onValueChangeCanceled: (() -> Unit)? = null,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val span = range.endInclusive - range.start
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnFinished by rememberUpdatedState(onValueChangeFinished)
    val currentOnCanceled by rememberUpdatedState(onValueChangeCanceled)

    fun fractionOf(value: Float) = ((value - range.start) / span).coerceIn(0f, 1f)
    fun snap(fraction: Float) = if (intervals > 0) {
        (fraction * intervals).roundToInt().toFloat() / intervals
    } else fraction
    fun valueAt(fraction: Float) = range.start + span * snap(fraction)

    // Thumb position as a 0..1 fraction of the track.
    val position = remember(range) { Animatable(fractionOf(value)) }
    var pressed by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf(false) }
    val held = pressed || dragging
    val thumbScale by animateFloatAsState(if (held) 1.15f else 1f, label = "thumbScale")
    val snapSpec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 600f)

    fun select(fraction: Float, finished: Boolean = false) {
        val target = valueAt(fraction)
        if (target != currentValue) {
            if (intervals > 0) view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            currentOnValueChange(target)
        }
        if (finished) currentOnFinished?.invoke(target)
    }

    // Follow external changes such as Reset, unless the user is dragging.
    LaunchedEffect(value) {
        if (intervals > 0 && !dragging) position.animateTo(fractionOf(value), snapSpec)
    }

    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.secondaryContainer
    val dotOnActive = MaterialTheme.colorScheme.onPrimary
    val dotOnInactive = MaterialTheme.colorScheme.onSecondaryContainer
    val ring = Color.White

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(SLIDER_HEIGHT)
            .semantics {
                contentDescription = label
                stateDescription = valueLabel
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value,
                    range = range,
                    steps = (intervals - 1).coerceAtLeast(0),
                )
                setProgress { target ->
                    select(fractionOf(target), finished = true)
                    true
                }
            }
            .onKeyEvent { event ->
                val fraction = fractionOf(value)
                val step = 1f / if (intervals > 0) intervals else 100
                val target = when (event.key) {
                    Key.DirectionLeft -> fraction + if (rtl) step else -step
                    Key.DirectionRight -> fraction + if (rtl) -step else step
                    Key.DirectionDown -> fraction - step
                    Key.DirectionUp -> fraction + step
                    Key.MoveHome -> 0f
                    Key.MoveEnd -> 1f
                    else -> return@onKeyEvent false
                }
                if (event.type == KeyEventType.KeyUp) {
                    select(target.coerceIn(0f, 1f), finished = true)
                }
                true
            }
            .focusable()
            .pointerInput(range, intervals, rtl) {
                val inset = TRACK_INSET.toPx()
                fun fractionAt(x: Float) =
                    (((if (rtl) size.width - x else x) - inset) /
                        (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { offset ->
                        val fraction = fractionAt(offset.x)
                        select(fraction, finished = true)
                        if (intervals > 0) scope.launch { position.animateTo(snap(fraction), snapSpec) }
                    },
                )
            }
            .pointerInput(range, intervals, rtl) {
                val inset = TRACK_INSET.toPx()
                fun fractionAt(x: Float) =
                    (((if (rtl) size.width - x else x) - inset) /
                        (size.width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
                var lastFraction = 0f
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        lastFraction = fractionAt(offset.x)
                        val fraction = lastFraction
                        if (intervals > 0) scope.launch { position.snapTo(fraction) }
                    },
                    onDragEnd = {
                        dragging = false
                        val fraction = lastFraction
                        if (intervals > 0) {
                            scope.launch { position.animateTo(snap(fraction), snapSpec) }
                        } else {
                            select(fraction, finished = true)
                        }
                    },
                    onDragCancel = {
                        dragging = false
                        currentOnCanceled?.invoke()
                        if (intervals > 0) {
                            scope.launch { position.animateTo(fractionOf(currentValue), snapSpec) }
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = fractionAt(change.position.x)
                        lastFraction = fraction
                        if (intervals > 0) scope.launch { position.snapTo(fraction) }
                        select(fraction)
                    },
                )
            },
    ) {
        val inset = TRACK_INSET.toPx()
        val trackW = size.width - 2 * inset
        val trackH = TRACK_HEIGHT.toPx()
        val cy = size.height / 2
        val trackTop = cy - trackH / 2
        val corner = CornerRadius(trackH / 2)
        val fraction = if (intervals > 0) position.value else fractionOf(value)
        fun xAt(fraction: Float) = inset + trackW * if (rtl) 1f - fraction else fraction
        val thumbX = xAt(fraction)

        // Full track, with rounded ends that reach just past the first and last stop.
        drawRoundRect(
            color = inactive,
            topLeft = Offset(inset - trackH / 2, trackTop),
            size = Size(trackW + trackH, trackH),
            cornerRadius = corner,
        )
        // Active part from the start to the thumb.
        drawRoundRect(
            color = active,
            topLeft = Offset(if (rtl) thumbX - trackH / 2 else inset - trackH / 2, trackTop),
            size = Size(trackW * fraction + trackH, trackH),
            cornerRadius = corner,
        )
        // Continuous sliders mark only the endpoints, without snapping between them.
        val dotR = STOP_DOT.toPx() / 2
        val stops = intervals.coerceAtLeast(1)
        for (i in 0..stops) {
            val stop = i.toFloat() / stops
            drawCircle(
                color = if (stop <= fraction) dotOnActive else dotOnInactive,
                radius = dotR,
                center = Offset(xAt(stop), cy),
                alpha = 0.8f,
            )
        }
        // Thumb: soft shadow, white ring, primary center.
        val thumbR = THUMB_SIZE.toPx() / 2 * thumbScale
        val shadowOffset = 1.dp.toPx()
        drawCircle(
            color = Color.Black,
            radius = thumbR + shadowOffset,
            center = Offset(thumbX, cy + shadowOffset),
            alpha = 0.15f,
        )
        drawCircle(ring, radius = thumbR, center = Offset(thumbX, cy))
        drawCircle(active, radius = thumbR - THUMB_RING.toPx(), center = Offset(thumbX, cy))
    }
}

@Preview(name = "Grid slider", widthDp = 360)
@Composable
private fun MxGridSliderPreview() {
    MxSettingsTheme {
        MxGridSlider(label = "Columns", value = 5, range = 3..7, onValueChange = {})
    }
}

/** Puts each value label centered under its slider stop. */
@Composable
private fun StopLabels(range: IntRange, value: Int) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Layout(
        modifier = Modifier.fillMaxWidth(),
        content = {
            for (n in range) {
                val selected = n == value
                Text(
                    text = n.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (selected) primary else muted,
                )
            }
        },
    ) { measurables, constraints ->
        val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
        val height = placeables.maxOfOrNull { it.height } ?: 0
        val inset = TRACK_INSET.roundToPx()
        val track = constraints.maxWidth - 2 * inset
        val last = (placeables.size - 1).coerceAtLeast(1)
        layout(constraints.maxWidth, height) {
            placeables.forEachIndexed { i, p ->
                val center = inset + track * i / last
                p.placeRelative(center - p.width / 2, 0)
            }
        }
    }
}
