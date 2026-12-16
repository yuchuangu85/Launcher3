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

package com.android.launcher3.overlay

import android.app.ActivityManager
import android.content.ComponentCallbacks
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.InputEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.window.RemoteTransition
import android.window.TaskFragmentInfo
import android.window.TransitionFilter
import android.window.TransitionInfo.FLAG_IN_TASK_WITH_EMBEDDED_ACTIVITY
import androidx.annotation.Keep
import androidx.annotation.VisibleForTesting
import com.android.launcher3.overlay.SwipeTransition.SwipeConfig
import com.android.launcher3.overlay.SwipeTransition.TargetInfo
import com.android.launcher3.LauncherAnimationRunner
import com.android.launcher3.LauncherAnimationRunner.RemoteAnimationFactory
import com.android.launcher3.Utilities
import com.android.launcher3.anim.PendingAnimation
import com.android.launcher3.display.DisplayController
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.qsb.OSEManager.Companion.OVERLAY_ACTION
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.TraceHelper
import com.android.quickstep.DeviceConfigWrapper
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.util.GestureExclusionManager
import com.android.quickstep.util.SurfaceTransaction
import com.android.quickstep.util.SurfaceTransactionApplier
import com.android.systemui.plugins.shared.LauncherOverlayManager
import com.android.systemui.plugins.shared.LauncherOverlayManager.LauncherOverlayCallbacks
import java.io.PrintWriter

