/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.desktop

import android.animation.Animator
import android.app.WindowConfiguration.ACTIVITY_TYPE_HOME
import android.content.Context
import android.graphics.PointF
import android.os.IBinder
import android.util.Log
import android.view.SurfaceControl
import android.view.SurfaceControl.Transaction
import android.view.WindowManager.TRANSIT_OPEN
import android.view.WindowManager.TRANSIT_TO_FRONT
import android.window.IRemoteTransitionFinishedCallback
import android.window.RemoteTransitionStub
import android.window.TransitionInfo
import androidx.annotation.VisibleForTesting
import androidx.core.util.Supplier
import com.android.app.animation.Interpolators
import com.android.internal.jank.Cuj
import com.android.launcher3.display.DisplayController
import com.android.launcher3.taskbar.TaskbarIconPositionLocator
import com.android.quickstep.RemoteRunnable
import com.android.window.flags.Flags
import com.android.wm.shell.shared.animation.WindowAnimator
import java.time.Duration
import java.util.concurrent.Executor

/**
 * [android.window.RemoteTransition] for Desktop app launches.
 *
 * This transition supports minimize-changes, i.e. in a launch-transition, if a window is moved back
 * ([android.view.WindowManager.TRANSIT_TO_BACK]) this transition will apply a minimize animation to
 * that window.
 */
