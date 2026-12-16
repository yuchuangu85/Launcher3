/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.launcher3.allapps.edu.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Transition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.ThumbDown
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.util.compose.textStyleFromResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Popup that displays educational content for the All Apps gesture on the launcher. */
@Composable
fun AllAppsEduPopup(
    isDismissing: Boolean,
    isDraggingOrSettling: Boolean,
    initialPositiveFeedback: Boolean,
    initialNegativeFeedback: Boolean,
    onThumbsUpClick: (Boolean) -> Unit,
    onThumbsDownClick: (Boolean) -> Unit,
    onBackgroundClick: () -> Unit,
    onDismissEnd: () -> Unit,
    onOpenAnimationStart: () -> Unit = {},
    onOpenAnimationEnd: () -> Unit = {},
    onCloseAnimationStart: () -> Unit = {},
    onCloseAnimationEnd: () -> Unit = {},
) {
    var positiveFeedbackSelected by rememberSaveable { mutableStateOf(initialPositiveFeedback) }
    var negativeFeedbackSelected by rememberSaveable { mutableStateOf(initialNegativeFeedback) }

    var state by remember { mutableStateOf(EduScreenState.INITIAL) }
    var isReadyToAnimate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { isReadyToAnimate = true }

    LaunchedEffect(isReadyToAnimate, isDismissing, isDraggingOrSettling) {
        if (isDismissing || isDraggingOrSettling) {
            state = EduScreenState.DISMISSING
        } else if (isReadyToAnimate) {
            state = EduScreenState.VISIBLE
        }
    }

    val transition = updateTransition(targetState = state, label = "EduTransition")

    LaunchedEffect(transition.targetState) {
        when (transition.targetState) {
            EduScreenState.VISIBLE -> onOpenAnimationStart()
            EduScreenState.DISMISSING -> onCloseAnimationStart()
            else -> {}
        }
    }

    LaunchedEffect(transition.currentState) {
        when (transition.currentState) {
            EduScreenState.VISIBLE -> onOpenAnimationEnd()
            EduScreenState.DISMISSING -> {
                onCloseAnimationEnd()
                onDismissEnd()
            }
            else -> {}
        }
    }

    val animState = rememberEduAnimations(transition)

    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(Color.Transparent)
                .testTag("AllAppsEduPopupBackground")
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onBackgroundClick,
                )
    ) {
        Box(
            modifier =
                Modifier.align(Alignment.Center)
                    .requiredSize(ShapedBackgroundDimens.Size)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {}
                    .semantics {
                        if (!isDismissing && !isDraggingOrSettling) {
                            liveRegion = LiveRegionMode.Polite
                        }
                    }
        ) {
            ShapedBackgroundWithGestureTrace(
                backgroundShapeRotation = animState.backgroundShapeRotation,
                backgroundShapeAlpha = animState.backgroundShapeAlpha,
                backgroundShapeScale = animState.backgroundShapeScale,
                touchAlpha = animState.touchAlpha,
                touchTranslationY = animState.touchTranslationY,
                traceAlpha = animState.touchAlpha,
            )

            EduContent(
                modifier = Modifier.align(Alignment.TopCenter),
                contentAlpha = animState.contentAlpha,
                contentTranslationY = animState.contentTranslationY,
                positiveFeedbackSelected = positiveFeedbackSelected,
                negativeFeedbackSelected = negativeFeedbackSelected,
                onThumbsUpClick = {
                    positiveFeedbackSelected = it
                    if (it) {
                        negativeFeedbackSelected = false
                    }
                    onThumbsUpClick(it)
                },
                onThumbsDownClick = {
                    negativeFeedbackSelected = it
                    if (it) {
                        positiveFeedbackSelected = false
                    }
                    onThumbsDownClick(it)
                },
            )
        }
    }
}

