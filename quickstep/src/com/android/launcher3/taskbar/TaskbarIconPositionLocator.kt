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

package com.android.launcher3.taskbar

import android.graphics.Rect
import android.os.RemoteException
import android.util.Log
import com.android.launcher3.BubbleTextView.RunningAppState
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.quickstep.SystemUiProxy
import com.android.wm.shell.desktopmode.api.ITaskbarIconPositionCallback
import com.android.wm.shell.desktopmode.api.ITaskbarIconPositionLocator
import java.util.concurrent.Executor

/** Provides a utility to locate the positions of Taskbar icons for given tasks. */
class TaskbarIconPositionLocator(
    private val sysuiProxy: SystemUiProxy,
    private val taskbarProvider: TaskbarProvider,
) {

    /** Returns the [TaskbarActivityContext] for a given display. */
    fun interface TaskbarProvider {
        fun getTaskbarForDisplay(displayId: Int): TaskbarActivityContext?
    }

    /** Locates taskbar icons. */
    fun interface TaskbarIconLocator {
        /**
         * Uses the given [callback] to return the taskbar icon bounds for the given task if that
         * task is currently minimized.
         *
         * If the icon isn't found or if the task isn't minimized, [callback] is called with [null]
         * bounds.
         */
        fun getIconBoundsIfTaskMinimized(
            displayId: Int,
            taskId: Int,
            callbackExecutor: Executor,
            callback: TaskbarIconPositionCallback,
        )
    }

    /** Callback returning the position of a taskbar icon. */
    fun interface TaskbarIconPositionCallback {
        /** Provides the position of a taskbar icon, or null if none was found. */
        fun onIconPositionResult(iconBounds: Rect?)
    }

    /**
     * Registers the icon locator through [SystemUiProxy] so SysUI / WM Shell can use this utility.
     */
    fun registerForSysUi() {
        sysuiProxy.setTaskbarIconPositionLocator(createIconPositionLocator())
    }

    /** Unregisters the icon locator through [SystemUiProxy]. */
    fun unregisterForSysUi() {
        sysuiProxy.setTaskbarIconPositionLocator(null)
    }

    private fun createIconPositionLocator() =
        object : ITaskbarIconPositionLocator.Stub() {
            override fun getIconBounds(
                taskIds: IntArray,
                displayIds: IntArray,
                callback: ITaskbarIconPositionCallback,
            ) =
                getTaskbarUiThread().execute {
                    val iconBounds =
                        taskIds.zip(displayIds) { taskId, displayId ->
                            getAppIconBounds(displayId, taskId)
                        }
                    try {
                        callback.onTaskbarIconBoundsResult(iconBounds)
                    } catch (e: RemoteException) {
                        Log.e(TAG, "Couldn't call onTaskbarIconPositionResult()", e)
                    }
                }
        }

    private fun getAppIconBounds(displayId: Int, taskId: Int): Rect? =
        taskbarProvider.getTaskbarForDisplay(displayId)?.let { activityContext ->
            getAppIconBounds(activityContext, taskId)
        }

    companion object {
        private const val TAG = "TaskbarIconPositionLocator"

        /**
         * Returns the icon position of the task with the given [taskId] on the taskbar represented
         * by [taskbarActivityContext].
         */
        fun getAppIconBounds(taskbarActivityContext: TaskbarActivityContext, taskId: Int): Rect? =
            taskbarActivityContext.controllers.taskbarViewController.getAppIconBounds(taskId)

        /** Returns a [TaskbarIconLocator] using the given [TaskbarProvider]. */
        @JvmStatic
        fun createTaskbarIconLocator(taskbarProvider: TaskbarProvider?) =
            TaskbarIconLocator { displayId, taskId, callbackExecutor, callback ->
                getTaskbarUiThread().execute {
                    val result =
                        taskbarProvider?.let {
                            getTaskbarIconBoundsIfTaskMinimized(
                                it,
                                displayId = displayId,
                                taskId = taskId,
                            )
                        }
                    callbackExecutor.execute { callback.onIconPositionResult(result) }
                }
            }

        private fun getTaskbarIconBoundsIfTaskMinimized(
            taskbarProvider: TaskbarProvider,
            displayId: Int,
            taskId: Int,
        ): Rect? {
            val taskbarActivityContext =
                taskbarProvider.getTaskbarForDisplay(displayId) ?: return null
            val runningState =
                taskbarActivityContext.controllers.taskbarRecentAppsController.getRunningAppState(
                    taskId
                )
            if (runningState != RunningAppState.MINIMIZED) {
                return null
            }
            return getAppIconBounds(taskbarActivityContext, taskId)
        }
    }
}
