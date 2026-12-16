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

import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.Display
import android.view.SurfaceControl
import androidx.annotation.MainThread
import com.android.launcher3.util.Executors
import com.android.quickstep.SystemUiProxy
import com.android.systemui.shared.system.InputChannelCompat.InputEventListener
import com.android.systemui.shared.system.InputChannelCompat.InputEventReceiver
import com.android.systemui.shared.system.InputMonitorCompat
import java.io.PrintWriter

/** Utility class to manage the lifecycle of input monitor */
class InputMonitorManager(private var overlayHost: OverlayHost, inputListener: InputEventListener) {

    companion object {
        const val TAG = "InputMonitorManager"
    }

    private val stateChangeListener = Runnable { initOverlaySurface() }

    var monitor: InputMonitorCompat? = null
        private set

    private var inputReceiver: InputEventReceiver? = null

    var isInTransition = false
        set(value) {
            field = value
            updateMonitorPlacement()
        }

    private var reparentIdCounter = 0
    var reparentPending = false
        private set

    // Surface created by sysui which covers the whole home-stack. It stays on top of home and -1
    // and it's used while we are animating the -1 surface, so that input monitor won't be confused
    // which surface (-1 or home) is capturing input.
    var overlaySurface: SurfaceControl? = null
        private set(value) {
            field = value
            updateMonitorPlacement()
        }

    // Surface of -1 activity.
    var fragmentSurface: SurfaceControl? = null
        set(value) {
            field = value
            updateMonitorPlacement()
        }

    init {
        val contextName = overlayHost.asContext().javaClass.name
        val isTest = contextName.contains("Sandbox") || contextName.contains("Mock")

        if (!isTest) {
            val c = Choreographer.getInstance()
            Executors.UI_HELPER_EXECUTOR.execute {
                val inputMonitor =
                    InputMonitorCompat(
                        "minus-one",
                        Display.DEFAULT_DISPLAY,
                        overlayHost.asContext(),
                    )

                // Remove the surface from hierarchy. Note that hiding the surface doesn't work
                // because InputFlinger keeps dispatching input to a hidden surface (probably
                // because WM doesn't notify InputFlinger)
                val t = SurfaceControl.Transaction()
                t.reparent(inputMonitor.surface, null)
                t.apply(true)

                monitor = inputMonitor
                inputReceiver =
                    inputMonitor.getInputReceiver(Looper.getMainLooper(), c, inputListener)
                Executors.MAIN_EXECUTOR.execute { updateMonitorPlacement() }
            }
        }

        SystemUiProxy.INSTANCE.get(overlayHost.asContext())
            .addOnStateChangeListener(stateChangeListener)
        if (!isTest) {
            initOverlaySurface()
        }
    }

    private fun initOverlaySurface() {
        val contextName = overlayHost.asContext().javaClass.name
        if (contextName.contains("Sandbox") || contextName.contains("Mock")) return

        Executors.UI_HELPER_EXECUTOR.execute {
            SystemUiProxy.INSTANCE.get(overlayHost.asContext()).getHomeTaskOverlayContainer()?.let {
                overlaySurface = it
            }
        }
    }

    @MainThread
    private fun updateMonitorPlacement() {
        monitor?.surface?.let {
            val newParent = if (isInTransition) overlaySurface else fragmentSurface
            if (newParent != null && !newParent.isValid) {
                val error =
                    "Should not re-parent -1 to released SurfaceControl=$newParent " +
                        "isInTransition=$isInTransition"
                Log.e(TAG, error, IllegalStateException())
                return
            }
            val t = SurfaceControl.Transaction()
            t.reparent(it, newParent)
            t.setLayer(it, Int.MAX_VALUE)
            reparentIdCounter++
            val reparentId = reparentIdCounter
            reparentPending = true
            t.addTransactionCommittedListener(Executors.MAIN_EXECUTOR) {
                if (reparentId == reparentIdCounter) {
                    reparentPending = false
                }
            }
            t.apply()
        }
    }

    fun destroy() {
        val contextName = overlayHost.asContext().javaClass.name
        val isTest = contextName.contains("Sandbox") || contextName.contains("Mock")

        if (!isTest) {
            Executors.UI_HELPER_EXECUTOR.execute {
                // Disposing the input receiver will try to consume any pending batched events, so
                // it must be called on the same looper thread as passed into the
                // InputEventReceiver. Since the receiver is initialized on the UIHelper thread
                // above, also execute this on the UIHelper thread before posting to main thread to
                // ensure the right ordering.
                Executors.MAIN_EXECUTOR.execute {
                    inputReceiver?.dispose()
                    monitor?.dispose()

                    monitor = null
                    inputReceiver = null
                }
            }
        }
        SystemUiProxy.INSTANCE.get(overlayHost.asContext())
            .removeOnStateChangeListener(stateChangeListener)
    }

    fun dump(prefix: String, w: PrintWriter) {
        w.println("$prefix InputMonitorManager:")
        w.println("$prefix\tisInTransition: $isInTransition")
        w.println("$prefix\toverlaySurface: $overlaySurface")
        w.println("$prefix\tfragmentSurface: $fragmentSurface")
    }
}