/** Returns true if the touch coordinates (x, y) are inside the bounds of the popup. */
internal fun isTouchInsideAllAppsEduPopup(
    x: Float,
    y: Float,
    parentWidth: Float,
    parentHeight: Float,
    context: Context,
): Boolean {
    val popupSizePx = Utilities.dpToPx(ShapedBackgroundDimens.Size.value, context)
    val popupWidthPx =
        Utilities.dpToPx(EduScreenDimens.ContentWidth.value, context)
            .coerceAtMost(parentWidth.toInt())
    val contentHeightPx = Utilities.dpToPx(EduScreenDimens.InteractiveAreaHeight.value, context)

    val left = (parentWidth - popupWidthPx) / 2f
    val right = (parentWidth + popupWidthPx) / 2f
    val shapeTop = (parentHeight - popupSizePx) / 2f
    val contentBottom = shapeTop + contentHeightPx

    return x >= left && x <= right && y >= shapeTop && y <= contentBottom
}

private class EduAnimationState(
    val backgroundShapeRotation: Float,
    val backgroundShapeAlpha: Float,
    val backgroundShapeScale: Float,
    val contentAlpha: Float,
    val contentTranslationY: Float,
    val touchAlpha: Float,
    val touchTranslationY: Float,
)

@Composable
private fun rememberEduAnimations(transition: Transition<EduScreenState>): EduAnimationState {
    val backgroundShapeRotation by
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EduScreenState.VISIBLE) {
                    tween(EduMotionSpecs.BackgroundEnterDuration, easing = LinearOutSlowInEasing)
                } else {
                    tween(EduMotionSpecs.BackgroundExitDuration, easing = FastOutLinearInEasing)
                }
            },
            label = "BackgroundShapeRotation",
        ) { s ->
            when (s) {
                EduScreenState.INITIAL -> 45f
                EduScreenState.VISIBLE -> 0f
                EduScreenState.DISMISSING -> 45f
            }
        }

    val backgroundShapeAlpha by
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EduScreenState.VISIBLE) {
                    tween(EduMotionSpecs.BackgroundEnterDuration, easing = LinearOutSlowInEasing)
                } else {
                    tween(EduMotionSpecs.BackgroundExitDuration, easing = FastOutLinearInEasing)
                }
            },
            label = "BackgroundShapeAlpha",
        ) { s ->
            when (s) {
                EduScreenState.INITIAL -> 0f
                EduScreenState.VISIBLE -> 1f
                EduScreenState.DISMISSING -> 0f
            }
        }

    val backgroundShapeScale by
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EduScreenState.VISIBLE) {
                    tween(EduMotionSpecs.BackgroundEnterDuration, easing = LinearOutSlowInEasing)
                } else {
                    tween(EduMotionSpecs.BackgroundExitDuration, easing = FastOutLinearInEasing)
                }
            },
            label = "BackgroundShapeScale",
        ) { s ->
            when (s) {
                EduScreenState.INITIAL -> 0.6f
                EduScreenState.VISIBLE -> 1f
                EduScreenState.DISMISSING -> 0.6f
            }
        }

    val contentAlpha by
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EduScreenState.VISIBLE) {
                    tween(
                        durationMillis = EduMotionSpecs.ContentEnterDuration,
                        delayMillis = EduMotionSpecs.ContentEnterDelay,
                        easing = FastOutSlowInEasing,
                    )
                } else {
                    tween(EduMotionSpecs.ContentExitDuration, easing = FastOutLinearInEasing)
                }
            },
            label = "ContentAlpha",
        ) { s ->
            when (s) {
                EduScreenState.INITIAL -> 0f
                EduScreenState.VISIBLE -> 1f
                EduScreenState.DISMISSING -> 0f
            }
        }

    val contentTranslationY by
        transition.animateFloat(
            transitionSpec = {
                if (targetState == EduScreenState.VISIBLE) {
                    tween(
                        durationMillis = EduMotionSpecs.ContentEnterDuration,
                        delayMillis = EduMotionSpecs.ContentEnterDelay,
                        easing = FastOutSlowInEasing,
                    )
                } else {
                    tween(EduMotionSpecs.ContentExitDuration, easing = FastOutLinearInEasing)
                }
            },
            label = "ContentTranslationY",
        ) { s ->
            when (s) {
                EduScreenState.INITIAL -> 8f
                EduScreenState.VISIBLE -> 0f
                EduScreenState.DISMISSING -> 8f
            }
        }

    val touchAlpha = remember { Animatable(0f) }
    val touchTranslationY = remember { Animatable(0f) }
    LaunchedEffect(transition.targetState) {
        val state = transition.targetState
        if (state == EduScreenState.VISIBLE) {
            while (true) {
                touchAlpha.snapTo(0f)
                touchTranslationY.snapTo(0f)

                delay(EduMotionSpecs.TouchEnterDelay.toLong())

                touchAlpha.animateTo(
                    targetValue = 1f,
                    animationSpec =
                        tween(
                            durationMillis = EduMotionSpecs.TouchEnterDuration,
                            easing = LinearEasing,
                        ),
                )

                touchTranslationY.animateTo(
                    targetValue = 1f,
                    animationSpec =
                        tween(
                            durationMillis = EduMotionSpecs.TouchTranslationDuration,
                            easing = FastOutSlowInEasing,
                        ),
                )

                delay(EduMotionSpecs.TouchRepeatDelay.toLong())

                touchAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        tween(
                            durationMillis = EduMotionSpecs.TouchExitDuration,
                            easing = FastOutLinearInEasing,
                        ),
                )
            }
        } else if (state == EduScreenState.DISMISSING) {
            launch {
                touchAlpha.animateTo(
                    targetValue = 0f,
                    animationSpec =
                        tween(
                            durationMillis = EduMotionSpecs.TouchExitDuration,
                            easing = FastOutLinearInEasing,
                        ),
                )
            }
        }
    }

    return EduAnimationState(
        backgroundShapeRotation = backgroundShapeRotation,
        backgroundShapeAlpha = backgroundShapeAlpha,
        backgroundShapeScale = backgroundShapeScale,
        contentAlpha = contentAlpha,
        contentTranslationY = contentTranslationY,
        touchAlpha = touchAlpha.value,
        touchTranslationY = touchTranslationY.value,
    )
}

