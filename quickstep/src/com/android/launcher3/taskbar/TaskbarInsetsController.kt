/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.launcher3.taskbar

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Insets
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Region
import android.os.Binder
import android.os.IBinder
import android.view.DisplayInfo
import android.view.Gravity
import android.view.InsetsFrameProvider
import android.view.InsetsFrameProvider.SOURCE_DISPLAY
import android.view.InsetsSource.FLAG_ANIMATE_RESIZING
import android.view.InsetsSource.FLAG_INSETS_ROUNDED_CORNER
import android.view.InsetsSource.FLAG_SUPPRESS_SCRIM
import android.view.Surface
import android.view.ViewTreeObserver
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_CONTENT
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_FRAME
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_REGION
import android.view.ViewTreeObserver.InternalInsetsInfo.TOUCHABLE_INSETS_VISIBLE
import android.view.WindowInsets
import android.view.WindowInsets.Type.mandatorySystemGestures
import android.view.WindowInsets.Type.navigationBars
import android.view.WindowInsets.Type.systemGestures
import android.view.WindowInsets.Type.tappableElement
import android.view.WindowManager
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.toRegion
import com.android.app.tracing.traceSection
import com.android.internal.policy.GestureNavigationSettingsObserver
import com.android.launcher3.DeviceProfile
import com.android.launcher3.anim.AlphaUpdateListener
import com.android.launcher3.folder.Folder
import com.android.launcher3.taskbar.TaskbarControllers.LoggableTaskbarController
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.CUEBAR_IN_WINDOW
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.DEFAULT_TOUCH_REGION
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.DRAG_LAYER_INVISIBLE
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.FULLSCREEN_TASKBAR_WINDOW
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.ICONS_INVISIBLE
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.PHONE_MODE
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.SYSTEM_DRAG_IN_PROGRESS
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.SYSTEM_DRAG_TO_TASKBAR_IN_PROGRESS
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.SYSTEM_DRAG_TO_TASKBAR_WITH_FOLDER_IN_PROGRESS
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.SYSTEM_DRAG_TO_TASKBAR_WITH_OVERFLOW_IN_PROGRESS
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.TRANSIENT_IN_OVERVIEW
import com.android.launcher3.taskbar.TaskbarInsetsController.CachedTouchableRegion.Companion.UI_CONTROLLER_UNTOUCHABLE
import com.android.launcher3.testing.shared.ResourceUtils
import com.android.launcher3.util.Executors
import com.android.launcher3.util.RunnableList
import com.android.wm.shell.Flags
import java.io.PrintWriter
import kotlin.jvm.optionals.getOrNull

/** Handles the insets that Taskbar provides to underlying apps and the IME. */
class TaskbarInsetsController(val context: TaskbarActivityContext) : LoggableTaskbarController {

    companion object {
        private const val INDEX_LEFT = 0
        private const val INDEX_RIGHT = 1
        private const val TAG = "TaskbarInsetsController"

        private fun Region.addBoundsToRegion(bounds: Rect?) {
            bounds?.let { op(it, Region.Op.UNION) }
        }
    }

    // The touchableRegion we will set unless some other state takes precedence.
    private val defaultTouchableRegion: Region = Region()
    private val insetsOwner: IBinder = Binder()
    private val deviceProfileChangeListener = { _: DeviceProfile ->
        onTaskbarOrBubblebarWindowHeightOrInsetsChanged()
    }
    private val gestureNavSettingsObserver =
        GestureNavigationSettingsObserver(
            context.mainThreadHandler,
            Executors.UI_HELPER_EXECUTOR.handler,
            context,
            this::onTaskbarOrBubblebarWindowHeightOrInsetsChanged,
        )
    @VisibleForTesting val cachedTouchableRegion = CachedTouchableRegion()

    private var layoutCalled = false
    private val relayoutRunnable = Runnable {
        if (layoutCalled) return@Runnable
        layoutCalled = true
        context.dragLayer.requestLayout()
        context.mainThreadHandler.post { layoutCalled = false }
    }
    private var lastSubscribedList: RunnableList? = null
    private var wasFullscreen = false

    // Initialized in init.
    private lateinit var controllers: TaskbarControllers
    private lateinit var windowLayoutParams: WindowManager.LayoutParams

