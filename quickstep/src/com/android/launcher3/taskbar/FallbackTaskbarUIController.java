/*
 * Copyright (C) 2021 The Android Open Source Project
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
package com.android.launcher3.taskbar;

import static com.android.launcher3.Flags.enableTaskbarUiThread;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_OVERVIEW;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_STASHED_LAUNCHER_STATE;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;
import static com.android.window.flags.Flags.disableTaskbarIconMenuInSplitSelect;

import android.animation.Animator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.util.AsyncAnimator;
import com.android.launcher3.util.ImmediateAnimator;
import com.android.launcher3.util.SplitConfigurationOptions.SplitPositionOption;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.quickstep.FallbackActivityInterface;
import com.android.quickstep.GestureState;
import com.android.quickstep.RecentsAnimationCallbacks;
import com.android.quickstep.fallback.RecentsState;

import kotlin.Unit;

import java.io.PrintWriter;

/**
 * A data source which integrates with the fallback RecentsActivity instance (for 3P launchers).
 */
public class FallbackTaskbarUIController extends TaskbarUIController {

    private final RecentsViewContainerInteractor mRecentsContainerInteractor;

    private @Nullable RecentsViewInteractor mRecentsViewInteractor;

    private final StateManager.StateListener<RecentsState> mStateListener =
            new StateManager.StateListener<>() {
                @Override
                public void onStateTransitionStart(RecentsState toState) {
                    getTaskbarUiThread().execute(() -> {
                        if (mControllers == null) {
                            return;
                        }
                        animateToRecentsState(toState);

                        RecentsViewInteractor recentsViewInteractor = getRecentsViewInteractor();
                        if (recentsViewInteractor == null) {
                            return;
                        }
                        // Handle tapping on live tile.
                        recentsViewInteractor.setTaskLaunchListener(toState == RecentsState.DEFAULT
                                ? ((task) -> animateToRecentsState(RecentsState.BACKGROUND_APP))
                                : null);
                    });
                }

                @Override
                public void onStateTransitionComplete(RecentsState finalState) {
                    getTaskbarUiThread().execute(() -> {
                        if (mControllers == null) {
                            return;
                        }
                        // TODO(b/268120202) Taskbar shows up on 3P home, currently we don't go to
                        //  overview from 3P home. Either implement that or it'll change w/
                        //  contextual?
                        if (disableTaskbarIconMenuInSplitSelect()) {
                            mControllers.taskbarInteractionPolicyController
                                    .onRecentsStateChanged(finalState);
                        } else {
                            boolean finalStateDefault = finalState == RecentsState.DEFAULT;
                            boolean disallowLongClick =
                                    finalState == RecentsState.OVERVIEW_SPLIT_SELECT;
                            Utilities.setOverviewDragState(mControllers,
                                    finalStateDefault /*disallowGlobalDrag*/, disallowLongClick,
                                    finalStateDefault /*allowInitialSplitSelection*/);
                        }
                    });
                }
            };

    public FallbackTaskbarUIController(
            RecentsViewContainerInteractor recentsContainerInteractor) {
        mRecentsContainerInteractor = recentsContainerInteractor;
    }

    @Override
    protected void init(TaskbarControllers taskbarControllers) {
        super.init(taskbarControllers);
        mRecentsContainerInteractor.setTaskbarInteractor(new TaskbarInteractor(this));
        mRecentsContainerInteractor.addRecentsStateListener(mStateListener);
        // Synchronize initial stash state once container resolution completes on MAIN_EXECUTOR,
        // avoiding a race condition where getCurrentState() returns null during init() on
        // TASKBAR_UI_THREAD.
        mRecentsContainerInteractor.whenContainerAvailable(container -> {
            RecentsState currentState = mRecentsContainerInteractor.getCurrentState();
            if (currentState != null) {
                getTaskbarUiThread().execute(() -> {
                    if (mControllers != null) {
                        updateStashControllerState(currentState);
                        mControllers.taskbarStashController.applyState(0);
                    }
                });
            }
            return Unit.INSTANCE;
        });
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        cleanupRecentsViewInteractor();
        mRecentsContainerInteractor.setTaskbarInteractor(null);
        mRecentsContainerInteractor.removeRecentsStateListener(mStateListener);
        mRecentsContainerInteractor.onDestroy();
    }

