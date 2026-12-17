package com.android.launcher3.mx.settings

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MxSettingsColors.card,
    ) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            StepSlider(
                label = label,
                value = value,
                range = range,
                onValueChange = onValueChange,
                modifier = Modifier.padding(top = 8.dp),
            )
            StopLabels(range = range, value = value)
        }
    }
}

/**
 * Rounded track with a dot at each stop and a circular thumb. The thumb follows the finger while
 * dragging, snaps to the nearest stop with a spring, and grows slightly while held.
 */
@Composable
private fun StepSlider(
    label: String,
    value: Int,
    range: IntRange,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val stops = (range.last - range.first).coerceAtLeast(1)
    val currentValue by rememberUpdatedState(value)
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    // Thumb position as a 0..1 fraction of the track.
    val position = remember { Animatable((value - range.first).toFloat() / stops) }
    var held by remember { mutableStateOf(false) }
    val thumbScale by animateFloatAsState(if (held) 1.15f else 1f, label = "thumbScale")
    val snapSpec = spring<Float>(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = 600f)

    fun select(newValue: Int) {
        val clamped = newValue.coerceIn(range)
        if (clamped != currentValue) {
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            currentOnValueChange(clamped)
        }
    }

    // Follow external changes such as Reset, unless the user is dragging.
    LaunchedEffect(value) {
        if (!held) position.animateTo((value - range.first).toFloat() / stops, snapSpec)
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
                stateDescription = value.toString()
                progressBarRangeInfo = ProgressBarRangeInfo(
                    current = value.toFloat(),
                    range = range.first.toFloat()..range.last.toFloat(),
                    steps = (stops - 1).coerceAtLeast(0),
                )
                setProgress { target ->
                    select(target.roundToInt())
                    true
                }
            }
            .pointerInput(range) {
                val inset = TRACK_INSET.toPx()
                fun fractionAt(x: Float) =
                    ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                detectTapGestures(
                    onPress = {
                        held = true
                        tryAwaitRelease()
                        held = false
                    },
                    onTap = { offset ->
                        val target = (fractionAt(offset.x) * stops).roundToInt()
                        select(range.first + target)
                        scope.launch { position.animateTo(target.toFloat() / stops, snapSpec) }
                    },
                )
            }
            .pointerInput(range) {
                val inset = TRACK_INSET.toPx()
                fun fractionAt(x: Float) =
                    ((x - inset) / (size.width - 2 * inset)).coerceIn(0f, 1f)
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        held = true
                        scope.launch { position.snapTo(fractionAt(offset.x)) }
                    },
                    onDragEnd = {
                        held = false
                        val target = (position.value * stops).roundToInt()
                        scope.launch { position.animateTo(target.toFloat() / stops, snapSpec) }
                    },
                    onDragCancel = {
                        held = false
                        val target = (currentValue - range.first).toFloat() / stops
                        scope.launch { position.animateTo(target, snapSpec) }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val fraction = fractionAt(change.position.x)
                        scope.launch { position.snapTo(fraction) }
                        select(range.first + (fraction * stops).roundToInt())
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
        val thumbX = inset + trackW * position.value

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
            topLeft = Offset(inset - trackH / 2, trackTop),
            size = Size(thumbX - inset + trackH, trackH),
            cornerRadius = corner,
        )
        // A dot at each stop.
        val dotR = STOP_DOT.toPx() / 2
        for (i in 0..stops) {
            val x = inset + trackW * i / stops
            drawCircle(
                color = if (x <= thumbX) dotOnActive else dotOnInactive,
                radius = dotR,
                center = Offset(x, cy),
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