    fun init(controllers: TaskbarControllers) {
        this.controllers = controllers
        windowLayoutParams = context.windowLayoutParams
        onTaskbarOrBubblebarWindowHeightOrInsetsChanged()

        context.addOnDeviceProfileChangeListener(deviceProfileChangeListener)
        gestureNavSettingsObserver.registerForCallingUser()
    }

    fun onDestroy() {
        context.removeOnDeviceProfileChangeListener(deviceProfileChangeListener)
        gestureNavSettingsObserver.unregister()
    }

    fun onTaskbarOrBubblebarWindowHeightOrInsetsChanged() =
        traceSection("$TAG.onTaskbarOrBubblebarWindowHeightOrInsetsChanged") {
            val taskbarStashController = controllers.taskbarStashController
            val tappableHeight = taskbarStashController.tappableHeightToReportToApps
            // We only report tappableElement height for unstashed, persistent taskbar,
            // which is also when we draw the rounded corners above taskbar on tablets.
            val insetsRoundedCornerFlag =
                if (tappableHeight > 0 && context.drawsTaskbarBackground()) {
                    FLAG_INSETS_ROUNDED_CORNER
                } else {
                    0
                }

            windowLayoutParams.providedInsets =
                if (controllers.sharedState != null) {
                    getProvidedInsets(
                        controllers.sharedState!!.insetsFrameProviders,
                        insetsRoundedCornerFlag,
                    )
                } else {
                    getProvidedInsets(insetsRoundedCornerFlag)
                }

            if (windowLayoutParams.paramsForRotation != null) {
                for (layoutParams in windowLayoutParams.paramsForRotation) {
                    layoutParams.providedInsets = getProvidedInsets(insetsRoundedCornerFlag)
                }
            }

            updateDefaultTouchableRegion()

            val contentHeight = controllers.taskbarStashController.contentHeightToReportToApps

            // Pre-calculate insets for different providers across different rotations for this
            // gravity
            for (rotation in Surface.ROTATION_0..Surface.ROTATION_270) {
                // Add insets for navbar rotated params
                val layoutParams = windowLayoutParams.paramsForRotation[rotation]
                for (provider in layoutParams.providedInsets) {
                    setProviderInsets(
                        provider,
                        contentHeight,
                        tappableHeight,
                        layoutParams.gravity,
                        rotation,
                    )
                }
            }
            // Also set the parent providers (i.e. not in paramsForRotation).
            for (provider in windowLayoutParams.providedInsets) {
                setProviderInsets(
                    provider,
                    contentHeight,
                    tappableHeight,
                    windowLayoutParams.gravity,
                    context.display.rotation,
                )
            }

            val sharedState = controllers.sharedState
            val reportedInsetsChanged =
                (sharedState?.lastTappableHeightReportedToApps != tappableHeight) or
                    (sharedState?.lastContentHeightReportedToApps != contentHeight)
            sharedState?.lastTappableHeightReportedToApps = tappableHeight
            sharedState?.lastContentHeightReportedToApps = contentHeight

            context.notifyUpdateLayoutParams(reportedInsetsChanged)
        }

    public fun updateDefaultTouchableRegion() {
        val bubbleControllers = controllers.bubbleControllers.getOrNull()
        val taskbarStashController = controllers.taskbarStashController
        val taskbarTouchableHeight = taskbarStashController.touchableHeight
        // reset touch bounds
        defaultTouchableRegion.setEmpty()
        // when the shade is expanded, it takes the touches
        if (
            context.isNotificationShadeExpanded &&
                !context.isTaskbarTouchableBehindNotificationShade()
        ) {
            return
        }
        if (bubbleControllers != null) {
            val bubbleBarViewController = bubbleControllers.bubbleBarViewController
            val isBubbleBarVisible =
                if (Flags.fixBubbleInsetsWhenInvisible()) {
                    bubbleBarViewController.isBubbleBarAndContainerVisible
                } else {
                    bubbleControllers.bubbleStashController.isBubbleBarVisible()
                }
            val isAnimatingNewBubble = bubbleBarViewController.isAnimatingNewBubble
            // if bubble bar is visible or animating new bubble, add bar bounds to the touch
            // region
            if (isBubbleBarVisible || isAnimatingNewBubble) {
                defaultTouchableRegion.addBoundsToRegion(bubbleBarViewController.bubbleBarBounds)
                defaultTouchableRegion.addBoundsToRegion(bubbleBarViewController.flyoutBounds)
            }
        }
        if (
            taskbarStashController.isInApp ||
                controllers.uiController.isInOverviewUi ||
                context.showDesktopTaskbarForFreeformDisplay()
        ) {
            // only add the taskbar touch region if not on home, and when taskbar is not shown
            // on home
            val bottom = windowLayoutParams.height
            val top = bottom - taskbarTouchableHeight
            val right = context.deviceProfile.deviceProperties.widthPx
            defaultTouchableRegion.addBoundsToRegion(Rect(/* left= */ 0, top, right, bottom))
        }
    }