@Composable
private fun EduContent(
    modifier: Modifier = Modifier,
    contentAlpha: Float,
    contentTranslationY: Float,
    positiveFeedbackSelected: Boolean,
    negativeFeedbackSelected: Boolean,
    onThumbsUpClick: (Boolean) -> Unit,
    onThumbsDownClick: (Boolean) -> Unit,
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusRequester.requestFocus() }

    val scrollState = rememberScrollState()

    Column(
        modifier =
            modifier
                .graphicsLayer {
                    alpha = contentAlpha
                    translationY = contentTranslationY
                }
                .width(EduScreenDimens.ContentWidth)
                .padding(top = EduScreenDimens.ContentMarginTop)
                .heightIn(max = EduScreenDimens.ContentMaxHeight),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = Icons.Filled.Lightbulb,
            contentDescription = null,
            tint = colorResource(R.color.materialColorPrimary),
            modifier = Modifier.size(EduScreenDimens.TitleIconSize),
        )

        Spacer(modifier = Modifier.size(EduScreenDimens.TitleSpacing))

        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .weight(1f, fill = false)
                    .fadingEdges(scrollState, fadeHeight = EduScreenDimens.FadeHeight)
                    .verticalScroll(scrollState)
                    .padding(
                        bottom = EduScreenDimens.ContentMarginBottom,
                        start = EduScreenDimens.ContentMarginHorizontal,
                        end = EduScreenDimens.ContentMarginHorizontal,
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.triggering_launcher_all_apps_title_text),
                color = colorResource(R.color.materialColorOnSurface),
                textAlign = TextAlign.Center,
                style = EduTextStyles.titleTextStyle,
                modifier = Modifier.focusRequester(focusRequester).focusable(),
            )

            Spacer(modifier = Modifier.size(EduScreenDimens.TitleSpacing))

            Text(
                text = stringResource(R.string.triggering_launcher_all_apps_description_text),
                color = colorResource(R.color.materialColorOnSurfaceVariant),
                textAlign = TextAlign.Center,
                style = EduTextStyles.descriptionTextStyle,
                modifier = Modifier.focusRequester(focusRequester).focusable(),
            )

            Spacer(modifier = Modifier.size(EduScreenDimens.FeedbackSpacing))

            FeedbackBar(
                positiveFeedbackSelected = positiveFeedbackSelected,
                negativeFeedbackSelected = negativeFeedbackSelected,
                onThumbsUpClick = onThumbsUpClick,
                onThumbsDownClick = onThumbsDownClick,
            )
        }
    }
}

