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

import static com.android.app.animation.Interpolators.EMPHASIZED;
import static com.android.app.animation.Interpolators.FINAL_FRAME;
import static com.android.app.animation.Interpolators.INSTANT;
import static com.android.launcher3.DeviceProfile.shouldAdjustHotseatOnNavBarLocationUpdate;
import static com.android.launcher3.Flags.enableTaskbarUiThread;
import static com.android.launcher3.Hotseat.ALPHA_CHANNEL_TASKBAR_ALIGNMENT;
import static com.android.launcher3.Hotseat.ALPHA_CHANNEL_TASKBAR_STASH;
import static com.android.launcher3.LauncherState.ALL_APPS;
import static com.android.launcher3.LauncherState.HOTSEAT_ICONS;
import static com.android.launcher3.Utilities.isRtl;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_OVERVIEW;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_STASHED_LAUNCHER_STATE;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_FOR_BUBBLES;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_IN_APP_AUTO;
import static com.android.launcher3.taskbar.TaskbarStashController.UNLOCK_TRANSITION_MEMOIZATION_MS;
import static com.android.launcher3.taskbar.TaskbarViewController.ALPHA_INDEX_HOME;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;
import static com.android.launcher3.util.FlagDebugUtils.appendFlag;
import static com.android.launcher3.util.FlagDebugUtils.formatFlagChange;
import static com.android.quickstep.fallback.RecentsStateUtilsKt.toLauncherState;
import static com.android.quickstep.util.SystemUiFlagUtils.isTaskbarHidden;
import static com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_AWAKE;
import static com.android.window.flags.Flags.enableDesktopTaskbarInFullscreenMode;
import static com.android.window.flags.Flags.disableTaskbarIconMenuInSplitSelect;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.os.SystemClock;
import android.util.Log;
import android.view.animation.Interpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.Hotseat.HotseatQsbAlphaId;
import com.android.launcher3.LauncherInteractor;
import com.android.launcher3.LauncherState;
import com.android.launcher3.LauncherUiState;
import com.android.launcher3.QuickstepTransitionManager;
import com.android.launcher3.Utilities;
import com.android.launcher3.anim.AnimatedFloat;
import com.android.launcher3.anim.AnimatorListeners;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.taskbar.bubbles.stashing.BubbleStashController.BubbleLauncherState;
import com.android.launcher3.util.MultiPropertyFactory.MultiProperty;
import com.android.launcher3.util.Preconditions;
import com.android.launcher3.util.RunnableList;
import com.android.launcher3.util.SafeCloseable;
import com.android.quickstep.BaseContainerInterface;
import com.android.quickstep.HomeVisibilityState;
import com.android.quickstep.OverviewComponentObserver;
import com.android.quickstep.RecentsAnimationCallbacks;
import com.android.quickstep.RecentsAnimationController;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.util.DesktopTask;
import com.android.quickstep.util.ScalingWorkspaceRevealAnim;
import com.android.quickstep.util.SystemUiFlagUtils;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.systemui.shared.recents.model.ThumbnailData;
import com.android.systemui.shared.system.QuickStepContract.SystemUiStateFlags;
import com.android.wm.shell.shared.bubbles.BubbleBarLocation;


import kotlin.Unit;

import java.io.PrintWriter;
import java.util.HashMap;
import java.util.StringJoiner;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Track LauncherState, RecentsAnimation, resumed state for task bar in one place here and animate
 * the task bar accordingly.
 */
public class TaskbarLauncherStateController {

    private static final String TAG = "TaskbarLauncherStateController";
    private static final boolean DEBUG = false;

    /** Launcher activity is visible and focused. */
    public static final int FLAG_ACTIVE = 1 << 0;

    /**
     * A external transition / animation is running that will result in FLAG_VISIBLE being set.
     **/
    public static final int FLAG_TRANSITION_TO_ACTIVE = 1 << 1;

    /**
     * Set while the launcher state machine is performing a state transition, see {@link
     * StateManager.StateListener}.
     */
    public static final int FLAG_LAUNCHER_IN_STATE_TRANSITION = 1 << 2;

    /**
     * Whether the screen is currently on, or is transitioning to be on.
     *
     * This is cleared as soon as the screen begins to transition off.
     */
    private static final int FLAG_AWAKE = 1 << 3;

    /**
     * Captures whether the launcher was active at the time the FLAG_AWAKE was cleared.
     * Always cleared when FLAG_AWAKE is set.
     * <p>
     * FLAG_RESUMED will be cleared when the device is asleep, since all apps get paused at this
     * point. Thus, this flag indicates whether the launcher will be shown when the device wakes up
     * again.
     */
    private static final int FLAG_LAUNCHER_WAS_ACTIVE_WHILE_AWAKE = 1 << 4;

    /**
     * Whether the device is currently locked.
     * <ul>
     *  <li>While locked, the taskbar is always stashed.<li/>
     *  <li>Navbar animations on FLAG_DEVICE_LOCKED transitions will get special treatment.</li>
     * </ul>
     */
    private static final int FLAG_DEVICE_LOCKED = 1 << 5;

    /**
     * Whether the complete taskbar is completely hidden (neither visible stashed or unstashed).
     * This is tracked to allow a nice transition of the taskbar before SysUI forces it away by
     * hiding the inset.
     *
     * This flag is predominanlty set while FLAG_DEVICE_LOCKED is set, thus the taskbar's invisible
     * resting state while hidden is stashed.
     */
    private static final int FLAG_TASKBAR_HIDDEN = 1 << 6;

    /**
     * Indicates that the home is visible, but shown behind app windows in desktop mode (possible
     * when `showHomeBehindDesktop()` is enabled), and thus inactive.
     */
    public static final int FLAG_VISIBLE_BEHIND_DESKTOP = 1 << 7;

    /**
     * Captures whether the launcher was shown behind windows in desktop mode at the time the
     * FLAG_AWAKE was cleared.
     * Always cleared when FLAG_AWAKE is set.
     */
    private static final int FLAG_LAUNCHER_WAS_VISIBLE_BEHIND_DESKTOP_WHILE_AWAKE = 1 << 8;

    private static final int FLAGS_LAUNCHER_ACTIVE = FLAG_ACTIVE | FLAG_TRANSITION_TO_ACTIVE;
    /** Equivalent to an int with all 1s for binary operation purposes */
    private static final int FLAGS_ALL = ~0;

    private static final float TASKBAR_BG_ALPHA_LAUNCHER_NOT_ALIGNED_DELAY_MULT = 0.33f;
    private static final float TASKBAR_BG_ALPHA_NOT_LAUNCHER_NOT_ALIGNED_DELAY_MULT = 0.33f;
    private static final float TASKBAR_BG_ALPHA_LAUNCHER_IS_ALIGNED_DURATION_MULT = 0.25f;

    /**
     * Delay for the taskbar fade-in.
     *
     * Helps to avoid visual noise when unlocking successfully via SFPS, and the device transitions
     * to launcher directly. The delay avoids the navbar to become briefly visible. The duration
     * is the same as in SysUI, see http://shortn/_uNSbDoRUSr.
     */
    private static final long TASKBAR_SHOW_DELAY_MS = 250;
    private static final long TASKBAR_STASH_HANDLE_FADE_DURATION = 500;

    private final AnimatedFloat mIconAlignment =
            new AnimatedFloat(this::onIconAlignmentRatioChanged);

    private TaskbarControllers mControllers;
    private AnimatedFloat mTaskbarBackgroundAlpha;
    private AnimatedFloat mTaskbarAlpha;
    private AnimatedFloat mTaskbarCornerRoundness;
    private MultiProperty mTaskbarAlphaForHome;
    private LauncherInteractor mLauncher;
    private HomeVisibilityState mHomeState;
    private LauncherUiState mLauncherUiState;

    private boolean mIsDestroyed = false;
    private Integer mPrevState;
    private int mState;
    private LauncherState mLauncherState = LauncherState.NORMAL;
    // Set when handling task launch from recents, which implies that the launcher state is about to
    // exit OVERVIEW. Used to preemtively move taskbar out of overview state during this transition.
    // It has no effect when the launcher state is different than `LauncherState.OVERVIEW'.
    private boolean mLaunchingTaskFromRecents = false;
    private boolean mSkipNextRecentsAnimEnd;
    private @Nullable RunnableList mTransitionEndList;

    /** Returns the RunnableList that executes when the state transition finishes. */
    public @Nullable RunnableList getTransitionEndList() {
        return mTransitionEndList;
    }

    // Time when FLAG_TASKBAR_HIDDEN was last cleared, SystemClock.elapsedRealtime (milliseconds).
    private long mLastRemoveTaskbarHiddenTimeMs = 0;
    /**
     * Time when FLAG_DEVICE_LOCKED was last cleared, plus
     * {@link TaskbarStashController#UNLOCK_TRANSITION_MEMOIZATION_MS}
     */
    private long mLastUnlockTransitionTimeout;

