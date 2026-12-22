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
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.ComposeView
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherState
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.edu.logging.AllAppsEduCui
import com.android.launcher3.allapps.edu.logging.LauncherAllAppsEduCuiReporter
import com.android.launcher3.logging.StatsLogManager.EventEnum
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_DISMISSED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_GESTURE
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_TAP_OUT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_NEGATIVE_FEEDBACK
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_POSITIVE_FEEDBACK
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_SHOWN_ON_OVERSWIPE
import com.android.launcher3.uioverrides.touchcontrollers.PortraitStatesTouchController
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer

/**
 * Floating view that teaches users to swipe up to access All Apps.
 *
 * This is displayed after the user attempts to over-swipe on the last workspace page.
 */
class AllAppsEduFloatingView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    AbstractFloatingView(context, attrs, defStyleAttr), AllAppsEduGestureListener {

    private val activityContext: ActivityContext = ActivityContext.lookupContext(context)
    private var touchController: AllAppsEduTouchController? = null
    private val allAppsGestureDetector = AllAppsEduGestureDetector(context, this)

    private var canInterceptTouch = false
    private var dismissalEvent: EventEnum = LAUNCHER_ALL_APPS_EDU_DISMISSED
    private var mTouchStartedInsidePopup = false

    private val viewModel by lazy { AllAppsEduViewModel(AllAppsEduPrefs(context)) }
    private val cuiReporter by lazy {
        LauncherAllAppsEduCuiReporter(activityContext.statsLogManager)
    }

    init {
        if (activityContext is Launcher) {
            touchController = AllAppsEduTouchController(activityContext)
        }

        layoutParams =
            BaseDragLayer.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply { ignoreInsets = true }
    }

    @Composable
    private fun LauncherAllAppsEduScreen() {
        AllAppsEduPopup(
            isDismissing = viewModel.isDismissingState.value,
            isDraggingOrSettling = viewModel.isDraggingOrSettlingState.value,
            initialPositiveFeedback = viewModel.positiveFeedbackSelected,
            initialNegativeFeedback = viewModel.negativeFeedbackSelected,
            onThumbsUpClick = { selected ->
                viewModel.onThumbsUpClick(selected) { handleClose(animate = true) }
            },
            onThumbsDownClick = { selected -> viewModel.onThumbsDownClick(selected) },
            onBackgroundClick = {
                dismissalEvent = LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_TAP_OUT
                handleClose(animate = true)
            },
            onDismissEnd = { activityContext.dragLayer.removeView(this@AllAppsEduFloatingView) },
            onOpenAnimationStart = {
                cuiReporter.report(AllAppsEduCui.OPEN_ANIMATION_BEGIN, this@AllAppsEduFloatingView)
            },
            onOpenAnimationEnd = {
                cuiReporter.report(AllAppsEduCui.OPEN_ANIMATION_END, this@AllAppsEduFloatingView)
            },
            onCloseAnimationStart = {
                cuiReporter.report(AllAppsEduCui.CLOSE_ANIMATION_BEGIN, this@AllAppsEduFloatingView)
            },
            onCloseAnimationEnd = {
                cuiReporter.report(AllAppsEduCui.CLOSE_ANIMATION_END, this@AllAppsEduFloatingView)
            },
        )
    }

    private fun logEvent(event: EventEnum) {
        activityContext.statsLogManager.logger().log(event)
    }

    override fun onGestureDetected() {
        if (activityContext is Launcher && !LauncherPrefs.isHomeOnlyModeEnabled(context)) {
            activityContext.stateManager.goToState(LauncherState.ALL_APPS)
        }
        dismissalEvent = LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_GESTURE
        handleClose(animate = true)
    }

