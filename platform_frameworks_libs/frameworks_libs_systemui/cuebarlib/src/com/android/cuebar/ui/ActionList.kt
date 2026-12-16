/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.cuebar.ui

import android.os.VibrationEffect
import android.os.VibrationEffect.Composition.PRIMITIVE_LOW_TICK
import android.os.VibrationEffect.Composition.PRIMITIVE_THUD
import android.os.VibrationEffect.Composition.PRIMITIVE_TICK
import android.os.Vibrator
import android.service.personalcontext.hint.ContextHint
import android.service.personalcontext.insight.ContextInsight
import android.view.Surface.ROTATION_270
import android.view.Surface.ROTATION_90
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
import androidx.compose.foundation.gestures.snapTo
import androidx.compose.foundation.gestures.snapping.SnapPosition
import androidx.compose.foundation.gestures.snapping.SnapPosition.End
import androidx.compose.foundation.gestures.snapping.SnapPosition.Start
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Alignment.Companion.BottomCenter
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.android.cuebar.ui.compose.OverscrollEffect
import com.android.cuebar.ui.compose.modifier.eduBalloon
import com.android.cuebar.ui.viewmodel.ActionType
import com.android.cuebar.ui.viewmodel.ActionViewModel
import com.android.cuebarlib.R
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedOverlapBehavior
import com.android.personalcontext.ace.client.clientsdk.state.AceEmbeddedSessionState
import com.android.personalcontext.ace.client.clientsdk.ui.AceEmbeddedOverlapState
import com.android.personalcontext.ace.client.clientsdk.ui.AceEmbeddedSurfaceView
import com.android.personalcontext.ace.client.clientsdk.ui.modifiers.animateEmbeddedContentSize
import com.android.personalcontext.ace.client.clientsdk.ui.rememberOverlapState
import com.android.personalcontext.ace.client.clientsdk.ui.rememberSessionState
import com.android.personalcontext.ace.client.prototype.PrototypeHintUtils.toContextHint
import com.android.personalcontext.ace.client.prototype.richcard.RichCardHint
import com.android.systemui.shared.Flags.enableSage
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

