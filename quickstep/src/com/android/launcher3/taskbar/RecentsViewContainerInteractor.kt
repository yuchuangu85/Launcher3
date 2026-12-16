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

import android.util.Log
import androidx.annotation.MainThread
import androidx.annotation.VisibleForTesting
import com.android.launcher3.ActivityInteractor
import com.android.launcher3.OverviewFlags.enableEnforceMainThreadRecents
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.ThreadSafeRunnableList
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.RecentsActivity
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.fallback.RecentsState
import com.android.quickstep.views.RecentsViewContainer
import com.android.quickstep.window.RecentsSurfaceManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executor
import javax.annotation.concurrent.ThreadSafe

/**
 * A controller that helps the taskbar safely interact with the [RecentsViewContainer].
 *
 * It resolves the container eagerly on the main UI thread and schedules listener registrations,
 * while ensuring that state callbacks are dispatched back onto the taskbar UI thread.
 *
 * It can either accept a pre-initialized container directly or lazily resolve it via [displayId].
 */
@ThreadSafe
class RecentsViewContainerInteractor
@AssistedInject
constructor(
    @Assisted("displayId") displayId: Int?,
    @Assisted("container") @Volatile private var container: RecentsViewContainer?,
    overviewComponentObserver: OverviewComponentObserver,
    @Ui @MainThread private val mainExecutor: Executor,
    private val topTaskTracker: TopTaskTracker,
) {

    @VisibleForTesting val displayId: Int

    // Queue of pending operations to run once the container resolves.
    private val pendingOperations = ThreadSafeRunnableList()

    private val externalStateListeners =
        CopyOnWriteArrayList<StateManager.StateListener<RecentsState>>()

    @Volatile private var isDestroyed = false
    @Volatile private var taskbarInteractor: TaskbarInteractor? = null
    private var containerCloseable: SafeCloseable? = null

    @AssistedFactory
    interface Factory {
        /**
         * Creates an interactor. One of the parameters must be non-null:
         * - Pass [displayId] for lazy lookup (for background creation).
         * - Pass [container] for direct reference (for main thread creation).
         */
        fun create(
            @Assisted("displayId") displayId: Int?,
            @Assisted("container") container: RecentsViewContainer?,
        ): RecentsViewContainerInteractor
    }

    private val internalStateListener =
        object : StateManager.StateListener<RecentsState> {
            override fun onStateTransitionStart(toState: RecentsState) {
                externalStateListeners.forEach { l -> l.onStateTransitionStart(toState) }
            }

            override fun onStateTransitionComplete(finalState: RecentsState) {
                externalStateListeners.forEach { l -> l.onStateTransitionComplete(finalState) }
            }
        }

    init {
        val passedContainer = container
        check(passedContainer != null || enableEnforceMainThreadRecents()) {
            "passedContainer cannot be null when enableEnforceMainThreadRecents is disabled"
        }
        if (passedContainer != null) {
            this.displayId = passedContainer.asContext().displayId
            passedContainer.getRecentsStateManager()?.addStateListener(internalStateListener)
        } else {
            val nonNullDisplayId =
                requireNotNull(displayId) { "Either container or displayId must be non-null" }
            this.displayId = nonNullDisplayId
            val containerInterface =
                overviewComponentObserver.getContainerInterface(nonNullDisplayId)
            val containerRef = containerInterface?.containerRef
            if (containerRef != null) {
                containerCloseable =
                    containerRef.forEach(mainExecutor) { resolvedContainer ->
                        if (resolvedContainer != null) {
                            onContainerResolved(resolvedContainer)
                        }
                    }
            } else {
                Log.e(
                    TAG,
                    "containerInterface or containerRef is null for displayId=$nonNullDisplayId",
                )
            }
        }
    }

    @MainThread
    private fun onContainerResolved(resolved: RecentsViewContainer) {
        // Checking isDestroyed to prevent any race condition where a resolution task already queued
        // on mainExecutor executes after onDestroy(), ensuring state listeners are never added to a
        // container after destruction.
        if (isDestroyed || container != null) {
            return
        }
        container = resolved
        containerCloseable?.close()
        containerCloseable = null

        taskbarInteractor?.let { resolved.setTaskbarInteractor(it) }
        resolved.getRecentsStateManager()?.addStateListener(internalStateListener)
        pendingOperations.complete()
    }

    private fun RecentsViewContainer.getRecentsStateManager(): StateManager<RecentsState, *>? =
        when (this) {
            is RecentsActivity -> stateManager
            is RecentsSurfaceManager -> stateManager
            else -> null
        }

    private val recentsStateManager: StateManager<RecentsState, *>?
        get() = container?.getRecentsStateManager()

    /**
     * Executes the given task once the [RecentsViewContainer] is resolved.
     *
     * If the container is already available, the task is executed immediately on the caller thread.
     * Otherwise, the task is queued as a pending operation.
     */
    fun whenContainerAvailable(task: (RecentsViewContainer) -> Unit) {
        val resolvedContainer = container
        if (resolvedContainer != null) {
            task(resolvedContainer)
        } else {
            pendingOperations.addTask(mainExecutor) { container?.let(task) }
        }
    }

    /** Sets or clears the taskbar interactor callback. This is thread-safe (@AnyThread). */
    fun setTaskbarInteractor(interactor: TaskbarInteractor?) {
        taskbarInteractor = interactor
        container?.setTaskbarInteractor(interactor)
    }

    /**
     * Registers a RecentsState change listener. The caller is responsible for ensuring the listener
     * is called on the correct thread.
     */
    fun addRecentsStateListener(listener: StateManager.StateListener<RecentsState>) {
        externalStateListeners.add(listener)
    }

    /** Unregisters a RecentsState change listener on the internal UI thread. */
    fun removeRecentsStateListener(listener: StateManager.StateListener<RecentsState>) {
        externalStateListeners.remove(listener)
    }

    fun getCurrentState(): RecentsState? = recentsStateManager?.state

    /** Checks if the underlying resolved container matches the given activity. */
    fun isSameContainer(activityInteractor: ActivityInteractor?): Boolean =
        activityInteractor?.isActivitySameObj(container) ?: false

    /** Retrieves or updates the current [RecentsViewInteractor]. */
    fun getRecentsViewInteractor(oldInteractor: RecentsViewInteractor?): RecentsViewInteractor? =
        container?.getRecentsViewInteractor(oldInteractor)

    /** Returns the simple class name of the underlying container implementation. */
    fun getContainerSimpleName(): String = container?.javaClass?.simpleName ?: "UnknownContainer"

    /** Clears all pending operations and releases callbacks. */
    fun onDestroy() {
        isDestroyed = true
        containerCloseable?.close()
        containerCloseable = null
        pendingOperations.removeAll()
        externalStateListeners.clear()
        val currentContainer = container
        val manager = currentContainer?.getRecentsStateManager()
        if (currentContainer != null) {
            currentContainer.setTaskbarInteractor(null)
            if (manager != null) {
                mainExecutor.execute { manager.removeStateListener(internalStateListener) }
            }
        }
        taskbarInteractor = null
    }

    fun isIn3pHomeOrRecents(): Boolean {
        // TODO(b/525879673): TopTaskTracker is not thread-safe. We should make it thread-safe to
        //  allow safe concurrent access from the Taskbar thread, or move this check to the UI
        //  thread without blocking (which could cause deadlocks in tests).
        val topTask = topTaskTracker.getCachedTopTask(true, displayId)
        return topTask.isHomeTask || topTask.isRecentsTask
    }

    private companion object {
        private const val TAG = "TaskbarRecentsInteractor"
    }
}
