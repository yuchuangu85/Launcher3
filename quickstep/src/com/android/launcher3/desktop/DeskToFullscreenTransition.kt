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

package com.android.launcher3.desktop

import android.app.WindowConfiguration.ACTIVITY_TYPE_HOME
import android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD
import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.content.Context
import android.graphics.Point
import android.graphics.Rect
import android.os.Handler
import android.os.IBinder
import android.util.Log
import android.view.SurfaceControl
import android.view.WindowManager.TRANSIT_CLOSE
import android.view.WindowManager.TRANSIT_OPEN
import android.view.WindowManager.TRANSIT_TO_BACK
import android.view.WindowManager.TRANSIT_TO_FRONT
import android.window.IRemoteTransitionFinishedCallback
import android.window.RemoteTransitionStub
import android.window.TransitionInfo
import com.android.internal.jank.Cuj
import com.android.internal.jank.InteractionJankMonitor
import com.android.launcher3.display.DisplayController
import com.android.quickstep.util.DesksUtils
import com.android.wm.shell.shared.animation.SlideInFromDeskToFullscreenAnimator
import com.android.wm.shell.shared.animation.SlideInFromDeskToFullscreenAnimator.DeskToFullscreenBoundsChange
import com.android.wm.shell.shared.animation.SlideInFromDeskToFullscreenAnimator.SlideInConfig
import com.android.wm.shell.shared.animation.start
import java.util.concurrent.Executor
import java.util.function.Supplier

/**
 * A [android.window.RemoteTransition] that animates a fullscreen task that replaces a desk.
 *
 * The incoming fullscreen task slides in from the left side while the outgoing desk slides out to
 * the right side.
 */