/** Overlay manager for displaying an activity using task fragment */
class TaskFragmentOverlayManager
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
/** Constructor to allow passing mocked obj for testing. Outside caller should only be tests. */
constructor(
    overlayHost: OverlayHost,
    private val targetActivity: ActivityInfo,
    taskFragmentComponentFactory: (TaskFragmentOverlayManager) -> TaskFragmentComponent,
    inputMonitorManagerFactory: (TaskFragmentOverlayManager) -> InputMonitorManager,
    private val startingWindow: StartingWindowView,
    eventLog: EventLogArray,
) :
    BaseFragmentOverlayManager(
        overlayHost = overlayHost,
        isOseAppSuspended = false,
        eventLog = eventLog,
        initLogTag = "TaskFragmentOverlayManager-init",
    ),
    LauncherOverlayManager.LauncherOverlayTouchProxy,
    LauncherOverlayCallbacks {

    /** Constructor to build real TaskFragmentOverlayManager obj. */
    constructor(
        overlayHost: OverlayHost,
        targetActivity: ActivityInfo,
        eventLog: EventLogArray,
    ) : this(
        overlayHost = overlayHost,
        targetActivity = targetActivity,
        taskFragmentComponentFactory = { t ->
            TaskFragmentComponent(
                overlayHost,
                t::onFragmentCreated,
                t::onFragmentInfoChanged,
                t::onTaskFragmentVanished,
            )
        },
        inputMonitorManagerFactory = { t ->
            InputMonitorManager(overlayHost, t::handleOverlayInputEvent)
        },
        eventLog = eventLog,
        startingWindow = StartingWindowView(overlayHost),
    )

    private val component = taskFragmentComponentFactory(this)
    private var isDestroyed = false

    // This state is used to optimize unnecessary overlay call transactions. Having a value=true
    // avoid any UI jank, and can cause unnecessary system RPCs. We use the strategy of keeping it
    // true whenever we are unsure and only set it to false we have hidden the overlay ourselves.
    private var mayBeOverlayVisible = true

    private var currentInfo: TaskFragmentInfo? = null
        set(value) {
            field = value
            regionLimiter.active = field?.isVisible ?: false
        }

    private val fragmentConfig = Configuration()

    private val currentSwipeSessionFinishCallback = RunnableList()
    private var currentSwipeSession: SwipeTransition? = null
        set(value) {
            field = value
            if (value != null) {
                mayBeOverlayVisible = true

                if (!com.android.wm.shell.Flags.enableShellTopTaskTracking()) {
                    // Workaround for b/337981804 until be get a proper fix in place
                    TopTaskTracker.INSTANCE.get(overlayHost.asContext()).let { tracker ->
                        if (
                            !tracker
                                .getCachedTopTask(
                                    false /* filterOnlyVisibleRecents */,
                                    overlayHost.asContext().displayId,
                                )
                                .isHomeTask
                        ) {
                            overlayHost.asContext()
                                .getSystemService(ActivityManager::class.java)
                                ?.getRunningTasks(1)
                                ?.let { tasks ->
                                    if (tasks.isNotEmpty()) tracker.onTaskMovedToFront(tasks[0])
                                }
                        }
                    }
                }
            } else {
                currentSwipeSessionFinishCallback.executeAllAndClear()
            }
        }

    private var currentTraceSection: SafeCloseable? = null

    private val inputManager = inputMonitorManagerFactory(this)
    private var isInputManagerRelayingInput = false
    private var prevScrollProcess = 0f

    private val configChangeHandler =
        object : ComponentCallbacks {

            override fun onConfigurationChanged(newConfig: Configuration) {
                overlayHost.asContext().unregisterComponentCallbacks(this)
                // Make the overlay opaque again
                if (currentSwipeSession == null) {
                    Log.i(TAG, "Config change complete, hiding launcher")
                    component.makeFragmentTranslucent(isTranslucent = false)
                }
            }

            override fun onLowMemory() {}
        }

    // Hold a strong reference of the runner, so that LauncherAnimationRunner doesn't loose it
    // Adding @Keep will prevent proguard to inline animRunner, which will causes loosing the hard
    // reference because of GC.
    @Keep
    private val animRunner = RemoteAnimationFactory { _, _, _, _, callback ->
        val remainingDuration =
            playPanelCloseAnimation(
                BACK_CLOSE_DURATION,
                TRACE_TAG_OVERLAY_BACK,
                isHomeButtonTap = false,
            )

        // Create an empty animation, which runs for the same duration as the actual animation,
        // so that the system transition doesn't overlay with our internal animation
        val placeHolderAnim =
            remainingDuration?.let { duration ->
                PendingAnimation(duration).also { it.addOnFrameCallback {} }.buildAnim()
            }

        callback?.setAnimation(placeHolderAnim, overlayHost.asContext(), null, true)
    }

    private val overlayBackTransition =
        RemoteTransition(
                LauncherAnimationRunner(Handler(Looper.getMainLooper()), animRunner, false)
                    .toRemoteTransition(),
                overlayHost.asContext().iApplicationThread,
                "overlayBackTransition",
                TransitionFilter().apply {
                    mRequirements =
                        arrayOf(
                            TransitionFilter.Requirement().apply {
                                mModes =
                                    intArrayOf(
                                        WindowManager.TRANSIT_CLOSE,
                                        WindowManager.TRANSIT_TO_BACK,
                                    )
                                mFlags = FLAG_IN_TASK_WITH_EMBEDDED_ACTIVITY
                                mTaskFragmentToken = component.fragmentToken
                            }
                        )
                },
            )
            .also { SystemUiProxy.INSTANCE[overlayHost.asContext()].registerRemoteTransition(it) }

    private val regionLimiter =
        RegionLimiter(
                Utilities.dpToPx(
                    DeviceConfigWrapper.get()
                        .overlayScrollExclusionHeightLimitDp.toFloat()
                )
            )
            .apply { GestureExclusionManager.INSTANCE.addListener(this) }

    private var displayInfoChangeSafeCloseable: SafeCloseable? = null

    // The activity (and in turn the overlay) gets recreated when the navMode changes. But since
    // DisplayController relies on a broadcast, it may take some time to update its state. Keep a
    // separate listener for DisplayController state
    private val sysUINavigationMode =
        DisplayController.INSTANCE[overlayHost.asContext()].apply {
                displayInfoChangeSafeCloseable =
                    listenable?.forEachChange(MAIN_EXECUTOR) { info, _ ->
                        onDisplayInfoChanged(info)
                    }
            }
            .info
            .navigationMode

    override fun onOverlayMotionEvent(ev: MotionEvent, scrollProgress: Float) {
        if (ev.action == MotionEvent.ACTION_DOWN) {
            onScrollInteractionBegin()
        }
        if (!isInputManagerRelayingInput) currentSwipeSession?.onMotionEvent(ev)
    }

    override fun onFlingVelocity(velocity: Float) {
        if (!isInputManagerRelayingInput) currentSwipeSession?.precomputedFlingVelocity = velocity
    }

    private fun onScrollInteractionBegin() {
        inputManager.overlaySurface
            ?: run {
                eventLog.addLog("onScrollInteractionBegin-no-surface")
                return
            }
        inputManager.monitor
            ?: run {
                eventLog.addLog("onScrollInteractionBegin-no-monitor")
                return
            }
        if (currentSwipeSession == null) {
            component.taskSurface?.let { fragmentSurface ->
                // Set up a placeholder view until the overlay activtiy appears
                startingWindow.loadBackgroundColor(targetActivity)
                overlayHost.getLauncherRootViewGroup().removeView(startingWindow)
                overlayHost.getLauncherRootViewGroup().addView(startingWindow)

                // Set up the fragment for transition
                val onPrepare =
                    component.prepareForEntryTransition(
                        if (currentInfo?.isEmpty == true)
                            Intent(OVERLAY_ACTION).setComponent(targetActivity.componentName)
                        else null
                    )
                currentSwipeSession =
                    SwipeTransition(
                            swipeConfig = SwipeConfig(overlayHost.asContext()),
                            monitor = inputManager.monitor,
                            isOpeningNegOne = true,
                            callbacks = this,
                            eventLog = eventLog,
                            preparePending = true,
                            targetInfo =
                                TargetInfo(
                                    overlayHost.getOverlayTransitionView().width,
                                    fragmentSurface,
                                    this::onSwipeTransitionFinished,
                                ),
                            source = "onScrollInteractionBegin()-ACTION_DOWN",
                            surfaceTransactionApplier =
                                SurfaceTransactionApplier(overlayHost.getOverlayTransitionView()),
                        )
                        .apply {
                            noteDragStarted()
                            onPrepare.add(this::onPreparationComplete)
                        }
                isInputManagerRelayingInput = false
                inputManager.isInTransition = true
                currentTraceSection = TraceHelper.INSTANCE.beginAsyncSection(TRACE_TAG_OVERLAY_OPEN)
                onPrepare.add {
                    // Show the fragment and hide the starting window in the same transaction
                    SurfaceTransactionApplier(overlayHost.getLauncherRootViewGroup())
                        .scheduleApply(
                            SurfaceTransaction().apply {
                                forSurface(fragmentSurface).setAlpha(1f).also {
                                    currentSwipeSession?.applyCurrentMatrixToSurface(it)
                                }
                            }
                        )
                    overlayHost.getLauncherRootViewGroup().removeView(startingWindow)
                }
            }
            eventLog.addLog("onScrollInteractionBegin", component.taskSurface != null)
        }
    }

    private fun onSwipeTransitionFinished(finishedToNegOne: Boolean) {
        val commitCallback =
            if (finishedToNegOne) {
                // We should only enqueue transaction to -1 fragment after swipe has settled on -1
                // fragment. Otherwise we will see a black launcher and current swipe will be stuck.
                if (currentSwipeSession?.isSwiping() == true) {
                    Log.e(TAG, FINISH_TO_FRAGMENT_DURING_SWIPE_ERROR_MSG, IllegalStateException())
                    return
                }
                component.finishTransitionToFragment()
            } else {
                component.finishTransitionToLauncher()
            }
        // Only clear the session after the transaction is applied, as the source of next input
        // event (either Launcher or input monitor) can change as a result of this.
        commitCallback.add {
            // Reset the overlay scroll, when closing neg-one
            if (!finishedToNegOne) setWorkspaceScrollProgress(0f)
            mayBeOverlayVisible = finishedToNegOne
            inputManager.isInTransition = false

            currentTraceSection?.close()
            currentTraceSection = null
            currentSwipeSession = null
        }
        eventLog.addLog("onSwipeTransitionFinished", finishedToNegOne)
    }

    private fun handleOverlayInputEvent(e: InputEvent) {
        if (e !is MotionEvent) {
            return
        }
        // While overlay is not visible and input monitor's reparent is pending, -1 should not
        // handle any touch event. (Instead launcher's workspace should).
        if (inputManager.reparentPending && !mayBeOverlayVisible) {
            return
        }
        if (e.action == MotionEvent.ACTION_DOWN) {
            if (currentSwipeSession == null) {
                // component.taskSurface can be null at ACTION_DOWN, causing all subsequent touch
                // events being ignored. Such case is possible because the input event is coming
                // from the input monitor, and the component.taskSurface is from the -1  fragment
                // (via TYPE_TASK_FRAGMENT_APPEARED event) - they have independent lifecycles. Also
                // component.taskSurface can be set to null by WM as well in
                // [TaskFragmentComponent#destroy].
                if (component.taskSurface == null) {
                    Log.e(TAG, "component.taskSurface is null at ACTION_DOWN")
                }
                component.taskSurface?.let {
                    // Set up the fragment for transition
                    component.prepareForExitTransition()
                    currentSwipeSession =
                        SwipeTransition(
                            swipeConfig = SwipeConfig(overlayHost.asContext()),
                            monitor = inputManager.monitor,
                            isOpeningNegOne = false,
                            exclusionRegion = regionLimiter.exclusionRegion,
                            callbacks = this,
                            eventLog = eventLog,
                            targetInfo =
                                TargetInfo(
                                    overlayHost.getOverlayTransitionView().width,
                                    it,
                                    this::onSwipeTransitionFinished,
                                ),
                            onDragStartCallback = {
                                inputManager.isInTransition = true
                                currentTraceSection =
                                    TraceHelper.INSTANCE.beginAsyncSection(TRACE_TAG_OVERLAY_CLOSE)
                            },
                            source = "handleOverlayInputEvent()-ACTION_DOWN",
                            makeOverlayNonFocusableRequest = component::makeFragmentNonFocusable,
                            surfaceTransactionApplier =
                                SurfaceTransactionApplier(overlayHost.getOverlayTransitionView()),
                        )
                }

                eventLog.addLog("newSwipeSessionFromMonitor", component.taskSurface != null)
            }
            if (currentSwipeSession != null) {
                isInputManagerRelayingInput = true
            }
        } else if (e.action == MotionEvent.ACTION_CANCEL) {
            Log.d(TAG, "receive ACTION_CANCEL")
        }
        if (isInputManagerRelayingInput) {
            currentSwipeSession?.onMotionEvent(e)
        }
    }

    private fun onFragmentCreated(info: TaskFragmentInfo) {
        currentInfo = info
        fragmentConfig.setTo(info.configuration)
        // Immediately hide the overlay after it is created, otherwise it would unnecessarily stay
        // on top of Launcher
        onSwipeTransitionFinished(finishedToNegOne = false)
        overlayHost.setLauncherOverlay(this)
        inputManager.fragmentSurface = component.taskSurface

        eventLog.addLog("onFragmentCreated")
    }

    private fun onFragmentInfoChanged(info: TaskFragmentInfo) {
        if (isDestroyed) return
        currentInfo = info
        // There was some configuration change while overlay was visible (like theme change). Make
        // launcher visible so that the configuration change gets dispatched to launcher as well
        // (which can potentially restart launcher activity).
        val configDiff = fragmentConfig.diff(info.configuration)
        // Note that we don't toggle launcher visibility on screen rotation as it will break the
        // animation and cause jump. Launcher will rotate when scrolling from -1 to home.
        val shouldChangeLauncherVisibility =
            configDiff != 0 && (configDiff and ActivityInfo.CONFIG_ORIENTATION == 0)
        if (info.isVisible && shouldChangeLauncherVisibility) {
            fragmentConfig.setTo(info.configuration)
            Log.i(TAG, "Config change (excluding rotation), making launcher visible")
            // Register the config change handler to make launcher opaque again
            overlayHost.asContext().unregisterComponentCallbacks(configChangeHandler)
            overlayHost.asContext().registerComponentCallbacks(configChangeHandler)

            component.makeFragmentTranslucent(isTranslucent = true)
            eventLog.addLog("OnFragmentConfigChange")
        }

        if (info.runningActivityCount == 0) {
            eventLog.addLog("OnFragmentNoActivity", currentSwipeSession == null)

            // ActivityCount can be 0 at the start of the swipe, when the -1 activity is just
            // being started, wait until the existing swipe is finished.
            if (currentSwipeSession == null) {
                // Close the overlay if the activity in the overlay closes
                Log.d(TAG, "No activity in overlay, closing")
                hideOverlay(0)
            } else {
                // Reapply the last known info. If the activityCount is still 0, the
                // overlay should get closed
                currentSwipeSessionFinishCallback.add {
                    currentInfo?.let { onFragmentInfoChanged(it) }
                }
            }
        } else if (info.runningActivityCount > 1) {
            eventLog.addLog("OnFragmentMultipleActivity", info.runningActivityCount)
            Log.e(TAG, "Force reset overlay, tried to start multiple activities")
            overlayHost.recreateOverlay()
        }
    }

    private fun onTaskFragmentVanished() {
        if (isDestroyed) return

        currentInfo = null
        overlayHost.setLauncherOverlay(null)
        inputManager.fragmentSurface = null
    }

    @VisibleForTesting
    fun onDisplayInfoChanged(info: LauncherDisplayInfo) {
        if (sysUINavigationMode != info.navigationMode) {
            overlayHost.recreateOverlay()
        }
    }

    override fun onOverlayScrollChanged(progress: Float) {
        if (prevScrollProcess < HALF_SCROLL_PROGRESS && progress > HALF_SCROLL_PROGRESS) {
            // Swiping from launcher to -1
            component.setCanAffectSystemUiFlag(true)
        } else if (prevScrollProcess > HALF_SCROLL_PROGRESS && progress < HALF_SCROLL_PROGRESS) {
            // Swiping from -1 to launcher
            component.setCanAffectSystemUiFlag(false)
        }
        prevScrollProcess = progress
        setWorkspaceScrollProgress(progress)
        startingWindow.onOverlayScrollChanged(progress)
    }

    private fun setWorkspaceScrollProgress(progress: Float) {
        if (!isDestroyed) overlayHost.onOverlayScrollChanged(progress)
    }

    override fun onActivityDestroyed() {
        super.onActivityDestroyed()
        currentSwipeSession?.forceCancel()
        overlayHost.getLauncherRootViewGroup().removeView(startingWindow)
        overlayHost.asContext().unregisterComponentCallbacks(configChangeHandler)

        isDestroyed = true
        // Setting it to null, will reset the overlay progress to 0
        overlayHost.setLauncherOverlay(null)

        component.destroy()
        inputManager.destroy()
        SystemUiProxy.INSTANCE[overlayHost.asContext()].unregisterRemoteTransition(overlayBackTransition)
        displayInfoChangeSafeCloseable?.close()
        displayInfoChangeSafeCloseable = null
        GestureExclusionManager.INSTANCE.removeListener(regionLimiter)
        if (animRunner == null) {
            Log.e(TAG, "animRunner is null!!!")
        }
    }

    override fun dump(prefix: String, w: PrintWriter) {
        w.println("$prefix TaskFragmentOverlayManager:")
        w.println("$prefix\tisDestroyed: $isDestroyed")
        w.println("$prefix\tcurrentInfo: $currentInfo")
        w.println("$prefix\tcurrentSwipeSession: $currentSwipeSession")
        w.println("$prefix\tisInputManagerRelayingInput: $isInputManagerRelayingInput")
        w.println("$prefix\tmayBeOverlayVisible: $mayBeOverlayVisible")
        w.println("$prefix\tfragmentConfig: $fragmentConfig")
        inputManager.dump("$prefix\t", w)
        component.dump("$prefix\t", w)
        eventLog.dump("$prefix\t", w)
    }

    override fun openOverlay() {
        if (currentInfo?.isVisible == true) {
            return
        }
        val taskSurface = component.taskSurface ?: return

        startingWindow.loadBackgroundColor(targetActivity)
        overlayHost.getLauncherRootViewGroup().removeView(startingWindow)
        overlayHost.getLauncherRootViewGroup().addView(startingWindow)

        // Set up the fragment for transition
        val onPrepare =
            component.prepareForEntryTransition(
                if (currentInfo?.isEmpty == true)
                    Intent(OVERLAY_ACTION).setComponent(targetActivity.componentName)
                else null
            )

        // Set up state variables to prevent any user interactions from interrupting the animation
        currentSwipeSession =
            SwipeTransition(
                    swipeConfig = SwipeConfig(overlayHost.asContext()),
                    monitor = null,
                    isOpeningNegOne = true,
                    callbacks = this,
                    eventLog = eventLog,
                    preparePending = true,
                    targetInfo =
                        TargetInfo(
                            overlayHost.getOverlayTransitionView().width,
                            taskSurface,
                            this@TaskFragmentOverlayManager::onSwipeTransitionFinished,
                        ),
                    source = "openOverlay()",
                    surfaceTransactionApplier = SurfaceTransactionApplier(overlayHost.getOverlayTransitionView()),
                )
                .also {
                    it.noteDragStarted()
                    it.forceEndWithAnimation(200, finishToNegOne = true)
                    onPrepare.add(it::onPreparationComplete)
                }
        onPrepare.add {
            // Show the fragment and hide the starting window in the same transaction
            SurfaceTransactionApplier(overlayHost.getLauncherRootViewGroup())
                .scheduleApply(
                    SurfaceTransaction().apply {
                        forSurface(taskSurface).setAlpha(1f).also {
                            currentSwipeSession?.applyCurrentMatrixToSurface(it)
                        }
                    }
                )
            overlayHost.getLauncherRootViewGroup().removeView(startingWindow)
        }

        currentTraceSection = TraceHelper.INSTANCE.beginAsyncSection(TRACE_TAG_OVERLAY_OPEN)
    }

    override fun hideOverlay(duration: Int) {
        // It's possible that home button tap happens during an active swipe (either to -1 or to
        // launcher). In such case, we should end the current swipe session to exit -1 and skip
        // creating a close animation
        if (duration > 0) {
            currentSwipeSession?.let {
                it.forceEndWithAnimation(duration, finishToNegOne = false)
                return
            }
            if (
                playPanelCloseAnimation(duration, TRACE_TAG_OVERLAY_HIDE, isHomeButtonTap = true) !=
                    null
            ) {
                return
            }
        }
        currentSwipeSession?.let {
            Log.d(TAG, "forceCancel currentSwipeSession from hideOverlay(duration=$duration)")
            it.forceCancel()
        }
        if (mayBeOverlayVisible) onSwipeTransitionFinished(finishedToNegOne = false)
    }

    /**
     * Creates and runs an animation for closing the panel and returns the remaining duration, or
     * null if the animation couldn't be created
     */
    private fun playPanelCloseAnimation(
        duration: Int,
        traceTag: String,
        isHomeButtonTap: Boolean,
    ): Long? {
        Log.d(
            TAG,
            "playPanelCloseAnimation() duration=$duration traceTag=$traceTag " +
                "isHomeButtonTap=$isHomeButtonTap",
        )
        eventLog.addLog("playPanelCloseAnimation() from $traceTag")
        currentSwipeSession?.let {
            val remainingDuration = it.forceEndWithAnimation(duration, finishToNegOne = false)
            Log.d(TAG, "currentSwipeSession's remainingDuration=$remainingDuration")
            eventLog.addLog(
                "playPanelCloseAnimation() remainingDuration",
                remainingDuration.toInt(),
            )
            // If remainingDuration is -1, it means no animation has been force-ended. We cannot
            // early return here and need to create another animation below.
            if (remainingDuration >= 0) {
                Log.d(
                    TAG,
                    "Skipped creating panel close animation due to ending currentSwipeSession.",
                )
                return remainingDuration
            }
        }
        // There are 3 scenarios that needs creating close -1 page animation:
        // #1 swipe back to close
        // #2 tap back button to close
        // #3 tap home button to close
        // In #1 and #2, onFragmentInfoChanged() with info.isVisible=false is called BEFORE
        // createPanelCloseAnimation(), and vice versa for #3. Thus only in #3 does the currentInfo
        // reflect the current -1 page visibility before animation starts running.
        //
        // For better performance, we want to skip creating the close animation in #3 while -1 page
        // is already invisible.
        if (isHomeButtonTap && currentInfo?.isVisible != true) {
            Log.d(TAG, "Skipped creating panel close animation because -1 is invisible.")
            return null
        }

        val taskSurface = component.taskSurface ?: return null

        // Set up the fragment for transition
        component.prepareForExitTransition()

        // Set up state variables to prevent any user interactions from interrupting the animation
        currentSwipeSession =
            SwipeTransition(
                    swipeConfig = SwipeConfig(overlayHost.asContext()),
                    monitor = null,
                    isOpeningNegOne = false,
                    callbacks = this,
                    eventLog = eventLog,
                    targetInfo =
                        TargetInfo(
                            overlayHost.getOverlayTransitionView().width,
                            taskSurface,
                            this@TaskFragmentOverlayManager::onSwipeTransitionFinished,
                        ),
                    source = "playPanelCloseAnimation()",
                    surfaceTransactionApplier = SurfaceTransactionApplier(overlayHost.getOverlayTransitionView()),
                )
                .apply { noteDragStarted() }
        Log.d(TAG, "Created panel close animation.")

        currentTraceSection = TraceHelper.INSTANCE.beginAsyncSection(traceTag)
        return currentSwipeSession!!.forceEndWithAnimation(duration, finishToNegOne = false)
    }

    companion object {

        private const val TAG = "TFOManager"
        private const val BACK_CLOSE_DURATION = 350
        private const val HALF_SCROLL_PROGRESS = 0.5f

        private const val TRACE_TAG_OVERLAY_OPEN = "LauncherOverlay-open"
        private const val TRACE_TAG_OVERLAY_CLOSE = "LauncherOverlay-close"
        private const val TRACE_TAG_OVERLAY_HIDE = "LauncherOverlay-hide"
        private const val TRACE_TAG_OVERLAY_BACK = "LauncherOverlay-back"
        private const val FINISH_TO_FRAGMENT_DURING_SWIPE_ERROR_MSG =
            "Should not enqueue transaction to go to -1 during active swipe"
    }
}
