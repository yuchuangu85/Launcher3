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

import android.app.ActivityOptions
import android.app.WindowConfiguration.WINDOWING_MODE_MULTI_WINDOW
import android.content.Intent
import android.content.pm.ActivityInfo.CONFIG_UI_MODE
import android.content.pm.ActivityInfo.SCREEN_ORIENTATION_BEHIND
import android.os.Binder
import android.os.Handler
import android.os.IBinder
import android.os.Process.THREAD_PRIORITY_FOREGROUND
import android.os.RemoteException
import android.util.Log
import android.view.SurfaceControl
import android.view.SurfaceControl.Transaction
import android.view.WindowManager.TRANSIT_CLOSE
import android.view.WindowManager.TRANSIT_OPEN
import android.view.WindowManager.TRANSIT_TO_BACK
import android.view.WindowManager.TRANSIT_TO_FRONT
import android.view.WindowManager.TransitionType
import android.window.IRemoteTransitionFinishedCallback
import android.window.RemoteTransition
import android.window.RemoteTransitionStub
import android.window.TaskFragmentCreationParams
import android.window.TaskFragmentInfo
import android.window.TaskFragmentOperation
import android.window.TaskFragmentOperation.OP_TYPE_PRIVILEGED_REORDER_TO_BOTTOM_OF_TASK
import android.window.TaskFragmentOperation.OP_TYPE_PRIVILEGED_REORDER_TO_TOP_OF_TASK
import android.window.TaskFragmentOperation.OP_TYPE_PRIVILEGED_SET_CAN_AFFECT_SYSTEM_UI_FLAGS
import android.window.TaskFragmentOperation.OP_TYPE_PRIVILEGED_SET_MOVE_TO_BOTTOM_IF_CLEAR_WHEN_LAUNCH
import android.window.TaskFragmentOrganizer
import android.window.TaskFragmentOrganizer.TASK_FRAGMENT_TRANSIT_CHANGE
import android.window.TaskFragmentOrganizer.TASK_FRAGMENT_TRANSIT_CLOSE
import android.window.TaskFragmentOrganizer.TASK_FRAGMENT_TRANSIT_OPEN
import android.window.TaskFragmentTransaction
import android.window.TaskFragmentTransaction.Change
import android.window.TaskFragmentTransaction.TYPE_ACTIVITY_REPARENTED_TO_TASK
import android.window.TaskFragmentTransaction.TYPE_TASK_FRAGMENT_APPEARED
import android.window.TaskFragmentTransaction.TYPE_TASK_FRAGMENT_ERROR
import android.window.TaskFragmentTransaction.TYPE_TASK_FRAGMENT_INFO_CHANGED
import android.window.TaskFragmentTransaction.TYPE_TASK_FRAGMENT_PARENT_INFO_CHANGED
import android.window.TaskFragmentTransaction.TYPE_TASK_FRAGMENT_VANISHED
import android.window.TransitionInfo
import android.window.WindowContainerToken
import android.window.WindowContainerTransaction
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Utilities.postAsyncCallback
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.RunnableList
import java.io.PrintWriter

typealias FragmentInfoCallback = (TaskFragmentInfo) -> Unit

private typealias OrganizerCallback = (Change, TaskFragmentInfo, WindowContainerTransaction) -> Unit