@Composable
fun ActionList(
    actions: List<ActionViewModel>,
    visible: Boolean,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onInsightEgressed: (ContextInsight) -> Unit = {},
    onCollapseAnimationComplete: () -> Unit,
    showEducation: Boolean = false,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(0.dp),
    horizontalAlignment: Alignment.Horizontal = Alignment.CenterHorizontally,
    portrait: Boolean = true,
    pillCenter: Offset = Offset.Zero,
    pillWidth: Float = 0f,
    pillHeight: Float = 0f,
    rotation: Int = 0,
    taskBarMode: Boolean = false,
    includeSmartScrim: Boolean = true,
) {
    val density = LocalDensity.current
    val minOverscrollDelta = (-8).dp
    val maxOverscrollDelta = 0.dp
    val columnSpacing = 8.dp
    val minGradientHeight = 70.dp
    val scrimVerticalPadding = 32.dp
    val scrimHorizontalPadding = 42.dp
    val landscapeMode = !portrait && !taskBarMode
    val smartScrimAlphaAnim = remember { Animatable(0f) }

    LaunchedEffect(visible, expanded) {
        val target = if (expanded) 0.25f else if (visible) 0.15f else 0f
        val delay = if (visible && !expanded && smartScrimAlphaAnim.value == 0f) 200 else 0
        smartScrimAlphaAnim.animateTo(
            targetValue = target,
            animationSpec = tween(500, delayMillis = delay),
        )
    }
    val smartScrimAlpha = smartScrimAlphaAnim.value

    val scaleStiffnessMultiplier = 1000
    val scaleDampingRatio = 0.83f
    val translateStiffnessMultiplier = 50
    val overscrollStiffness = 2063f
    var containerHeightPx by remember { mutableIntStateOf(0) }
    var containerWidthPx by remember { mutableIntStateOf(0) }
    var radius by remember { mutableFloatStateOf(0f) }
    var wasEverExpanded by remember { mutableStateOf(false) }
    var actionListCenterPositionX by remember { mutableFloatStateOf(0f) }
    var actionListCenterPositionY by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(expanded) {
        if (expanded) {
            wasEverExpanded = true
        }
    }

    val leftGradientColor = MaterialTheme.colorScheme.tertiaryContainer
    val rightGradientColor = MaterialTheme.colorScheme.primary

    // User should be able to drag down vertically to dismiss the action list.
    // The list will shrink as the user drags.
    val anchoredDraggableState = remember {
        AnchoredDraggableState(initialValue = if (visible && expanded) End else Start)
    }
    val minOverscrollDeltaPx = with(density) { minOverscrollDelta.toPx() }
    val maxOverscrollDeltaPx = with(density) { maxOverscrollDelta.toPx() }
    val columnSpacingPx = with(density) { columnSpacing.toPx() }
    val minGradientHeightPx = with(density) { minGradientHeight.toPx() }
    val scrimVerticalPaddingPx = with(density) { scrimVerticalPadding.toPx() }

    val interactionSource = remember { MutableInteractionSource() }
    val isDragged by interactionSource.collectIsDraggedAsState()

    val scope = rememberCoroutineScope()
    val overscrollEffect = remember {
        OverscrollEffect(
            scope = scope,
            orientation = Orientation.Vertical,
            minOffset = minOverscrollDeltaPx,
            maxOffset = maxOverscrollDeltaPx,
            flingAnimationSpec =
                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = overscrollStiffness),
        )
    }

    // A ratio from 0..1 representing the expansion of the list
    val rawOffset = if (anchoredDraggableState.offset.isNaN()) 0f else anchoredDraggableState.offset
    val overscroll =
        if (overscrollEffect.offset.value.isNaN()) 0f else overscrollEffect.offset.value
    val rawProgress = abs(rawOffset + overscroll) / max(1, containerHeightPx).toFloat()

    val progressTracker = remember { ProgressTracker() }
    val progress =
        remember(rawProgress, anchoredDraggableState.targetValue, isDragged) {
            progressTracker.getSmoothed(rawProgress, anchoredDraggableState.targetValue, isDragged)
        }
    LaunchedEffect(progress) {
        if (progress == 0f) {
            onDismiss()
        }
    }

    val scrimProgress by
        animateFloatAsState(
            progress,
            animationSpec =
                spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessLow,
                ),
        )

    val smartScrimAlphaBoost = remember { Animatable(0f) }

    LaunchedEffect(visible) {
        if (visible) {
            smartScrimAlphaBoost.animateTo(
                targetValue = 0f,
                animationSpec =
                    keyframes {
                        durationMillis = 2000
                        0f at 0
                        0.1f at 500
                        0.1f at 1500
                        0f at 2000
                    },
            )
        } else {
            smartScrimAlphaBoost.animateTo(0f, animationSpec = tween(500))
        }
    }
    val isValidHeight = containerHeightPx > 0
    var previousIsValidHeight by remember { mutableStateOf(isValidHeight) }
    val justBecameValid = isValidHeight && !previousIsValidHeight
    previousIsValidHeight = isValidHeight

    val scrimOffsetY by
        animateFloatAsState(
            targetValue =
                if (!expanded) containerHeightPx - scrimVerticalPaddingPx
                else containerHeightPx - radius,
            animationSpec =
                if (justBecameValid) {
                    // If the height JUST became valid, snap to the target value
                    // to avoid animating from an invalid height.
                    snap<Float>()
                } else if (isValidHeight && (expanded || wasEverExpanded)) {
                    // Enable animation only when user expands/collapses the action list
                    tween(250, delayMillis = 200)
                } else {
                    // Disable animation during Compose initialization.
                    snap<Float>()
                },
            label = "scrimOffsetY",
        )

    val landscapeScrimOffsetX by
        animateFloatAsState(
            targetValue =
                if (!expanded) containerWidthPx.toFloat() + pillWidth else containerWidthPx / 2f,
            animationSpec =
                if (expanded || wasEverExpanded) {
                    // Enable animation only when user expands/collapses the action list.
                    tween(
                        durationMillis = 250,
                        // Usually, 200 ms delay is used. But the collapsed delay is reduced to be
                        // 100 ms to ensure the Action chips and background glow disappear at the
                        // same pace.
                        delayMillis = if (expanded) 200 else 100,
                    )
                } else {
                    // Disable animation during Compose initialization.
                    snap()
                },
            label = "landscapeScrimOffsetX",
        )

    var landscapeCollapsedScrimOffsetY by remember { mutableFloatStateOf(0f) }
    val landscapeScrimOffsetY by
        animateFloatAsState(
            targetValue = if (!expanded) landscapeCollapsedScrimOffsetY else containerHeightPx / 2f,
            animationSpec =
                if (expanded || wasEverExpanded) {
                    // Enable animation only when user expands/collapses the action list.
                    tween(250, delayMillis = 200)
                } else {
                    // Disable animation during Compose initialization.
                    snap()
                },
            label = "landscapeScrimOffsetY",
        )
    val landscapeScaleX by
        animateFloatAsState(
            targetValue = if (!expanded) 0.15f else 1f,
            animationSpec =
                tween(
                    durationMillis = 250,
                    // Usually, 200 ms delay is used. But the collapsed delay is reduced to be 100
                    // ms to ensure the Action chips and background glow disappear at the same pace.
                    delayMillis = if (expanded) 200 else 100,
                ),
            label = "landscapeScaleX",
        )

    LaunchedEffect(visible, expanded) {
        anchoredDraggableState.animateTo(if (visible && expanded) End else Start)
    }

    LaunchedEffect(anchoredDraggableState.isAnimationRunning) {
        if (
            wasEverExpanded &&
                !anchoredDraggableState.isAnimationRunning &&
                anchoredDraggableState.currentValue == Start
        ) {
            onCollapseAnimationComplete()
        }
    }

    val enterEffect =
        VibrationEffect.startComposition()
            .addPrimitive(PRIMITIVE_TICK, 0.5f, 0)
            .addPrimitive(PRIMITIVE_TICK, 0.75f, 51)
            .addPrimitive(PRIMITIVE_THUD, 0.5f, 27)
            .compose()

    val exitEffect =
        VibrationEffect.startComposition()
            .addPrimitive(PRIMITIVE_TICK, 0.75f, 0)
            .addPrimitive(PRIMITIVE_TICK, 0.5f, 46)
            .addPrimitive(PRIMITIVE_THUD, 0.25f, 68)
            .compose()

    val dragStopEffect =
        VibrationEffect.startComposition()
            .addPrimitive(PRIMITIVE_LOW_TICK, 0.25f, 0)
            .addPrimitive(PRIMITIVE_THUD, 0.25f, 60)
            .compose()

    // We can't use LocalHapticFeedback here as we're using a custom vibration effects
    val vibrator =
        LocalContext.current.getSystemService(Vibrator::class.java).takeIf {
            it?.hasVibrator() ?: false
        }

    LaunchedEffect(anchoredDraggableState.isAnimationRunning) {
        if (!anchoredDraggableState.isAnimationRunning) return@LaunchedEffect
        if (anchoredDraggableState.targetValue == anchoredDraggableState.currentValue)
            return@LaunchedEffect

        // An animation has just started that was *not* caused by a drag
        // The current and target values should be different
        // Look at the target value to determine which effect to run
        when (anchoredDraggableState.targetValue) {
            Start -> vibrator?.vibrate(enterEffect)
            End -> vibrator?.vibrate(exitEffect)
        }
    }

    LaunchedEffect(Unit) {
        // The user has just released a drag and the anchoredDraggable will animate towards
        // a settled position. In this case we don't know where the animation will settle towards
        // because velocity isn't observable - lastVelocity is not the velocity on drag release.
        // The value of progress is just positional threshold. The value of current, target, and
        // settledValue again only indicate positional threshold state. We need to run some haptics
        // here, so just opt for a generic vibration effect that's not a function of the eventual
        // settled position.
        snapshotFlow { isDragged }
            .drop(1) // Use a snapshotFlow to drop the initial value which is always false
            .collect { isDragged -> if (!isDragged) vibrator?.vibrate(dragStopEffect) }
    }

    // Create the AceRichCardState if there is a RichCard action. We will only ever have one
    // RichCard AceEmbeddedSurfaceView at a time.
    val richCardAction =
        remember(actions) { actions.find { it.actionType == ActionType.RICH_CARD } }
    val hasRichCard = richCardAction != null
    val sessionState = rememberSessionState()
    val overlapState = rememberOverlapState(AceEmbeddedOverlapBehavior.KeepZOrderOnTop)
    val richCardContextHint =
        remember(richCardAction, wasEverExpanded) {
            if (
                wasEverExpanded &&
                    richCardAction != null &&
                    richCardAction.clientSessionId != null &&
                    richCardAction.cardIds.isNotEmpty()
            ) {
                RichCardHint(
                        clientSessionId = richCardAction.clientSessionId,
                        cardIds = richCardAction.cardIds,
                    )
                    .toContextHint()
            } else {
                null
            }
        }
    val aceRichCardState =
        remember(hasRichCard, sessionState, overlapState, richCardContextHint) {
            if (hasRichCard && richCardContextHint != null) {
                AceRichCardState(sessionState, overlapState, richCardContextHint)
            } else {
                null
            }
        }

    Column(
        modifier =
            modifier
                .anchoredDraggable(
                    state = anchoredDraggableState,
                    orientation = Orientation.Vertical,
                    enabled = expanded,
                    overscrollEffect = overscrollEffect,
                    interactionSource = interactionSource,
                )
                .onGloballyPositioned { layoutCoordinates ->
                    val newHeight = layoutCoordinates.size.height
                    val heightChanged = containerHeightPx != newHeight
                    containerHeightPx = newHeight
                    containerWidthPx = layoutCoordinates.size.width
                    actionListCenterPositionX =
                        layoutCoordinates.positionInWindow().x + layoutCoordinates.size.width / 2
                    actionListCenterPositionY =
                        layoutCoordinates.positionInWindow().y + layoutCoordinates.size.height / 2
                    val previouslyAtEnd =
                        anchoredDraggableState.currentValue == End &&
                            anchoredDraggableState.targetValue == End &&
                            visible &&
                            expanded
                    anchoredDraggableState.updateAnchors(
                        DraggableAnchors {
                            Start at 0f // Hidden
                            End at -containerHeightPx.toFloat() // Visible
                        },
                        newTarget = if (visible && expanded) End else Start,
                    )
                    // When the RichCard expands, the container height updates every frame and
                    // AnchoredDraggableState repeated restarts its spring animation to catch up to
                    // the new height. This stalls the expansion animation as the velocity is reset.
                    // Thus, we snapTo(End) which avoids the stalled expansion animation.
                    if (heightChanged && previouslyAtEnd && !isDragged) {
                        scope.launch { anchoredDraggableState.snapTo(End) }
                    }
                }
                .drawBehind {
                    val targetScrimAlpha =
                        if (!hasRichCard) smartScrimAlpha + smartScrimAlphaBoost.value else 0f
                    if (targetScrimAlpha == 0f) {
                        return@drawBehind
                    }

                    if (containerHeightPx <= 0 || radius <= 0) {
                        return@drawBehind
                    }

                    val sidePaddingPx =
                        if (taskBarMode) {
                            pillCenter.x - actionListCenterPositionX
                        } else {
                            with(density) { scrimHorizontalPadding.toPx() }
                        }
                    if (!(radius > 0)) return@drawBehind

                    val minScaleY = minGradientHeightPx / (radius * 2f)
                    val scaleY = max(minScaleY, size.height / (radius * 2f) * scrimProgress)

                    scale(
                        scaleX = if (!landscapeMode) 1f else landscapeScaleX,
                        scaleY = scaleY,
                        pivot = Offset(0f, if (!landscapeMode) size.height else 0f),
                    ) {
                        landscapeCollapsedScrimOffsetY =
                            size.height / 2 + pillCenter.y - actionListCenterPositionY
                        val safeScaleY = if (scaleY == 0f || scaleY.isNaN()) 1f else scaleY
                        val safeScaleX =
                            if (landscapeScaleX == 0f || landscapeScaleX.isNaN()) 1f
                            else landscapeScaleX
                        val leftOrUpGradientCenter =
                            if (!landscapeMode) {
                                Offset(size.width / 2 - sidePaddingPx, scrimOffsetY)
                            } else {
                                Offset(
                                    if (rotation == ROTATION_90) {
                                        landscapeScrimOffsetX / safeScaleX
                                    } else {
                                        (containerWidthPx - landscapeScrimOffsetX) / safeScaleX
                                    },
                                    (landscapeScrimOffsetY - pillHeight / 2) / safeScaleY,
                                )
                            }
                        val rightOrDownGradientCenter =
                            if (!landscapeMode) {
                                Offset(size.width / 2 + sidePaddingPx, scrimOffsetY)
                            } else {
                                Offset(
                                    if (rotation == ROTATION_90) {
                                        landscapeScrimOffsetX / safeScaleX
                                    } else {
                                        (containerWidthPx - landscapeScrimOffsetX) / safeScaleX
                                    },
                                    (landscapeScrimOffsetY + pillHeight / 2) / safeScaleY,
                                )
                            }

                        if (includeSmartScrim) {
                            val leftOrUpBrush =
                                Brush.radialGradient(
                                    colors =
                                        listOf(
                                            leftGradientColor,
                                            leftGradientColor.copy(alpha = 0f),
                                        ),
                                    center = leftOrUpGradientCenter,
                                    radius = radius,
                                )
                            val rightOrDownBrush =
                                Brush.radialGradient(
                                    colors =
                                        listOf(
                                            rightGradientColor,
                                            rightGradientColor.copy(alpha = 0f),
                                        ),
                                    center = rightOrDownGradientCenter,
                                    radius = radius * 0.85f,
                                )
                            drawCircle(
                                brush = leftOrUpBrush,
                                alpha = targetScrimAlpha,
                                radius = radius,
                                center = leftOrUpGradientCenter,
                            )
                            drawCircle(
                                brush = rightOrDownBrush,
                                alpha = targetScrimAlpha,
                                radius = radius,
                                center = rightOrDownGradientCenter,
                            )
                        }
                    }
                }
                .padding(padding),
        verticalArrangement = Arrangement.spacedBy(columnSpacing, Alignment.Bottom),
        horizontalAlignment = horizontalAlignment,
    ) {
        if (showEducation && expanded) {
            AnimatedVisibility(
                visible = progress >= 1f,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                EducationTooltip(horizontalAlignment)
            }
        }

        actions.forEachIndexed { index, action ->
            ActionListItem(
                action = action,
                index = index,
                progress = progress,
                portrait = portrait,
                taskBarMode = taskBarMode,
                isContentLoaded = wasEverExpanded,
                rotation = rotation,
                pillCenter = pillCenter,
                pillWidth = pillWidth,
                columnSpacingPx = columnSpacingPx,
                containerHeightPx = containerHeightPx,
                onRadiusChanged = { radius = max(radius, it) },
                onInsightEgressed = onInsightEgressed,
                scaleStiffnessMultiplier = scaleStiffnessMultiplier,
                scaleDampingRatio = scaleDampingRatio,
                translateStiffnessMultiplier = translateStiffnessMultiplier,
                aceRichCardState = aceRichCardState,
                onDismiss = onDismiss,
                expanded = expanded,
            )
        }
    }
}