    private @Nullable TaskBarRecentsAnimationListener mTaskBarRecentsAnimationListener;

    private boolean mIsAnimatingToLauncher;

    private boolean mShouldDelayLauncherStateAnim;

    private @Nullable BubbleBarLocation mBubbleBarLocation;

    // We skip any view synchronizations during init/destroy.
    private boolean mCanSyncViews;

    private boolean mIsQsbInline;

    private RecentsAnimationCallbacks mRecentsAnimationCallbacks;

    private final DeviceProfile.OnDeviceProfileChangeListener mOnDeviceProfileChangeListener =
            new DeviceProfile.OnDeviceProfileChangeListener() {
                @Override
                public void onDeviceProfileChanged(DeviceProfile dp) {
                    if (mIsQsbInline && !dp.getHotseatProfile().isQsbInline()
                            && shouldShowTransientTaskbarAnimation()) {
                        // We only modify QSB alpha if isQsbInline = true. If we switch to a DP
                        // where isQsbInline = false, then we need to reset the alpha.
                        mLauncher.setHotseatQsbAlpha(1f, ALPHA_CHANNEL_TASKBAR_ALIGNMENT);
                    }
                    mIsQsbInline = dp.getHotseatProfile().isQsbInline();
                    TaskbarLauncherStateController.this.updateIconAlphaForHome(
                            mTaskbarAlphaForHome.getValue(), ALPHA_CHANNEL_TASKBAR_ALIGNMENT);

                    TaskbarLauncherStateController.this.onBubbleBarLocationChanged(
                            mBubbleBarLocation, /* animate = */ false);
                }
            };
    private @Nullable SafeCloseable mOnDeviceProfileChangeListenerCloseable;



    private final StateManager.StateListener<LauncherState> mStateListener =
            new StateManager.StateListener<>() {

                @Override
                public void onStateTransitionStart(LauncherState toState) {
                    Preconditions.assertTaskbarUiThread();
                    if (mTransitionEndList == null) {
                        mTransitionEndList = new RunnableList();
                    }
                    if (toState != mLauncherState) {
                        // Treat FLAG_LAUNCHER_IN_STATE_TRANSITION as a changed flag even if a
                        // previous state transition was already running, so we update the new
                        // target.
                        mPrevState &= ~FLAG_LAUNCHER_IN_STATE_TRANSITION;
                        if (toState == LauncherState.OVERVIEW) {
                            mLaunchingTaskFromRecents = false;
                        }
                        mLauncherState = toState;
                    }
                    updateStateForFlag(FLAG_LAUNCHER_IN_STATE_TRANSITION, true);
                    if (Flags.allAppsSurface()
                            && toState == LauncherState.ALL_APPS
                            && !mControllers.taskbarAllAppsController.isOpen()) {
                        boolean isDesktopFirstContext = mControllers.taskbarActivityContext
                                .showDesktopTaskbarForFreeformDisplay();
                        mControllers.taskbarAllAppsController.show(
                                /* animate = */ false,
                                /* showKeyboard = */ isDesktopFirstContext);
                    }
                    if (!mShouldDelayLauncherStateAnim) {
                        if (toState == LauncherState.NORMAL) {
                            TaskbarActivityContext activity = mControllers.taskbarActivityContext;
                            boolean isPersistentTaskbarAndNotInDesktopMode =
                                    !activity.isInDesktopMode()
                                            && activity.getTaskbarFeatureEvaluator().isPersistent();
                            applyState(QuickstepTransitionManager.getTaskbarToHomeDuration(
                                    isPersistentTaskbarAndNotInDesktopMode));
                        } else {
                            applyState();
                        }
                    }
                }

                @Override
                public void onStateTransitionComplete(LauncherState finalState) {
                    Preconditions.assertTaskbarUiThread();
                    mLauncherState = finalState;
                    mLaunchingTaskFromRecents = false;
                    updateStateForFlag(FLAG_LAUNCHER_IN_STATE_TRANSITION, false);
                    // Ensure the All Apps slide-in view is fully closed if we complete the
                    // transition to a non-AllApps state.
                    if (Flags.allAppsSurface()
                            && finalState != LauncherState.ALL_APPS
                            && mControllers.taskbarAllAppsController.isOpen()) {
                        mControllers.taskbarAllAppsController.close(/* animate = */ false);
                    }
                    applyState();
                    updateOverviewDragState(finalState);
                    if (mTransitionEndList != null) {
                        mTransitionEndList.executeAllAndDestroy();
                        mTransitionEndList = null;
                    }
                    // Ensure we run a final layout pass to unfreeze and update the
                    // taskbar insets even if the transition completed synchronously
                    // without running animations.
                    mControllers.taskbarActivityContext.getDragLayer().requestLayout();
                }
            };
    private @Nullable SafeCloseable mStateListenerClosable;

    /**
     * This listener is notified on main thread from recents, we need to forward callback to
     * taskbar ui thread.
     */
    private final StateManager.StateListener<RecentsState> mRecentsStateListener =
            new StateManager.StateListener<>() {

                @Override
                public void onStateTransitionStart(RecentsState toState) {
                    getTaskbarUiThread().execute(() -> {
                        mStateListener.onStateTransitionStart(toLauncherState(toState));
                    });
                }

                @Override
                public void onStateTransitionComplete(RecentsState finalState) {
                    getTaskbarUiThread().execute(() -> {
                        mStateListener.onStateTransitionComplete(toLauncherState(finalState));
                    });
                }
            };

    /**
     * Callback for when launcher state transition completes after user swipes to home.
     *
     * @param finalState The final state of the transition.
     */
    public void onStateTransitionCompletedAfterSwipeToHome(LauncherState finalState) {
        // TODO(b/279514548) Cleans up bad state that can occur when user interacts with
        // taskbar on top of transparent activity.
        if ((finalState == LauncherState.NORMAL) && hasLauncherBeenResumed()) {
            updateTaskbarLauncherStateGoingHome();
        }
    }

    /**
     * Updates the taskbar launcher state when transitioning to the Home state.
     */
    public void updateTaskbarLauncherStateGoingHome() {
        updateStateForFlag(FLAG_ACTIVE, true);
        updateStateForFlag(FLAG_VISIBLE_BEHIND_DESKTOP, false);
        applyState();
    }

    private boolean hasLauncherBeenResumed() {
        return mLauncherUiState.isResumed();
    }

    /** Initializes the controller instance, and applies the initial state immediately. */
    public void init(TaskbarControllers controllers, LauncherInteractor launcher,
            LauncherUiState launcherUiState, @SystemUiStateFlags long sysuiStateFlags,
            Executor taskbarExecutor) {
        mCanSyncViews = false;

        mControllers = controllers;
        mLauncher = launcher;
        mLauncherUiState = launcherUiState;
        mHomeState = launcher.getHomeVisibilityState();

        mIsQsbInline = getDeviceProfile().getHotseatProfile().isQsbInline();

        mTaskbarBackgroundAlpha = mControllers.taskbarDragLayerController
                .getTaskbarBackgroundAlpha();
        mTaskbarAlpha = mControllers.taskbarDragLayerController.getTaskbarAlpha();
        mTaskbarCornerRoundness = mControllers.getTaskbarCornerRoundness();
        mTaskbarAlphaForHome = mControllers.taskbarViewController
                .getTaskbarIconAlpha().get(ALPHA_INDEX_HOME);

        resetIconAlignment();

        mLauncherState = mLauncherUiState.getLauncherState();
        if (shouldReactToLauncherStateChange()) {
            mStateListenerClosable =
                    mLauncher.addStateListener(mStateListener, getTaskbarUiThread());
            RecentsState recentsState = getFromRecentsSurfaceManager(recentsSurfaceManager -> {
                StateManager<RecentsState, RecentsSurfaceManager> stateManager =
                        recentsSurfaceManager.getStateManager();
                stateManager.addStateListener(mRecentsStateListener);
                return stateManager.getState();
            });
            if (recentsState != null) {
                mLauncherState = toLauncherState(recentsState);
            }
        }
        updateStateForSysuiFlags(sysuiStateFlags, /*applyState*/ false);

        applyState(0);

        mCanSyncViews = !mControllers.taskbarActivityContext.isPhoneMode();
        mOnDeviceProfileChangeListenerCloseable =
                launcherUiState.getDeviceProfileRef().forEach(taskbarExecutor, dp -> {
                    if (dp != null) {
                        mOnDeviceProfileChangeListener.onDeviceProfileChanged(dp);
                    }
                    return Unit.INSTANCE;
                });
        updateOverviewDragState(mLauncherState);
    }

