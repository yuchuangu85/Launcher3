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

import com.android.launcher3.LauncherState
import com.android.launcher3.taskbar.TaskbarControllers.LoggableTaskbarController
import com.android.quickstep.SplitSelectionListener
import com.android.quickstep.fallback.RecentsState
import com.android.window.flags.Flags
import java.io.PrintWriter

/**
 * Controller responsible for determining and distributing disallow flags for various Taskbar
 * gestures and actions (such as long click, global drag, right click, and split selection).
 *
 * This acts as the single source of truth that combines signals from Launcher/Recents state
 * transitions and active split selection state.
 */
class TaskbarInteractionPolicyController : LoggableTaskbarController {

    private lateinit var controllers: TaskbarControllers

    // Signals from Launcher / Recents state
    private var launcherIsSplitSelectActive = false
    private var launcherIsAnimatingToLauncher = false
    private var launcherState: LauncherState? = null
    private var recentsState: RecentsState? = null

    private var splitSelectionActive: Boolean = false

    private val splitSelectionListener: SplitSelectionListener =
        object : SplitSelectionListener {
            override fun onSplitSelectionConfirmed() {}

            override fun onSplitSelectionActive() {
                splitSelectionActive = true
                updateState()
            }

            override fun onSplitSelectionExit(launchedSplit: Boolean) {
                splitSelectionActive = false
                updateState()
            }
        }

    /** Whether global drag is disallowed. */
    public var disallowGlobalDrag: Boolean = false
        private set

    /** Whether long click is disallowed. */
    public var disallowLongClick: Boolean = false
        private set

    /** Whether initial split selection is allowed. */
    public var allowInitialSplitSelection: Boolean = false
        private set

    /** Whether right click is disallowed. */
    public var disallowRightClick: Boolean = false
        private set

    /** Initializes the controller. */
    fun init(controllers: TaskbarControllers) {
        this.controllers = controllers
        if (Flags.disableTaskbarIconMenuInSplitSelect()) {
            getRecentsViewInteractor()?.setSplitSelectionListener(splitSelectionListener)
            splitSelectionActive = getRecentsViewInteractor()?.isSplitSelectionActive() ?: false
            updateState()
        }
    }

    /** Called when the controller is destroyed. */
    fun onDestroy() {
        if (Flags.disableTaskbarIconMenuInSplitSelect()) {
            getRecentsViewInteractor()?.clearSplitSelectionListener()
        }
    }

    /** Called when the UI controller is changed. */
    fun onUiControllerChanged() {
        if (!Flags.disableTaskbarIconMenuInSplitSelect()) {
            return
        }
        getRecentsViewInteractor()?.setSplitSelectionListener(splitSelectionListener)
        splitSelectionActive = getRecentsViewInteractor()?.isSplitSelectionActive() ?: false
        updateState()

    }

    /** Called when the Launcher state is changed. */
    fun onLauncherStateChanged(
        launcherState: LauncherState,
        launcherIsSplitSelectActive: Boolean,
        launcherIsAnimatingToLauncher: Boolean,
    ) {
        if (!Flags.disableTaskbarIconMenuInSplitSelect()) return

        this.launcherState = launcherState
        this.launcherIsSplitSelectActive = launcherIsSplitSelectActive
        this.launcherIsAnimatingToLauncher = launcherIsAnimatingToLauncher
        updateState()
    }

    /** Called when the Recents state is changed. */
    fun onRecentsStateChanged(recentsState: RecentsState) {
        if (!Flags.disableTaskbarIconMenuInSplitSelect()) return

        this.recentsState = recentsState
        updateState()
    }

    private fun updateState() {
        disallowGlobalDrag = calculateDisallowGlobalDrag()
        disallowLongClick = calculateDisallowLongClick()
        allowInitialSplitSelection = !calculateDisallowInitialSplitSelection()
        disallowRightClick = calculateDisallowRightClick()
    }

    private fun calculateDisallowGlobalDrag(): Boolean {
        if (Flags.disableTaskbarIconMenuInSplitSelect() && splitSelectionActive) {
            return true
        }
        return launcherState?.disallowTaskbarGlobalDrag() ?: (recentsState == RecentsState.DEFAULT)
    }

    private fun calculateDisallowLongClick(): Boolean {
        if (!Flags.disableTaskbarIconMenuInSplitSelect()) {
            return if (launcherState != null) {
                launcherIsSplitSelectActive || launcherIsAnimatingToLauncher
            } else if (recentsState != null) {
                recentsState == RecentsState.OVERVIEW_SPLIT_SELECT
            } else {
                false
            }
        }
        if (Flags.disableTaskbarIconMenuInSplitSelect() && splitSelectionActive) {
            return true
        }
        if (launcherIsAnimatingToLauncher) {
            return true
        }
        return false
    }

    private fun calculateDisallowInitialSplitSelection(): Boolean {
        return launcherState?.let { !it.allowTaskbarInitialSplitSelection() }
            ?: (recentsState != RecentsState.DEFAULT)
    }

    private fun calculateDisallowRightClick(): Boolean {
        return Flags.disableTaskbarIconMenuInSplitSelect() && splitSelectionActive
    }

    private fun getRecentsViewInteractor(): RecentsViewInteractor? {
        return controllers.uiController?.getRecentsViewInteractor()
    }

    override fun dumpLogs(prefix: String, pw: PrintWriter) {
        pw.println("${prefix}TaskbarInteractionPolicyController:")
        pw.println("$prefix\tdisallowGlobalDrag=$disallowGlobalDrag")
        pw.println("$prefix\tdisallowLongClick=$disallowLongClick")
        pw.println("$prefix\tdisallowRightClick=$disallowRightClick")
        pw.println("$prefix\tallowInitialSplitSelection=$allowInitialSplitSelection")
        pw.println("$prefix\tsplitSelectionActive=$splitSelectionActive")
    }
}