@Composable
private fun ActionListItem(
    action: ActionViewModel,
    index: Int,
    progress: Float,
    portrait: Boolean,
    taskBarMode: Boolean,
    isContentLoaded: Boolean,
    rotation: Int,
    pillCenter: Offset,
    pillWidth: Float,
    columnSpacingPx: Float,
    containerHeightPx: Int,
    onRadiusChanged: (Float) -> Unit,
    onInsightEgressed: (ContextInsight) -> Unit,
    scaleStiffnessMultiplier: Int,
    scaleDampingRatio: Float,
    translateStiffnessMultiplier: Int,
    aceRichCardState: AceRichCardState?,
    onDismiss: () -> Unit,
    expanded: Boolean,
) {
    val isRichCard =
        enableSage() && action.actionType == ActionType.RICH_CARD && aceRichCardState != null

    val scale by
        animateFloatAsState(
            progress,
            animationSpec =
                spring(
                    dampingRatio = scaleDampingRatio,
                    stiffness =
                        if (isRichCard) Spring.StiffnessMedium
                        else Spring.StiffnessLow + index * index * scaleStiffnessMultiplier,
                ),
        )
    val translation by
        animateFloatAsState(
            progress,
            animationSpec =
                spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessLow + index * index * translateStiffnessMultiplier,
                ),
        )

    var itemWidthPx by remember { mutableIntStateOf(0) }
    var itemHeightPx by remember { mutableIntStateOf(0) }
    var layoutYInColumn by remember { mutableFloatStateOf(0f) }

    val actionListItemModifier =
        Modifier.onSizeChanged {
                itemWidthPx = it.width
                itemHeightPx = it.height
            }
            .onGloballyPositioned {
                onRadiusChanged(it.size.width / 2f)
                layoutYInColumn = it.positionInParent().y
            }
            .graphicsLayer {
                val distanceToBottom = containerHeightPx - layoutYInColumn - itemHeightPx
                if (portrait || taskBarMode) {
                    translationY = (1f - translation) * distanceToBottom
                    translationX = 0f
                } else {
                    if (rotation == ROTATION_90) {
                        translationY =
                            (1f - translation) * (pillCenter.y - pillWidth - layoutYInColumn)
                        translationX = (1f - translation) * itemWidthPx.toFloat()
                    } else if (rotation == ROTATION_270) {
                        translationY =
                            (1f - translation) * (pillCenter.y - pillWidth - layoutYInColumn)
                        translationX = (translation - 1f) * itemWidthPx.toFloat()
                    }
                }
                scaleX = scale
                scaleY = scale
                transformOrigin =
                    if (portrait || taskBarMode) {
                        TransformOrigin(0.5f, 1f)
                    } else {
                        if (rotation == ROTATION_90) TransformOrigin(1f, 0f)
                        else TransformOrigin(0f, 0f)
                    }
            }

    if (isRichCard && isContentLoaded) {
        val hints =
            remember(aceRichCardState) { setOfNotNull(aceRichCardState?.richCardContextHint) }
        LaunchedEffect(aceRichCardState?.richCardContextHint?.hintId, expanded) {
            aceRichCardState?.richCardContextHint?.let {
                if (expanded) {
                    action.onLiveDataRequested?.invoke(it.hintId.toString())
                }
            }
        }
        RichCard(
            hints = hints,
            aceRichCardState = aceRichCardState,
            onInsightEgressed = onInsightEgressed,
            modifier = Modifier.fillMaxWidth().then(actionListItemModifier),
        )
    } else {
        Chip(action = action, onClicked = onDismiss, modifier = actionListItemModifier)
    }
}

