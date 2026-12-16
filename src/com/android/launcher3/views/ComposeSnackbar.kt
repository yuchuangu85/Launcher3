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

package com.android.launcher3.views

import android.content.Context
import android.view.View
import androidx.annotation.MainThread
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalRippleThemeConfiguration
import androidx.compose.material3.RippleDefaults.InsetFocusRingRippleThemeConfiguration
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.times
import com.android.launcher3.R
import com.android.launcher3.util.Themes
import com.android.launcher3.util.compose.textStyleFromResource
import java.util.WeakHashMap
import kotlin.time.Duration.Companion.milliseconds

data class SnackbarRequest(
    val dismissTimeout: kotlin.time.Duration,
    val labelString: CharSequence,
    val actionStringResId: Int,
    val onActionClicked: Runnable?,
    val onDismissed: Runnable?,
)

@Composable
fun SnackbarView(
    request: SnackbarRequest,
    visible: Boolean,
    onHoverChanged: (Boolean) -> Unit,
    onActionClicked: () -> Unit,
    onDismissAnimationFinished: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val context = LocalContext.current
    val screenWidth = LocalConfiguration.current.screenWidthDp.dp

    val absoluteMaxWidth = dimensionResource(R.dimen.snackbar_max_width)
    val snackbarHeight = dimensionResource(R.dimen.snackbar_height)
    val maxMargin = dimensionResource(R.dimen.snackbar_max_margin_left_right)
    val minMargin = dimensionResource(R.dimen.snackbar_min_margin_left_right)
    val padding = dimensionResource(R.dimen.snackbar_padding)
    val radius = snackbarHeight / 2

    val textStyle =
        textStyleFromResource(R.style.TextTitle)
            .copy(
                fontSize =
                    with(LocalDensity.current) {
                        dimensionResource(R.dimen.snackbar_max_text_size).toSp()
                    }
            )

    val accentColor = Color(Themes.getAttrColor(context, android.R.attr.colorAccent))
    val labelColor = colorResource(R.color.materialColorOnSurface)
    val backgroundColor = Color(Themes.getAttrColor(context, android.R.attr.colorPrimary))

    val actionText =
        if (request.actionStringResId != View.NO_ID && request.actionStringResId != 0) {
            context.getString(request.actionStringResId)
        } else null

    val isHovered by interactionSource.collectIsHoveredAsState()

    val transitionState = remember { MutableTransitionState(false).apply { targetState = true } }
    LaunchedEffect(visible) { transitionState.targetState = visible }
    LaunchedEffect(transitionState.isIdle, transitionState.currentState) {
        if (transitionState.isIdle && !transitionState.currentState) {
            onDismissAnimationFinished()
        }
    }

    LaunchedEffect(isHovered) { onHoverChanged(isHovered) }

    Box(
        modifier =
            Modifier.padding(horizontal = padding)
                .height(snackbarHeight)
                .widthIn(
                    min = (screenWidth - 2 * maxMargin).coerceAtMost(absoluteMaxWidth),
                    max = (screenWidth - 2 * minMargin).coerceAtMost(absoluteMaxWidth),
                )
    ) {
        AnimatedVisibility(
            visibleState = transitionState,
            enter =
                fadeIn(tween(ComposeSnackbar.SHOW_ANIMATION_DURATION_MS, easing = LinearEasing)) +
                    scaleIn(
                        animationSpec =
                            tween(
                                ComposeSnackbar.SHOW_ANIMATION_DURATION_MS,
                                easing = FastOutSlowInEasing,
                            ),
                        initialScale = ComposeSnackbar.ANIMATION_INITIAL_SCALE,
                        transformOrigin = TransformOrigin(0.5f, 1f),
                    ),
            exit =
                fadeOut(tween(ComposeSnackbar.HIDE_ANIMATION_DURATION_MS, easing = LinearEasing)) +
                    scaleOut(
                        animationSpec =
                            tween(
                                ComposeSnackbar.HIDE_ANIMATION_DURATION_MS,
                                easing = FastOutSlowInEasing,
                            ),
                        targetScale = ComposeSnackbar.ANIMATION_INITIAL_SCALE,
                        transformOrigin = TransformOrigin(0.5f, 1f),
                    ),
            modifier = Modifier.fillMaxSize(),
        ) {
            Surface(
                shape = RoundedCornerShape(radius),
                color = backgroundColor,
                shadowElevation = dimensionResource(R.dimen.snackbar_elevation),
                modifier =
                    Modifier.fillMaxSize()
                        .testTag("snackbar_surface")
                        .hoverable(interactionSource = interactionSource),
            ) {
                CompositionLocalProvider(
                    LocalRippleThemeConfiguration provides InsetFocusRingRippleThemeConfiguration
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = padding).fillMaxHeight(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = request.labelString.toString(),
                            style = textStyle,
                            color = labelColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(horizontal = padding),
                        )

                        if (actionText != null) {
                            TextButton(
                                onClick = onActionClicked,
                                modifier = Modifier.testTag("snackbar_action_button"),
                                contentPadding = PaddingValues(horizontal = padding),
                            ) {
                                Text(
                                    text = actionText,
                                    style = textStyle.copy(letterSpacing = 0.sp),
                                    fontWeight = FontWeight.Bold,
                                    color = accentColor,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

object ComposeSnackbar {
    internal const val SHOW_ANIMATION_DURATION_MS = 200
    internal const val HIDE_ANIMATION_DURATION_MS = 100
    internal const val ANIMATION_INITIAL_SCALE = 0.9f
    private val viewModelMap = WeakHashMap<ActivityContext, ComposeSnackbarViewModel>()

    @MainThread
    @JvmStatic
    fun dismiss(activity: ActivityContext) {
        viewModelMap[activity]?.dismiss()
    }

    @MainThread
    @JvmStatic
    @JvmOverloads
    fun show(
        activity: ActivityContext,
        labelString: CharSequence,
        actionStringResId: Int = View.NO_ID,
        onDismissed: Runnable? = null,
        onActionClicked: Runnable? = null,
        duration: Int? = null,
    ) {
        val viewModel =
            viewModelMap.getOrPut(activity) {
                ComposeSnackbarViewModel(activity, Themes.getActivityThemeRes(activity as Context))
            }
        val dismissTimeout =
            (duration?.toLong() ?: Snackbar.getDismissTimeout(activity)).milliseconds

        val request =
            SnackbarRequest(
                labelString = labelString,
                actionStringResId = actionStringResId,
                onActionClicked = onActionClicked,
                onDismissed = onDismissed,
                dismissTimeout = dismissTimeout,
            )
        viewModel.show(request)
    }
}
