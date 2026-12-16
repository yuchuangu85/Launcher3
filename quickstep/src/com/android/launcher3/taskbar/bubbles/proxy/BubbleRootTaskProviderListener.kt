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

package com.android.launcher3.taskbar.bubbles.proxy

import com.android.launcher3.taskbar.bubbles.BubbleHelper
import com.android.launcher3.util.SafeCloseable
import com.android.quickstep.SystemUiProxy
import com.android.wm.shell.bubbles.IBubbleRootTaskProvider
import java.util.concurrent.Executor

/**
 * Registers with [SystemUiProxy] to receive the Bubble root task id from Shell.
 *
 * This class must be registered regardless of the existence of bubble bar because launcher needs to
 * be able to determine whether a task is bubbled in any mode.
 */
class BubbleRootTaskProviderListener(
    private val systemUiProxy: SystemUiProxy,
    private val mainExecutor: Executor,
) : IBubbleRootTaskProvider.Stub() {

    private var listenerCleanup: SafeCloseable? = null
    private var onSystemUiProxyStarted: Runnable? = null

    /**
     * Registers the listener if sysui proxy is already active. Otherwise, registers a callback with
     * sysui proxy until it becomes active and registers the listener then.
     */
    fun initialize() {
        mainExecutor.execute {
            if (systemUiProxy.isActive()) {
                registerListener()
            } else {
                val listener =
                    object : Runnable {
                        override fun run() {
                            systemUiProxy.removeOnStateChangeListener(this)
                            onSystemUiProxyStarted = null
                            registerListener()
                        }
                    }
                onSystemUiProxyStarted = listener
                systemUiProxy.addOnStateChangeListener(listener)
            }
        }
    }

    /** Removes the listener from sysui proxy. */
    fun onDestroy() {
        mainExecutor.execute {
            listenerCleanup?.close()
            listenerCleanup = null
        }
        onSystemUiProxyStarted?.let { systemUiProxy.removeOnStateChangeListener(it) }
        onSystemUiProxyStarted = null
    }

    private fun registerListener() {
        listenerCleanup?.close()
        listenerCleanup = systemUiProxy.bubbleRootTaskProviderListener.register(this)
    }

    override fun setRootTaskId(taskId: Int) {
        BubbleHelper.updateBubbleRootTaskId(taskId)
    }
}