@Composable
private fun EducationTooltip(horizontalAlignment: Alignment.Horizontal) {
    val backgroundColor = MaterialTheme.colorScheme.tertiary
    val foregroundColor = MaterialTheme.colorScheme.onTertiary
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.eduBalloon(backgroundColor, horizontalAlignment),
    ) {
        Image(
            painter = painterResource(R.drawable.ic_ambientcue_edu),
            contentDescription = null,
            colorFilter = ColorFilter.tint(foregroundColor),
            modifier = Modifier.size(32.dp),
        )
        Text(
            text = stringResource(R.string.ambientcue_long_press_edu_text),
            style = MaterialTheme.typography.labelLarge,
            color = foregroundColor,
        )
    }
}

@Composable
private fun RichCard(
    hints: Set<ContextHint>,
    aceRichCardState: AceRichCardState,
    onInsightEgressed: (ContextInsight) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) {
        aceRichCardState.sessionState.insightFlow.collect { insight -> onInsightEgressed(insight) }
    }
    AceEmbeddedSurfaceView(
        sessionState = aceRichCardState.sessionState,
        overlapState = aceRichCardState.overlapState,
        hints = hints,
        backgroundColor = Color.Transparent,
        constraintsModifier = Modifier.fillMaxWidth().wrapContentHeight(),
        modifier =
            modifier.animateEmbeddedContentSize(
                overlapState = aceRichCardState.overlapState,
                alignment = BottomCenter,
            ),
        errorContent = {
            Box(
                modifier =
                    Modifier.fillMaxWidth()
                        .height(60.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.ambient_cue_loading_failure),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
        },
    )
}