@Composable
private fun FeedbackBar(
    positiveFeedbackSelected: Boolean,
    negativeFeedbackSelected: Boolean,
    onThumbsUpClick: (Boolean) -> Unit,
    onThumbsDownClick: (Boolean) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.Center) {
        FeedbackIconButton(
            isSelected = positiveFeedbackSelected,
            selectedIcon = Icons.Filled.ThumbUp,
            unselectedIcon = Icons.Outlined.ThumbUp,
            contentDescription = stringResource(R.string.all_apps_edu_popup_feedback_up),
            onClick = { onThumbsUpClick(!positiveFeedbackSelected) },
        )

        FeedbackIconButton(
            isSelected = negativeFeedbackSelected,
            selectedIcon = Icons.Filled.ThumbDown,
            unselectedIcon = Icons.Outlined.ThumbDown,
            contentDescription = stringResource(R.string.all_apps_edu_popup_feedback_down),
            onClick = { onThumbsDownClick(!negativeFeedbackSelected) },
        )
    }
}

@Composable
private fun FeedbackIconButton(
    isSelected: Boolean,
    selectedIcon: ImageVector,
    unselectedIcon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier.size(EduScreenDimens.ButtonSize).semantics { selected = isSelected },
    ) {
        val icon = if (isSelected) selectedIcon else unselectedIcon
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = colorResource(R.color.materialColorOnSurfaceVariant),
            modifier = Modifier.size(EduScreenDimens.IconSize),
        )
    }
}

private fun Modifier.fadingEdges(scrollState: ScrollState, fadeHeight: Dp): Modifier =
    this.then(
        Modifier.clipToBounds()
            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
            .drawWithContent {
                drawContent()
                val fadeHeightPx = fadeHeight.toPx()
                if (fadeHeightPx <= 0f) return@drawWithContent

                val scrollValue = scrollState.value
                val maxScroll = scrollState.maxValue

                if (scrollValue > 0) {
                    // Fade at the top
                    drawRect(
                        brush =
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startY = 0f,
                                endY = fadeHeightPx,
                            ),
                        blendMode = BlendMode.DstIn,
                    )
                }

                if (scrollValue < maxScroll) {
                    // Fade at the bottom
                    drawRect(
                        brush =
                            Brush.verticalGradient(
                                colors = listOf(Color.Black, Color.Transparent),
                                startY = size.height - fadeHeightPx,
                                endY = size.height,
                            ),
                        blendMode = BlendMode.DstIn,
                    )
                }
            }
    )

private object EduTextStyles {
    val titleTextStyle: TextStyle
        @Composable get() = textStyleFromResource(R.style.AllAppsEduTitle)

    val descriptionTextStyle: TextStyle
        @Composable get() = textStyleFromResource(R.style.AllAppsEduBody)
}

private enum class EduScreenState {
    INITIAL,
    VISIBLE,
    DISMISSING,
}

private object EduMotionSpecs {
    const val BackgroundEnterDuration = 250
    const val BackgroundExitDuration = 150

    const val ContentEnterDelay = 250
    const val ContentEnterDuration = 300
    const val ContentExitDuration = 150

    const val TouchEnterDelay = 750
    const val TouchEnterDuration = 250
    const val TouchExitDuration = 150

    const val TouchTranslationDelay = 1000
    const val TouchTranslationDuration = 850
    const val TouchRepeatDelay = 3000
}

private object EduScreenDimens {
    val ButtonSize = 48.dp
    val IconSize = 24.dp
    val TitleIconSize = 32.dp

    val ContentWidth = 272.dp
    val ContentMarginTop = 48.dp
    val ContentMarginBottom = 24.dp
    val ContentMarginHorizontal = 4.dp
    val ContentMaxHeight = 204.dp
    val InteractiveAreaHeight = ContentMarginTop + ContentMaxHeight
    val TitleSpacing = 16.dp
    val FeedbackSpacing = 8.dp
    val FadeHeight = 16.dp
}