/** Wrapper around TaskFragmentOrganizer for managing a task fragment within an activity */
class TaskFragmentComponent
@JvmOverloads
constructor(
    private val overlayHost: OverlayHost,
    private val onCreateCallback: FragmentInfoCallback,
    private val onInfoChangedCallback: FragmentInfoCallback,
    private val onFragmentVanishedCallback: () -> Unit,
    private val timeoutHandler: Handler = Handler(),
) {

    val fragmentToken = Binder()
    private var windowContainerToken: WindowContainerToken? = null
    var taskSurface: SurfaceControl? = null
        private set

    private val organizer: TaskFragmentOrganizer =
        organizerLazy.apply {
            // Register the callback
            tokenMap[fragmentToken] = this@TaskFragmentComponent::handleTransactionReady
        }

    init {
        enqueueTransaction(
            "createFragment",
            WindowContainerTransaction()
                .createTaskFragment(
                    TaskFragmentCreationParams.Builder(
                            organizer.organizerToken,
                            fragmentToken,
                            (overlayHost.asContext()).activityToken!!,
                        )
                        .setWindowingMode(WINDOWING_MODE_MULTI_WINDOW)
                        .setAllowTransitionWhenEmpty(true)
                        .setOverrideOrientation(SCREEN_ORIENTATION_BEHIND)
                        .setConfigurationChangeMask(CONFIG_UI_MODE)
                        .build()
                )
                .addTaskFragmentOperation(
                    fragmentToken,
                    TaskFragmentOperation.Builder(
                            OP_TYPE_PRIVILEGED_SET_MOVE_TO_BOTTOM_IF_CLEAR_WHEN_LAUNCH
                        )
                        .setBooleanValue(true)
                        .build(),
                )
                .addTaskFragmentOperation(
                    fragmentToken,
                    TaskFragmentOperation.Builder(OP_TYPE_PRIVILEGED_SET_CAN_AFFECT_SYSTEM_UI_FLAGS)
                        .setBooleanValue(false)
                        .build(),
                ),
            TASK_FRAGMENT_TRANSIT_CHANGE,
            createEmptyRemoteTransition(),
        )
    }

    private fun handleTransactionReady(
        change: Change,
        taskFragmentInfo: TaskFragmentInfo,
        resultT: WindowContainerTransaction,
    ) {
        when (change.type) {
            TYPE_TASK_FRAGMENT_APPEARED -> {
                windowContainerToken = taskFragmentInfo.token.also { resultT.setHidden(it, true) }
                checkTaskFragmentSurfaceControl(change)
                taskSurface = change.taskFragmentSurfaceControl

                // Move the fragment to bottom
                resultT.addTaskFragmentOperation(
                    fragmentToken,
                    TaskFragmentOperation.Builder(OP_TYPE_PRIVILEGED_REORDER_TO_BOTTOM_OF_TASK)
                        .build(),
                )

                onCreateCallback(taskFragmentInfo)
            }
            TYPE_TASK_FRAGMENT_INFO_CHANGED -> {
                onInfoChangedCallback(taskFragmentInfo)
            }
            TYPE_TASK_FRAGMENT_VANISHED -> {
                windowContainerToken = null
                onFragmentVanishedCallback()
            }
            TYPE_TASK_FRAGMENT_PARENT_INFO_CHANGED -> {}
            TYPE_TASK_FRAGMENT_ERROR -> {}
            TYPE_ACTIVITY_REPARENTED_TO_TASK -> {}
            else -> throw IllegalArgumentException("Unknown TaskFragmentEvent=" + change.type)
        }
    }

    /**
     * We expect [TYPE_TASK_FRAGMENT_APPEARED] should pass a non-null taskFragmentSurfaceControl.
     */
    private fun checkTaskFragmentSurfaceControl(change: Change) {
        if (change.taskFragmentSurfaceControl != null) {
            Log.d(TAG, "Setting valid task fragment surface control in TYPE_TASK_FRAGMENT_APPEARED")
            return
        }
        Log.e(TAG, NULL_TASK_FRAGMENT_SURFACE_CONTROL_ERROR, IllegalArgumentException())
    }

    private fun WindowContainerTransaction.startActivity(intent: Intent) =
        this.startActivityInTaskFragment(
            fragmentToken,
            (overlayHost.asContext()).activityToken!!,
            intent,
            ActivityOptions.makeBasic().apply { isAllowPassThroughOnTouchOutside = true }.toBundle(),
        )

    /**
     * Set if -1 activity can affect system ui flag.
     *
     * @param canAffectSystemUiFlag true will let system ui update its UI (e.g status bar color)
     *   based on embedded activity's (-1) flag. false to base on host activity's (launcher) flag.
     */
    fun setCanAffectSystemUiFlag(canAffectSystemUiFlag: Boolean) {
        organizer.applySystemTransaction(
            WindowContainerTransaction()
                .addTaskFragmentOperation(
                    fragmentToken,
                    TaskFragmentOperation.Builder(OP_TYPE_PRIVILEGED_SET_CAN_AFFECT_SYSTEM_UI_FLAGS)
                        .setBooleanValue(canAffectSystemUiFlag)
                        .build(),
                ),
            TASK_FRAGMENT_TRANSIT_CHANGE,
            null,
        )
    }

    /**
     * Prepares the task surface for transition, such that both activities are visible and top task
     * is not taking input. Optionally if the intent is provides, starts the intent in the fragment
     */
    fun prepareForEntryTransition(intent: Intent?) =
        enqueueTransaction(
            "prepareForEntryTransition",
            createTransaction(
                    opType = OP_TYPE_PRIVILEGED_REORDER_TO_TOP_OF_TASK,
                    isHidden = false,
                    isTranslucent = true,
                    isFocusable = true,
                )
                .apply { intent?.let { startActivity(it) } },
            TASK_FRAGMENT_TRANSIT_OPEN,
            createTargetHiddenRemoteTransit(
                TRANSIT_OPEN,
                TRANSIT_TO_FRONT,
                taskSurface = taskSurface,
            ),
        )

    /** Prepares the task surface for transition, such that both activities are visible */
    fun prepareForExitTransition() =
        enqueueTransaction(
            "prepareForExitTransition",
            createTransaction(
                opType = OP_TYPE_PRIVILEGED_REORDER_TO_TOP_OF_TASK,
                isHidden = false,
                isTranslucent = true,
                isFocusable = true,
            ),
            TASK_FRAGMENT_TRANSIT_OPEN,
            createEmptyRemoteTransition(),
        )

    /**
     * Finishes the transition such that the overlay is visible. This method is called when swipe to
     * open -1 transition as settled.
     */
    fun finishTransitionToFragment() =
        enqueueTransaction(
            "finishTransitionToFragment",
            createTransaction(
                opType = OP_TYPE_PRIVILEGED_REORDER_TO_TOP_OF_TASK,
                isHidden = false,
                isTranslucent = false,
                isFocusable = true,
            ),
            TASK_FRAGMENT_TRANSIT_CLOSE,
            taskSurface?.let {
                /**
                 * Ensure we always sets -1's alpha to 1f at the end of swipe to open -1 animation.
                 *
                 * Because at start of swipe to open -1 animation, we
                 * 1) call [prepareForEntryTransition] to enqueue a [RemoteTransition] to shell
                 *    (system process). Such [RemoteTransition] sets alpha to 0f in the transition
                 *    itself, and also in the finish callback (to avoid flicker).
                 * 2) call [TaskFragmentOverlayManager.onScrollInteractionBegin] to set -1's alpha
                 *    back to 1f via a [Transaction] posted to launcher process via
                 *    [android.view.ViewRootImpl.mergeWithNextTransaction].
                 *
                 * Since there is no guarantee on the order of [Transaction] executed across
                 * different processes, the -1's alpha might end up being set to 0f, causing a blank
                 * UI. That's why we need to set -1's alpha back to 1f here.
                 */
                createTargetVisibleRemoteTransit(it)
            } ?: createEmptyRemoteTransition(),
        )

    /** Finishes the transition such that the overlay is visible */
    fun finishTransitionToLauncher() =
        enqueueTransaction(
            "finishTransitionToLauncher",
            createTransaction(
                opType = OP_TYPE_PRIVILEGED_REORDER_TO_BOTTOM_OF_TASK,
                isHidden = true,
                isTranslucent = false,
                isFocusable = false,
            ),
            TASK_FRAGMENT_TRANSIT_CLOSE,
            createTargetHiddenRemoteTransit(TRANSIT_CLOSE, TRANSIT_TO_BACK, taskSurface = null),
        )

    fun makeFragmentNonFocusable() =
        enqueueTransaction(
            "makeFragmentNonFocusable",
            createTransaction(
                opType = OP_TYPE_PRIVILEGED_REORDER_TO_TOP_OF_TASK,
                isHidden = false,
                isTranslucent = true,
                isFocusable = false,
            ),
            TASK_FRAGMENT_TRANSIT_CHANGE,
            createEmptyRemoteTransition(),
        )

    private fun createTransaction(
        opType: Int,
        isHidden: Boolean,
        isTranslucent: Boolean,
        isFocusable: Boolean,
    ) =
        WindowContainerTransaction().apply {
            addTaskFragmentOperation(fragmentToken, TaskFragmentOperation.Builder(opType).build())
            windowContainerToken?.let {
                setHidden(it, isHidden)
                setForceTranslucent(it, isTranslucent)
                setFocusable(it, isFocusable)
            }
        }

    /**
     * Makes the fragment translucent without affecting any other property of the fragment. This
     * would make the underlying activity visible.
     */
    fun makeFragmentTranslucent(isTranslucent: Boolean) =
        windowContainerToken?.let {
            enqueueTransaction(
                "makeFragmentTranslucent",
                WindowContainerTransaction().setForceTranslucent(it, isTranslucent),
                TASK_FRAGMENT_TRANSIT_CHANGE,
                createEmptyRemoteTransition(),
            )
        }

    /** Destroys the task fragment and the organizer */
    fun destroy() {
        Log.d(TAG, "destroy task fragment", Exception())
        enqueueTransaction(
                "destroy",
                WindowContainerTransaction().deleteTaskFragment(fragmentToken),
                TASK_FRAGMENT_TRANSIT_CLOSE,
                createEmptyRemoteTransition(),
            )
            .add {
                Log.d(TAG, "release and clear taskSurface")
                taskSurface?.release()
                taskSurface = null
            }
        setCanAffectSystemUiFlag(false)
        // Remove the token map immediately to avoid any additional callbacks
        tokenMap.remove(fragmentToken)
    }

    fun dump(prefix: String, w: PrintWriter) {
        w.println("$prefix TaskFragmentComponent:")
        w.println("$prefix\tfragmentToken: $fragmentToken")
        w.println("$prefix\twindowContainerToken: $windowContainerToken")
        w.println("$prefix\ttaskSurface: $taskSurface")
        w.println("$prefix\torganizer.organizerToken: ${organizer.organizerToken}")
    }

    private fun enqueueTransaction(
        name: String,
        wct: WindowContainerTransaction,
        transitionType: Int,
        transition: InstantRemoteTransition,
    ): RunnableList {

        val timeout = Runnable {
            Log.d(TAG, "$name transition didn't complete within timeout")
            transition.onCompleteSignal.executeAllAndDestroy()
        }
        timeoutHandler.postDelayed(timeout, TRANSACTION_TIMEOUT_MS)
        transition.onCompleteSignal.add { timeoutHandler.removeCallbacks(timeout) }
        organizerExecutor.execute {
            organizer.applySystemTransaction(
                wct,
                transitionType,
                RemoteTransition(transition, "TaskFragmentComponent"),
            )
        }
        return transition.onCompleteSignal
    }

    @VisibleForTesting
    class InstantRemoteTransition(
        private val factory: (info: TransitionInfo, startT: Transaction) -> Transaction?
    ) : RemoteTransitionStub() {

        val onCompleteSignal = RunnableList()

        override fun mergeAnimation(
            iBinder: IBinder,
            transitionInfo: TransitionInfo,
            transaction: Transaction,
            mergeTarget: IBinder,
            finishCB: IRemoteTransitionFinishedCallback,
        ) {
            // Do not report finish if we don't know how to handle this transition.
            endCallback()
        }

        override fun onTransitionConsumed(transition: IBinder?, aborted: Boolean) {
            endCallback()
        }

        override fun startAnimation(
            transition: IBinder,
            info: TransitionInfo,
            startT: Transaction,
            finishCB: IRemoteTransitionFinishedCallback,
        ) {
            val endT = factory(info, startT)
            startT.apply()
            try {
                finishCB.onTransitionFinished(null, endT)
            } catch (e: RemoteException) {
                // Ignore
            }
            endCallback()
        }

        private fun endCallback() =
            postAsyncCallback(MAIN_EXECUTOR.handler, onCompleteSignal::executeAllAndDestroy)
    }

    companion object {

        @VisibleForTesting const val TRANSACTION_TIMEOUT_MS = 6000L
        private const val TAG = "TaskFragmentComponent"

        private const val NULL_TASK_FRAGMENT_SURFACE_CONTROL_ERROR =
            "Should not pass null surface control for -1"

        private val tokenMap = mutableMapOf<Binder, OrganizerCallback>()

        /**
         * A background executor for using time sensitive actions where user is waiting for
         * response.
         */
        private val organizerExecutor =
            LooperExecutor("TaskFragmentOverlay", THREAD_PRIORITY_FOREGROUND)

        private val organizerLazy: TaskFragmentOrganizer by lazy {
            object : TaskFragmentOrganizer(MAIN_EXECUTOR) {
                    override fun onTransactionReady(transaction: TaskFragmentTransaction) {
                        val resultT = WindowContainerTransaction()

                        for (change in transaction.changes) {
                            change.taskFragmentInfo?.let {
                                tokenMap[it.fragmentToken]?.invoke(change, it, resultT)
                            }
                        }
                        organizerExecutor.execute {
                            onTransactionHandled(
                                transaction.transactionToken,
                                resultT,
                                TASK_FRAGMENT_TRANSIT_CHANGE,
                                false,
                            )
                        }
                    }
                }
                .apply {
                    organizerExecutor.execute { registerOrganizer(true /* isSystemOrganizer */) }
                }
        }

        /**
         * When swipe to open -1, we need to hide -1 until the activity inside -1 is ready (in the
         * meantime a starting window is shown). For [InstantRemoteTransition], it ends at the 2nd
         * frame, where it resets the surface properties to default values (with alpha back to 1f).
         * To keep -1 hidden, we need to set alpha to 0f in end [Transaction] in the same 2nd
         */
        private fun createTargetHiddenRemoteTransit(
            @TransitionType vararg type: Int,
            taskSurface: SurfaceControl?,
        ) = InstantRemoteTransition { info: TransitionInfo, startT: Transaction ->

            // Create a transition which starts the animation offscreen. We will apply the
            // actual position in the SwipeTransition
            val endT = Transaction()
            for (chg in info.changes) {
                startT.show(chg.leash)
                if (type.contains(chg.mode)) {
                    startT.setAlpha(chg.leash, 0f)
                    endT.setAlpha(chg.leash, 0f)
                    startT.setPosition(chg.leash, -chg.endAbsBounds.right.toFloat(), 0f)
                    // Make sure that the position is updated synchronously at the end of the
                    // transition, to avoid any gaps between then and the next Launcher frame.
                    taskSurface?.let { endT.setPosition(it, -chg.endAbsBounds.right.toFloat(), 0f) }
                }
            }
            endT
        }

        private fun createTargetVisibleRemoteTransit(surface: SurfaceControl) =
            InstantRemoteTransition { _, startT: Transaction ->
                // Create a transition which shows the surface control
                val endT = Transaction()
                startT.show(surface)
                startT.setAlpha(surface, 1f)
                endT.setAlpha(surface, 1f)
                endT
            }

        private fun createEmptyRemoteTransition() =
            InstantRemoteTransition { _: TransitionInfo, _: Transaction ->
                null
            }
    }
}