/**
 * ProgressTracker smoothes out the expand/collapse animation when ActionList dynamically resizes
 * (i.e. when RichCard resizes) by enforcing strict monotonicity only during animations.
 *
 * Example: If containerHeightPx increases during the expansion, the raw progress (abs(offset) /
 * containerHeightPx) will suddenly drop as containerHeightPx increases. Thus, the expansion of the
 * container stalls or even shrinks as the progress dips.
 */
private class ProgressTracker {
    /**
     * Tracks the max or min progress achieved during the current animation. Used as an anchor to
     * prevent the progress from going backwards.
     */
    var progressLimit = 0f

    /** Tracks the previous target to detect when a new animation has started. */
    var lastTarget: SnapPosition = Start

    /** Tracks if the user was dragging in the previous frame. */
    var lastIsDragged = false

    /**
     * Processes the raw progress value and returns a monotonic value during animations.
     *
     * @param raw The raw progress fraction calculated from offset and container height.
     * @param target The current animation target (Start or End).
     * @param dragged True if the user's finger is currently dragging the container.
     * @return A smoothed, monotonically increasing/decreasing progress value.
     */
    fun getSmoothed(raw: Float, target: SnapPosition, dragged: Boolean): Float {
        // If user is dragging, honor the raw value. Monotonicity not enforced during drag.
        if (dragged) {
            lastIsDragged = true
            return raw
        }

        // If the user releases a drag, or if the animation target changed, reset anchor.
        if (lastIsDragged || lastTarget != target) {
            lastIsDragged = false
            lastTarget = target
            progressLimit = raw
            return raw
        }

        return when (target) {
            // If we are animating towards End (expanding), the progress must monotonically
            // increase towards 1.0f.
            End -> {
                // Handle overscroll
                if (raw >= 1f) {
                    progressLimit = 1f
                    raw
                } else {
                    max(raw, progressLimit).also { progressLimit = it }
                }
            }
            // If we are animating towards Start (collapsing), the progress must monotonically
            // decrease towards 0.0f.
            Start -> {
                // Handle overscroll
                if (raw <= 0f) {
                    progressLimit = 0f
                    raw
                } else {
                    min(raw, progressLimit).also { progressLimit = it }
                }
            }
            else -> raw
        }
    }
}

data class AceRichCardState(
    val sessionState: AceEmbeddedSessionState,
    val overlapState: AceEmbeddedOverlapState,
    val richCardContextHint: ContextHint,
)