    public void onDestroy() {
        mIsDestroyed = true;
        mCanSyncViews = false;

        if (mRecentsAnimationCallbacks != null && mTaskBarRecentsAnimationListener != null) {
            mRecentsAnimationCallbacks.removeListener(mTaskBarRecentsAnimationListener);
        }
        mRecentsAnimationCallbacks = null;
        mTaskBarRecentsAnimationListener = null;

        mIconAlignment.finishAnimation();

        // Don't update hotseat visibility when destroying taskbar while in desktop mode with home
        // visible behind desktop windows - in this case the taskbar is expected to be recreated and
        // hide hotseat again. Showing hotseat here would cause it to flash for split moment.
        if (mControllers != null && !(mControllers.taskbarActivityContext.isInDesktopMode()
                && mControllers.taskbarActivityContext.shouldShowHomeBehindDesktop())) {
            updateHotseatIconAlpha(1f, ALPHA_CHANNEL_TASKBAR_ALIGNMENT);
        }

        if (mStateListenerClosable != null) {
            mStateListenerClosable.close();
        }
        runForRecentsSurfaceManager(recentsSurfaceManager ->
                recentsSurfaceManager.getStateManager().removeStateListener(mRecentsStateListener));

        mCanSyncViews = !mControllers.taskbarActivityContext.isPhoneMode();
        if (mOnDeviceProfileChangeListenerCloseable != null) {
            mOnDeviceProfileChangeListenerCloseable.close();
        }
    }

