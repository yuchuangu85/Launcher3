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
package com.android.launcher3.statehandlers

import android.content.Context
import android.util.Log
import android.util.SparseArray
import android.util.SparseBooleanArray
import androidx.annotation.AnyThread
import androidx.core.util.set
import com.android.launcher3.Flags.enableTaskbarUiThread
import com.android.launcher3.LauncherState
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.util.DaggerSingletonObject
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.Preconditions
import com.android.quickstep.fallback.RecentsState
import com.android.wm.shell.desktopmode.DisplayDeskState
import com.android.wm.shell.desktopmode.IDesktopTaskListener.Stub
import com.android.wm.shell.shared.desktopmode.DesktopModeStatus.useRoundedCorners
import java.io.PrintWriter
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject

/**
 * Controls the visibility of the workspace and the resumed / paused state when desktop mode is
 * enabled.
 */
@LauncherAppSingleton
open class DesktopVisibilityController
@Inject
constructor(
    @ApplicationContext private val context: Context,
    lifecycleTracker: DaggerSingletonTracker,
) {
    /**
     * Tracks the desks configurations on each display.
     *
     * (Used only when multiple desks are enabled).
     *
     * @property displayId The ID of the display this object represents.
     * @property activeDeskId The ID of the active desk on the associated display (if any). It has a
     *   value of `INACTIVE_DESK_ID` (-1) if there are no active desks. Note that there can only be
     *   at most one active desk on each display.
     * @property deskIds a set containing the IDs of the desks on the associated display.
     */
    private data class DisplayDeskConfig(
        val displayId: Int,
        var activeDeskId: Int = INACTIVE_DESK_ID,
        val deskIds: MutableSet<Int>,
        var defaultDeskId: Int = INACTIVE_DESK_ID,
    )

    private val _canCreateDesks = MutableListenableRef(false)

    /** True if it is possible to create new desks on current setup. */
    val canCreateDesks = _canCreateDesks.asListenable()

    /** Maps each display by its ID to its desks configuration. */
    private val displaysDesksConfigsMap = SparseArray<DisplayDeskConfig>()

    private val desktopVisibilityListeners: MutableSet<DesktopVisibilityListener> =
        ConcurrentHashMap.newKeySet()

    // to let launcher hold off on notifying desktop visibility listeners.
    var launcherAnimationRunning = false

    private var inOverviewStateMap = SparseBooleanArray()

    init {
        // WM Shell owns desktop task callbacks. Standalone Launcher runs without that privileged
        // service, so desktop-mode state intentionally remains disabled.
    }

    /**
     * Returns the ID of the active desk (if any) on the display whose ID is [displayId], or
     * [INACTIVE_DESK_ID] if no desk is currently active or the multiple desks feature is disabled.
     */
    fun getActiveDeskId(displayId: Int): Int =
        getDisplayDeskConfig(displayId)?.activeDeskId ?: INACTIVE_DESK_ID

    /**
     * Returns the ID of the default desk (if any) on the display whose ID is [displayId], or
     * [INACTIVE_DESK_ID] if no default desk is currently set.
     */
    fun getDefaultDeskId(displayId: Int): Int =
        getDisplayDeskConfig(displayId)?.defaultDeskId ?: INACTIVE_DESK_ID

    /** Returns whether a desk is currently active on the display with the given [displayId]. */
    @AnyThread
    // Open for testing to allow Mockito bridging on devices.
    open fun isInDesktopMode(displayId: Int): Boolean = getActiveDeskId(displayId) != INACTIVE_DESK_ID

    /**
     * Returns whether a desk is currently active on the display with the given [displayId] and
     * Overview is not active.
     */
    fun isInDesktopModeAndNotInOverview(displayId: Int): Boolean =
        isInDesktopMode(displayId) && !inOverviewStateMap[displayId]

    fun onLauncherStateChanged(displayId: Int, state: LauncherState) {
        onLauncherStateChanged(
            state === LauncherState.BACKGROUND_APP,
            state.isRecentsViewVisible,
            displayId,
        )
    }

    /**
     * Launcher Driven Desktop Mode changes. For example, swipe to home and quick switch from
     * Desktop Windowing Mode. if there is any pending notification please notify desktop visibility
     * listeners.
     */
    fun onLauncherAnimationFromDesktopEnd() {
        launcherAnimationRunning = false
    }

    fun onRecentsStateChanged(displayId: Int, state: RecentsState) {
        onLauncherStateChanged(
            state === RecentsState.BACKGROUND_APP,
            state.isRecentsViewVisible(),
            displayId,
        )
    }

    /** Process launcher state change and update launcher view visibility based on desktop state */
    private fun onLauncherStateChanged(
        isBackgroundAppState: Boolean,
        isRecentsViewVisible: Boolean,
        displayId: Int,
    ) {
        // Desktop visibility tracks overview and background state separately
        setOverviewStateEnabled(displayId, !isBackgroundAppState && isRecentsViewVisible)
    }

    private fun setOverviewStateEnabled(displayId: Int, overviewStateEnabled: Boolean) {
        val inOverviewState = inOverviewStateMap[displayId]
        if (overviewStateEnabled != inOverviewState) {
            inOverviewStateMap[displayId] = overviewStateEnabled
            Log.d(TAG, "setOverviewStateEnabled: $overviewStateEnabled")
        }
    }

    /** Registers a listener for Taskbar changes in Desktop Mode. */
    @AnyThread
    fun registerDesktopVisibilityListener(listener: DesktopVisibilityListener) {
        desktopVisibilityListeners.add(listener)
    }

    /** Removes a previously registered listener for Taskbar changes in Desktop Mode. */
    @AnyThread
    fun unregisterDesktopVisibilityListener(listener: DesktopVisibilityListener) {
        desktopVisibilityListeners.remove(listener)
    }

    private fun notifyTaskbarDesktopModeListeners(
        doesAnyTaskRequireTaskbarRounding: Boolean,
        displayId: Int,
    ) {
        Preconditions.assertTaskbarUiThread()
        Log.d(
            TAG,
            "notifyTaskbarDesktopModeListeners - displayId: $displayId, doesAnyTaskRequireTaskbarRounding: $doesAnyTaskRequireTaskbarRounding",
        )
        for (listener in desktopVisibilityListeners) {
            listener.onTaskbarCornerRoundingUpdate(doesAnyTaskRequireTaskbarRounding, displayId)
        }
    }

    private fun notifyOnDeskAdded(displayId: Int, deskId: Int) {
        for (listener in desktopVisibilityListeners) {
            listener.onDeskAdded(displayId, deskId)
        }
    }

    private fun notifyOnDeskRemoved(displayId: Int, deskId: Int) {
        for (listener in desktopVisibilityListeners) {
            listener.onDeskRemoved(displayId, deskId)
        }
    }

    private fun notifyOnActiveDeskChanged(displayId: Int, newActiveDesk: Int, oldActiveDesk: Int) {
        for (listener in desktopVisibilityListeners) {
            listener.onActiveDeskChanged(displayId, newActiveDesk, oldActiveDesk)
        }
    }

    private fun notifyOnTaskAppearingInDeskWithOverviewShowing(
        taskId: Int,
        displayId: Int,
        deskId: Int,
    ) {
        Log.d(
            TAG,
            "notifyOnTaskAppearingInDeskWithOverviewShowing - displayId:$displayId, deskId:$deskId, taskId:$taskId",
        )
        for (listener in desktopVisibilityListeners) {
            listener.onTaskAppearingInDeskWithOverviewShowing(taskId, displayId, deskId)
        }
    }

    // Called when the DesktopTaskListener is first connected to WM.
    private fun onListenerConnected(
        displayDeskStates: Array<DisplayDeskState>,
        canCreateDesks: Boolean,
    ) {
        clearDisplaysDesksConfigsMap()

        displayDeskStates.forEach { displayDeskState ->
            putDisplaysDeskConfig(
                displayDeskState.displayId,
                DisplayDeskConfig(
                    displayId = displayDeskState.displayId,
                    activeDeskId = displayDeskState.activeDeskId,
                    deskIds = displayDeskState.deskIds.toMutableSet(),
                    defaultDeskId = displayDeskState.defaultDeskId,
                ),
            )
        }
        Log.d(TAG, "onListenerConnected - displaysDesksConfigsMap: $displaysDesksConfigsMap")

        onCanCreateDesksChanged(canCreateDesks)
        notifyOnListenerInitializedFromShell()
    }

    private fun notifyOnListenerInitializedFromShell() {
        for (listener in desktopVisibilityListeners) {
            listener.onListenerInitializedFromShell()
        }
    }

    @AnyThread
    private fun getDisplayDeskConfig(displayId: Int): DisplayDeskConfig? {
        return if (enableTaskbarUiThread()) {
            synchronized(displaysDesksConfigsMap) { displaysDesksConfigsMap[displayId] }
        } else {
            displaysDesksConfigsMap[displayId]
        }
    }

    @AnyThread
    private fun putDisplaysDeskConfig(displayId: Int, value: DisplayDeskConfig) {
        if (enableTaskbarUiThread()) {
            synchronized(displaysDesksConfigsMap) { displaysDesksConfigsMap[displayId] = value }
        } else {
            displaysDesksConfigsMap[displayId] = value
        }
    }

    private fun onCanCreateDesksChanged(canCreateDesks: Boolean) {
        this._canCreateDesks.dispatchValue(canCreateDesks)
    }

    private fun onDeskAdded(displayId: Int, deskId: Int) {
        Log.d(TAG, "onDeskAdded - displayId: $displayId, deskId: $deskId")
        // Add the config for the desk if there is nothing yet, as the display can start without any
        // desks.
        val config = getDisplayDeskConfig(displayId)
        if (config == null) {
            putDisplaysDeskConfig(
                displayId,
                DisplayDeskConfig(displayId, INACTIVE_DESK_ID, mutableSetOf(deskId)),
            )
        } else if (!config.deskIds.add(deskId)) {
            Log.e(TAG, "Found a duplicate desk Id: $deskId on display: $displayId")
        }

        notifyOnDeskAdded(displayId, deskId)
    }

    private fun onDeskRemoved(displayId: Int, deskId: Int) {
        Log.d(TAG, "onDeskRemoved - displayId: $displayId, deskId: $deskId")
        val config = getDisplayDeskConfig(displayId)
        if (config != null) {
            if (!config.deskIds.remove(deskId)) {
                Log.e(TAG, "Removing non-existing desk Id: $deskId on display: $displayId")
            }
            if (config.activeDeskId == deskId) {
                config.activeDeskId = INACTIVE_DESK_ID
            }
        }

        notifyOnDeskRemoved(displayId, deskId)
    }

    private fun onActiveDeskChanged(displayId: Int, newActiveDesk: Int, oldActiveDesk: Int) {
        Log.d(
            TAG,
            "onActiveDeskChanged - displayId: $displayId, newActiveDesk: $newActiveDesk, oldActiveDesk: $oldActiveDesk",
        )
        val config = getDisplayDeskConfig(displayId)
        if (config != null) {
            if (oldActiveDesk != config.activeDeskId) {
                Log.e(
                    TAG,
                    "Mismatch between the Shell's oldActiveDesk: $oldActiveDesk, " +
                        "and Launcher's: ${config.activeDeskId}",
                )
            }
            if (newActiveDesk != INACTIVE_DESK_ID && !config.deskIds.contains(newActiveDesk)) {
                Log.e(TAG, "newActiveDesk: $newActiveDesk was never added to display: $displayId")
            }
            config.activeDeskId = newActiveDesk
        }

        if (newActiveDesk != oldActiveDesk) {
            notifyOnActiveDeskChanged(displayId, newActiveDesk, oldActiveDesk)
        }
    }

    private fun onDefaultDeskChanged(displayId: Int, newDefaultDesk: Int, oldDefaultDesk: Int) {
        Log.d(
            TAG,
            "onDefaultDeskChanged - displayId: $displayId, newDefaultDesk: $newDefaultDesk, oldDefaultDesk: $oldDefaultDesk",
        )
        val config = getDisplayDeskConfig(displayId)
        if (config != null) {
            if (oldDefaultDesk != config.defaultDeskId) {
                Log.e(
                    TAG,
                    "Mismatch between the Shell's oldDefaultDesk: $oldDefaultDesk, " +
                        "and Launcher's defaultDeskId: ${config.defaultDeskId}",
                )
            }
            config.defaultDeskId = newDefaultDesk
        }
    }

    private fun onTaskAppearingInDeskWithOverviewShowing(taskId: Int, displayId: Int, deskId: Int) {
        notifyOnTaskAppearingInDeskWithOverviewShowing(taskId, displayId, deskId)
    }

    fun dumpLogs(prefix: String, pw: PrintWriter) {
        pw.println(prefix + "DesktopVisibilityController:")

        pw.println("$prefix\tdisplaysDesksConfigsMap=$displaysDesksConfigsMap")
        pw.println("$prefix\tinOverviewState=$inOverviewStateMap")
        pw.println("$prefix\tdesktopVisibilityListeners=$desktopVisibilityListeners")
        pw.println("$prefix\tcontext=$context")
    }

    private fun clearDisplaysDesksConfigsMap() {
        if (enableTaskbarUiThread()) {
            synchronized(displaysDesksConfigsMap) { displaysDesksConfigsMap.clear() }
        } else {
            displaysDesksConfigsMap.clear()
        }
    }

    /**
     * Wrapper for the IDesktopTaskListener stub to prevent lingering references to the launcher
     * activity via the controller.
     */
    private class DesktopTaskListenerImpl(private val controller: DesktopVisibilityController) :
        Stub() {

        override fun onListenerConnected(
            displayDeskStates: Array<DisplayDeskState>,
            canCreateDesks: Boolean,
        ) {
            MAIN_EXECUTOR.execute {
                controller.onListenerConnected(displayDeskStates, canCreateDesks)
            }
        }

        override fun onTasksVisibilityChanged(displayId: Int, visibleTasksCount: Int) {}

        override fun onStashedChanged(displayId: Int, stashed: Boolean) {}

        override fun onTaskbarCornerRoundingUpdate(
            doesAnyTaskRequireTaskbarRounding: Boolean,
            displayId: Int,
        ) {
            if (!useRoundedCorners()) return
            getTaskbarUiThread().execute {
                controller.apply {
                    Log.d(
                        TAG,
                        "DesktopTaskListenerImpl: doesAnyTaskRequireTaskbarRounding= " +
                            doesAnyTaskRequireTaskbarRounding +
                            " displayId=" +
                            displayId,
                    )
                    notifyTaskbarDesktopModeListeners(doesAnyTaskRequireTaskbarRounding, displayId)
                }
            }
        }

        override fun onEnterDesktopModeTransitionStarted(transitionDuration: Int) {}

        override fun onExitDesktopModeTransitionStarted(
            transitionDuration: Int,
            shouldEndUpAtHome: Boolean,
        ) {}

        override fun onCanCreateDesksChanged(canCreateDesks: Boolean) {
            MAIN_EXECUTOR.execute { controller.onCanCreateDesksChanged(canCreateDesks) }
        }

        override fun onDeskAdded(displayId: Int, deskId: Int) {
            MAIN_EXECUTOR.execute { controller.onDeskAdded(displayId, deskId) }
        }

        override fun onDeskRemoved(displayId: Int, deskId: Int) {
            MAIN_EXECUTOR.execute { controller.onDeskRemoved(displayId, deskId) }
        }

        override fun onActiveDeskChanged(displayId: Int, newActiveDesk: Int, oldActiveDesk: Int) {
            MAIN_EXECUTOR.execute {
                controller.onActiveDeskChanged(displayId, newActiveDesk, oldActiveDesk)
            }
        }

        override fun onDefaultDeskChanged(
            displayId: Int,
            newDefaultDesk: Int,
            oldDefaultDesk: Int,
        ) {
            MAIN_EXECUTOR.execute {
                controller.onDefaultDeskChanged(displayId, newDefaultDesk, oldDefaultDesk)
            }
        }

        override fun onTaskAppearingInDeskWithOverviewShowing(
            taskId: Int,
            displayId: Int,
            deskId: Int,
        ) {
            MAIN_EXECUTOR.execute {
                controller.onTaskAppearingInDeskWithOverviewShowing(taskId, displayId, deskId)
            }
        }
    }

    /** A listener for when the user enters/exits Desktop Mode. */
    interface DesktopVisibilityListener {
        /**
         * Called when a new desk is added.
         *
         * @param displayId The ID of the display on which the desk was added.
         * @param deskId The ID of the newly added desk.
         */
        fun onDeskAdded(displayId: Int, deskId: Int) {}

        /**
         * Called when an existing desk is removed.
         *
         * @param displayId The ID of the display on which the desk was removed.
         * @param deskId The ID of the desk that was removed.
         */
        fun onDeskRemoved(displayId: Int, deskId: Int) {}

        /**
         * Called when the active desk changes.
         *
         * @param displayId The ID of the display on which the desk activation change is happening.
         * @param newActiveDesk The ID of the new active desk or -1 if no desk is active anymore
         *   (i.e. exit desktop mode).
         * @param oldActiveDesk The ID of the desk that was previously active, or -1 if no desk was
         *   active before.
         */
        fun onActiveDeskChanged(displayId: Int, newActiveDesk: Int, oldActiveDesk: Int) {}

        /**
         * Called when a task appears in a desk.
         *
         * @param taskId the ID of the task appearing.
         * @param displayId the ID of the display in which the task is appearing
         * @param deskId the ID of the desk in which the task is appearing
         */
        fun onTaskAppearingInDeskWithOverviewShowing(taskId: Int, displayId: Int, deskId: Int) {}

        /** Called when the listener is initialised from shell. */
        fun onListenerInitializedFromShell() {}

        /**
         * Callback for when task is resized in desktop mode. This callback is executed on taskbar
         * ui thread.
         *
         * @param doesAnyTaskRequireTaskbarRounding whether task requires taskbar corner roundness.
         */
        fun onTaskbarCornerRoundingUpdate(
            doesAnyTaskRequireTaskbarRounding: Boolean,
            displayId: Int,
        ) {}
    }

    companion object {
        @JvmField
        val INSTANCE = DaggerSingletonObject(LauncherAppComponent::getDesktopVisibilityController)

        private const val TAG = "DesktopVisibilityController"

        const val INACTIVE_DESK_ID = -1
    }
}