    @Nullable
    @Override
    public ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureState.GestureEndTarget endTarget,
            long duration,
            @NonNull RecentsAnimationCallbacks callbacks) {
        if (mControllers.taskbarActivityContext.isPhoneMode()) {
            return null;
        }
        FallbackActivityInterface activityInterface =
                FallbackActivityInterface.INSTANCE.get(mControllers.taskbarActivityContext);
        if (enableTaskbarUiThread()) {
            return new AsyncAnimator(getTaskbarUiThread(), MAIN_EXECUTOR,
                    () -> createAnimToRecentsState(
                            activityInterface.stateFromGestureEndTarget(endTarget),
                            duration));
        } else {
            Animator animator = createAnimToRecentsState(
                    activityInterface.stateFromGestureEndTarget(endTarget),
                    duration);
            return animator != null ? new ImmediateAnimator(animator) : null;
        }
    }

    private void updateStashControllerState(RecentsState toState) {
        // Force stash taskbar (disallow unstashing) when:
        // - only if we are on primary display.
        // - in a 3P launcher or overview task.
        boolean forceStash = mControllers.taskbarActivityContext.isPrimaryDisplay()
                && isIn3pHomeOrRecents();
        TaskbarStashController stashController = mControllers.taskbarStashController;
        // Set both FLAG_IN_STASHED_LAUNCHER_STATE and FLAG_IN_APP to ensure the state is respected.
        // For all other states, just use the current stashed-in-app setting (e.g. if long clicked).
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, forceStash);
        stashController.updateStateForFlag(FLAG_IN_APP, !forceStash);
        stashController.updateStateForFlag(FLAG_IN_OVERVIEW, isInOverviewUi());
    }

    /**
     * Creates an animation to animate the taskbar for the given state (but does not start it).
     * Currently this animation just force stashes the taskbar in Overview.
     */
    private Animator createAnimToRecentsState(RecentsState toState, long duration) {
        updateStashControllerState(toState);
        return mControllers.taskbarStashController.createApplyStateAnimator(duration);
    }

    private void animateToRecentsState(RecentsState toState) {
        Animator anim = createAnimToRecentsState(toState,
                mControllers.taskbarStashController.getStashDuration());
        if (anim != null) {
            anim.start();
        }
    }

    @Override
    public @Nullable RecentsViewInteractor getRecentsViewInteractor() {
        RecentsViewInteractor newInteractor = mRecentsContainerInteractor
                .getRecentsViewInteractor(mRecentsViewInteractor);
        if (mRecentsViewInteractor != null && mRecentsViewInteractor != newInteractor) {
            cleanupRecentsViewInteractor();
        }
        mRecentsViewInteractor = newInteractor;
        return mRecentsViewInteractor;
    }

    private void cleanupRecentsViewInteractor() {
        if (mRecentsViewInteractor == null) {
            return;
        }
        mRecentsViewInteractor.clearSplitSelectionListener();
        mRecentsViewInteractor.setTaskLaunchListener(null);
        mRecentsViewInteractor = null;
    }

    @Override
    public SplitPositionOption getSupportedSplitPosition() {
        // Split from Taskbar is not supported in fallback launcher, so return empty stream
        if (isIn3pHomeOrRecents()) return null;
        return super.getSupportedSplitPosition();
    }

    private boolean isIn3pHomeOrRecents() {
        return mRecentsContainerInteractor.isIn3pHomeOrRecents();
    }

    protected boolean isInOverviewUi() {
        return mRecentsContainerInteractor.getCurrentState() != null
                && mRecentsContainerInteractor.getCurrentState().isRecentsViewVisible();
    }

    @Override
    protected String getTaskbarUIControllerName() {
        return "FallbackTaskbarUIController<"
                + mRecentsContainerInteractor.getContainerSimpleName() + ">";
    }

    @Override
    protected void dumpLogs(String prefix, PrintWriter pw) {
        super.dumpLogs(prefix, pw);

        pw.println(String.format("%s\tRecentsState=%s", prefix,
                mRecentsContainerInteractor.getCurrentState()));
    }
}