class DesktopAppLaunchTransition
@JvmOverloads
constructor(
    // If context needs to become a property, it has to be application context to avoid memory leak.
    context: Context,
    displayController: DisplayController,
    private val originalLaunchType: AppLaunchType,
    @Cuj.CujType private val cujType: Int,
    private val uiExecutor: Executor,
    transactionSupplier: Supplier<Transaction> = Supplier { Transaction() },
    private val onEndCallback: Runnable? = null,
    private val taskbarIconLocator: TaskbarIconPositionLocator.TaskbarIconLocator?,
) : RemoteTransitionStub() {

    private val animatorHelper: DesktopAppLaunchAnimatorHelper =
        DesktopAppLaunchAnimatorHelper(
            // We need to pass application to avoid leak of activity.
            context.applicationContext,
            displayController,
            cujType,
            transactionSupplier,
        )

    enum class AppLaunchType(
        val boundsAnimationParams: WindowAnimator.BoundsAnimationParams,
        val alphaDuration: Duration?,
    ) {
        LAUNCH(launchBoundsAnimationDef, alphaDuration = Duration.ofMillis(200)),
        UNMINIMIZE(unminimizeBoundsAnimationDef, alphaDuration = Duration.ofMillis(100L)),
        FULL_OPACITY_LAUNCH(fullOpacityLaunchBoundsAnimationDef, alphaDuration = null),
        FULL_OPACITY_UNMINIMIZE(fullOpacityUnminimizeBoundsAnimationDef, alphaDuration = null),
    }

    override fun startAnimation(
        token: IBinder,
        info: TransitionInfo,
        transaction: Transaction,
        transitionFinishedCallback: IRemoteTransitionFinishedCallback,
    ) {
        Log.v(TAG, "startAnimation: originalLaunchType=$originalLaunchType, cujType=$cujType")
        val safeTransitionFinishedCallback = RemoteRunnable {
            onEndCallback?.run()
            transitionFinishedCallback.onTransitionFinished(/* wct= */ null, /* sct= */ null)
        }
        uiExecutor.execute {
            val launchChange = getDesktopLaunchChange(info)
            val taskInfo = launchChange?.taskInfo
            launchChange?.let { change ->
                transaction.reparent(change.leash, getRootLeash(info, change))
                transaction.setAlpha(change.leash, 0f)
            }
            info.changes.forEach { change ->
                val isHome = change.taskInfo?.activityType == ACTIVITY_TYPE_HOME
                if (isHome) {
                    transaction.setLayer(change.leash, -1)
                }
            }
            transaction.apply()
            if (
                taskbarIconLocator == null ||
                    taskInfo == null ||
                    !Flags.newAppWindowAnimationsFullOpacity()
            ) {
                runAnimators(info, safeTransitionFinishedCallback, launchIconPos = null)
            } else {
                taskbarIconLocator.getIconBoundsIfTaskMinimized(
                    taskInfo.displayId,
                    taskInfo.taskId,
                    uiExecutor,
                    TaskbarIconPositionLocator.TaskbarIconPositionCallback { iconBounds ->
                        val topCenterPoint = iconBounds?.let {
                            PointF(it.exactCenterX(), it.top.toFloat())
                        }
                        runAnimators(info, safeTransitionFinishedCallback, topCenterPoint)
                    },
                )
            }
        }
    }

    private fun runAnimators(
        info: TransitionInfo,
        finishedCallback: RemoteRunnable,
        launchIconPos: PointF?,
    ) {
        val animators = mutableListOf<Animator>()
        val animatorFinishedCallback: (Animator) -> Unit = { animator ->
            animators -= animator
            if (animators.isEmpty()) {
                // Releases temporary-for-animation surfaces referenced by us to
                // potentially free up memory.
                info.releaseAnimSurfaces()
                RemoteRunnable.executeSafely(finishedCallback)
            }
        }
        animators +=
            animatorHelper.createAnimators(
                info,
                animatorFinishedCallback,
                getLaunchType(launchIconPos),
                launchIconPos,
            )
        if (animators.isEmpty()) {
            RemoteRunnable.executeSafely(finishedCallback)
            return
        }
        animators.forEach { it.start() }
    }

    private fun getLaunchType(launchIconPos: PointF?): AppLaunchType {
        if (!Flags.newAppWindowAnimationsFullOpacity()) {
            return originalLaunchType
        }
        return if (launchIconPos != null) {
            AppLaunchType.FULL_OPACITY_UNMINIMIZE
        } else {
            AppLaunchType.FULL_OPACITY_LAUNCH
        }
    }

    companion object {
        const val TAG = "DesktopAppLaunchTransition"

        @VisibleForTesting
        fun getRootLeash(info: TransitionInfo, change: TransitionInfo.Change): SurfaceControl {
            return if (Flags.inactiveDesktopReparentTransitionFix()) {
                info
                    .findRootIndex(change.endDisplayId)
                    .takeIf { it >= 0 }
                    ?.let { info.getRoot(it).leash } ?: info.getRoot(0).leash
            } else {
                info.getRoot(0).leash
            }
        }

        fun getDesktopLaunchChange(info: TransitionInfo): TransitionInfo.Change? =
            info.changes.firstOrNull { change ->
                change.mode in LAUNCH_CHANGE_MODES && change.taskInfo?.isFreeform == true
            }

        /** Change modes that represent a task becoming visible / launching in Desktop mode. */
        val LAUNCH_CHANGE_MODES = intArrayOf(TRANSIT_OPEN, TRANSIT_TO_FRONT)

        private val launchBoundsAnimationDef =
            WindowAnimator.BoundsAnimationParams(
                durationMs = 600,
                targetOffsetYDp = 36f,
                targetScale = 0.95f,
                interpolator = Interpolators.STANDARD_DECELERATE,
            )

        private val unminimizeBoundsAnimationDef =
            WindowAnimator.BoundsAnimationParams(
                durationMs = 300,
                targetOffsetYDp = 12f,
                targetScale = 0.97f,
                interpolator = Interpolators.STANDARD_DECELERATE,
            )

        private val fullOpacityUnminimizeBoundsAnimationDef =
            WindowAnimator.BoundsAnimationParams(
                durationMs = 300,
                targetOffsetYDp = -10f,
                targetScale = 0.2f,
                interpolator = Interpolators.EMPHASIZED_DECELERATE,
            )

        private val fullOpacityLaunchBoundsAnimationDef =
            WindowAnimator.BoundsAnimationParams(
                durationMs = 100,
                targetScale = 0.75f,
                interpolator = Interpolators.EMPHASIZED_DECELERATE,
            )
    }
}