class DeskToFullscreenTransition
@JvmOverloads
constructor(
    private val context: Context,
    private val animHandler: Handler,
    private val displayController: DisplayController,
    private val onEndCallback: Runnable?,
    private val mainExecutor: Executor,
    private val interactionJankMonitor: InteractionJankMonitor =
        InteractionJankMonitor.getInstance(),
    private val transactionSupplier: Supplier<SurfaceControl.Transaction> = Supplier {
        SurfaceControl.Transaction()
    },
) : RemoteTransitionStub() {

    override fun startAnimation(
        token: IBinder,
        info: TransitionInfo,
        transaction: SurfaceControl.Transaction,
        finishCallback: IRemoteTransitionFinishedCallback,
    ) =
        mainExecutor.execute {
            val changes =
                getDeskToFullscreenChanges(info)
                    ?: run {
                        logW("startAnimation aborted token=$token: transition changes are null.")
                        transaction.apply()
                        finishCallback.onTransitionFinished(/* wct= */ null, /* sct= */ null)
                        return@execute
                    }

            val config = createSlideInConfig(changes, displayController.info.currentSize)
            logV("startAnimation: preparing animators with a config=$config")

            applyStartTransaction(transaction, config)

            interactionJankMonitor.begin(
                changes.fullscreenChange.leash,
                context,
                animHandler,
                Cuj.CUJ_DESKTOP_MODE_DESK_TO_FULLSCREEN_SLIDE,
            )

            val onAnimEnd: () -> Unit = {
                logD("startAnimation: all animators have finished.")
                finishTransition(finishCallback, config)
                onEndCallback?.run()
            }

            val animator =
                SlideInFromDeskToFullscreenAnimator.createAnimator(
                    config,
                    transactionSupplier::get,
                    onAnimEnd,
                    ::logD,
                )

            animator.start(interactionJankMonitor)
        }

    private fun applyStartTransaction(
        transaction: SurfaceControl.Transaction,
        config: SlideInConfig,
    ) =
        transaction.apply {
            setPosition(
                config.changes.fullscreenChange.leash,
                config.fullscreenStartBounds.left.toFloat(),
                0f,
            )
            setAlpha(config.changes.fullscreenChange.leash, 0f)
            config.changes.deskChange?.let { deskChange ->
                setPosition(deskChange.leash, config.deskStartBounds.left.toFloat(), 0f)
                setAlpha(deskChange.leash, 1f)
            }
            config.changes.deskTasks.forEach { c -> setAlpha(c.leash, 1f) }
            apply()
        }

    private fun finishTransition(
        finishCallback: IRemoteTransitionFinishedCallback,
        config: SlideInConfig,
    ) {
        val finishT =
            transactionSupplier.get().apply {
                setPosition(
                    config.changes.fullscreenChange.leash,
                    config.fullscreenEndBounds.left.toFloat(),
                    0f,
                )
                setAlpha(config.changes.fullscreenChange.leash, 1f)
                config.changes.deskChange?.let { deskChange ->
                    setPosition(deskChange.leash, config.deskEndBounds.left.toFloat(), 0f)
                    setAlpha(deskChange.leash, 1f)
                }
            }

        logD("startAnimation: calling finishCallback.onTransitionFinished")
        finishCallback.onTransitionFinished(/* wct= */ null, /* sct= */ finishT)
    }

    companion object {
        private const val TAG = "DeskToFullscreenTransition"
        private const val DEBUG = true

        /**
         * Checks whether provided [TransitionInfo] should be animated as desk-to-fullscreen
         * transition considering whether a display is desktop-first.
         */
        @JvmStatic
        fun isDeskToFullscreenTransition(
            info: TransitionInfo,
            displayController: DisplayController,
        ): Boolean {
            val changes = getDeskToFullscreenChanges(info) ?: return false
            val displayId = requireNotNull(changes.fullscreenChange.taskInfo).displayId
            val isDesktopFirst =
                displayController.getInfoForDisplay(displayId)?.isInDesktopFirstMode ?: false
            return changes.deskChange != null || (isDesktopFirst && info.hasClosingHomeChange())
        }

        private fun TransitionInfo.hasClosingHomeChange(): Boolean =
            changes.any { change ->
                change.taskInfo.let { it != null && it.activityType == ACTIVITY_TYPE_HOME } &&
                    (change.mode == TRANSIT_TO_BACK || change.mode == TRANSIT_CLOSE)
            }

        /**
         * Resolves [DeskToFullscreenBoundsChange] for the [SlideInFromDeskToFullscreenAnimator].
         *
         * It checks [TransitionInfo] changes and searches for opening type fullscreen change and a
         * closing type desk change.
         */
        @JvmStatic
        fun getDeskToFullscreenChanges(info: TransitionInfo): DeskToFullscreenBoundsChange? {
            val fullscreenChange =
                info.changes.firstOrNull {
                    val taskInfo = it.taskInfo
                    taskInfo != null &&
                        taskInfo.windowingMode == WINDOWING_MODE_FULLSCREEN &&
                        taskInfo.activityType == ACTIVITY_TYPE_STANDARD &&
                        (it.mode == TRANSIT_OPEN || it.mode == TRANSIT_TO_FRONT) &&
                        !DesksUtils.isDesktopWallpaperTask(taskInfo)
                } ?: return null

            val parentIds = info.changes.mapNotNull { it.taskInfo?.parentTaskId }.toSet()
            val deskChange =
                info.changes.firstOrNull { c ->
                    c.taskInfo?.let { it.taskId in parentIds && it.isFreeform } ?: false
                }
            val deskId = deskChange?.taskInfo?.taskId ?: -1
            val deskTasks = info.changes.filter { c -> c.taskInfo?.parentTaskId == deskId }

            return DeskToFullscreenBoundsChange(fullscreenChange, deskChange, deskTasks)
        }

        private fun createSlideInConfig(
            changes: DeskToFullscreenBoundsChange,
            displaySize: Point,
        ): SlideInConfig {
            val widthPx = displaySize.x
            val heightPx = displaySize.y
            val displayBounds = Rect(0, 0, widthPx, heightPx)

            val fullscreenStartBounds = Rect(displayBounds).apply { offset(-widthPx, 0) }
            val fullscreenEndBounds = Rect(displayBounds)

            val deskStartBounds = Rect(displayBounds)
            val deskEndBounds = Rect(displayBounds).apply { offset(widthPx, 0) }

            return SlideInConfig(
                changes,
                fullscreenStartBounds,
                fullscreenEndBounds,
                deskStartBounds,
                deskEndBounds,
            )
        }

        private fun logW(message: String) {
            Log.w(TAG, message)
        }

        private fun logD(message: String) {
            if (!DEBUG) return
            Log.d(TAG, message)
        }

        private fun logV(message: String) {
            if (!DEBUG) return
            Log.v(TAG, message)
        }
    }
}
