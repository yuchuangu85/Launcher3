/*
 * Copyright (C) 2023 The Android Open Source Project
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
package com.android.launcher3.overlay

import android.content.Context
import android.graphics.Matrix
import android.graphics.PointF
import android.graphics.Region
import android.util.Log
import android.view.MotionEvent
import android.view.SurfaceControl
import android.view.VelocityTracker
import android.view.ViewConfiguration
import androidx.annotation.UiThread
import com.android.app.animation.Interpolators
import com.android.app.displaylib.PerDisplayRepository
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.anim.AnimatedFloat
import com.android.launcher3.anim.AnimatorListeners.forSuccessCallback
import com.android.launcher3.display.DisplayController
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.NavigationMode
import com.android.launcher3.util.RunnableList
import com.android.quickstep.RotationTouchHelper
import com.android.quickstep.util.GestureExclusionManager.Companion.EMPTY_REGION
import com.android.quickstep.util.NavBarPosition
import com.android.quickstep.util.SurfaceTransaction
import com.android.quickstep.util.SurfaceTransaction.SurfaceProperties
import com.android.quickstep.util.SurfaceTransactionApplier
import com.android.quickstep.util.TriggerSwipeUpTouchTracker
import com.android.quickstep.util.TriggerSwipeUpTouchTracker.OnSwipeUpListener
import com.android.systemui.plugins.shared.LauncherOverlayManager.LauncherOverlayCallbacks
import com.android.systemui.shared.system.InputMonitorCompat
import java.util.function.Consumer
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.math.sin

class SwipeTransition(
    private val monitor: InputMonitorCompat?,
    private val isOpeningNegOne: Boolean,
    private val callbacks: LauncherOverlayCallbacks,
    private val swipeConfig: SwipeConfig,
    private val eventLog: EventLogArray,
    targetInfo: TargetInfo,
    private val vTracker: VelocityTracker = VelocityTracker.obtain(),
    private val exclusionRegion: Region = EMPTY_REGION,
    private val onDragStartCallback: () -> Unit = {},
    private val makeOverlayNonFocusableRequest: () -> RunnableList = {
        RunnableList().apply { executeAllAndDestroy() }
    },
    private var preparePending: Boolean = false,
    source: String,
    private val surfaceTransactionApplier: SurfaceTransactionApplier? = null,
) : OnSwipeUpListener {

    init {
        eventLog.addLog("New SwipeTransition from $source isOpeningNegOne", isOpeningNegOne)
    }

    // In both both cases of opening and closing -1, the taskDisplacement.value will animate from 0
    // to maxDisplacement
    val taskDisplacement = AnimatedFloat { _ -> onTaskMovementChanged() }
    private val maxDisplacement = targetInfo.width.toFloat().coerceAtLeast(1f)
    private val evenTransform = if (isOpeningNegOne xor swipeConfig.isRtl) INVERSE_MATRIX else null

    private val tmpMatrix = Matrix()
    private val launcherTranslation =
        if (isOpeningNegOne) IDENTITY_TRANSLATION else REVERSE_TRANSLATION

    private val negOneTranslation =
        if (isOpeningNegOne)
            if (swipeConfig.isRtl) REVERSE_TRANSLATION else NEGATIVE_REVERSE_TRANSLATION
        else if (swipeConfig.isRtl) IDENTITY_TRANSLATION else NEGATIVE_TRANSLATION

    private var carryForwardDisplacement = 0f
    private var xAtDragStart = 0f
    private val downPoint = PointF()

    var precomputedFlingVelocity: Float? = null
        set(value) {
            field = value?.times(if (evenTransform != null) -1 else 1)
        }

    private var currentTargetInfo: TargetInfo? = targetInfo

    private var finishingToTarget = false

    private var stateFlags: Int = 0

    // If the horizontal drag has started or not
    val dragStarted
        get() = hasState(STATE_DRAG_STARTED)

    // The swipe up tracker can be active for a single gesture, which a transition can span across
    // multiple gestures in case user touches down mid-transition.
    private var swipeUpTracker: TriggerSwipeUpTouchTracker? = null

    private fun addState(mask: Int) = run { stateFlags = stateFlags.or(mask) }

    private fun hasState(mask: Int) = stateFlags.and(mask) != 0

    fun onMotionEvent(ev: MotionEvent) {
        // If a swipe-up transition is successful, no further transition motion handling is allowed.
        if (hasState(STATE_DESTROYED) || hasState(STATE_VERTICAL_SWIPE_FINISHED)) {
            return
        }

        if (ev.action == MotionEvent.ACTION_DOWN) {
            addState(STATE_TOUCH_STARTED)

            // Start a new swipe up tracker on every action down
            swipeUpTracker?.endTouchTracking()
            swipeUpTracker = null
            if (
                swipeConfig.navBarPosition.mode == NavigationMode.NO_BUTTON &&
                    swipeConfig.rotationRepository[ev.displayId]?.isInSwipeUpTouchRegion(ev) == true
            ) {
                swipeUpTracker =
                    TriggerSwipeUpTouchTracker(
                        swipeConfig.context,
                        true /* disableHorizontalSwipe */,
                        swipeConfig.navBarPosition,
                        this,
                    )
            }
        }

        // Transform MotionEvent AFTER checking RotationTouchHelper.isInSwipeUpTouchRegion() above,
        // so that we don't pass negative ev.x, which is always outside the swipe up touch region.
        evenTransform?.apply { ev.transform(this) }

        swipeUpTracker?.onMotionEvent(ev)
        // Once a vertical drag starts, horizontal dragging is no longer allowed
        if (hasState(STATE_VERTICAL_SWIPE_STARTED)) {
            return
        }

        vTracker.addMovement(ev)
        when (ev.action) {
            MotionEvent.ACTION_DOWN ->
                if (dragStarted) {
                    xAtDragStart = ev.x
                    pauseCurrentMotion()
                    eventLog.addLog("swipePaused")
                } else {
                    downPoint.set(ev.x, ev.y)
                    if (!isOpeningNegOne) {
                        val originalX = if (evenTransform == null) ev.x else -ev.x
                        if (exclusionRegion.contains(originalX.toInt(), ev.y.toInt())) {
                            Log.d(TAG, "Skipping swipe in exclusion region")
                            eventLog.addLog("swipeInExclusionRegion")
                            onDragCanNeverHappen()
                        }
                    }
                }
            MotionEvent.ACTION_MOVE -> {
                if (!dragStarted) {
                    val totalDx = carryForwardDisplacement + downPoint.x - ev.x
                    val dxForSlope = abs(downPoint.x - ev.x)
                    val dy = abs(downPoint.y - ev.y)
                    if (dy > totalDx && dy > swipeConfig.touchSlop) {
                        eventLog.addLog("swipeStartedVertical")
                        onDragCanNeverHappen()
                    } else if (
                        (ev.eventTime - ev.downTime) > swipeConfig.longPressTimeout &&
                            !preparePending
                    ) {
                        eventLog.addLog("swipeAfterLongPress")
                        onDragCanNeverHappen()
                    } else if (dxForSlope > swipeConfig.touchSlop && totalDx > dy) {
                        xAtDragStart = downPoint.x - swipeConfig.touchSlop
                        eventLog.addLog("swipeStarted", isOpeningNegOne)
                        onDragStarted()
                        setDisplacement(carryForwardDisplacement + xAtDragStart - ev.x)
                    }
                } else {
                    setDisplacement(carryForwardDisplacement + xAtDragStart - ev.x)
                }
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                if (!dragStarted) {
                    onAnimationFinished(false)
                    return
                }

                // Default values are for MotionEvent.ACTION_CANCEL
                var velocityX = 0f
                var isFling = false
                var endValue = 0f
                var finishToTarget = false

                if (ev.action == MotionEvent.ACTION_UP) {
                    velocityX =
                        precomputedFlingVelocity
                            ?: vTracker.apply { computeCurrentVelocity(1000) }.xVelocity
                    precomputedFlingVelocity = null
                    isFling = abs(velocityX) > swipeConfig.flingThresholdVelocity
                    if (isFling) {
                        finishToTarget = velocityX < 0
                        endValue = if (velocityX > 0) 0f else maxDisplacement
                    } else {
                        finishToTarget = taskDisplacement.value > maxDisplacement / 2
                        endValue = if (finishToTarget) maxDisplacement else 0f
                    }
                }

                val anim = taskDisplacement.animateToValue(endValue)
                anim.addListener(forSuccessCallback { onAnimationFinished(finishToTarget) })

                if (isFling) {
                    val delta = taskDisplacement.value - endValue

                    // Duplicate the velocity calculation logic implemented in PagedView
                    var distanceRatio = 1f.coerceAtMost(abs(delta / maxDisplacement))
                    distanceRatio -= 0.5f // center the values about 0.
                    distanceRatio *= (0.3f * Math.PI / 2.0f).toFloat()
                    distanceRatio = sin(distanceRatio.toDouble()).toFloat()

                    val distance = maxDisplacement / 2f + maxDisplacement * distanceRatio / 2f
                    val velocity = swipeConfig.minPageSnapVelocity.coerceAtLeast(abs(velocityX))
                    val duration = 4 * (1000 * abs(distance / velocity)).roundToLong()

                    anim.duration = duration
                    anim.interpolator = Interpolators.SCROLL
                }
                eventLog.addLog("swipeFinishingToNegOne", finishToTarget == isOpeningNegOne)
                anim.start()

                tryStopTouchInterceptIfFinishingToTarget()
            }
        }
    }

    /**
     * Force end animation for this swipe transition
     *
     * <p> This method will cancel current animation and animate taskDisplacement.value according to
     * finishToNegOne.
     *
     * <p> Since this initiates an atomic transition, it disables further user interaction
     *
     * @param duration the duration to use for the animation. If a similar animation is already
     *   running, this value will be ignored
     * @param finishToNegOne should the animation finish at negOne or home
     * @return the remaining duration for the animation to finish, or -1 if no animation can been
     *   finished.
     */
    fun forceEndWithAnimation(durationMs: Int, finishToNegOne: Boolean): Long {
        if (hasState(STATE_DESTROYED)) {
            val finishedToNegOne = isOpeningNegOne == finishingToTarget
            // For destroyed SwipeTransition, if animation was finished to intended direction,
            // return 0 to notify caller that the animation was force-ended and there is no
            // remaining animation to play. Otherwise return -1 to notify caller that animation
            // cannot be force-ended and it may need to create another animation.
            return if (finishedToNegOne == finishToNegOne) 0 else -1
        }
        // prevent further motion events, otherwise user might be able to pause the transition.
        addState(STATE_VERTICAL_SWIPE_FINISHED)
        val finishingToTarget = isOpeningNegOne == finishToNegOne
        val endValue = if (finishingToTarget) maxDisplacement else 0f

        if (taskDisplacement.isAnimatingToValue(endValue)) {
            return taskDisplacement.remainingTime
        }

        taskDisplacement.cancelAnimation()
        taskDisplacement
            .animateToValue(endValue)
            .apply {
                addListener(forSuccessCallback { onAnimationFinished(finishingToTarget) })
                duration = durationMs.toLong()
                interpolator = Interpolators.AGGRESSIVE_EASE
            }
            .start()
        return durationMs.toLong()
    }

    fun forceCancel() {
        if (!hasState(STATE_DESTROYED)) {
            eventLog.addLog("swipeForceCancel")
            onAnimationFinished(false)
        }
    }

    /** Return true if we are swiping between -1 and launcher. */
    fun isSwiping(): Boolean {
        return taskDisplacement.value > 0f && taskDisplacement.value < maxDisplacement
    }

    private fun pauseCurrentMotion() {
        carryForwardDisplacement = taskDisplacement.value
        taskDisplacement.cancelAnimation()
        monitor?.pilferPointers()
    }

    private fun onDragCanNeverHappen() {
        endHandler()
    }

    private fun setDisplacement(displacement: Float) {
        taskDisplacement.updateValue(displacement.coerceAtLeast(0f).coerceAtMost(maxDisplacement))
    }

    private fun onDragStarted() {
        if (!dragStarted) {
            noteDragStarted()
            monitor?.pilferPointers()
            onDragStartCallback()
        }
    }

    /**
     * Should be called when drag starts, or if we programmatically creates an [SwipeTransition]
     * (since we relies on [STATE_TOUCH_STARTED] to avoid calling [endHandler] in
     * [onPreparationComplete]).
     */
    fun noteDragStarted() {
        addState(STATE_DRAG_STARTED)
        addState(STATE_TOUCH_STARTED)
    }

    override fun onSwipeUp(wasFling: Boolean, finalVelocity: PointF?) {
        eventLog.addLog("swipeUp-performed")
        addState(STATE_VERTICAL_SWIPE_FINISHED)

        // Swipe up always ends at home
        val finishToTarget = !isOpeningNegOne
        taskDisplacement
            .animateToValue(if (finishToTarget) maxDisplacement else 0f)
            .apply {
                addListener(forSuccessCallback { onAnimationFinished(finishToTarget) })
                duration = SWIPE_UP_CLOSE_DURATION
                interpolator = Interpolators.AGGRESSIVE_EASE
            }
            .start()
        eventLog.addLog("swipeUp-performed")
    }

    override fun onSwipeUpCancelled() {
        if (hasState(STATE_VERTICAL_SWIPE_STARTED)) {
            // It is difficult to cancel after vertical swipe has already started, pretend
            // that it finished without a fling.
            onSwipeUp(false, null)
        } else {
            swipeUpTracker = null
        }
    }

    override fun onSwipeUpTouchIntercepted() {
        addState(STATE_VERTICAL_SWIPE_STARTED)
        onDragStarted()
        eventLog.addLog("swipeUp-started")
    }

    private fun onAnimationFinished(finishingToTarget: Boolean) {
        this.finishingToTarget = finishingToTarget
        endHandler()
    }

    @UiThread
    private fun onTaskMovementChanged() {
        val progress =
            launcherTranslation(taskDisplacement.value, maxDisplacement) / maxDisplacement
        eventLog.addLog("scrolling progress", progress)
        callbacks.onOverlayScrollChanged(progress)

        currentTargetInfo?.let {
            val t = it.newTransaction()
            applyCurrentMatrixToSurface(t.forSurface(it.negOneSurface))
            surfaceTransactionApplier?.scheduleApply(t) ?: t.transaction.apply()
        }

        tryStopTouchInterceptIfFinishingToTarget()
    }

    /**
     * Called at each scroll frame and at ACTION_CANCEL/ACTION_UP to determine if scroll to home or
     * to -1 are close enough to be finished. And if so we should stop intercepting touch events so
     * that
     * 1. If scrolling to home, user can keep scrolling to 2nd page in home continuously by
     * 2. If scrolling to -1, user can quickly scroll within -1 page.
     *
     * This is done by:
     * 1. Invoke [makeOverlayNonFocusableRequest] to make -1 fragment non focusable via
     *    [SurfaceControl.Transaction]
     * 2. Upon #1 completes, stop intercepting touch events.
     */
    private fun tryStopTouchInterceptIfFinishingToTarget() {
        if (hasState(STATE_VERTICAL_SWIPE_FINISHED)) {
            return
        }
        val remainingDistance = maxDisplacement - taskDisplacement.value
        if (remainingDistance > swipeConfig.touchSlop) {
            return
        }
        if (!hasState(STATE_REQUESTED_OVERLAY_NON_FOCUSABLE)) {
            addState(STATE_REQUESTED_OVERLAY_NON_FOCUSABLE)
            // Request to make overlay non-focusable has not been made, make it now.
            makeOverlayNonFocusableRequest.invoke().add {
                addState(STATE_COMPLETED_OVERLAY_NON_FOCUSABLE)
                tryStopTouchInterceptIfFinishingToTarget()
            }
        } else if (hasState(STATE_COMPLETED_OVERLAY_NON_FOCUSABLE)) {
            // If the overlay has been made non-focusable already, stop intercepting
            // touches if we are not currently dragging
            if (taskDisplacement.isAnimating) {
                addState(STATE_VERTICAL_SWIPE_FINISHED)
            }
        }
    }

    fun applyCurrentMatrixToSurface(props: SurfaceProperties) {
        tmpMatrix.setTranslate(negOneTranslation(taskDisplacement.value, maxDisplacement), 0f)
        props.setMatrix(tmpMatrix)
    }

    @UiThread
    private fun endHandler() {
        if (hasState(STATE_DESTROYED)) {
            Log.w(TAG, "Already destroyed", Exception())
            return
        }

        if (preparePending) {
            eventLog.addLog("endSwipe-waitingForPrepare")
            // Clear all state so that the swipe transition can be reused
            pauseCurrentMotion()
            stateFlags = 0
            vTracker.clear()
            return
        }

        addState(STATE_DESTROYED)
        vTracker.recycle()

        swipeUpTracker?.endTouchTracking()
        swipeUpTracker = null

        currentTargetInfo?.onFinish?.accept(finishingToTarget == isOpeningNegOne)
        this.currentTargetInfo = null
    }

    /**
     * Called to indicate that all pending preparations that could prevent this transition from
     * completing are finished.
     */
    fun onPreparationComplete() {
        if (!preparePending) return
        preparePending = false

        if (!hasState(STATE_TOUCH_STARTED)) {
            endHandler()
            eventLog.addLog("endSwipe-preparationComplete")
        } else {
            eventLog.addLog("endSwipe-waitingForEnd")
        }
    }

    class TargetInfo(
        val width: Int,
        val negOneSurface: SurfaceControl,
        val onFinish: Consumer<Boolean>,
    ) {
        fun newTransaction() = SurfaceTransaction()
    }

    data class SwipeConfig(
        val context: Context,
        val isRtl: Boolean,
        val touchSlop: Int,
        val minPageSnapVelocity: Float,
        val flingThresholdVelocity: Float,
        val longPressTimeout: Int,
        val navBarPosition: NavBarPosition,
        val rotationRepository: PerDisplayRepository<RotationTouchHelper>,
    ) {
        constructor(
            context: Context
        ) : this(
            context,
            Utilities.isRtl(context.resources),
            ViewConfiguration.get(context).scaledTouchSlop,
            context.resources.getDimension(R.dimen.min_page_snap_velocity),
            context.resources.getDimension(R.dimen.fling_threshold_velocity),
            ViewConfiguration.getLongPressTimeout(),
            DisplayController.INSTANCE.get(context).info.let {
                NavBarPosition(it.navigationMode, it)
            },
            RotationTouchHelper.REPOSITORY_INSTANCE[context],
        )
    }

    companion object {

        private const val TAG = "SwipeTransition"

        private val IDENTITY_TRANSLATION = { t: Float, _: Float -> t }

        private val REVERSE_TRANSLATION = { t: Float, max: Float -> max - t }

        private val NEGATIVE_TRANSLATION = { t: Float, _: Float -> -t }

        private val NEGATIVE_REVERSE_TRANSLATION = { t: Float, max: Float -> t - max }

        private val INVERSE_MATRIX = Matrix().apply { setScale(-1f, 1f) }

        private const val SWIPE_UP_CLOSE_DURATION = 350L

        private const val STATE_DESTROYED = 1
        // State flag which is active from the point of touch down to end-handler
        private const val STATE_TOUCH_STARTED = 2
        private const val STATE_VERTICAL_SWIPE_STARTED = 4
        private const val STATE_VERTICAL_SWIPE_FINISHED = 8
        private const val STATE_DRAG_STARTED = 16
        private const val STATE_REQUESTED_OVERLAY_NON_FOCUSABLE = 32
        private const val STATE_COMPLETED_OVERLAY_NON_FOCUSABLE = 64
    }
}
