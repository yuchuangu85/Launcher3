/*
 * Copyright (C) 2025 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.quickstep.window

import android.animation.Animator
import android.animation.AnimatorSet
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.ActivityOptions
import android.app.ActivityTaskManager
import android.app.WindowConfiguration
import android.content.ComponentCallbacks
import android.content.ComponentName
import android.content.Context
import android.content.LocusId
import android.content.pm.ActivityInfo.CONFIG_ORIENTATION
import android.content.pm.ActivityInfo.CONFIG_SCREEN_SIZE
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import android.view.Display.DEFAULT_DISPLAY
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.RemoteAnimationAdapter
import android.view.RemoteAnimationTarget
import android.view.SurfaceControl
import android.view.SurfaceControl.Transaction
import android.view.SurfaceControlViewHost
import android.view.View
import android.view.ViewStub
import android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
import android.view.WindowlessWindowManager
import android.view.flags.Flags.preventLocallyManagedWindowConfigLeak
import android.window.BackEvent
import android.window.DesktopExperienceFlags
import android.window.InputTransferToken
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.window.RemoteTransition
import android.window.SplashScreen
import android.window.TransitionInfo
import androidx.annotation.AnyThread
import androidx.annotation.UiThread
import androidx.core.animation.addListener
import androidx.core.view.isVisible
import com.android.internal.policy.DesktopModeCompatPolicy
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BaseActivity
import com.android.launcher3.Flags
import com.android.launcher3.Flags.enableRecentsWindowVisibleState
import com.android.launcher3.Flags.useLauncherInputTokenInRecentsWindow
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherAnimationRunner
import com.android.launcher3.LauncherAnimationRunner.RemoteAnimationFactory
import com.android.launcher3.LauncherRootView
import com.android.launcher3.OverviewFlags.allowFloatingTasksInRecentsWindow
import com.android.launcher3.OverviewFlags.enablePredictiveBackInOverview
import com.android.launcher3.OverviewFlags.enableRecentsWindowBlur
import com.android.launcher3.OverviewFlags.enableTasksDragAndDropInOverview
import com.android.launcher3.OverviewFlags.reparentOverviewOverlayOnHomeTaskOverlay
import com.android.launcher3.QuickstepTransitionManager.RECENTS_LAUNCH_DURATION
import com.android.launcher3.QuickstepTransitionManager.STATUS_BAR_TRANSITION_DURATION
import com.android.launcher3.QuickstepTransitionManager.STATUS_BAR_TRANSITION_PRE_DELAY
import com.android.launcher3.R
import com.android.launcher3.SplitScreenUiState
import com.android.launcher3.anim.AnimatorListeners
import com.android.launcher3.anim.PendingAnimation
import com.android.launcher3.compat.AccessibilityManagerCompat
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.dagger.PerDisplayCleanupTask
import com.android.launcher3.dagger.PerDisplaySingleton
import com.android.launcher3.dagger.WindowContext
import com.android.launcher3.desktop.DesktopRecentsTransitionController
import com.android.launcher3.display.DisplayController
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.statehandlers.DepthController
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.statemanager.StateManager.AtomicAnimationFactory
import com.android.launcher3.statemanager.StatefulContainer
import com.android.launcher3.taskbar.TaskbarInteractor
import com.android.launcher3.testing.TestLogging
import com.android.launcher3.testing.shared.TestProtocol.LAUNCHER_ACTIVITY_LOST_WINDOW_FOCUS_MESSAGE
import com.android.launcher3.testing.shared.TestProtocol.LAUNCHER_ACTIVITY_STOPPED_MESSAGE
import com.android.launcher3.testing.shared.TestProtocol.SEQUENCE_MAIN
import com.android.launcher3.util.ActivityOptionsWrapper
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.ScreenOnTracker
import com.android.launcher3.util.ScreenOnTracker.ScreenOnListener
import com.android.launcher3.util.SystemUiController
import com.android.launcher3.util.WallpaperColorHints
import com.android.launcher3.util.WindowBlurStateConstants
import com.android.launcher3.util.window.WindowManagerProxy
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.views.ScrimView
import com.android.quickstep.BaseContainerInterface
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.RecentsAnimationCallbacks
import com.android.quickstep.RecentsAnimationCallbacks.RecentsAnimationListener
import com.android.quickstep.RecentsAnimationController
import com.android.quickstep.RecentsAnimationTargets
import com.android.quickstep.RecentsModel
import com.android.quickstep.RecentsSurfaceInterface
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.TaskViewUtils
import com.android.quickstep.fallback.FallbackRecentsStateController
import com.android.quickstep.fallback.RecentsDragLayer
import com.android.quickstep.fallback.RecentsState
import com.android.quickstep.fallback.RecentsState.Companion.BACKGROUND_APP
import com.android.quickstep.fallback.RecentsState.Companion.DEFAULT
import com.android.quickstep.fallback.RecentsState.Companion.HIDDEN
import com.android.quickstep.fallback.RecentsState.Companion.MODAL_TASK
import com.android.quickstep.fallback.RecentsState.Companion.OVERVIEW_SPLIT_SELECT
import com.android.quickstep.fallback.SurfaceRecentsView
import com.android.quickstep.fallback.toLauncherStateOrdinal
import com.android.quickstep.split.SplitScreenAppResolver
import com.android.quickstep.split.SplitSelectStateController
import com.android.quickstep.util.QuickstepProtoLogGroup
import com.android.quickstep.util.RecentsAtomicAnimationFactory
import com.android.quickstep.util.RecentsSurfaceProtoLogProxy
import com.android.quickstep.util.SurfaceTransactionApplier
import com.android.quickstep.util.TraceStateLoggerHelper
import com.android.quickstep.views.EmptyRecentsMessageView
import com.android.quickstep.views.OverviewActionsView
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.RecentsViewContainer
import com.android.quickstep.views.TaskView
import com.android.systemui.animation.back.FlingOnBackAnimationCallback
import com.android.systemui.shared.recents.model.ThumbnailData
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import com.android.window.flags.Flags.delegateEmbeddedWindowFocusToHost
import com.android.wm.shell.shared.IOverviewOverlayLeashInvalidationCallback
import com.android.wm.shell.shared.desktopmode.DesktopState
import dagger.Lazy
import javax.inject.Inject
import javax.inject.Named

/**
 * Class that will manage RecentsView lifecycle within a window and interface correctly where
 * needed. This allows us to run RecentsView in a window where needed.
 *
 * todo: b/365776320,b/365777482
 *
 * To add new protologs, see [RecentsSurfaceProtoLogProxy]. To enable logging to logcat, see
 * [QuickstepProtoLogGroup.Constants.DEBUG_RECENTS_SURFACE]
 */