    /**
     * This is for when ENABLE_TASKBAR_NO_RECREATION is enabled. We generate one instance of
     * providedInsets and use it across the entire lifecycle of TaskbarManager. The only thing we
     * need to reset is nav bar flags based on insetsRoundedCornerFlag.
     */
    private fun getProvidedInsets(
        providedInsets: Array<InsetsFrameProvider>,
        insetsRoundedCornerFlag: Int,
    ): Array<InsetsFrameProvider> {
        val navBarsFlag =
            (if (context.isGestureNav || !context.isPrimaryDisplay) FLAG_SUPPRESS_SCRIM else 0) or
                insetsRoundedCornerFlag
        for (provider in providedInsets) {
            if (provider.type == navigationBars()) {
                provider.setFlags(navBarsFlag, FLAG_SUPPRESS_SCRIM or FLAG_INSETS_ROUNDED_CORNER)
            }
        }
        return providedInsets
    }

    /**
     * The inset types and number of insets provided have to match for both gesture nav and button
     * nav. The values and the order of the elements in array are allowed to differ. Reason being WM
     * does not allow types and number of insets changing for a given window once it is added into
     * the hierarchy for performance reasons.
     */
    private fun getProvidedInsets(insetsRoundedCornerFlag: Int): Array<InsetsFrameProvider> {
        val navBarsFlag =
            (if (context.isGestureNav || !context.isPrimaryDisplay)
                FLAG_SUPPRESS_SCRIM or FLAG_ANIMATE_RESIZING
            else 0) or insetsRoundedCornerFlag
        return arrayOf(
            InsetsFrameProvider(insetsOwner, 0, navigationBars())
                .setFlags(
                    navBarsFlag,
                    FLAG_SUPPRESS_SCRIM or FLAG_ANIMATE_RESIZING or FLAG_INSETS_ROUNDED_CORNER,
                ),
            InsetsFrameProvider(insetsOwner, 0, tappableElement()),
            InsetsFrameProvider(insetsOwner, 0, mandatorySystemGestures()),
            InsetsFrameProvider(insetsOwner, INDEX_LEFT, systemGestures())
                .setSource(SOURCE_DISPLAY),
            InsetsFrameProvider(insetsOwner, INDEX_RIGHT, systemGestures())
                .setSource(SOURCE_DISPLAY),
        )
    }

    private fun setProviderInsets(
        provider: InsetsFrameProvider,
        contentHeight: Int,
        tappableHeight: Int,
        gravity: Int,
        endRotation: Int,
    ) {
        val res = context.resources
        if (provider.type == navigationBars()) {
            provider.insetsSize = getInsetsForGravityWithCutout(contentHeight, gravity, endRotation)
        } else if (provider.type == mandatorySystemGestures()) {
            if (context.isThreeButtonNav) {
                provider.insetsSize =
                    getInsetsForGravityWithCutout(contentHeight, gravity, endRotation)
            } else {
                val gestureHeight =
                    ResourceUtils.getNavbarSize(
                        ResourceUtils.NAVBAR_BOTTOM_GESTURE_SIZE,
                        context.resources,
                    )
                val isPinnedTaskbar =
                    context.deviceProfile.deviceProperties.taskbarConfiguration.isTaskbarPresent &&
                        !context.shouldAllowTaskbarToAutoStash()
                val mandatoryGestureHeight = if (isPinnedTaskbar) contentHeight else gestureHeight
                provider.insetsSize =
                    getInsetsForGravityWithCutout(mandatoryGestureHeight, gravity, endRotation)
            }
        } else if (provider.type == tappableElement()) {
            provider.insetsSize = getInsetsForGravity(tappableHeight, gravity)
        } else if (provider.type == systemGestures() && provider.index == INDEX_LEFT) {
            val leftIndexInset =
                if (context.isThreeButtonNav) 0
                else gestureNavSettingsObserver.getLeftSensitivityForCallingUser(res)
            provider.insetsSize = Insets.of(leftIndexInset, 0, 0, 0)
        } else if (provider.type == systemGestures() && provider.index == INDEX_RIGHT) {
            val rightIndexInset =
                if (context.isThreeButtonNav) 0
                else gestureNavSettingsObserver.getRightSensitivityForCallingUser(res)
            provider.insetsSize = Insets.of(0, 0, rightIndexInset, 0)
        }
    }