    private fun isTouchInsideAllAppsEduPopup(ev: MotionEvent): Boolean {
        return isTouchInsideAllAppsEduPopup(
            x = ev.x,
            y = ev.y,
            parentWidth = width.toFloat(),
            parentHeight = height.toFloat(),
            context = context,
        )
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mTouchStartedInsidePopup = isTouchInsideAllAppsEduPopup(ev)
            if (mTouchStartedInsidePopup) {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
        }
        if (mTouchStartedInsidePopup) {
            return super.dispatchTouchEvent(ev)
        }
        if (allAppsGestureDetector.shouldInterceptTouch() || viewModel.isDismissingState.value) {
            return true
        }
        if (shouldInterceptTouch(ev)) {
            allAppsGestureDetector.onTouchEvent(ev)
        }
        return super.dispatchTouchEvent(ev)
    }

    public override fun handleClose(animate: Boolean) {
        if (viewModel.isDismissingState.value) return
        viewModel.isDismissingState.value = true
        mIsOpen = false

        viewModel.persistFeedback()
        if (viewModel.positiveFeedbackSelected) {
            logEvent(LAUNCHER_ALL_APPS_EDU_POSITIVE_FEEDBACK)
        } else {
            if (viewModel.negativeFeedbackSelected) {
                logEvent(LAUNCHER_ALL_APPS_EDU_NEGATIVE_FEEDBACK)
            }
            logEvent(dismissalEvent)
        }

        if (!animate) {
            activityContext.dragLayer.removeView(this)
        }
    }

    public override fun isOfType(type: Int): Boolean = (type and TYPE_ALL_APPS_EDU) != 0

    override fun canInterceptEventsInSystemGestureRegion(): Boolean = true

    private fun shouldInterceptTouch(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            canInterceptTouch = (ev.edgeFlags and Utilities.EDGE_NAV_BAR) == 0
        }
        return canInterceptTouch
    }

    override fun onControllerTouchEvent(ev: MotionEvent): Boolean {
        if (mTouchStartedInsidePopup) {
            return false
        }
        if (shouldInterceptTouch(ev)) {
            touchController?.onControllerTouchEvent(ev)
            updateAnimationOnTouchEvent(ev)
            return true
        }
        return false
    }

    override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            mTouchStartedInsidePopup = isTouchInsideAllAppsEduPopup(ev)
        }
        if (mTouchStartedInsidePopup) {
            return false
        }
        val intercept = shouldInterceptTouch(ev)
        if (ev.action == MotionEvent.ACTION_DOWN && !intercept) {
            dismissalEvent = LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_TAP_OUT
            handleClose(animate = true)
        }
        if (intercept) {
            if (touchController?.onControllerInterceptTouchEvent(ev) == true) {
                updateAnimationOnTouchEvent(ev)
                return true
            }
        }
        return false
    }

    private fun updateAnimationOnTouchEvent(ev: MotionEvent) {
        if (touchController?.isDraggingOrSettling() == true) {
            viewModel.isDraggingOrSettlingState.value = true
            dismissalEvent = LAUNCHER_ALL_APPS_EDU_DISMISSED_BY_GESTURE
            handleClose(animate = true)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        mIsOpen = true
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        mIsOpen = false
    }

    /**
     * Touch controller used to intercept and handle swipe gestures on the edu view. This is needed
     * because the edu view sits in the DragLayer and consumes touches. By using this controller, we
     * can still drive the All Apps transition when the user swipes.
     */
    private class AllAppsEduTouchController(l: Launcher) : PortraitStatesTouchController(l) {
        override fun canInterceptTouch(ev: MotionEvent): Boolean = true

        fun isDraggingOrSettling(): Boolean = mDetector.isDraggingOrSettling
    }

    companion object {

        fun show(activityContext: ActivityContext) {
            if (LauncherPrefs.isHomeOnlyModeEnabled(activityContext.asContext())) {
                return
            }
            val view = AllAppsEduFloatingView(activityContext.asContext())
            val composeView =
                ComposeView(activityContext.asContext()).apply {
                    setContent { view.LauncherAllAppsEduScreen() }
                }
            view.addView(composeView, LayoutParams(MATCH_PARENT, MATCH_PARENT))
            activityContext.dragLayer.addView(view)
            activityContext.statsLogManager.logger().log(LAUNCHER_ALL_APPS_EDU_SHOWN_ON_OVERSWIPE)
        }
    }
}