@PerDisplaySingleton
class RecentsSurfaceManager
@Inject
constructor(
    @WindowContext private val windowContext: Context,
    private val recentsSurfaceInterface: RecentsSurfaceInterface,
    private val recentsSurfaceTracker: RecentsSurfaceTracker,
    wallpaperColorHints: WallpaperColorHints,
    private val systemUiProxy: SystemUiProxy,
    recentsModel: RecentsModel,
    private val screenOnTracker: ScreenOnTracker,
    desktopState: DesktopState,
    displayController: DisplayController,
    @Ui private val uiExecutor: LooperExecutor,
    invariantDeviceProfile: InvariantDeviceProfile,
    lifeCycle: PerDisplayCleanupTask,
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE)
    private val blurState: ListenableRef<Boolean>,
    private val overviewComponentObserver: Lazy<OverviewComponentObserver?>,
    private val taskStackChangeListeners: TaskStackChangeListeners,
    private val taskViewUtils: TaskViewUtils,
    private val desktopModeCompatPolicy: DesktopModeCompatPolicy,
) :
    RecentsSurfaceContext(windowContext, wallpaperColorHints.hints, invariantDeviceProfile),
    RecentsViewContainer,
    StatefulContainer<RecentsState>,
    ComponentCallbacks {

    companion object {
        private const val TAG = "RecentsSurfaceManager"
    }

    private var recentsView: SurfaceRecentsView? = null
    private var windowlessWindowManager: WindowlessWindowManager? = null
    private var surfaceControlViewHost: SurfaceControlViewHost? = null
    private val layoutInflater: LayoutInflater = LayoutInflater.from(this).cloneInContext(this)
    private val stateManager: StateManager<RecentsState, RecentsSurfaceManager> =
        StateManager<RecentsState, RecentsSurfaceManager>(this, HIDDEN)
    private var systemUiController: SystemUiController? = null

    // The actual surface containing the view root
    private var recentsSurface: SurfaceControl? = null

    // The overview container surface that holds the recents window surface
    private var overviewOverlay: SurfaceControl? = null

    // The home overlay surface that we'll making the overview container relative to have correct z
    // order
    private var homeOverlay: SurfaceControl? = null
    private var dragLayer: RecentsDragLayer<RecentsSurfaceManager>? = null
    private val surfaceRootView = RecentsSurfaceRootView(this)
    private var surfaceView: LauncherRootView? = null
    private var actionsView: OverviewActionsView<*>? = null
    private var scrimView: ScrimView? = null

    private var callbacks: RecentsAnimationCallbacks? = null

    @Volatile private var taskbarInteractor: TaskbarInteractor? = null

    private var oldConfiguration: Configuration? = null
    private var oldRotation: Int = -1

    private val depthController =
        if (enableRecentsWindowBlur()) DepthController(this, blurState) else null

    private val splitFromRunningTaskController =
        if (com.android.wm.shell.Flags.consolidateSplitKeyboardShortcutControllers())
            activityComponent.createSplitFromRunningTaskController()
        else null

    private val splitSelectStateController: SplitSelectStateController =
        SplitSelectStateController(
            /* container= */ this,
            stateManager,
            depthController,
            statsLogManager,
            systemUiProxy,
            recentsModel,
            /* activityBackCallback= */ null,
            SplitScreenUiState(),
            SplitScreenAppResolver(this),
            splitFromRunningTaskController,
            taskViewUtils,
        )

    // Callback array that corresponds to events defined in @ActivityEvent
    private val eventCallbacks =
        listOf(RunnableList(), RunnableList(), RunnableList(), RunnableList())

    val onBackInvokedCallback =
        if (enablePredictiveBackInOverview()) {
            object : FlingOnBackAnimationCallback() {
                override fun onBackInvokedCompat() {
                    Log.d(TAG, "onBackInvokedCompat: displayId=$displayId")
                    stateManager.state.onBackInvoked(this@RecentsSurfaceManager)
                    TestLogging.recordEvent(SEQUENCE_MAIN, "onBackInvoked")
                }

                override fun onBackStartedCompat(backEvent: BackEvent) {
                    Log.d(TAG, "onBackStartedCompat: displayId=$displayId")
                    stateManager.state.onBackStarted(this@RecentsSurfaceManager)
                }

                override fun onBackProgressedCompat(backEvent: BackEvent) {
                    Log.d(
                        TAG,
                        "onBackProgressedCompat: displayId=$displayId, progress=${backEvent.progress}",
                    )
                    stateManager.state.onBackProgressed(
                        this@RecentsSurfaceManager,
                        backEvent.progress,
                    )
                }

                override fun onBackCancelledCompat() {
                    Log.d(TAG, "onBackCancelledCompat: displayId=$displayId")
                }
            }
        } else {
            OnBackInvokedCallback {
                Log.d(TAG, "onBackInvokedCallback: displayId=$displayId")
                stateManager.state.onBackInvoked(this@RecentsSurfaceManager)
                TestLogging.recordEvent(SEQUENCE_MAIN, "onBackInvoked")
            }
        }

    // We should clean up the recents window on the primary display on home intent start, however we
    // have no other way of listening to this event in the 3P launcher case.
    private val taskStackChangeListener =
        object : TaskStackChangeListener {
            override fun onActivityRestartAttempt(
                taskInfo: ActivityManager.RunningTaskInfo,
                homeTaskVisible: Boolean,
                clearedTask: Boolean,
                wasVisible: Boolean,
            ) {
                super.onActivityRestartAttempt(taskInfo, homeTaskVisible, clearedTask, wasVisible)
                // We only want to handle home intent starts on the primary display
                if (displayId != DEFAULT_DISPLAY) return
                if (taskInfo.displayId != displayId) return
                if (
                    (taskInfo.configuration.windowConfiguration.activityType !=
                        WindowConfiguration.ACTIVITY_TYPE_HOME)
                )
                    return
                // The state will be cleaned by QuickstepLauncher.onNewIntent
                if (is1PLauncher()) return
                // Only hide the recents surface if we receive the home intent while in overview,
                // otherwise gestures will appear to stop responding when the home intent is
                // received while in BACKGROUND_APP state.
                if (!stateManager.state.isInOverview) return
                RecentsSurfaceProtoLogProxy.logOnActivityRestartAttempt(displayId, taskInfo)
                stateManager.moveToRestState(/* isAnimated= */ true)
            }

            override fun onTaskMovedToFront(taskInfo: ActivityManager.RunningTaskInfo) {
                super.onTaskMovedToFront(taskInfo)
                if (!Flags.enableRecentsWindowLivetileFix()) return
                if (taskInfo.displayId != displayId) return
                if (
                    taskInfo.configuration.windowConfiguration.activityType ==
                        WindowConfiguration.ACTIVITY_TYPE_HOME
                )
                    return
                // The state will be cleaned up by RecentsAnimationCallbacks.onTasksAppeared
                if (recentsSurfaceInterface.isInLiveTileMode) return
                if (enableTasksDragAndDropInOverview()) {
                    // The state will be cleaned up by the task launch callbacks
                    if (recentsView?.isExpectingTaskAppear(taskInfo.taskId) == true) return
                } else {
                    // The state will be cleaned up by the task launch callbacks
                    if (recentsView?.hasOngoingTaskViewLaunch() == true) return
                }
                if (!isStarted) return
                // Ignore tasks that don't cover the screen
                if (
                    allowFloatingTasksInRecentsWindow() &&
                        desktopModeCompatPolicy.isTransparentTask(taskInfo)
                ) {
                    return
                }
                RecentsSurfaceProtoLogProxy.logOnTaskMovedToFront(displayId, taskInfo)
                stateManager.moveToRestState(/* isAnimated= */ false)
            }
        }

    private val recentsAnimationListener =
        object : RecentsAnimationListener {

            override fun onRecentsAnimationStart(
                controller: RecentsAnimationController?,
                targets: RecentsAnimationTargets?,
                transitionInfo: TransitionInfo?,
            ) {
                super.onRecentsAnimationStart(controller, targets, transitionInfo)
                // When the overview is launched via alt+tab, the subsequent tab to cycle through
                // tasks in overview can only be dispatched to focused views, while focus is
                // requested after posting on the requested view in OverviewCommandHelper. We
                // therefore also need to post this request onto the recents view.
                // (see OverviewCommandHelper#updateRecentsViewFocus)
                if (!delegateEmbeddedWindowFocusToHost()) {
                    return
                }
                if (recentsView?.keyboardFocusTaskView == null) {
                    return
                }
                recentsView?.post { requestInputFocus(focused = true) }
            }

            override fun onRecentsAnimationCanceled(thumbnailDatas: HashMap<Int, ThumbnailData>) {
                super.onRecentsAnimationCanceled(thumbnailDatas)
                onRecentAnimationStopped()
            }

            override fun onRecentsAnimationFinished(controller: RecentsAnimationController) {
                super.onRecentsAnimationFinished(controller)
                onRecentAnimationStopped()
            }
        }

    private val screenChangedListener = ScreenOnListener { isOn ->
        if (!isOn && isRecentsViewVisible()) {
            Log.d(TAG, "screen turned off")
            recentsView?.startHome()
        }
    }

    private val overviewOverlayLeashInvalidationCallback =
        object : IOverviewOverlayLeashInvalidationCallback.Stub() {
            override fun onOverviewOverlayLeashInvalidated() {
                RecentsSurfaceProtoLogProxy.logOnOverviewOverlayLeashInvalidated(displayId)
                uiExecutor.execute {
                    stateManager.moveToRestState()

                    cleanUpSurfaceControlViewHostInternal()
                }
            }
        }

    private val onWindowRootViewAttachStateChangeListener: View.OnAttachStateChangeListener =
        object : View.OnAttachStateChangeListener {

            override fun onViewAttachedToWindow(v: View) {
                surfaceRootView
                    .findOnBackInvokedDispatcher()
                    ?.registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        onBackInvokedCallback,
                    )
            }

            override fun onViewDetachedFromWindow(v: View) {
                surfaceRootView
                    .findOnBackInvokedDispatcher()
                    ?.unregisterOnBackInvokedCallback(onBackInvokedCallback)
            }
        }

    private var activityLaunchAnimationRunner: RemoteAnimationFactory? = null

    private var displayChangesSafeCloseable: SafeCloseable? = null

    private var pendingHostToken: InputTransferToken? = null
    private var currentHostToken: InputTransferToken? = null
    private var hostTokenChangeListener: AutoCloseable? = null
        set(value) {
            field?.close()
            field = value
        }

    init {
        recentsSurfaceInterface.setRecentsSurfaceManager(this)
        if (
            DesktopExperienceFlags.ENABLE_NON_DEFAULT_DISPLAY_SPLIT_BUGFIX.isTrue &&
                displayId != DEFAULT_DISPLAY &&
                desktopState.canEnterDesktopModeOrShowAppHandle
        ) {
            if (com.android.wm.shell.Flags.consolidateSplitKeyboardShortcutControllers()) {
                splitFromRunningTaskController?.init(splitSelectStateController)
            } else {
                splitSelectStateController.initSplitFromDesktopController(this)
            }
        }

        displayController.getListenable(displayId)?.let {
            displayChangesSafeCloseable =
                it.changes.forEach(uiExecutor) { _ -> onDisplayInfoChanged() }
        }

        taskStackChangeListeners.registerTaskStackListener(taskStackChangeListener)

        lifeCycle.addTask { destroy() }

        TraceStateLoggerHelper(this).startTraceStateLogger()
    }

    private fun is1PLauncher(): Boolean {
        return overviewComponentObserver.get()?.isHomeAndOverviewSame == true
    }

    @SuppressLint("InflateParams")
    @UiThread
    fun createSurfaceView() {
        if (surfaceView != null) {
            createSurfaceControlViewHost()
            return
        }
        surfaceControlViewHost?.let { cleanUpSurfaceControlViewHostInternal() }

        val applyStyle = { blurEnabled: Boolean ->
            Log.d(TAG, "applyStyle - blurEnabled: ${blurState.value}")
            theme.applyStyle(
                if (blurEnabled) R.style.OverviewBlurStyle else R.style.OverviewBlurFallbackStyle,
                /* force= */ true,
            )
        }
        if (enableRecentsWindowBlur()) {
            applyStyle(blurState.value)
            closeOnDestroy(blurState.forEach(uiExecutor) { blurEnabled -> applyStyle(blurEnabled) })
        } else {
            applyStyle(false)
        }

        surfaceView =
            layoutInflater.inflate(R.layout.fallback_recents_activity, null) as LauncherRootView
        surfaceView?.let {
            actionsView = it.findViewById(R.id.overview_actions_view)
            val emptyRecentsMessageView =
                it.findViewById<EmptyRecentsMessageView>(R.id.empty_recents_message_view)
            recentsView =
                (it.findViewById<ViewStub>(R.id.overview_panel)
                        .apply { layoutResource = R.layout.surface_recents_view }
                        .inflate() as? SurfaceRecentsView)
                    ?.apply {
                        init(
                            actionsView,
                            splitSelectStateController,
                            DesktopRecentsTransitionController(
                                stateManager,
                                systemUiProxy,
                                iApplicationThread,
                                depthController,
                                taskViewUtils,
                            ),
                            SurfaceTransactionApplier(rootView),
                            emptyRecentsMessageView,
                        )
                    }
            actionsView?.apply {
                updateDimension(getDeviceProfile(), recentsView?.lastComputedTaskSize)
                updateVerticalMargin(
                    DisplayController.getNavigationMode(this@RecentsSurfaceManager)
                )
            }
            scrimView = it.findViewById(R.id.scrim_view)
            dragLayer = it.findViewById(R.id.drag_layer)

            it.systemUiVisibility =
                (View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION)

            surfaceRootView.addView(it)

            createSurfaceControlViewHost()

            surfaceRootView
                .findOnBackInvokedDispatcher()
                ?.registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    onBackInvokedCallback,
                )
            surfaceRootView.addOnAttachStateChangeListener(
                onWindowRootViewAttachStateChangeListener
            )

            updateDisallowBack()

            recentsSurfaceTracker.handleCreate(this)
            onViewCreated()
        }
        systemUiController = SystemUiController(surfaceView)
        registerComponentCallbacks(this)
    }

    override fun destroy() {
        Log.d(TAG, "destroy")
        super.destroy()
        setTaskbarInteractor(null)
        splitSelectStateController.onDestroy()
        displayChangesSafeCloseable?.close()
        displayChangesSafeCloseable = null
        recentsSurfaceInterface.setRecentsSurfaceManager(null)
        recentsView?.post { requestInputFocus(focused = false) }
        uiExecutor.execute {
            onViewDestroyed()
            pendingHostToken = null
            hostTokenChangeListener = null
            hideRecentsSurface()
            cleanUpSurfaceControlViewHostInternal()
            surfaceRootView.removeOnAttachStateChangeListener(
                onWindowRootViewAttachStateChangeListener
            )
            surfaceRootView
                .findOnBackInvokedDispatcher()
                ?.unregisterOnBackInvokedCallback(onBackInvokedCallback)
            callbacks?.removeListener(recentsAnimationListener)
            unregisterComponentCallbacks(this)
            recentsSurfaceTracker.onContextDestroyed(this)
            recentsView?.destroy()
            recentsView = null
            surfaceView = null
            taskStackChangeListeners.unregisterTaskStackListener(taskStackChangeListener)
        }
    }

    private fun createSurfaceControlViewHost() {
        if (
            useLauncherInputTokenInRecentsWindow() &&
                (displayId != DEFAULT_DISPLAY || is1PLauncher())
        ) {
            hostTokenChangeListener =
                recentsSurfaceInterface.getLauncherInputTransferToken().forEach(uiExecutor) {
                    if (surfaceControlViewHost != null) {
                        if (currentHostToken == it) return@forEach
                        if (isShowing()) {
                            pendingHostToken = it
                            return@forEach
                        }
                        cleanUpSurfaceControlViewHostInternal()
                    }
                    createSurfaceControlViewHostInternal(it)
                }
            return
        }
        if (this.surfaceControlViewHost != null) return

        createSurfaceControlViewHostInternal(hostToken = null)
    }

    private fun createSurfaceControlViewHostInternal(hostToken: InputTransferToken?) {
        RecentsSurfaceProtoLogProxy.logCreateSurfaceControlViewHostInternal(
            displayId,
            surfaceControlViewHost,
            currentHostToken,
            hostToken,
        )
        currentHostToken =
            hostToken ?: surfaceRootView.viewRootImpl?.inputToken?.let { InputTransferToken(it) }

        val recentsSurface =
            SurfaceControl.Builder()
                .setContainerLayer()
                .setName(TAG)
                .setCallsite(TAG)
                .build()
                .also { this.recentsSurface = it }
        val windowlessWindowManager =
            WindowlessWindowManager(
                    windowContext.resources.configuration,
                    recentsSurface,
                    currentHostToken,
                )
                .also { this.windowlessWindowManager = it }
        // TODO(b/550518823): This is a workaround until b/550518823 can be fixed
        val windowContext =
            if (preventLocallyManagedWindowConfigLeak()) this
            else createWindowContext(display, TYPE_APPLICATION_OVERLAY, /* options= */ null)

        val surfaceControlViewHost =
            SurfaceControlViewHost(windowContext, display, windowlessWindowManager, TAG).also {
                this.surfaceControlViewHost = it
            }
        surfaceControlViewHost.setView(surfaceRootView, getWindowLayoutParams())

        val overviewOverlay = getOverviewOverlay()
        if (overviewOverlay == null) {
            Log.e(TAG, "OverviewOverlay is null, can't reparent surface", Exception())
            return
        }

        Transaction().apply {
            reparent(recentsSurface, overviewOverlay)
            show(recentsSurface)
            if (!reparentOverviewOverlayOnHomeTaskOverlay()) {
                val homeTaskOverlay = getHomeTaskOverlay()
                if (homeTaskOverlay != null) {
                    // Use an arbitrarily large z-order since the home task can have multiple
                    // children
                    setRelativeLayer(overviewOverlay, homeTaskOverlay, 1000)
                }
            }
            apply(true)
        }
    }

    @UiThread
    private fun cleanUpSurfaceControlViewHostInternal() {
        RecentsSurfaceProtoLogProxy.logCleanUpSurfaceControlViewHostInternal(displayId)
        surfaceControlViewHost?.release()
        recentsSurface?.let {
            Transaction().hide(it).apply(true)
            it.release()
        }
        overviewOverlay?.let {
            systemUiProxy.unregisterOverviewOverlayLeashInvalidationListener(
                displayId,
                overviewOverlayLeashInvalidationCallback,
            )
        }
        homeOverlay = null
        overviewOverlay = null
        surfaceControlViewHost = null
        windowlessWindowManager = null
        recentsSurface = null
        currentHostToken = null
        pendingHostToken = null
    }

    @Deprecated("This method will be made private. Use RecentsState.WINDOW_VISIBLE instead.")
    @UiThread
    fun showRecentsSurface(callbacks: RecentsAnimationCallbacks? = null) {
        RecentsSurfaceProtoLogProxy.logShowRecentsSurface(
            displayId,
            isShowing(),
            surfaceView == null,
        )
        if (isShowing()) {
            return
        }
        createSurfaceView()
        surfaceRootView.visibility = View.VISIBLE

        this.callbacks = callbacks
        callbacks?.addListener(recentsAnimationListener)
        screenOnTracker.addListener(screenChangedListener)
    }

    @Deprecated("This method will be made private. Use RecentsState.HIDDEN instead.")
    fun hideRecentsSurface() {
        RecentsSurfaceProtoLogProxy.logHideRecentsSurface(displayId, isShowing())
        if (isShowing()) {
            AbstractFloatingView.closeAllOpenViews(this, /* animate= */ false)
            recentsView?.viewRootImpl?.touchModeChanged(true)
            surfaceRootView.visibility = View.GONE
            if (!delegateEmbeddedWindowFocusToHost()) {
                surfaceControlViewHost?.requestInputFocus(/* focused= */ false)
            }
            AccessibilityManagerCompat.sendTestProtocolEventToTest(
                this,
                LAUNCHER_ACTIVITY_LOST_WINDOW_FOCUS_MESSAGE,
            )
            AccessibilityManagerCompat.sendTestProtocolEventToTest(
                this,
                LAUNCHER_ACTIVITY_STOPPED_MESSAGE,
            )
        }
        callbacks?.removeListener(recentsAnimationListener)
        callbacks = null
        screenOnTracker.removeListener(screenChangedListener)
        pendingHostToken?.let {
            pendingHostToken = null
            cleanUpSurfaceControlViewHostInternal()
            createSurfaceControlViewHostInternal(it)
        }
    }

    override fun handleConfigurationChanged(newConfiguration: Configuration?) {
        val diff = oldConfiguration?.let { newConfiguration?.diff(it) } ?: -1
        val rotation = WindowManagerProxy.INSTANCE[this].getRotation(this)
        if ((diff and (CONFIG_ORIENTATION or CONFIG_SCREEN_SIZE)) != 0 || rotation != oldRotation) {
            onHandleConfigurationChanged()
        }

        windowlessWindowManager?.setConfiguration(newConfiguration)
        oldConfiguration = newConfiguration
        oldRotation = rotation
    }

    @UiThread
    private fun onHandleConfigurationChanged() {
        initDeviceProfile()
        AbstractFloatingView.closeOpenViews(
            this,
            true,
            AbstractFloatingView.TYPE_ALL and AbstractFloatingView.TYPE_REBIND_SAFE.inv(),
        )
        dispatchDeviceProfileChanged()

        surfaceView?.dispatchInsets()
        getStateManager().reapplyState(true /* cancelCurrentAnimation */)
        dragLayer?.recreateControllers()
        updateDisallowBack()
    }

    private fun updateDisallowBack() {
        recentsSurfaceInterface.updateDisallowBack()
    }

    private fun onDisplayInfoChanged() {
        initDeviceProfile()
        surfaceControlViewHost?.relayout(getWindowLayoutParams())
    }

    fun getOverviewOverlay(): SurfaceControl? {
        if (overviewOverlay == null) {
            overviewOverlay = systemUiProxy.getOverviewOverlayContainer(displayId)
            overviewOverlay?.let {
                systemUiProxy.registerOverviewOverlayLeashInvalidationCallback(
                    displayId,
                    overviewOverlayLeashInvalidationCallback,
                )
            }
        }
        return overviewOverlay
    }

    private fun getHomeTaskOverlay(): SurfaceControl? {
        // TODO(b/292269949): use the correct home task overlay once available on multiple displays
        if (displayId != DEFAULT_DISPLAY) {
            return null
        }
        if (homeOverlay == null) {
            homeOverlay = systemUiProxy.getHomeTaskOverlayContainer()
        }
        return homeOverlay
    }

    fun requestInputFocus(focused: Boolean) {
        if (!delegateEmbeddedWindowFocusToHost()) {
            return
        }
        surfaceControlViewHost?.requestInputFocus(focused)
    }

    override fun onConfigurationChanged(newConfiguration: Configuration) {
        Log.d(TAG, "onConfigurationChanged: $newConfiguration")
        handleConfigurationChanged(newConfiguration)
    }

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        // Do nothing
    }

    override fun startHome(animated: Boolean, onHomeAnimationComplete: Runnable?) {
        // Start the home intent so that the underlying launcher can clean up its state
        OverviewComponentObserver.startHomeIntentSafely(
            /* context= */ this,
            /* options= */ null,
            TAG,
            displayId,
        )
        stateManager.moveToRestState(
            animated,
            if (onHomeAnimationComplete == null) null
            else AnimatorListeners.forEndCallback(onHomeAnimationComplete),
        )
    }

    override fun getActivityLaunchOptions(view: View?, item: ItemInfo?): ActivityOptionsWrapper {
        val taskView =
            view as? TaskView
                ?: return super<RecentsSurfaceContext>.getActivityLaunchOptions(view, item)
        val recentsView =
            recentsView ?: return super<RecentsSurfaceContext>.getActivityLaunchOptions(view, item)
        val onEndCallback = RunnableList()

        activityLaunchAnimationRunner =
            object : RemoteAnimationFactory {
                override fun onAnimationStart(
                    transit: Int,
                    apps: Array<RemoteAnimationTarget>?,
                    wallpapers: Array<RemoteAnimationTarget>?,
                    nonApps: Array<RemoteAnimationTarget>?,
                    callback: LauncherAnimationRunner.AnimationResult?,
                ) {
                    if (apps == null || wallpapers == null || nonApps == null || callback == null) {
                        return
                    }
                    val anim =
                        composeRecentsLaunchAnimator(
                                recentsView,
                                taskView,
                                apps,
                                wallpapers,
                                nonApps,
                            )
                            .apply {
                                addListener(
                                    onEnd = {
                                        recentsView.resetTaskVisuals()
                                        stateManager.moveToRestState()
                                    }
                                )
                            }
                    callback.setAnimation(
                        anim,
                        this@RecentsSurfaceManager,
                        { onEndCallback.executeAllAndDestroy() },
                        true, /* skipFirstFrame */
                    )
                }

                override fun onAnimationCancelled() {
                    onEndCallback.executeAllAndDestroy()
                }
            }

        val wrapper =
            LauncherAnimationRunner(
                uiExecutor.handler,
                activityLaunchAnimationRunner,
                /* startAtFrontOfQueue=*/ true,
            )
        val options =
            ActivityOptions.makeRemoteAnimation(
                RemoteAnimationAdapter(
                    wrapper,
                    RECENTS_LAUNCH_DURATION.toLong(),
                    (RECENTS_LAUNCH_DURATION -
                            STATUS_BAR_TRANSITION_DURATION -
                            STATUS_BAR_TRANSITION_PRE_DELAY)
                        .toLong(),
                ),
                RemoteTransition(
                    wrapper.toRemoteTransition(),
                    iApplicationThread,
                    "LaunchFromRecents",
                ),
            )
        return ActivityOptionsWrapper(options, onEndCallback).apply {
            options.apply {
                splashScreenStyle = SplashScreen.SPLASH_SCREEN_STYLE_ICON
                launchDisplayId = taskView.displayId
                pendingIntentBackgroundActivityStartMode =
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
        }
    }

    /** Composes the animations for a launch from the recents list if possible. */
    private fun composeRecentsLaunchAnimator(
        recentsView: RecentsView<*, *>,
        taskView: TaskView,
        appTargets: Array<RemoteAnimationTarget>,
        wallpaperTargets: Array<RemoteAnimationTarget>,
        nonAppTargets: Array<RemoteAnimationTarget>,
    ): AnimatorSet {
        val animatorSet = AnimatorSet()
        val pendingAnimation = PendingAnimation(RECENTS_LAUNCH_DURATION.toLong())
        taskViewUtils.createRecentsWindowAnimator(
            recentsView,
            taskView,
            /* skipViewChanges= */ true,
            appTargets,
            wallpaperTargets,
            nonAppTargets,
            depthController,
            /* transitionInfo= */ null,
            /* appearedTaskId= */ ActivityTaskManager.INVALID_TASK_ID,
            pendingAnimation,
        )
        animatorSet.play(pendingAnimation.buildAnim())
        return animatorSet
    }

    private fun isShowing() = surfaceView?.parent != null && surfaceRootView.isVisible

    private fun onRecentAnimationStopped() {
        if (isInState(BACKGROUND_APP)) {
            stateManager.moveToRestState()
        }
    }

    override fun getComponentName() = ComponentName(this, RecentsSurfaceManager::class.java)

    override fun canStartHomeSafely(): Boolean {
        val overviewCommandHelper =
            appComponent.sysUIConnectionTracker.activeComponent.value
                ?.overviewCommandHelper
                ?.getIfReady()
        return overviewCommandHelper == null ||
            overviewCommandHelper.canStartHomeSafely() ||
            displayId != DEFAULT_DISPLAY
    }

    @AnyThread
    override fun setTaskbarInteractor(taskbarInteractor: TaskbarInteractor?) {
        this.taskbarInteractor = taskbarInteractor
    }

    override fun getTaskbarInteractor() = taskbarInteractor

    override fun collectStateHandlers(out: MutableList<StateManager.StateHandler<RecentsState?>>?) {
        out!!.add(FallbackRecentsStateController(this))
        if (depthController != null) {
            out.add(depthController)
        }
    }

    override fun getStateManager() = stateManager

    override fun shouldAnimateStateChange() = false

    override fun onStateSetStart(state: RecentsState) {
        super.onStateSetStart(state)
        RecentsSurfaceProtoLogProxy.logOnStateSetStart(displayId, state.toString())
        if (enableRecentsWindowVisibleState() && state.isRecentsSurfaceVisible()) {
            showRecentsSurface()
        }
    }

    override fun onStateSetEnd(state: RecentsState) {
        super.onStateSetEnd(state)
        RecentsSurfaceProtoLogProxy.logOnStateSetEnd(displayId, state.toString())
        AccessibilityManagerCompat.sendStateEventToTest(baseContext, state.toLauncherStateOrdinal())
        if (enableRecentsWindowVisibleState()) {
            if (!state.isRecentsSurfaceVisible()) {
                hideRecentsSurface()
            }
            updateDisallowBack()
        } else {
            state.applyRecentsSurfaceVisibility()
        }
    }

    override fun onRepeatStateSetAborted(state: RecentsState) {
        super.onRepeatStateSetAborted(state)
        if (enableRecentsWindowVisibleState()) return
        RecentsSurfaceProtoLogProxy.logOnRepeatStateSetAborted(displayId, state.toString())
        state.applyRecentsSurfaceVisibility()
    }

    private fun RecentsState.applyRecentsSurfaceVisibility() {
        if (isRecentsViewVisible()) {
            showRecentsSurface()
        } else {
            hideRecentsSurface()
        }
        updateDisallowBack()
    }

    override fun getSystemUiController(): SystemUiController? {
        if (systemUiController == null) {
            systemUiController = SystemUiController(rootView)
        }
        return systemUiController
    }

    override fun getScrimView() = scrimView

    override fun getBackgroundAppState() = BACKGROUND_APP

    override fun <T : BaseContainerInterface<*, *>?> getContainerInterface() =
        recentsSurfaceInterface as T

    override fun <T : View?> getOverviewPanel() = recentsView as T

    override fun getSplitSelectStateController() = splitSelectStateController

    override fun goToRecentsState(
        recentsState: RecentsState,
        animated: Boolean,
        listener: Animator.AnimatorListener?,
    ) {
        stateManager.goToState(recentsState, animated, listener)
    }

    override fun getRootView(): View = surfaceRootView

    override fun getDragLayer(): BaseDragLayer<RecentsSurfaceManager>? = dragLayer

    override fun dispatchGenericMotionEvent(ev: MotionEvent?) =
        surfaceRootView.dispatchGenericMotionEvent(ev)

    override fun dispatchKeyEvent(ev: KeyEvent?) = surfaceRootView.dispatchKeyEvent(ev)

    override fun onRootViewDispatchKeyEvent(event: KeyEvent?): Boolean {
        TestLogging.recordKeyEvent(SEQUENCE_MAIN, "Key event", event)
        val isBackEvent =
            event?.action == KeyEvent.ACTION_UP && event.keyCode == KeyEvent.KEYCODE_BACK
        val isEscEvent =
            event?.action == KeyEvent.ACTION_DOWN &&
                event.keyCode == KeyEvent.KEYCODE_ESCAPE &&
                event.hasNoModifiers()
        return if (!isEscEvent && !isBackEvent) {
            super.onRootViewDispatchKeyEvent(event)
        } else if (isEscEvent) {
            if (isInState(OVERVIEW_SPLIT_SELECT) || isInState(MODAL_TASK)) {
                stateManager.goToState(DEFAULT, true)
                true
            } else if (isInState(DEFAULT)) {
                stateManager.state.onBackInvoked(this@RecentsSurfaceManager)
                true
            } else {
                super.onRootViewDispatchKeyEvent(event)
            }
        } else {
            onBackInvokedCallback.onBackInvoked()
            true
        }
    }

    override fun getActionsView() = actionsView

    override fun addForceInvisibleFlag(flag: Int) {}

    override fun clearForceInvisibleFlag(flag: Int) {}

    override fun setLocusContext(id: LocusId?, bundle: Bundle?) {
        // no op
    }

    override fun isStarted(): Boolean {
        return isShowing() && stateManager.state.isRecentsViewVisible()
    }

    /** Adds a callback for the provided activity event */
    override fun addEventCallback(@BaseActivity.ActivityEvent event: Int, callback: Runnable?) {
        eventCallbacks[event].add(callback)
    }

    /** Removes a previously added callback */
    override fun removeEventCallback(@BaseActivity.ActivityEvent event: Int, callback: Runnable?) {
        eventCallbacks[event].remove(callback)
    }

    override fun returnToHomescreenAfterFreeformShortcut() {
        startHome(animated = true, onHomeAnimationComplete = null)
    }

    override fun isRecentsViewVisible() =
        isShowing() || getStateManager().state!!.isRecentsViewVisible()

    override fun createAtomicAnimationFactory(): AtomicAnimationFactory<RecentsState> =
        RecentsAtomicAnimationFactory(this)

    override fun getDepthController(): DepthController<RecentsState, RecentsSurfaceManager>? =
        depthController
}
