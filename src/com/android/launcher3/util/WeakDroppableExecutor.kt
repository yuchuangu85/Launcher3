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

package com.android.launcher3.util

import java.lang.ref.WeakReference
import java.util.concurrent.Executor

/** Wraps delegate [Executor] and ensures posted runnables are GC'ed after dropAll() is called. */
class WeakDroppableExecutor(private val delegateExecutor: Executor) : Executor {

    // We keep strong references here so they aren't GC'd immediately
    private val activeTasks = HashSet<Runnable>()

    /**
     * Drops all tasks by clearing our strong references. The next time GC runs, the payloads will
     * be eligible for removal.
     */
    @Synchronized
    fun dropAll() {
        activeTasks.clear()
    }

    @Synchronized
    override fun execute(command: Runnable) {
        activeTasks.add(command)
        delegateExecutor.execute(WeakTaskRunner(WeakReference(command), this))
    }

    @Synchronized
    private fun removeFromList(task: Runnable) {
        activeTasks.remove(task)
    }

    /** Defining this outside or as a 'named' class prevents accidental closure capture */
    private class WeakTaskRunner(
        private val weakTask: WeakReference<Runnable>,
        private val parent: WeakDroppableExecutor,
    ) : Runnable {
        override fun run() {
            val actualTask = weakTask.get()
            if (actualTask != null) {
                try {
                    actualTask.run()
                } finally {
                    parent.removeFromList(actualTask)
                }
            }
        }
    }
}