    /**
     * Creates a transition animation to the launcher activity.
     *
     * Warning: the resulting animation must be played, since this method has side effects on this
     * controller's state.
     */
    public Animator createAnimToLauncher(@NonNull LauncherState toState,
            @NonNull RecentsAnimationCallbacks callbacks, long duration) {
        // If going to overview, stash the task bar
        // If going home, align the icons to hotseat
        AnimatorSet animatorSet = new AnimatorSet();
        mRecentsAnimationCallbacks = callbacks;

        TaskbarActivityContext context = mControllers.taskbarActivityContext;
        boolean isInOverview = toState == LauncherState.OVERVIEW;
        boolean isAnyDeskActive = context.isInDesktopMode();
        boolean homeShownBehindDesktop = context.shouldShowHomeBehindDesktop();
        TaskbarStashController stashController = mControllers.taskbarStashController;

        updateStateForFlag(FLAG_TRANSITION_TO_ACTIVE, true);
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE,
                !shouldShowTaskbar(context, isInLauncher(), isInOverview));
        if (DEBUG) {
            Log.d(TAG, "createAnimToLauncher - FLAG_IN_APP: " + false);
        }
        stashController.updateStateForFlag(FLAG_IN_APP, false);
        stashController.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                homeShownBehindDesktop && isAnyDeskActive);
        stashController.updateStateForFlag(FLAG_IN_OVERVIEW, isInOverview);
        mLauncherState = toState;
        animatorSet.play(stashController.createApplyStateAnimator(duration));
        animatorSet.play(applyState(duration, false));

        if (mTaskBarRecentsAnimationListener != null) {
            // When enableTaskbarUiThread() is turned on, swipe up to exit app will call
            // createAnimToLauncher() on taskbar's ui thread, while recents animation will remain
            // on MAIN thread. If taskbar's ui thread is executed ahead of main thread,
            // mTaskBarRecentsAnimationListener will be not-null here (as onRecentsAnimationFinished
            // hasn't been triggered to clear it). In this case we should enforce
            // finishedToLauncherVisible=true (as launcher state is not OVERVIEW) to ensure showing
            // hotseat when UI is returned to home.
            mTaskBarRecentsAnimationListener.endGestureStateOverride(
                    /* finishedToLauncherVisible= */ true, /* finishedToDesk= */ false,
                    /* canceled= */ false);
        }
        mTaskBarRecentsAnimationListener = new TaskBarRecentsAnimationListener(
                callbacks, getTaskbarUiThread());
        callbacks.addListener(mTaskBarRecentsAnimationListener);
        RecentsViewInteractor recentsView = mControllers.uiController.getRecentsViewInteractor();
        if (recentsView != null) {
            recentsView.setTaskLaunchListener((task) -> {
                if (mTaskBarRecentsAnimationListener != null) {
                    boolean homeShownBehindDesktopFlag =
                            mControllers.taskbarActivityContext.shouldShowHomeBehindDesktop();
                    boolean launchingToDesktop = task instanceof DesktopTask;
                    boolean launchingToEmptyDesk = launchingToDesktop
                            && task.getTasks().stream().allMatch(it -> it.isMinimized);
                    // When launching a task from recents, transition can end up with launcher
                    // visible if launching an empty desktop task with launcher shown behind
                    // desktop.
                    boolean finishedToLauncherVisible =
                            launchingToEmptyDesk && homeShownBehindDesktopFlag;
                    mLaunchingTaskFromRecents = true;
                    mTaskBarRecentsAnimationListener.endGestureStateOverride(
                            finishedToLauncherVisible,
                            /* finishedToDesk= */ launchingToDesktop,
                            /* canceled= */ false);
                }
            });
            recentsView.setTaskLaunchCancelledRunnable(() -> {
                mLaunchingTaskFromRecents = false;
                updateStateForRecentsTransition(/* finishedToLauncherVisible= */ true,
                        /* finishedToDesk= */ false);
            });
        }

        return animatorSet;
    }

    public boolean isAnimatingToLauncher() {
        return mIsAnimatingToLauncher;
    }

    public void setShouldDelayLauncherStateAnim(boolean shouldDelayLauncherStateAnim) {
        if (!shouldDelayLauncherStateAnim && mShouldDelayLauncherStateAnim) {
            // Animate the animation we have delayed immediately. This is usually triggered when
            // the user has released their finger.
            applyState();
        }
        mShouldDelayLauncherStateAnim = shouldDelayLauncherStateAnim;
    }

    /** Will make the next onRecentsAnimationFinished() a no-op. */
    public void setSkipNextRecentsAnimEnd() {
        mSkipNextRecentsAnimEnd = true;
    }

    /** SysUI flags updated, see QuickStepContract.SYSUI_STATE_* values. */
    public void updateStateForSysuiFlags(@SystemUiStateFlags long systemUiStateFlags) {
        updateStateForSysuiFlags(systemUiStateFlags, /* applyState */ true);
    }

    private void updateStateForSysuiFlags(@SystemUiStateFlags long systemUiStateFlags,
            boolean applyState) {
        final boolean prevIsAwake = hasAnyFlag(FLAG_AWAKE);
        final boolean currIsAwake = hasAnyFlag(systemUiStateFlags, SYSUI_STATE_AWAKE);

        updateStateForFlag(FLAG_AWAKE, currIsAwake);
        if (prevIsAwake != currIsAwake) {
            // The screen is switching between on/off. When turning off, capture whether the
            // launcher is active and memoize this state.
            updateStateForFlag(FLAG_LAUNCHER_WAS_ACTIVE_WHILE_AWAKE,
                    prevIsAwake && hasAnyFlag(FLAGS_LAUNCHER_ACTIVE));
            updateStateForFlag(FLAG_LAUNCHER_WAS_VISIBLE_BEHIND_DESKTOP_WHILE_AWAKE,
                    prevIsAwake && hasAnyFlag(FLAG_VISIBLE_BEHIND_DESKTOP));

        }

        boolean isLocked = SystemUiFlagUtils.isLocked(systemUiStateFlags);
        if (isLocked && !hasAnyFlag(FLAG_DEVICE_LOCKED)) {
            updateStateForFlag(FLAG_ACTIVE, false);
            updateStateForFlag(FLAG_VISIBLE_BEHIND_DESKTOP,
                    mControllers.taskbarActivityContext.shouldShowHomeBehindDesktop()
                            && mControllers.taskbarActivityContext.isInDesktopMode());
        }
        updateStateForFlag(FLAG_DEVICE_LOCKED, isLocked);

        updateStateForFlag(FLAG_TASKBAR_HIDDEN, isTaskbarHidden(systemUiStateFlags));

        if (applyState) {
            applyState();
        }
    }

    /**
     * Updates overview drag state on various controllers based on {@link #mLauncherState}.
     *
     * @param launcherState The current state launcher is in
     */
    private void updateOverviewDragState(LauncherState launcherState) {
        if (disableTaskbarIconMenuInSplitSelect()) {
            mControllers.taskbarInteractionPolicyController.onLauncherStateChanged(
                    launcherState, mLauncher.isSplitSelectActive(), mIsAnimatingToLauncher);
        } else {
            boolean disallowLongClick = mLauncher.isSplitSelectActive() || mIsAnimatingToLauncher;
            com.android.launcher3.taskbar.Utilities.setOverviewDragState(
                    mControllers, launcherState.disallowTaskbarGlobalDrag(),
                    disallowLongClick, launcherState.allowTaskbarInitialSplitSelection());
        }
    }

    /**
     * Updates the proper flag to change the state of the task bar.
     *
     * Note that this only updates the flag. {@link #applyState()} needs to be called separately.
     *
     * @param flag    The flag to update.
     * @param enabled Whether to enable the flag
     */
    public void updateStateForFlag(int flag, boolean enabled) {

        if (enabled) {
            mState |= flag;
        } else {
            mState &= ~flag;
        }
    }

    private boolean hasAnyFlag(long flagMask) {
        return hasAnyFlag(mState, flagMask);
    }

    private boolean hasAnyFlag(long flags, long flagMask) {
        return (flags & flagMask) != 0;
    }

    private boolean shouldReactToLauncherStateChange() {
        return Flags.allAppsSurface() || !mControllers.taskbarActivityContext.isPhoneMode();
    }

    public void applyState() {
        applyState(mControllers.taskbarStashController.getStashDuration());
    }

    public void applyState(long duration) {
        applyState(duration, true);
    }

    public Animator applyState(long duration, boolean start) {
        if (mIsDestroyed || !shouldReactToLauncherStateChange()) {
            return null;
        }

        Animator animator = null;
        if (mPrevState == null || mPrevState != mState) {
            // If this is our initial state, treat all flags as changed.
            int changedFlags = mPrevState == null ? FLAGS_ALL : mPrevState ^ mState;

            if (DEBUG) {
                String stateString;
                if (mPrevState == null) {
                    stateString = getStateString(mState) + "(initial update)";
                } else {
                    stateString = formatFlagChange(mState, mPrevState,
                            TaskbarLauncherStateController::getStateString);
                }
                Log.d(TAG, "applyState: " + stateString
                        + ", duration: " + duration
                        + ", start: " + start);
            }
            mPrevState = mState;
            animator = onStateChangeApplied(changedFlags, duration, start);
        }
        return animator;
    }

    private Animator onStateChangeApplied(int changedFlags, long duration, boolean start) {
        final boolean isInLauncher = isInLauncher();
        final boolean isVisibleBehindDesktop = isVisibleBehindDesktop();
        final boolean isInOverview = mControllers.uiController.isInOverviewUi();
        final boolean isIconAlignedWithHotseat = isIconAlignedWithHotseat();
        final float toAlignment = isIconAlignedWithHotseat ? 1 : 0;
        boolean handleOpenFloatingViews = false;
        boolean isThreeButtonNav =
                mControllers.taskbarActivityContext.isThreeButtonNav();

        boolean isPersistent =
                mControllers.taskbarActivityContext.getTaskbarFeatureEvaluator().isPersistent();
        if (DEBUG) {
            Log.d(TAG, "onStateChangeApplied - isInLauncher: " + isInLauncher
                    + ", mLauncherState: " + mLauncherState
                    + ", toAlignment: " + toAlignment);
        }
        mControllers.bubbleControllers.ifPresent(
                controllers -> {
                    // Ignore state changes when taskbar is destroyed
                    if (mControllers.taskbarActivityContext.isDestroyed()) {
                        return;
                    }
                    // Show the bubble bar when on launcher home or in overview
                    boolean onOverview = isInLauncher && mLauncherState == LauncherState.OVERVIEW;
                    boolean hotseatIconsVisible = isInLauncher
                            && mLauncherState.areElementsVisible(mLauncherUiState, HOTSEAT_ICONS);
                    boolean isOnHome = com.android.wm.shell.Flags.bubblesFixLauncherHome()
                            ? mHomeState.isHomeVisible()
                            : hotseatIconsVisible;
                    BubbleLauncherState state =
                            onOverview
                                    ? BubbleLauncherState.OVERVIEW
                                    : isOnHome
                                            ? BubbleLauncherState.HOME
                                            : BubbleLauncherState.IN_APP;
                    controllers.bubbleStashController.setLauncherState(state);
                    boolean skipAnim = !start || duration == 0;
                    mControllers.taskbarScrimViewController.updateScrimVisibility(skipAnim);
                });

        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(FLAG_IN_OVERVIEW,
                mLauncherState == LauncherState.OVERVIEW && !mLaunchingTaskFromRecents);
        if (mLauncherState == LauncherState.OVERVIEW && enableDesktopTaskbarInFullscreenMode()
                && mControllers.taskbarActivityContext.isTaskbarShowingDesktopTasks()) {
            stashController.updateStateForFlag(FLAG_STASHED_IN_APP_AUTO, false);
        }

        // Update taskbar stash flag here since we are skipping the playStateTransitionAnim below
        if (isPersistent) {
            stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE,
                    mLauncherState.isTaskbarStashed(mLauncherUiState));
        }

        AnimatorSet animatorSet = new AnimatorSet();

        if (hasAnyFlag(changedFlags, FLAG_LAUNCHER_IN_STATE_TRANSITION)) {
            boolean launcherTransitionCompleted = !hasAnyFlag(FLAG_LAUNCHER_IN_STATE_TRANSITION);

            // We are skipping the taskbar stash animation for pinned taskbar, as we handle that now
            // in setupPersistentTaskbarAnimation.
            if (shouldShowTransientTaskbarAnimation()) {
                playStateTransitionAnim(animatorSet, duration, launcherTransitionCompleted);
            }

            if (mLauncherState == LauncherState.NORMAL) {
                // We're changing state to home, should close open popups e.g. Taskbar AllApps
                handleOpenFloatingViews = true;
            }
            if (mLauncherState == LauncherState.OVERVIEW
                    && !mControllers.taskbarActivityContext.isPhoneMode()) {
                // Calling to update the insets in TaskbarInsetController#updateInsetsTouchability
                mControllers.taskbarActivityContext.notifyUpdateLayoutParams(false);
            }
        }

        // Comparing FLAGS_LAUNCHER_ACTIVE directly does not compare isInLauncher correctly,
        // so use the previous state to compare instead
        if (isInLauncher != isInLauncher(mState ^ changedFlags)) {
            animatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator animation) {
                    mIsAnimatingToLauncher = isInLauncher;
                    // updateOverviewDragState uses mIsAnimatingToLauncher as well, so poke it.
                    updateOverviewDragState(mLauncherState);

                    if (DEBUG) {
                        Log.d(TAG, "onAnimationStart - FLAG_IN_APP: " + !isInLauncher);
                    }

                    stashController.updateStateForFlag(FLAG_IN_APP, !isInLauncher);
                    stashController.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                            isVisibleBehindDesktop);
                    if (enableDesktopTaskbarInFullscreenMode()
                            && mLauncherState != LauncherState.OVERVIEW) {
                        stashController.updateStashStateForDesktopTaskbar(/* applyState= */false);
                    }
                    stashController.applyState(duration);
                }

                @Override
                public void onAnimationEnd(Animator animation) {
                    mIsAnimatingToLauncher = false;
                    // updateOverviewDragState uses mIsAnimatingToLauncher as well, so poke it.
                    updateOverviewDragState(mLauncherState);
                }
            });

            // Handle closing open popups when going home/overview
            handleOpenFloatingViews = true;
        } else if (isVisibleBehindDesktop != isVisibleBehindDesktop(mState ^ changedFlags)) {
            stashController.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                    isVisibleBehindDesktop);
            // Change in FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP value may impact preferred stashing
            // value for desktop taskbar while in app, but only for desktop-first taskbar. Outside
            // desktop first context, taskbar gets recreated on desktop mode change.
            if (mControllers.taskbarActivityContext.showDesktopTaskbarForFreeformDisplay()
                    && enableDesktopTaskbarInFullscreenMode()
                    && mLauncherState != LauncherState.OVERVIEW) {
                stashController.updateStashStateForDesktopTaskbar(/* applyState= */false);
            }
            stashController.applyState();
        } else {
            stashController.applyState();
        }

        if (handleOpenFloatingViews && isInLauncher) {
            // If the allAppsSurface() flag is enabled, don't animate if state transition is active.
            boolean animate = !Flags.allAppsSurface() || !isStateTransitionToAllAppsInProgress();
            if (Flags.allAppsSurface()) {
                // Close all open views except the All Apps overlay window and its proxy view.
                // The overlay window's slide-down will be driven by the state transition progress.
                AbstractFloatingView.closeAllOpenViewsExcept(
                        mControllers.taskbarActivityContext,
                        animate,
                        AbstractFloatingView.TYPE_TASKBAR_ALL_APPS
                                | AbstractFloatingView.TYPE_TASKBAR_OVERLAY_PROXY);
            } else {
                AbstractFloatingView.closeAllOpenViews(
                        mControllers.taskbarActivityContext, animate);
            }
        }

        if (hasAnyFlag(changedFlags, FLAG_TASKBAR_HIDDEN) && !hasAnyFlag(FLAG_TASKBAR_HIDDEN)) {
            // Take note of the current time, as the taskbar is made visible again.
            mLastRemoveTaskbarHiddenTimeMs = SystemClock.elapsedRealtime();
        }

        boolean isHidden = hasAnyFlag(FLAG_TASKBAR_HIDDEN);
        float taskbarAlpha = isHidden ? 0 : 1;
        if (mTaskbarAlpha.isAnimating() || mTaskbarAlpha.value != taskbarAlpha) {
            Animator taskbarVisibility = mTaskbarAlpha.animateToValue(taskbarAlpha);

            taskbarVisibility.setDuration(duration);
            if (isHidden) {
                // Stash the transient taskbar once the hide animation completes. This reduces
                // visual noise when unlocking the device afterwards.
                animatorSet.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        // If we're awake when the animation ends (e.g. quick power button double
                        // tap), then we should no longer stash the taskbar.
                        if (hasAnyFlag(FLAG_AWAKE)) {
                            if (DEBUG) {
                                Log.d(TAG, "Skip stashing taskbar, it's visible again.");
                            }
                            return;
                        }
                        TaskbarStashController stashController =
                                mControllers.taskbarStashController;
                        stashController.updateAndAnimateTransientTaskbar(
                                /* stash */ true, /* bubblesShouldFollow */ true);
                    }
                });
            } else {
                // delay the fade in animation a bit to reduce visual noise when waking up a device
                // with a fingerprint reader. This should only be done when the device was woken
                // up via fingerprint reader, however since this information is currently not
                // available, opting to always delay the fade-in a bit.
                long durationSinceLastUnlockMs = SystemClock.elapsedRealtime()
                        - mLastRemoveTaskbarHiddenTimeMs;
                taskbarVisibility.setStartDelay(
                        Math.max(0, TASKBAR_SHOW_DELAY_MS - durationSinceLastUnlockMs));
            }
            animatorSet.play(taskbarVisibility);
        }

        float backgroundAlpha = isInLauncher && isTaskbarAlignedWithHotseat() ? 0 : 1;
        AnimatedFloat taskbarBgOffset =
                mControllers.taskbarDragLayerController.getTaskbarBackgroundOffsetForHome();
        boolean showTaskbarInLauncher =
                shouldShowTaskbar(mControllers.taskbarActivityContext, isInLauncher, isInOverview);

        boolean showTaskbar = showTaskbarInLauncher;
        if (mControllers.taskbarActivityContext.shouldAllowTaskbarToAutoStash()
                && shouldShowTransientTaskbarAnimation()) {
            showTaskbar &= !mControllers.taskbarStashController.isStashed();
        }

        if (isPersistent) {
            float taskbarBgOffsetEnd = showTaskbarInLauncher ? 0f : 1f;
            float taskbarBgOffsetStart = showTaskbarInLauncher ? 1f : 0f;
            setupPersistentTaskbarAnimation(animatorSet, showTaskbar, showTaskbarInLauncher,
                    isThreeButtonNav, taskbarBgOffset, taskbarBgOffsetStart, taskbarBgOffsetEnd,
                    duration, backgroundAlpha);
        } else if (mTaskbarBackgroundAlpha.isAnimating()
                || mTaskbarBackgroundAlpha.value != backgroundAlpha) {
            mTaskbarBackgroundAlpha.cancelAnimation();
            if (DEBUG) {
                Log.d(TAG, "onStateChangeApplied - taskbarBackgroundAlpha - "
                        + mTaskbarBackgroundAlpha.value
                        + " -> " + backgroundAlpha + ": " + duration);
            }

            boolean isInLauncherIconNotAligned = isInLauncher && !isIconAlignedWithHotseat;
            boolean notInLauncherIconNotAligned = !isInLauncher && !isIconAlignedWithHotseat;
            boolean isInLauncherIconIsAligned = isInLauncher && isIconAlignedWithHotseat;
            // When Hotseat icons are not on top don't change duration or add start delay.
            // This will keep the duration in sync for icon alignment and background fade in/out.
            // For example, launching app from launcher all apps.
            boolean isHotseatIconOnTopWhenAligned =
                    mControllers.uiController.isHotseatIconOnTopWhenAligned();

            float startDelay = 0;
            // We want to delay the background from fading in so that the icons have time to move
            // into the bounds of the background before it appears.
            if (isInLauncherIconNotAligned) {
                startDelay = duration * TASKBAR_BG_ALPHA_LAUNCHER_NOT_ALIGNED_DELAY_MULT;
            } else if (notInLauncherIconNotAligned && isHotseatIconOnTopWhenAligned) {
                startDelay = duration * TASKBAR_BG_ALPHA_NOT_LAUNCHER_NOT_ALIGNED_DELAY_MULT;
            }
            float newDuration = duration - startDelay;
            if (isInLauncherIconIsAligned && isHotseatIconOnTopWhenAligned) {
                // Make the background fade out faster so that it is gone by the time the
                // icons move outside of the bounds of the background.
                newDuration = duration * TASKBAR_BG_ALPHA_LAUNCHER_IS_ALIGNED_DURATION_MULT;
            }
            Animator taskbarBackgroundAlpha = mTaskbarBackgroundAlpha.animateToValue(
                    backgroundAlpha);
            if (!shouldShowTransientTaskbarAnimation()) {
                setupTransientTaskbarAnimation(animatorSet, showTaskbar, isInLauncher,
                        (long) newDuration);
            } else {
                taskbarBackgroundAlpha.setDuration((long) newDuration);
                taskbarBackgroundAlpha.setStartDelay((long) startDelay);
            }
            animatorSet.play(taskbarBackgroundAlpha);
        }

        float cornerRoundness = isInLauncher ? 0 : 1;

        if (mControllers.taskbarDesktopModeController.isInDesktopModeAndNotInOverview(
                mControllers.taskbarActivityContext.getDisplayId())
                && mControllers.getSharedState() != null) {
            cornerRoundness =
                    mControllers.taskbarDesktopModeController.getTaskbarCornerRoundness(
                            mControllers.getSharedState().showCornerRadiusInDesktopMode);
        }

        // Don't animate if corner roundness has reached desired value.
        if (mTaskbarCornerRoundness.isAnimating()
                || mTaskbarCornerRoundness.value != cornerRoundness) {
            mTaskbarCornerRoundness.cancelAnimation();
            if (DEBUG) {
                Log.d(TAG, "onStateChangeApplied - taskbarCornerRoundness - "
                        + mTaskbarCornerRoundness.value
                        + " -> " + cornerRoundness + ": " + duration);
            }
            animatorSet.play(mTaskbarCornerRoundness.animateToValue(cornerRoundness));
        }

        // Keep isUnlockTransition in sync with its counterpart in
        // TaskbarStashController#createAnimToIsStashed.
        boolean isUnlockTransition =
                hasAnyFlag(changedFlags, FLAG_DEVICE_LOCKED) && !hasAnyFlag(FLAG_DEVICE_LOCKED);
        if (isUnlockTransition) {
            // the launcher might not be resumed at the time the device is considered
            // unlocked (when the keyguard goes away), but possibly shortly afterwards.
            // To play the unlock transition at the time the unstash animation actually happens,
            // this memoizes the state transition for UNLOCK_TRANSITION_MEMOIZATION_MS.
            mLastUnlockTransitionTimeout =
                    SystemClock.elapsedRealtime() + UNLOCK_TRANSITION_MEMOIZATION_MS;
        }
        boolean isInUnlockTimeout = SystemClock.elapsedRealtime() < mLastUnlockTransitionTimeout;
        if (isUnlockTransition || isInUnlockTimeout) {
            // When transitioning to unlocked, ensure the hotseat is fully visible from the
            // beginning. The hotseat itself is animated by LauncherUnlockAnimationController.
            mIconAlignment.cancelAnimation();
            // updateValue ensures onIconAlignmentRatioChanged will be called if there is an actual
            // change in value
            mIconAlignment.updateValue(toAlignment);

            // Make sure FLAG_IN_APP is set when launching applications from keyguard.
            if (!isInLauncher) {
                TaskbarActivityContext activityContext = mControllers.taskbarActivityContext;
                mControllers.taskbarStashController.updateStateForFlag(FLAG_IN_APP, true);
                mControllers.taskbarStashController.updateStateForFlag(
                        FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                        activityContext.shouldShowHomeBehindDesktop() && isVisibleBehindDesktop());
                mControllers.taskbarStashController.applyState(0);
            }
        } else if (mIconAlignment.isAnimatingToValue(toAlignment)
                || mIconAlignment.isSettledOnValue(toAlignment)) {
            // Already at desired value, but make sure we run the callback at the end.
            animatorSet.addListener(AnimatorListeners.forEndCallback(() -> {
                if (!mIconAlignment.isAnimating()) {
                    onIconAlignmentRatioChanged();
                }
            }));
        } else {
            mIconAlignment.cancelAnimation();
            ObjectAnimator iconAlignAnim = mIconAlignment
                    .animateToValue(toAlignment)
                    .setDuration(duration);
            if (DEBUG) {
                Log.d(TAG, "onStateChangeApplied - iconAlignment - "
                        + mIconAlignment.value
                        + " -> " + toAlignment + ": " + duration);
            }
            if (shouldShowTransientTaskbarAnimation() && hasAnyFlag(FLAG_TASKBAR_HIDDEN)) {
                iconAlignAnim.setInterpolator(FINAL_FRAME);
            } else {
                animatorSet.play(iconAlignAnim);
            }
        }

        Interpolator interpolator =
                shouldShowTransientTaskbarAnimation()
                        ? ScalingWorkspaceRevealAnim.SCALE_INTERPOLATOR : EMPHASIZED;

        animatorSet.setInterpolator(interpolator);

        if (start) {
            animatorSet.start();
        }
        return animatorSet;
    }

    private boolean shouldShowTransientTaskbarAnimation() {
        return mControllers.taskbarActivityContext.isTransientTaskbar()
                && !mControllers.taskbarRecentAppsController.getCanShowRecentApps();
    }

    private void setupTransientTaskbarAnimation(AnimatorSet animatorSet, boolean showTaskbar,
            boolean isInLauncher, long duration) {
        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(FLAG_IN_APP, !isInLauncher);
        stashController.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP, false);
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, !showTaskbar);
        Animator stashAnimator = stashController.createApplyStateAnimator(duration);
        animatorSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                float stashHandleAlpha =
                        showTaskbar && mControllers.taskbarStashController.isStashed() ? 1 : 0;

                mControllers.stashedHandleViewController.getStashedHandleAlpha().get(
                        StashedHandleViewController.ALPHA_INDEX_STASHED).animateToValue(
                        stashHandleAlpha).setDuration(TASKBAR_STASH_HANDLE_FADE_DURATION).start();
            }

            @Override
            public void onAnimationStart(Animator animation) {

            }
        });
        animatorSet.play(stashAnimator);
    }

    private static boolean shouldShowTaskbar(TaskbarActivityContext activityContext,
            boolean isInLauncher, boolean isInOverview) {
        if (activityContext.isTaskbarShowingDesktopTasks()) {
            return true;
        }

        return !isInLauncher || isInOverview;
    }

    // Returns whether animated float value needs to be changed to evantualy end up in
    // `targetValue`.
    private boolean animatedValueRequiresAnimationTo(AnimatedFloat currentAnimatedValue,
            float targetValue) {
        return currentAnimatedValue.isAnimating()
                ? !currentAnimatedValue.isAnimatingToValue(targetValue)
                : currentAnimatedValue.value != targetValue;
    }

    // Used to stash/unstash pinned/persistent taskbar between home, overview, in app states.
    private void setupPersistentTaskbarAnimation(AnimatorSet animatorSet,
            boolean showUnstashedTaskbar, boolean showTaskbarInLauncher, boolean isThreeNavButton,
            AnimatedFloat taskbarBgOffset, float taskbarBgOffsetStart, float taskbarBgOffsetEnd,
            long duration, float taskbarBackgroundAlpha) {
        updateHotseatIconAlpha(showTaskbarInLauncher ? 0 : 1,
                ALPHA_CHANNEL_TASKBAR_ALIGNMENT);

        if (animatedValueRequiresAnimationTo(taskbarBgOffset, taskbarBgOffsetEnd)) {
            ObjectAnimator taskbarBackgroundOffset = taskbarBgOffset.animateToValue(
                    taskbarBgOffsetStart,
                    taskbarBgOffsetEnd);

            taskbarBackgroundOffset.setDuration(duration);
            animatorSet.play(taskbarBackgroundOffset);
        }

        if (animatedValueRequiresAnimationTo(mTaskbarBackgroundAlpha, taskbarBackgroundAlpha)) {
            ObjectAnimator alphaAnimator =
                    mTaskbarBackgroundAlpha.animateToValue(taskbarBackgroundAlpha);
            alphaAnimator.setInterpolator(showUnstashedTaskbar ? INSTANT : FINAL_FRAME);
            alphaAnimator.setDuration(duration);
            animatorSet.play(alphaAnimator);
        }

        AnimatedFloat taskbarIconTranslationYForHome =
                mControllers.taskbarViewController.mTaskbarIconTranslationYForHome;
        float taskbarHeight = mControllers
                .taskbarActivityContext
                .getDeviceProfile()
                .getTaskbarProfile()
                .getHeight();
        float targetYTranslation = showTaskbarInLauncher ? 0 : taskbarHeight;
        if (animatedValueRequiresAnimationTo(taskbarIconTranslationYForHome,
                targetYTranslation)) {
            float startYTranslation = showUnstashedTaskbar ? targetYTranslation : 0;
            ObjectAnimator taskbarIconsYTranslation =
                    taskbarIconTranslationYForHome.animateToValue(
                            startYTranslation, targetYTranslation);
            taskbarIconsYTranslation.setDuration(duration);
            animatorSet.play(taskbarIconsYTranslation);
        }

        if (isThreeNavButton) {
            AnimatedFloat taskbarNavButtonTranslationY =
                    mControllers.navbarButtonsViewController.getTaskbarNavButtonTranslationY();
            AnimatedFloat taskbarNavButtonTranslationYForInAppDisplay =
                    mControllers.navbarButtonsViewController
                            .getTaskbarNavButtonTranslationYForInAppDisplay();
            DeviceProfile taskbarDp = mControllers.taskbarActivityContext.getDeviceProfile();
            int offsetY = taskbarDp.getTaskbarOffsetY();

            int collapsedHeight =
                    mControllers.taskbarActivityContext.getDefaultTaskbarWindowSize();
            int expandedHeight = Math.max(collapsedHeight,
                    taskbarDp.getTaskbarProfile().getHeight() + offsetY);

            mControllers.taskbarActivityContext.setTaskbarWindowSize(
                    showUnstashedTaskbar ? collapsedHeight : expandedHeight);

            float targetNavButtonTranslation = showUnstashedTaskbar ? 0 : -offsetY;
            float targetNavButtonTranslationForInAppDisplay = showUnstashedTaskbar ? 0 : offsetY;

            if (animatedValueRequiresAnimationTo(taskbarNavButtonTranslationY,
                    targetNavButtonTranslation)
                    || animatedValueRequiresAnimationTo(taskbarNavButtonTranslationYForInAppDisplay,
                    targetNavButtonTranslationForInAppDisplay)) {

                ObjectAnimator taskbarNavButtonTranslateY =
                        taskbarNavButtonTranslationY.animateToValue(targetNavButtonTranslation);
                ObjectAnimator taskbarNavButtonTranslateYForInAppDisplay =
                        taskbarNavButtonTranslationYForInAppDisplay.animateToValue(
                                targetNavButtonTranslationForInAppDisplay);

                taskbarNavButtonTranslateY.setDuration(duration);
                taskbarNavButtonTranslateYForInAppDisplay.setDuration(duration);
                animatorSet.playTogether(taskbarNavButtonTranslateY,
                        taskbarNavButtonTranslateYForInAppDisplay);
            }
        }
    }

    /**
     * Whether the taskbar is aligned with the hotseat in the current/target launcher state.
     *
     * This refers to the intended state - a transition to this state might be in progress.
     */
    public boolean isTaskbarAlignedWithHotseat() {
        if (mControllers.taskbarActivityContext.isTaskbarShowingDesktopTasks()) {
            return false;
        }

        return mLauncherState.isTaskbarAlignedWithHotseat();
    }

    /**
     * Returns if icons should be aligned to hotseat in the current transition
     */
    public boolean isIconAlignedWithHotseat() {
        if (isInLauncher()) {
            boolean isInStashedState = mLauncherState.isTaskbarStashed(mLauncherUiState);
            boolean willStashVisually = isInStashedState
                    && mControllers.taskbarStashController.supportsVisualStashing();
            boolean isTaskbarAlignedWithHotseat = isTaskbarAlignedWithHotseat();
            return isTaskbarAlignedWithHotseat && !willStashVisually;
        } else {
            return false;
        }
    }

    /**
     * Returns if the current Launcher state has hotseat on top of other elemnets.
     */
    public boolean isInHotseatOnTopStates() {
        return mLauncherState != LauncherState.ALL_APPS && !isOverlayShown();
    }

    boolean isInOverviewUi() {
        return mLauncherState.isRecentsViewVisible;
    }

    /**
     * Returns the current mLauncherState. Note that this could represent RecentsState as well, as
     * we convert those to equivalent LauncherStates even if Launcher Activity is not actually in
     * those states (for the case where the state is represented in a separate Window instead).
     */
    public LauncherState getLauncherState() {
        return mLauncherState;
    }

    private void playStateTransitionAnim(AnimatorSet animatorSet, long duration,
            boolean committed) {
        boolean isInStashedState = mLauncherState.isTaskbarStashed(mLauncherUiState);
        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(FLAG_IN_STASHED_LAUNCHER_STATE, isInStashedState);
        Animator stashAnimator = stashController.createApplyStateAnimator(duration);
        if (stashAnimator != null) {
            stashAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    if (isInStashedState && committed) {
                        // Reset hotseat alpha to default
                        mLauncher.setHotseatIconsAlpha(1, ALPHA_CHANNEL_TASKBAR_ALIGNMENT);
                    }
                }

                @Override
                public void onAnimationStart(Animator animation) {
                    float hotseatIconsAlpha =
                            mLauncherUiState.getTaskbarAlignmentChannelAlphaRef().getValue();
                    if (hotseatIconsAlpha > 0) {
                        updateIconAlphaForHome(hotseatIconsAlpha, ALPHA_CHANNEL_TASKBAR_ALIGNMENT);
                    }
                }
            });
            animatorSet.play(stashAnimator);
        }

        // Translate back to 0 at a shorter or same duration as the icon alignment animation.
        // This ensures there is no jump after switching to hotseat, e.g. when swiping up from
        // overview to home. When not in app, we do duration / 2 just to make it feel snappier.
        long resetDuration = mControllers.taskbarStashController.isInApp()
                ? duration
                : duration / 2;
        if (!mControllers.taskbarTranslationController.willAnimateToZeroBefore(resetDuration)
                && (isAnimatingToLauncher() || mLauncherState == LauncherState.NORMAL)) {
            animatorSet.play(mControllers.taskbarTranslationController
                    .createAnimToResetTranslation(resetDuration));
        }
    }

    /** Whether the launcher is considered active. */
    private boolean isInLauncher() {
        return isInLauncher(mState);
    }

    private boolean isVisibleBehindDesktop() {
        return isVisibleBehindDesktop(mState);
    }

    private boolean isVisibleBehindDesktop(int state) {
        if (hasAnyFlag(state, FLAG_AWAKE)) {
            return hasAnyFlag(state, FLAG_VISIBLE_BEHIND_DESKTOP)
                    && !hasAnyFlag(state, FLAG_TRANSITION_TO_ACTIVE);
        } else {
            return hasAnyFlag(state, FLAG_LAUNCHER_WAS_VISIBLE_BEHIND_DESKTOP_WHILE_AWAKE);
        }

    }
    private boolean isInLauncher(int state) {
        if (hasAnyFlag(state, FLAG_AWAKE)) {
            return hasAnyFlag(state, FLAGS_LAUNCHER_ACTIVE);
        } else {
            return hasAnyFlag(state, FLAG_LAUNCHER_WAS_ACTIVE_WHILE_AWAKE);
        }
    }

    protected void stashHotseat(boolean stash) {
        // align taskbar with the hotseat icons before performing any animation
        mControllers.taskbarViewController.setLauncherIconAlignment(/* alignmentRatio = */ 1,
                getDeviceProfile());
        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(FLAG_STASHED_FOR_BUBBLES, stash);
        Runnable swapHotseatWithTaskbar = new Runnable() {
            @Override
            public void run() {
                updateIconAlphaForHome(stash ? 1 : 0, ALPHA_CHANNEL_TASKBAR_STASH);
            }
        };
        if (stash) {
            stashController.applyState();
            // if we stashing the hotseat we need to immediately swap it with the animating taskbar
            swapHotseatWithTaskbar.run();
        } else {
            // if we revert stashing make swap after taskbar animation is complete
            stashController.applyState(/* postApplyAction = */ swapHotseatWithTaskbar);
        }
    }

    protected void unStashHotseatInstantly() {
        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(FLAG_STASHED_FOR_BUBBLES, false);
        stashController.applyState(/* duration = */ 0);
        updateIconAlphaForHome(/* taskbarAlpha = */ 0,
                ALPHA_CHANNEL_TASKBAR_STASH, /* updateTaskbarAlpha = */ false);
    }

    /**
     * Resets and updates the icon alignment.
     */
    protected void resetIconAlignment() {
        mIconAlignment.finishAnimation();
        onIconAlignmentRatioChanged();
    }

    private void onIconAlignmentRatioChanged() {
        float currentValue = mTaskbarAlphaForHome.getValue();
        boolean taskbarWillBeVisible = mIconAlignment.value < 1;
        if (!shouldShowTransientTaskbarAnimation()) {
            final boolean isInLauncher = isInLauncher();
            final boolean isInOverview = mControllers.uiController.isInOverviewUi();
            taskbarWillBeVisible = shouldShowTaskbar(mControllers.taskbarActivityContext,
                    isInLauncher, isInOverview);
        }
        boolean firstFrameVisChanged = (taskbarWillBeVisible && Float.compare(currentValue, 1) != 0)
                || (!taskbarWillBeVisible && Float.compare(currentValue, 0) != 0);

        mControllers.taskbarViewController.setLauncherIconAlignment(
                mIconAlignment.value, getDeviceProfile());
        mControllers.navbarButtonsViewController.updateTaskbarAlignment(mIconAlignment.value);
        // Switch taskbar and hotseat in last frame and if taskbar is not hidden for bubbles
        boolean isHiddenForBubbles = mControllers.taskbarStashController.isHiddenForBubbles();

        updateIconAlphaForHome(taskbarWillBeVisible ? 1 : 0, ALPHA_CHANNEL_TASKBAR_ALIGNMENT,
                /* updateTaskbarAlpha = */ !isHiddenForBubbles);

        // Sync the first frame where we swap taskbar and hotseat.
        //
        // TODO(b/404636836) Refactor the frame sync after turning on enableTaskbarUiThread.
        // Note that if enableTaskbarUiThread() is turned on, the current impl will 1) do thread
        // switching and cause delay in marking the sync group ready and 2) call
        // SurfaceSyncGroup.add() which is not thread safe for one of the taskbar/launcher view
        // on the wrong ui thread.
        if (firstFrameVisChanged
                && mCanSyncViews
                && shouldShowTransientTaskbarAnimation()
                && !Utilities.isRunningInTestHarness()
                && !enableTaskbarUiThread()) {
            mLauncher.synchronizeNextDraw(mControllers.taskbarActivityContext.getDragLayer());
        }
    }

    private void updateIconAlphaForHome(float taskbarAlpha, @HotseatQsbAlphaId int alphaChannel) {
        updateIconAlphaForHome(taskbarAlpha, alphaChannel, /* updateTaskbarAlpha = */ true);
    }

    private void updateIconAlphaForHome(float taskbarAlpha,
            @HotseatQsbAlphaId int alphaChannel,
            boolean updateTaskbarAlpha) {

        if (!shouldShowTransientTaskbarAnimation()) {
            return;
        }

        if (mIsDestroyed) {
            return;
        }
        if (updateTaskbarAlpha) {
            mTaskbarAlphaForHome.setValue(taskbarAlpha);
        }
        boolean hotseatVisible = taskbarAlpha == 0
                || mControllers.taskbarActivityContext.isPhoneMode()
                || (!mControllers.uiController.isHotseatIconOnTopWhenAligned()
                && mIconAlignment.value > 0);
        /*
         * Hide Launcher Hotseat icons when Taskbar icons have opacity. Both icon sets
         * should not be visible at the same time.
         *
         * Checking if isLauncherAnimationRunning running is crucial as user can now swipe to home
         * from desktop mode.
         *
         * Taskbar recreation can be anytime now so we don't want to start transient taskbar
         * animation while user was swiping home from pinned taskbar of desktop mode.
         */
        float targetAlpha = hotseatVisible ? 1 : 0;
        if ((mControllers.taskbarActivityContext.isTransientTaskbar()
                && !mControllers.taskbarDesktopModeController.isLauncherAnimationRunning())
                || mControllers.taskbarActivityContext.showDesktopTaskbarForFreeformDisplay()) {
            updateHotseatIconAlpha(targetAlpha, alphaChannel);
        }
    }

    private void updateHotseatIconAlpha(float targetAlpha, @HotseatQsbAlphaId int alphaChannel) {
        mLauncher.setHotseatIconsAlpha(targetAlpha, alphaChannel);
        if (mIsQsbInline) {
            mLauncher.setHotseatQsbAlpha(targetAlpha, alphaChannel);
        }
    }

    /** Updates launcher home screen appearance accordingly to the bubble bar location. */
    public void onBubbleBarLocationChanged(@Nullable BubbleBarLocation location, boolean animate) {
        if (mControllers.navbarButtonsViewController.shouldSkipBubbleBarLocationUpdate(location)) {
            Log.w(TAG, "Skipping bubble bar location update.");
            return;
        }
        mBubbleBarLocation = location;
        if (location == null) {
            // bubble bar is not present, hence no location, resetting the hotseat
            mLauncher.updateHotseatAndQsbTranslationX(/* targetValue = */ 0, animate, mIsQsbInline);
            mBubbleBarLocation = null;
            return;
        }
        if (!shouldAdjustHotseatOnNavBarLocationUpdate(mControllers.taskbarActivityContext)) {
            return;
        }
        boolean isBubblesOnLeft = location.isOnLeft(isRtl(
                mControllers.taskbarActivityContext.getResources()));
        int targetX = getDeviceProfile()
                .getHotseatTranslationXForNavBar(
                        mControllers.taskbarActivityContext, isBubblesOnLeft);
        mLauncher.updateHotseatAndQsbTranslationX(targetX, animate, mIsQsbInline);
    }

    public boolean isStateTransitionToAllAppsInProgress() {
        return hasAnyFlag(FLAG_LAUNCHER_IN_STATE_TRANSITION) && mLauncherState == ALL_APPS;
    }

    private final class TaskBarRecentsAnimationListener implements
            RecentsAnimationCallbacks.RecentsAnimationListener {
        private final RecentsAnimationCallbacks mCallbacks;
        private final Executor mExecutor;

        TaskBarRecentsAnimationListener(RecentsAnimationCallbacks callbacks, Executor executor) {
            mCallbacks = callbacks;
            mExecutor = executor;
        }

        @Override
        public void onRecentsAnimationCanceled(HashMap<Integer, ThumbnailData> thumbnailDatas) {
            mExecutor.execute(() -> endGestureStateOverride(
                    /* finishedToLauncherVisible= */ isInLauncher(),
                    /* finishedToNonEmptyDesk= */ isVisibleBehindDesktop(),
                    /* canceled= */ true));
        }

        @Override
        public void onRecentsAnimationFinished(RecentsAnimationController controller) {
            mExecutor.execute(() -> {
                boolean isAnyDeskActive = mControllers != null
                        && mControllers.taskbarActivityContext.isInDesktopMode();

                endGestureStateOverride(
                        /* finishedToLauncherVisible= */ controller.getFinishTargetIsLauncher(),
                        /* finishedToDesk= */ isVisibleBehindDesktop() || isAnyDeskActive,
                        /* canceled= */ false);
            });
        }

        /**
         * Handles whatever cleanup is needed after the recents animation is completed.
         * NOTE: If {@link #mSkipNextRecentsAnimEnd} is set and we're coming from a non-cancelled
         * path, this will not call {@link #updateStateForRecentsTransition(boolean, boolean)}
         *
         * @param finishedToLauncherVisible {@code true} if the launcher is active in the
         *                                  transition's final state.
         * @param finishedToDesk            True if final transition state is a desk.
         * @param canceled                  {@code true} if the recents animation was canceled
         *                                  instead of
         *                                  finishing to completion
         */
        private void endGestureStateOverride(
                boolean finishedToLauncherVisible,
                boolean finishedToDesk,
                boolean canceled) {
            mCallbacks.removeListener(this);
            mTaskBarRecentsAnimationListener = null;
            RecentsViewInteractor recentsView =
                    mControllers.uiController.getRecentsViewInteractor();
            if (recentsView != null) {
                recentsView.setTaskLaunchListener(null);
                recentsView.setTaskLaunchCancelledRunnable(null);
            }

            if (mSkipNextRecentsAnimEnd && !canceled) {
                mSkipNextRecentsAnimEnd = false;
                return;
            }
            updateStateForRecentsTransition(finishedToLauncherVisible, finishedToDesk);
        }
    }

    /**
     * Updates the visible state immediately to ensure a seamless handoff.
     *
     * @param finishedToLauncherVisible True iff launcher is active.
     * @param finishedToDesk            True if final transition state is a desk.
     */
    private void updateStateForRecentsTransition(
            boolean finishedToLauncherVisible,
            boolean finishedToDesk) {
        // Update the visible state immediately to ensure a seamless handoff
        boolean homeShownBehindDesktop =
                mControllers.taskbarActivityContext.shouldShowHomeBehindDesktop();
        updateStateForFlag(FLAG_TRANSITION_TO_ACTIVE, false);
        updateStateForFlag(FLAG_ACTIVE, finishedToLauncherVisible);
        updateStateForFlag(FLAG_VISIBLE_BEHIND_DESKTOP,
                homeShownBehindDesktop && finishedToDesk);

        applyState();

        TaskbarStashController controller = mControllers.taskbarStashController;
        if (DEBUG) {
            Log.d(TAG, "endGestureStateOverride - FLAG_IN_APP: " + !finishedToLauncherVisible);
        }

        controller.updateStateForFlag(FLAG_IN_APP, !finishedToLauncherVisible);
        controller.updateStateForFlag(FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP,
                homeShownBehindDesktop && finishedToDesk);
        if (mLauncherState == LauncherState.OVERVIEW && mLaunchingTaskFromRecents) {
            controller.updateStateForFlag(FLAG_IN_OVERVIEW, false);
        }

        controller.applyState();
    }

    /**
     * Helper function to run a callback on the RecentsSurfaceManager (if it exists).
     */
    private void runForRecentsSurfaceManager(Consumer<RecentsSurfaceManager> callback) {
        getFromRecentsSurfaceManager(recentsSurfaceManager -> {
            callback.accept(recentsSurfaceManager);
            return null;
        });
    }

    private <T> @Nullable T getFromRecentsSurfaceManager(
            Function<RecentsSurfaceManager, T> function) {
        final TaskbarActivityContext taskbarContext = mControllers.taskbarActivityContext;
        int displayId = taskbarContext.getDisplayId();
        BaseContainerInterface<?, ?> containerInterface = OverviewComponentObserver.INSTANCE.get(
                taskbarContext).getContainerInterface(displayId);
        if (containerInterface == null
                || !(containerInterface.getCreatedContainer() instanceof RecentsSurfaceManager
                recentsSurfaceManager)) {
            return null;
        }
        return function.apply(recentsSurfaceManager);
    }

    private DeviceProfile getDeviceProfile() {
        DeviceProfile dp = mLauncherUiState.getDeviceProfileRef().getValue();
        return dp == null ? mControllers.taskbarActivityContext.getDeviceProfile() : dp;
    }

    private boolean isOverlayShown() {
        return mLauncherUiState.isOverlayShown();
    }

    private static String getStateString(int flags) {
        StringJoiner result = new StringJoiner("|");
        appendFlag(result, flags, FLAG_ACTIVE, "flag_active");
        appendFlag(result, flags, FLAG_VISIBLE_BEHIND_DESKTOP, "flag_visible_behind_desktop");
        appendFlag(result, flags, FLAG_TRANSITION_TO_ACTIVE, "transition_to_active");
        appendFlag(result, flags, FLAG_LAUNCHER_IN_STATE_TRANSITION,
                "launcher_in_state_transition");
        appendFlag(result, flags, FLAG_AWAKE, "awake");
        appendFlag(result, flags, FLAG_LAUNCHER_WAS_ACTIVE_WHILE_AWAKE,
                "was_active_while_awake");
        appendFlag(result, flags, FLAG_DEVICE_LOCKED, "device_locked");
        appendFlag(result, flags, FLAG_TASKBAR_HIDDEN, "taskbar_hidden");
        return result.toString();
    }

    protected void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(prefix + "TaskbarLauncherStateController:");
        pw.println(String.format(
                "%s\tmIconAlignment=%.2f",
                prefix,
                mIconAlignment.value));
        pw.println(String.format(
                "%s\tmTaskbarBackgroundAlpha=%.2f", prefix, mTaskbarBackgroundAlpha.value));
        pw.println(String.format(
                "%s\tmTaskbarAlphaForHome=%.2f", prefix, mTaskbarAlphaForHome.getValue()));
        pw.println(String.format("%s\tmPrevState=%s", prefix,
                mPrevState == null ? null : getStateString(mPrevState)));
        pw.println(String.format("%s\tmState=%s", prefix, getStateString(mState)));
        pw.println(String.format("%s\tmLauncherState=%s", prefix, mLauncherState));
        pw.println(String.format(
                "%s\tmIsAnimatingToLauncher=%b",
                prefix,
                mIsAnimatingToLauncher));
        pw.println(String.format(
                "%s\tmShouldDelayLauncherStateAnim=%b", prefix, mShouldDelayLauncherStateAnim));
    }
}