    /**
     * Calculate the [Insets] for taskbar after a rotation, specifically for any potential cutouts
     * in the screen that can come from the camera.
     */
    private fun getInsetsForGravityWithCutout(inset: Int, gravity: Int, rot: Int): Insets {
        val display = context.display
        // If there is no cutout, fall back to the original method of calculating insets
        val cutout = display.cutout ?: return getInsetsForGravity(inset, gravity)
        val rotation = display.rotation
        val info = DisplayInfo()
        display.getDisplayInfo(info)
        val rotatedCutout = cutout.getRotated(info.logicalWidth, info.logicalHeight, rotation, rot)

        if ((gravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            return Insets.of(0, 0, 0, maxOf(inset, rotatedCutout.safeInsetBottom))
        }

        // TODO(b/230394142): seascape
        val isSeascape = (gravity and Gravity.START) == Gravity.START
        val leftInset = if (isSeascape) maxOf(inset, rotatedCutout.safeInsetLeft) else 0
        val rightInset = if (isSeascape) 0 else maxOf(inset, rotatedCutout.safeInsetRight)
        return Insets.of(leftInset, 0, rightInset, 0)
    }

    /**
     * @return [Insets] where the [inset] is either used as a bottom inset or right/left inset if
     *   using 3 button nav
     */
    private fun getInsetsForGravity(inset: Int, gravity: Int): Insets {
        if ((gravity and Gravity.BOTTOM) == Gravity.BOTTOM) {
            // Taskbar or portrait phone mode
            return Insets.of(0, 0, 0, inset)
        }

        // TODO(b/230394142): seascape
        val isSeascape = (gravity and Gravity.START) == Gravity.START
        val leftInset = if (isSeascape) inset else 0
        val rightInset = if (isSeascape) 0 else inset
        return Insets.of(leftInset, 0, rightInset, 0)
    }

    /**
     * Returns true if any animation is running that should freeze insets. Note: If you add a new
     * animation here, ensure it exposes a [RunnableList] that executes when the animation finishes,
     * and subscribe [relayoutRunnable] to it (guarding with [lastSubscribedList] to avoid duplicate
     * registrations).
     */
    private fun isAnimationRunning(): Boolean {
        val activeList =
            controllers.taskbarStashController.runningAnimator?.endRunnableList
                ?: controllers.taskbarOverlayController.runningAnimator?.endRunnableList
                ?: controllers.uiController.stateTransitionEndList

        if (activeList != null) {
            if (activeList != lastSubscribedList) {
                lastSubscribedList = activeList
                activeList.add(relayoutRunnable)
            }
            return true
        }

        if (lastSubscribedList != null) {
            lastSubscribedList = null
            relayoutRunnable.run()
        }
        return false
    }

    /**
     * Called to update the touchable insets.
     *
     * @see ViewTreeObserver.InternalInsetsInfo.setTouchableInsets
     */
    fun updateInsetsTouchability(insetsInfo: ViewTreeObserver.InternalInsetsInfo) {
        val isImeVisible = controllers.navbarButtonsViewController.isImeVisible
        val isFullscreen = context.isTaskbarWindowFullscreen
        val fullscreenChanged = isFullscreen != wasFullscreen
        wasFullscreen = isFullscreen

        // Bypass freezing if the window is fullscreen, the notification shade is expanded, the IME
        // is visible, or the user is in 3-button navigation. These are static touchable states that
        // do not change frame-by-frame during animations. Applying them immediately avoids touch
        // blockage/leakage issues.
        // Also bypass freezing if the fullscreen state just changed, to ensure we don't freeze
        // to a stale fullscreen/non-fullscreen cached region.
        if (
            !fullscreenChanged &&
                isAnimationRunning() &&
                !isFullscreen &&
                !context.isNotificationShadeExpanded &&
                !isImeVisible &&
                !context.isThreeButtonNav()
        ) {
            // Freeze the touchable region and insets during animations to prevent WMS from
            // recomputing touchable regions on every frame, avoiding unnecessary IPC churn.
            insetsInfo.setTouchableInsets(cachedTouchableRegion.lastSetTouchableInsets)
            insetsInfo.touchableRegion.set(cachedTouchableRegion.lastSetTouchableRegion)
            return
        }
        /** Whether bubble bar bounds should be included in the touchable region. */
        fun includeBubbleBarBounds(): Boolean {
            if (isImeVisible) return false
            val bubbleControllers = controllers.bubbleControllers.getOrNull() ?: return false
            val bubbleBarViewController = bubbleControllers.bubbleBarViewController
            if (bubbleBarViewController.isAnimatingNewBubble) return true
            val bubbleBarVisible =
                if (Flags.fixBubbleInsetsWhenInvisible()) {
                    bubbleBarViewController.isBubbleBarAndContainerVisible
                } else {
                    bubbleControllers.bubbleStashController.isBubbleBarVisible()
                }
            val dragging = bubbleControllers.dragToBubbleController.isDragInProgress
            return bubbleBarVisible && !dragging
        }

        insetsInfo.touchableRegion.setEmpty()
        val touchableInsets: Int

        // Prevents the taskbar from taking touches and conflicting with setup wizard
        if (
            context.isPhoneButtonNavMode &&
                context.isUserSetupComplete &&
                (!isImeVisible || !controllers.navbarButtonsViewController.isImeRenderingNavButtons)
        ) {
            if (controllers.cueBarController.isVisible) {
                // Let touches pass through us.
                touchableInsets = TOUCHABLE_INSETS_REGION
                cachedTouchableRegion.lastSetTouchableReason = CUEBAR_IN_WINDOW
            } else {
                touchableInsets = TOUCHABLE_INSETS_FRAME
                cachedTouchableRegion.lastSetTouchableReason = PHONE_MODE
            }
        } else if (context.dragLayer.alpha < AlphaUpdateListener.ALPHA_CUTOFF_THRESHOLD) {
            // Let touches pass through us.
            touchableInsets = TOUCHABLE_INSETS_REGION
            cachedTouchableRegion.lastSetTouchableReason = DRAG_LAYER_INVISIBLE
        } else if (!controllers.uiController.isTaskbarTouchable) {
            // Let touches pass through us.
            touchableInsets = TOUCHABLE_INSETS_REGION
            cachedTouchableRegion.lastSetTouchableReason = UI_CONTROLLER_UNTOUCHABLE
        } else if (controllers.taskbarOverlayController.isAnySystemDragInProgress) {
            if (!controllers.taskbarOverlayController.taskbarIsViableTargetForSystemDrag()) {
                // Let touches pass through us.
                touchableInsets = TOUCHABLE_INSETS_REGION
                cachedTouchableRegion.lastSetTouchableReason = SYSTEM_DRAG_IN_PROGRESS
            } else if (
                controllers.taskbarViewController.overflownAppsContainerController.isOpen()
            ) {
                // If overflow is shown, let taskbar (expected to be fullscreen) handle all touches
                // until overflow bubble gets closed.
                touchableInsets = TOUCHABLE_INSETS_FRAME
                context.dragLayer.getBoundsInWindow(
                    cachedTouchableRegion.lastSetTouchableBounds,
                    false,
                )
                cachedTouchableRegion.lastSetTouchableReason =
                    SYSTEM_DRAG_TO_TASKBAR_WITH_OVERFLOW_IN_PROGRESS
            } else if (Folder.getOpen(context) != null) {
                // If a folder is open, let taskbar (expected to be fullscreen) handle all touches
                // until overflow bubble gets closed.
                touchableInsets = TOUCHABLE_INSETS_FRAME
                context.dragLayer.getBoundsInWindow(
                    cachedTouchableRegion.lastSetTouchableBounds,
                    false,
                )
                cachedTouchableRegion.lastSetTouchableReason =
                    SYSTEM_DRAG_TO_TASKBAR_WITH_FOLDER_IN_PROGRESS
            } else {
                // Allow drag to enter taskbar.
                touchableInsets = TOUCHABLE_INSETS_REGION
                insetsInfo.touchableRegion.set(defaultTouchableRegion)
                cachedTouchableRegion.lastSetTouchableBounds.set(defaultTouchableRegion.bounds)
                cachedTouchableRegion.lastSetTouchableReason = SYSTEM_DRAG_TO_TASKBAR_IN_PROGRESS
            }
        } else if (context.isTaskbarWindowFullscreen) {
            touchableInsets = handleFullscreenTaskbarTouchability(insetsInfo)
        } else if (
            controllers.taskbarViewController.areIconsVisible() ||
                context.isNavBarKidsModeActive ||
                includeBubbleBarBounds()
        ) {
            // Taskbar has some touchable elements, take over the full taskbar area
            if (controllers.uiController.isInOverviewUi && context.isTransientTaskbar) {
                val region =
                    controllers.taskbarActivityContext.dragLayer.lastDrawnTransientRect.toRegion()
                val bubbleBarBounds =
                    controllers.bubbleControllers.getOrNull()?.let { bubbleControllers ->
                        if (!bubbleControllers.bubbleStashController.isBubblesShowingOnOverview) {
                            return@let null
                        }
                        if (!bubbleControllers.bubbleBarViewController.isBubbleBarVisible) {
                            return@let null
                        }
                        bubbleControllers.bubbleBarViewController.bubbleBarBounds
                    }

                // Include the bounds of the bubble bar in the touchable region if they exist.
                if (bubbleBarBounds != null) {
                    region.addBoundsToRegion(bubbleBarBounds)
                }
                insetsInfo.touchableRegion.set(region)
                cachedTouchableRegion.lastSetTouchableReason = TRANSIENT_IN_OVERVIEW
                cachedTouchableRegion.lastSetTouchableBounds.set(region.bounds)
            } else {
                insetsInfo.touchableRegion.set(defaultTouchableRegion)
                cachedTouchableRegion.lastSetTouchableReason = DEFAULT_TOUCH_REGION
                cachedTouchableRegion.lastSetTouchableBounds.set(defaultTouchableRegion.bounds)
            }
            touchableInsets = TOUCHABLE_INSETS_REGION
        } else {
            touchableInsets = TOUCHABLE_INSETS_REGION
            cachedTouchableRegion.lastSetTouchableReason = ICONS_INVISIBLE
        }
        controllers.navbarButtonsViewController.addVisibleButtonsRegion(
            context.dragLayer,
            insetsInfo.touchableRegion,
        )

        // NOTE: Freezing insets during animations (see early return in updateInsetsTouchability,
        // which bypasses freezing for fullscreen, shade expanded, or IME visible states)
        // prevents redundant setInsets WMS binder calls on every frame.
        insetsInfo.setTouchableInsets(touchableInsets)
        cachedTouchableRegion.lastSetTouchableInsets = touchableInsets
        cachedTouchableRegion.lastSetTouchableBounds.set(insetsInfo.touchableRegion.bounds)
        cachedTouchableRegion.lastSetTouchableRegion.set(insetsInfo.touchableRegion)
    }

    private fun handleFullscreenTaskbarTouchability(
        insetsInfo: ViewTreeObserver.InternalInsetsInfo
    ): Int {
        cachedTouchableRegion.lastSetTouchableReason = FULLSCREEN_TASKBAR_WINDOW
        if (context.shouldExcludeStatusBarFromFullscreenTouchableRegion()) {
            // Intercept the entire screen except the status bar so that status bar taps can be
            // received by SystemUI.
            insetsInfo.touchableRegion.set(
                0,
                context.deviceProfile.deviceProperties.insets.top,
                context.deviceProfile.deviceProperties.widthPx,
                context.deviceProfile.deviceProperties.heightPx,
            )
            cachedTouchableRegion.lastSetTouchableBounds.set(insetsInfo.touchableRegion.bounds)
            return TOUCHABLE_INSETS_REGION
        } else {
            // Intercept entire window (needed for drag gestures to capture all touches).
            context.dragLayer.getBoundsInWindow(cachedTouchableRegion.lastSetTouchableBounds, false)
            return TOUCHABLE_INSETS_FRAME
        }
    }

    /** Draws the last set touchableRegion as a red rectangle onto the given Canvas. */
    fun drawDebugTouchableRegionBounds(canvas: Canvas) {
        val paint = Paint()
        paint.color = Color.RED
        paint.style = Paint.Style.STROKE
        canvas.drawRect(cachedTouchableRegion.lastSetTouchableBounds, paint)
    }

    override fun dumpLogs(prefix: String, pw: PrintWriter) {
        pw.println("${prefix}TaskbarInsetsController:")
        pw.println("$prefix\twindowHeight=${windowLayoutParams.height}")
        for (provider in windowLayoutParams.providedInsets) {
            pw.print(
                "$prefix\tprovidedInsets: (type=" +
                    WindowInsets.Type.toString(provider.type) +
                    " insetsSize=" +
                    provider.insetsSize
            )
            if (provider.insetsSizeOverrides != null) {
                pw.print(" insetsSizeOverrides={")
                for ((i, overrideSize) in provider.insetsSizeOverrides.withIndex()) {
                    if (i > 0) pw.print(", ")
                    pw.print(overrideSize)
                }
                pw.print("})")
            }
            pw.println()
        }
        pw.println("$prefix\tcachedTouchableRegion=$cachedTouchableRegion")
    }

    class CachedTouchableRegion {

        companion object {
            const val PHONE_MODE =
                "Phone button nav mode: Fullscreen touchable, IME not affecting nav buttons"
            const val DRAG_LAYER_INVISIBLE = "Taskbar is invisible"
            const val UI_CONTROLLER_UNTOUCHABLE = "Taskbar is not touchable"
            const val SYSTEM_DRAG_IN_PROGRESS = "System drag is in progress"
            const val SYSTEM_DRAG_TO_TASKBAR_IN_PROGRESS =
                "System drag handleble by taskbar in progress"
            const val SYSTEM_DRAG_TO_TASKBAR_WITH_FOLDER_IN_PROGRESS =
                "System drag handleble by taskbar in progress, folder open"
            const val SYSTEM_DRAG_TO_TASKBAR_WITH_OVERFLOW_IN_PROGRESS =
                "System drag handleble by taskbar in progress, overflow open"
            const val FULLSCREEN_TASKBAR_WINDOW = "Taskbar is fullscreen"
            const val TRANSIENT_IN_OVERVIEW = "Transient Taskbar is in Overview"
            const val DEFAULT_TOUCH_REGION = "Using default touchable region"
            const val CUEBAR_IN_WINDOW = "CueBar in window"
            const val ICONS_INVISIBLE =
                "Icons are not visible, but other components such as 3 buttons might be"
        }

        val lastSetTouchableRegion = Region()
        val lastSetTouchableBounds = Rect()
        var lastSetTouchableReason = ""
        var lastSetTouchableInsets = TOUCHABLE_INSETS_REGION

        override fun toString(): String {
            return "{lastSetTouchableBounds=$lastSetTouchableBounds" +
                ", lastSetTouchableReason=\"$lastSetTouchableReason\"" +
                ", lastSetTouchableInsets=${touchableInsetsToString()}" +
                ", lastSetTouchableRegion=$lastSetTouchableRegion}"
        }

        private fun touchableInsetsToString(): String {
            return when (lastSetTouchableInsets) {
                TOUCHABLE_INSETS_FRAME -> "TOUCHABLE_INSETS_FRAME"
                TOUCHABLE_INSETS_CONTENT -> "TOUCHABLE_INSETS_CONTENT"
                TOUCHABLE_INSETS_VISIBLE -> "TOUCHABLE_INSETS_VISIBLE"
                TOUCHABLE_INSETS_REGION -> "TOUCHABLE_INSETS_REGION"
                else -> "Unknown"
            }
        }
    }
}

private class AnimatorRunnableListListener : AnimatorListenerAdapter() {
    val runnableList = RunnableList()

    override fun onAnimationEnd(animation: Animator) {
        runnableList.executeAllAndDestroy()
    }
}

private val Animator.endRunnableList: RunnableList
    get() {
        val existing = listeners?.filterIsInstance<AnimatorRunnableListListener>()?.firstOrNull()
        if (existing != null) {
            return existing.runnableList
        }
        val listener = AnimatorRunnableListListener()
        addListener(listener)
        return listener.runnableList
    }
