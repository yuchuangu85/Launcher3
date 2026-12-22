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
import static com.android.launcher3.QuickstepTransitionManager.TASKBAR_TO_APP_DURATION;
import static com.android.launcher3.QuickstepTransitionManager.TRANSIENT_TASKBAR_TRANSITION_DURATION;
import static com.android.launcher3.QuickstepTransitionManager.getTaskbarToHomeDuration;
import static com.android.launcher3.statemanager.BaseState.FLAG_NON_INTERACTIVE;
import static com.android.launcher3.taskbar.TaskbarLauncherStateController.FLAG_ACTIVE;
import static com.android.launcher3.taskbar.TaskbarLauncherStateController.FLAG_VISIBLE_BEHIND_DESKTOP;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IGNORE_IN_APP;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_STASHED_IN_OVERVIEW_FOR_TRANSLUCENT_APP;
import static com.android.launcher3.taskbar.navbutton.SetupNavLayoutterKt.GLIF_EXPRESSIVE_LIGHT_THEME;
import static com.android.launcher3.taskbar.navbutton.SetupNavLayoutterKt.GLIF_EXPRESSIVE_THEME;
import static com.android.launcher3.taskbar.navbutton.SetupNavLayoutterKt.SUW_THEME_SYSTEM_PROPERTY;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;
import static com.android.quickstep.interaction.AllSetActivity.ALL_SET_SWIPE_THRESHOLD_FOR_WORKSPACE_ANIM;
import static com.android.wm.shell.Flags.fixBubbleBarOverlapWithGeminiFloaty;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.os.SystemProperties;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.app.animation.Interpolators;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.LauncherInteractor;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherState;
import com.android.launcher3.LauncherUiState;
import com.android.launcher3.Utilities;
import com.android.launcher3.anim.AnimatedFloat;
import com.android.launcher3.logging.InstanceId;
import com.android.launcher3.logging.InstanceIdSequence;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.taskbar.bubbles.BubbleBarController;
import com.android.launcher3.taskbar.bubbles.BubbleControllers;
import com.android.launcher3.util.AsyncAnimator;
import com.android.launcher3.util.ImmediateAnimator;
import com.android.launcher3.util.MultiPropertyFactory;
import com.android.launcher3.util.RunnableList;
import com.android.launcher3.util.SafeCloseable;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.quickstep.GestureState;
import com.android.quickstep.HomeVisibilityState;
import com.android.quickstep.LauncherActivityInterface;
import com.android.quickstep.RecentsAnimationCallbacks;
import com.android.systemui.shared.system.QuickStepContract.SystemUiStateFlags;
import com.android.wm.shell.shared.bubbles.BubbleBarLocation;

import kotlin.Unit;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Set;
import java.util.function.Consumer;

/**
 * A data source which integrates with a Launcher instance
 */
public class LauncherTaskbarUIController extends TaskbarUIController {

    public static final int MINUS_ONE_PAGE_PROGRESS_INDEX = 0;
    public static final int ALL_APPS_PAGE_PROGRESS_INDEX = 1;
    public static final int WIDGETS_PAGE_PROGRESS_INDEX = 2;
    public static final int SYSUI_SURFACE_PROGRESS_INDEX = 3;
    public static final int LAUNCHER_PAUSE_PROGRESS_INDEX = 4;
    public static final int IME_PROGRESS_INDEX = 5;

    public static final int DISPLAY_PROGRESS_COUNT = 6;

    // Subset of the above index values where we should treat the background as solid.
    // This transitions 3 button nav to its in-app color rather than white or black.
    private static final Set<Integer> IN_APP_PROGRESS_INCLUDE_BACKGROUND_COLOR =
            Set.of(ALL_APPS_PAGE_PROGRESS_INDEX);

    private final AnimatedFloat mTaskbarInAppDisplayProgress = new AnimatedFloat(
            this::onInAppDisplayProgressChanged);
    private final MultiPropertyFactory<AnimatedFloat> mTaskbarInAppDisplayProgressMultiProp =
            new MultiPropertyFactory<>(mTaskbarInAppDisplayProgress,
                    AnimatedFloat.VALUE, DISPLAY_PROGRESS_COUNT, Float::max);
    private final AnimatedFloat mLauncherPauseProgress = new AnimatedFloat(
            this::onLauncherPauseProgressUpdate);

    private final LauncherInteractor mLauncher;
    private final LauncherUiState mLauncherUiState;
    private final HomeVisibilityState mHomeState;

    private final DeviceProfile.OnDeviceProfileChangeListener mOnDeviceProfileChangeListener =
            dp -> {
                adjustBubbleBarVerticalCenterForHome(dp.getBubbleBarVerticalCenterForHome());
                adjustHotseatForBubbleBar(isBubbleBarVisible());
                if (mControllers != null && mControllers.taskbarViewController != null) {
                    mControllers.taskbarViewController.onRotationChanged(dp);
                }
            };
    private SafeCloseable mOnDeviceProfileChangeListenerClosable;
    private SafeCloseable mIsOnResumeActivityListenerClosable;
    private final HomeVisibilityState.VisibilityChangeListener mVisibilityChangeListener =
            new HomeVisibilityState.VisibilityChangeListener() {
                @Override
                public boolean handleDesktopVisibilityOnlyChanges() {
                    return true;
                }

                @Override
                public void onHomeVisibilityChanged(boolean isVisible,
                        boolean keyguardGoingAwayOrWaking,
                        boolean behindDesktop,
                        boolean skipHomeRevealAnimation) {

                    getTaskbarUiThread().execute(
                            () -> {
                                boolean isVisibleBehindDesktop = behindDesktop || (
                                        mControllers != null && mControllers.taskbarActivityContext
                                                .shouldShowHomeBehindDesktop()
                                                && isAnyDeskActive());
                                onLauncherVisibilityChanged(
                                        isVisible,
                                        isVisible && isVisibleBehindDesktop);
                            });
                }
            };

    // Initialized in init.
    private final TaskbarLauncherStateController
            mTaskbarLauncherStateController = new TaskbarLauncherStateController();

    private RecentsViewContainerInteractor mRecentsViewContainerInteractor;
    private @Nullable RecentsViewInteractor mRecentsViewInteractor;

    private boolean mIgnoreOverlayUpdateOnHomePress = false;

    public LauncherTaskbarUIController(LauncherInteractor launcher) {
        mLauncher = launcher;
        mLauncherUiState = launcher.getLauncherUiState();
        mHomeState = launcher.getHomeVisibilityState();
    }

    @Override
    protected void init(TaskbarControllers taskbarControllers) {
        super.init(taskbarControllers);

        mTaskbarLauncherStateController.init(mControllers, mLauncher, mLauncherUiState,
                mControllers.getSharedState().sysuiStateFlags, getTaskbarUiThread());

        mRecentsViewContainerInteractor = mLauncher.getRecentsViewContainerInteractor();
        if (mRecentsViewContainerInteractor != null) {
            mRecentsViewContainerInteractor.setTaskbarInteractor(new TaskbarInteractor(this));
        }
        mLauncher.setTaskbarInteractor(new TaskbarInteractor(this));

        mHomeState.addListener(mVisibilityChangeListener);

        onLauncherVisibilityChanged(mHomeState.isHomeVisible(), isLauncherVisibleBehindDesktop(),
                true /* fromInit */);

        onStashedInAppChanged();
        mOnDeviceProfileChangeListenerClosable =
                mLauncherUiState.getDeviceProfileRef().forEach(getTaskbarUiThread(), dp -> {
                    if (dp != null) {
                        mOnDeviceProfileChangeListener.onDeviceProfileChanged(dp);
                    }
            return Unit.INSTANCE;
        });

        mIsOnResumeActivityListenerClosable = mLauncherUiState.isResumedActivityRef().forEach(
                getTaskbarUiThread(), isResumedActivity -> {
                    boolean shouldStashTaskbar = !isResumedActivity
                            && mControllers.taskbarActivityContext.isTransientTaskbar();
                    mControllers.taskbarStashController.updateStateForFlag(
                            FLAG_STASHED_IN_OVERVIEW_FOR_TRANSLUCENT_APP, shouldStashTaskbar);
                    mControllers.taskbarStashController.applyState();
                    mControllers.bubbleControllers.ifPresent(controllers -> {
                        if (!fixBubbleBarOverlapWithGeminiFloaty()) {
                            return;
                        }
                        // this lambda is invoked each time the launcher activity pauses or resumes.
                        // when translucent apps become visible, this is the only trigger we have
                        // to react and stash bubbles, but this will also be called in other cases,
                        // e.g. when swiping up to show taskbar in an app, in which case we don't
                        // want to stash bubbles. so if we're collapsed in an app, just bail.
                        boolean inApp = mControllers.taskbarStashController.isInApp();
                        boolean bubblesExpanded = controllers.bubbleBarViewController.isExpanded();
                        boolean bubblesStashed = controllers.bubbleStashController.isStashed();
                        boolean bubblesCollapsed = !bubblesExpanded && !bubblesStashed;
                        boolean skip = inApp && bubblesCollapsed;
                        if (skip) {
                            return;
                        }
                        if (shouldStashTaskbar) {
                            controllers.bubbleStashController.stashBubbleBar(true /* forced */);
                        } else if (controllers.bubbleStashController.isStashed()) {
                            controllers.bubbleStashController
                                    .showBubbleBar(false /* expandBubbles */);
                        }
                    });
                    return Unit.INSTANCE;
                });

        // Restore the in-app display progress from before Taskbar was recreated.
        float[] prevProgresses = mControllers.getSharedState().inAppDisplayProgressMultiPropValues;
        // Make a copy of the previous progress to set since updating the multiprop will update
        // the property which also calls onInAppDisplayProgressChanged() which writes the current
        // values into the shared state
        prevProgresses = Arrays.copyOf(prevProgresses, prevProgresses.length);
        for (int i = 0; i < prevProgresses.length; i++) {
            mTaskbarInAppDisplayProgressMultiProp.get(i).setValue(prevProgresses[i]);
        }
    }

    private DeviceProfile getDeviceProfile() {
        var dp = mLauncherUiState.getDeviceProfileRef().getValue();
        return dp == null ? mControllers.taskbarActivityContext.getDeviceProfile() : dp;
    }

    @Override
    public boolean isOnHomeScreen() {
        return mHomeState.isHomeVisible() && !mHomeState.isHomeBehindDesktop();
    }

    @Override
    protected void onDestroy() {
        onLauncherVisibilityChanged(false /* isVisible */, false /* visibleBehindDesktop */,
                true /* fromInitOrDestroy */);
        if (mOnDeviceProfileChangeListenerClosable != null) {
            mOnDeviceProfileChangeListenerClosable.close();
        }
        if (mIsOnResumeActivityListenerClosable != null) {
            mIsOnResumeActivityListenerClosable.close();
        }
        mLauncherPauseProgress.cancelAnimation();
        mTaskbarInAppDisplayProgress.cancelAnimation();
        super.onDestroy();
        mTaskbarLauncherStateController.onDestroy();

        mLauncher.setTaskbarInteractor(null);
        if (mRecentsViewInteractor != null) {
            mRecentsViewInteractor.clearSplitSelectionListener();
            mRecentsViewInteractor = null;
        }
        if (mRecentsViewContainerInteractor != null) {
            mRecentsViewContainerInteractor.setTaskbarInteractor(null);
            mRecentsViewContainerInteractor.onDestroy();
        }
        mHomeState.removeListener(mVisibilityChangeListener);
    }

    private void onInAppDisplayProgressChanged() {
        if (mControllers != null) {
            // Update our shared state so we can restore it if taskbar gets recreated.
            for (int i = 0; i < DISPLAY_PROGRESS_COUNT; i++) {
                mControllers.getSharedState().inAppDisplayProgressMultiPropValues[i] =
                        mTaskbarInAppDisplayProgressMultiProp.get(i).getValue();
            }
            // Ensure nav buttons react to our latest state if necessary.
            mControllers.navbarButtonsViewController.updateNavButtonTranslationY();
        }
    }

    @Override
    protected boolean isTaskbarTouchable() {
        // Touching down during animation to Hotseat will end the transition and allow the touch to
        // go through to the Hotseat directly.
        return !isAnimatingToHotseat();
    }

    public void setShouldDelayLauncherStateAnim(boolean shouldDelayLauncherStateAnim) {
        mTaskbarLauncherStateController.setShouldDelayLauncherStateAnim(
                shouldDelayLauncherStateAnim);
    }

    @Override
    public void stashHotseat(boolean stash) {
        mTaskbarLauncherStateController.stashHotseat(stash);
    }

    @Override
    public void unStashHotseatInstantly() {
        mTaskbarLauncherStateController.unStashHotseatInstantly();
    }

    /**
     * Adds the Launcher resume animator to the given animator set.
     *
     * This should be used to run a Launcher resume animation whose progress matches a
     * swipe progress.
     *
     * @param placeholderDuration a placeholder duration to be used to ensure all full-length
     *                            sub-animations are properly coordinated. This duration should not
     *                            actually be used since this animation tracks a swipe progress.
     */
    protected void addLauncherVisibilityChangedAnimation(AnimatorSet animation,
            int placeholderDuration) {
        animation.play(onLauncherVisibilityChanged(
                /* isVisible= */ true,
                /* visibleBehindDesktop= */false,
                /* fromInit= */ false,
                /* startAnimation= */ false,
                placeholderDuration));
    }

    protected void addWorkspaceRevealAnim(AnimatorSet as, int duration) {
        String SUWTheme = SystemProperties.get(SUW_THEME_SYSTEM_PROPERTY, "");
        boolean isExpressiveTheme = SUWTheme.equals(GLIF_EXPRESSIVE_THEME)
                || SUWTheme.equals(GLIF_EXPRESSIVE_LIGHT_THEME);
        if (!isExpressiveTheme) {
            return;
        }
        ValueAnimator autoPlayAnimator = ValueAnimator.ofFloat(0f, 1f);
        autoPlayAnimator.setDuration(duration);
        autoPlayAnimator.setInterpolator(Interpolators.LINEAR);
        autoPlayAnimator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            private boolean mCanAutoPlay = true;
            @Override
            public void onAnimationUpdate(ValueAnimator valueAnimator) {
                if (mCanAutoPlay && valueAnimator.getAnimatedFraction()
                        > ALL_SET_SWIPE_THRESHOLD_FOR_WORKSPACE_ANIM) {
                    mLauncher.startScalingWorkspaceRevealAnim(true, false);
                    mCanAutoPlay = false;
                }
            }
        });
        as.play(autoPlayAnimator);
    }

    /**
     * Closes any open floating views in the Launcher activity.
     */
    @Override
    protected void closeOpenLauncherViews() {
        mLauncher.closeOpenViews();
    }

    /**
     * Should be called from onResume() and onPause(), and animates the Taskbar accordingly.
     */
    @Override
    public void onLauncherVisibilityChanged(boolean isVisible) {
        onLauncherVisibilityChanged(isVisible, isVisible
                && (mHomeState.isHomeBehindDesktop() || isAnyDeskActive()));
    }

    private void onLauncherVisibilityChanged(boolean isVisible, boolean visibleBehindDesktop) {
        if (mControllers == null) {
            return;
        }

        onInAppDisplayProgressChanged();
        onLauncherVisibilityChanged(isVisible,  visibleBehindDesktop, false /* fromInit */);
    }

    private void onLauncherVisibilityChanged(boolean isVisible, boolean visibleBehindDesktop,
            boolean fromInitOrDestroy) {
        if (mControllers == null) {
            return;
        }
        onLauncherVisibilityChanged(
                isVisible,
                visibleBehindDesktop,
                fromInitOrDestroy,
                /* startAnimation= */ true,
                getTaskbarAnimationDuration(isVisible));
    }

    private int getTaskbarAnimationDuration(boolean isVisible) {
        // fast animation duration since we will not be playing workspace reveal animation.
        boolean shouldOverrideToFastAnimation = !isHotseatIconOnTopWhenAligned();
        boolean isPersistent =
                mControllers.taskbarActivityContext.getTaskbarFeatureEvaluator().isPersistent();
        if (isVisible || isPersistent) {
            return getTaskbarToHomeDuration(shouldOverrideToFastAnimation, isPersistent);
        } else {
            return (mControllers.taskbarActivityContext.isTransientTaskbar())
                    ? TRANSIENT_TASKBAR_TRANSITION_DURATION : TASKBAR_TO_APP_DURATION;
        }
    }

    @Nullable
    private Animator onLauncherVisibilityChanged(
            boolean isVisible, boolean visibleBehindDesktop, boolean fromInitOrDestroy,
            boolean startAnimation, int duration) {
        // Launcher is resumed during the swipe-to-overview gesture under shell-transitions, so
        // avoid updating taskbar state in that situation (when it's non-interactive -- or
        // "background") to avoid premature animations.
        LauncherState state = mTaskbarLauncherStateController.getLauncherState();
        boolean nonInteractiveState = state.hasFlag(FLAG_NON_INTERACTIVE)
                && !state.isTaskbarAlignedWithHotseat();
        boolean isActive = isVisible && !visibleBehindDesktop;
        if (isActive && (nonInteractiveState || mSkipLauncherVisibilityChange)) {
            return null;
        }

        mTaskbarLauncherStateController.updateStateForFlag(FLAG_ACTIVE, isActive);
        mTaskbarLauncherStateController.updateStateForFlag(
                FLAG_VISIBLE_BEHIND_DESKTOP, visibleBehindDesktop);

        if (fromInitOrDestroy) {
            duration = 0;
        }
        return mTaskbarLauncherStateController.applyState(duration, startAnimation);
    }

    @Override
    public void onStateTransitionCompletedAfterSwipeToHome(LauncherState state) {
        mTaskbarLauncherStateController.onStateTransitionCompletedAfterSwipeToHome(state);
    }

    @Override
    public void refreshResumedState() {
        onLauncherVisibilityChanged(mHomeState.isHomeVisible(), isLauncherVisibleBehindDesktop());
    }

    @Override
    public void adjustHotseatForBubbleBar(boolean isBubbleBarVisible) {
        mLauncher.adjustHotseatForBubbleBar(isBubbleBarVisible);
    }

    private boolean isBubbleBarVisible() {
        BubbleControllers bubbleControllers = mControllers.bubbleControllers.orElse(null);
        return bubbleControllers != null
                && bubbleControllers.bubbleBarViewController.isBubbleBarVisible();
    }

    /**
     * Create Taskbar animation when going from an app to Launcher as part of recents transition.
     * {@inheritDoc}
     */
    @Override
    public ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureState.GestureEndTarget gestureEndTarget,
            long duration,
            @NonNull RecentsAnimationCallbacks callbacks) {
        LauncherActivityInterface activityInterface =
                LauncherActivityInterface.INSTANCE.get(mControllers.taskbarActivityContext);
        return enableTaskbarUiThread() ?
                new AsyncAnimator(getTaskbarUiThread(),
                        MAIN_EXECUTOR,
                        () -> mTaskbarLauncherStateController.createAnimToLauncher(
                                activityInterface.stateFromGestureEndTarget(
                                        gestureEndTarget), callbacks, duration))
                : new ImmediateAnimator(
                        mTaskbarLauncherStateController.createAnimToLauncher(
                                activityInterface.stateFromGestureEndTarget(
                                        gestureEndTarget), callbacks, duration));
    }

    /**
     * Create Taskbar animation to be played alongside the Launcher app launch animation.
     */
    public @Nullable Animator createAnimToApp() {
        TaskbarStashController stashController = mControllers.taskbarStashController;
        stashController.updateStateForFlag(TaskbarStashController.FLAG_IN_APP, true);
        stashController.updateStateForFlag(
                TaskbarStashController.FLAG_IN_APP_WITH_HOME_BEHIND_DESKTOP, false);
        return stashController.createApplyStateAnimator(stashController.getStashDuration());
    }

    /**
     * Temporarily ignore FLAG_IN_APP for app launches to prevent premature taskbar stashing.
     * This is needed because taskbar gets a signal to stash before we actually start the
     * app launch animation.
     */
    public void setIgnoreInAppFlagForSync(boolean enabled) {
        if (mControllers != null) {
            TaskbarStashController stashController = mControllers.taskbarStashController;
            if (stashController != null) {
                stashController.updateStateForFlag(FLAG_IGNORE_IN_APP, enabled);
                if (!enabled) {
                    stashController.applyState();
                }
            }
        }
    }

    public void updateTaskbarLauncherStateGoingHome() {
        mTaskbarLauncherStateController.updateTaskbarLauncherStateGoingHome();
    }

    @Override
    protected void onStashedInAppChanged() {
        mLauncherUiState.setTaskbarStashedInApp(
                mControllers.taskbarStashController.isStashedInApp());
    }

    private void adjustBubbleBarVerticalCenterForHome(int bubbleBarYForHome) {
        mControllers.bubbleControllers.ifPresent(bubbleControllers ->
                bubbleControllers.bubbleStashController
                        .setBubbleBarVerticalCenterForHome(bubbleBarYForHome));
    }

    /**
     * Starts a Taskbar EDU flow, if the user should see one upon launching an application.
     */
    public void showEduOnAppLaunch() {
        if (!shouldShowEduOnAppLaunch()) {
            // Called in case the edu finishes and search edu is still pending
            mControllers.taskbarEduTooltipController.maybeShowSearchEdu();
            return;
        }

        // Persistent features EDU tooltip.
        if (!mControllers.taskbarActivityContext.isTransientTaskbar()) {
            mControllers.taskbarEduTooltipController.maybeShowFeaturesEdu();
            return;
        }

        // Transient swipe EDU tooltip.
        mControllers.taskbarEduTooltipController.maybeShowSwipeEdu();
    }

    /** Will make the next onRecentsAnimationFinished() animation a no-op. */
    public void setSkipNextRecentsAnimEnd() {
        mTaskbarLauncherStateController.setSkipNextRecentsAnimEnd();
    }

    /**
     * Returns {@code true} if a Taskbar education should be shown on application launch.
     */
    public boolean shouldShowEduOnAppLaunch() {
        if (Utilities.isRunningInTestHarness()) {
            return false;
        }

        if (mControllers.taskbarActivityContext.isDesktopFormFactor()) {
            return false;
        }

        TaskbarEduTooltipController eduController = mControllers.taskbarEduTooltipController;
        if (eduController.getBlockedBySysuiState()) {
            return false;
        }
        return eduController.getHasFeaturesEduToShow();
    }

    @Override
    public void onTaskbarIconLaunched(ItemInfo item) {
        super.onTaskbarIconLaunched(item);
        InstanceId instanceId = new InstanceIdSequence().newInstanceId();
        mLauncher.logAppLaunch(mControllers.taskbarActivityContext.getStatsLogManager(), item,
                instanceId);
    }

    /**
     * Animates Taskbar elements during a transition to a Launcher state that should use in-app
     * layouts.
     *
     * @param progress [0, 1]
     *                 0 => use home layout
     *                 1 => use in-app layout
     */
    public void onTaskbarInAppDisplayProgressUpdate(float progress, int progressIndex) {
        boolean shouldUpdateNavbar = true;
        if (progressIndex == MINUS_ONE_PAGE_PROGRESS_INDEX && mIgnoreOverlayUpdateOnHomePress) {
            // Once we settle back on home, reset to allow updates to the navigation bar again
            if (progress == 0) {
                mIgnoreOverlayUpdateOnHomePress = false;
            } else {
                if (Flags.enableBubbleBarInAppDisplayProgressFix()) {
                    shouldUpdateNavbar = false;
                } else {
                    return;
                }
            }
        }
        mTaskbarInAppDisplayProgressMultiProp.get(progressIndex).setValue(progress);
        if (mControllers == null) {
            // This method can be called before init() is called.
            return;
        }

        if (shouldUpdateNavbar && mControllers.uiController.isIconAlignedWithHotseat()) {
            if (!mTaskbarLauncherStateController.isAnimatingToLauncher()) {
                // Only animate the nav buttons while home and not animating home, otherwise let
                // the TaskbarViewController handle it.
                mControllers.navbarButtonsViewController
                        .getTaskbarNavButtonTranslationYForInAppDisplay()
                        .updateValue(getDeviceProfile().getTaskbarOffsetY()
                                * mTaskbarInAppDisplayProgress.value);
                if (IN_APP_PROGRESS_INCLUDE_BACKGROUND_COLOR.contains(progressIndex)) {
                    mControllers
                            .navbarButtonsViewController
                            .getOnTaskbarBackgroundNavButtonColorOverride()
                            .updateValue(progress);
                }
            }
        }

        if (isBubbleBarEnabled() && progressIndex != IME_PROGRESS_INDEX) {
            float bubbleProgress =
                    Flags.enableBubbleBarInAppDisplayProgressFix()
                            ? getInAppDisplayProgressExcludingIme()
                            : mTaskbarInAppDisplayProgress.value;
            mControllers.bubbleControllers.ifPresent(
                    c -> c.bubbleStashController.setInAppDisplayOverrideProgress(bubbleProgress));
        }
        if (Flags.allAppsSurface() && progressIndex == ALL_APPS_PAGE_PROGRESS_INDEX) {
            mControllers.taskbarAllAppsController.setSlideInProgress(progress);
        }
    }

    private float getInAppDisplayProgressExcludingIme() {
        float max = 0f;
        for (int i = 0; i < DISPLAY_PROGRESS_COUNT; i++) {
            if (i == IME_PROGRESS_INDEX) {
                continue;
            }
            max = Math.max(max, mTaskbarInAppDisplayProgressMultiProp.get(i).getValue());
        }
        return max;
    }

    /** Returns true iff any in-app display progress > 0. */
    public boolean shouldUseInAppLayout() {
        return mTaskbarInAppDisplayProgress.value > 0;
    }

    public boolean isBubbleBarEnabled() {
        return BubbleBarController.isBubbleBarEnabled();
    }

    /** Whether the bubble bar has any bubbles. */
    public boolean hasBubbles() {
        if (mControllers == null) {
            return false;
        }
        if (mControllers.bubbleControllers.isEmpty()) {
            return false;
        }
        return mControllers.bubbleControllers.get().bubbleBarViewController.hasBubbles();
    }

    @Override
    public void onExpandPip() {
        super.onExpandPip();
        mTaskbarLauncherStateController.updateStateForFlag(FLAG_ACTIVE, false);
        mTaskbarLauncherStateController.updateStateForFlag(FLAG_VISIBLE_BEHIND_DESKTOP,
                mControllers.taskbarActivityContext.isInDesktopMode()
                        && mControllers.taskbarActivityContext.shouldShowHomeBehindDesktop());
        mTaskbarLauncherStateController.applyState();
    }

    @Override
    public void updateStateForSysuiFlags(@SystemUiStateFlags long sysuiFlags) {
        mTaskbarLauncherStateController.updateStateForSysuiFlags(sysuiFlags);
    }

    @Override
    public boolean isIconAlignedWithHotseat() {
        return mTaskbarLauncherStateController.isIconAlignedWithHotseat();
    }

    @Override
    public boolean isHotseatIconOnTopWhenAligned() {
        return mTaskbarLauncherStateController.isInHotseatOnTopStates()
                && mTaskbarInAppDisplayProgressMultiProp.get(MINUS_ONE_PAGE_PROGRESS_INDEX)
                    .getValue() == 0;
    }

    @Override
    public boolean isAnimatingToHotseat() {
        return mTaskbarLauncherStateController.isAnimatingToLauncher()
                && isIconAlignedWithHotseat();
    }

    @Override
    public void endAnimationToHotseat() {
        mTaskbarLauncherStateController.resetIconAlignment();
    }

    @Override
    protected boolean isInOverviewUi() {
        return mTaskbarLauncherStateController.isInOverviewUi();
    }

    private boolean isInMinusOneUi() {
        return mTaskbarInAppDisplayProgressMultiProp.get(MINUS_ONE_PAGE_PROGRESS_INDEX).getValue()
                == 1;
    }

    @Override
    public void onTaskbarAllAppsClosed() {
        mLauncher.onTaskbarAllAppsClosed();
    }

    @Override
    protected void toggleAllApps(boolean focusSearch) {
        final boolean isHomeOnlyMode = mControllers != null
                && LauncherPrefs.isHomeOnlyModeEnabled(mControllers.taskbarActivityContext);
        final boolean canToggleHomeAllApps = !Flags.allAppsSurface()
                && !isHomeOnlyMode
                && isLauncherResumed()
                && !mTaskbarLauncherStateController.isInOverviewUi()
                && isLauncherTopResumedActivity();
        if (canToggleHomeAllApps) {
            if (Flags.fixNotificationShadeIntegration() && mControllers != null) {
                mControllers.taskbarActivityContext.collapseSysUiPanels();
            }
            mLauncher.toggleAllApps(focusSearch);
            return;
        }
        super.toggleAllApps(focusSearch);
    }

    private boolean isLauncherResumed() {
        return mLauncherUiState.isResumed();
    }

    private boolean isLauncherTopResumedActivity() {
        return mLauncherUiState.isTopResumedActivityRef().getValue();
    }

    private boolean isLauncherVisibleBehindDesktop() {
        return mHomeState.isHomeVisible()
                && (mHomeState.isHomeBehindDesktop() || isAnyDeskActive());
    }

    private boolean isAnyDeskActive() {
        return mControllers != null && mControllers.taskbarActivityContext.isInDesktopMode();
    }

    @Override
    public boolean isStateTransitionToAllAppsInProgress() {
        if (!Flags.allAppsSurface()) {
            return false;
        }
        return mTaskbarLauncherStateController.isStateTransitionToAllAppsInProgress();
    }

    @Override
    public RecentsViewInteractor getRecentsViewInteractor() {
        RecentsViewInteractor newInteractor =
                mRecentsViewContainerInteractor.getRecentsViewInteractor(mRecentsViewInteractor);
        if (mRecentsViewInteractor != null && mRecentsViewInteractor != newInteractor) {
            mRecentsViewInteractor.clearSplitSelectionListener();
        }
        mRecentsViewInteractor = newInteractor;
        return mRecentsViewInteractor;
    }

    @Override
    protected void onIconLayoutBoundsChanged() {
        mTaskbarLauncherStateController.resetIconAlignment();
    }

    @Override
    public void dumpLogs(String prefix, PrintWriter pw) {
        super.dumpLogs(prefix, pw);

        pw.println(String.format("%s\tTaskbar in-app display progress: %.2f", prefix,
                mTaskbarInAppDisplayProgress.value));
        mTaskbarInAppDisplayProgressMultiProp.dump(
                prefix + "\t\t",
                pw,
                "mTaskbarInAppDisplayProgressMultiProp",
                "MINUS_ONE_PAGE_PROGRESS_INDEX",
                "ALL_APPS_PAGE_PROGRESS_INDEX",
                "WIDGETS_PAGE_PROGRESS_INDEX",
                "SYSUI_SURFACE_PROGRESS_INDEX",
                "LAUNCHER_PAUSE_PROGRESS_INDEX");
        pw.println(String.format("%s\tmRecentsViewContainerInteractor=%s", prefix,
                mRecentsViewContainerInteractor));
        pw.println(String.format("%s\tmIgnoreOverlayUpdateOnHomePress=%b", prefix,
                mIgnoreOverlayUpdateOnHomePress));

        mTaskbarLauncherStateController.dumpLogs(prefix + "\t", pw);
    }

    @Override
    public boolean canAddWorkspaceShortcut() {
        return true;
    }

    @Override
    public void addToWorkspace(
            ItemInfo item, boolean accessibility, @Nullable Consumer<Boolean> callback) {
        mLauncher.addToWorkspace(item, accessibility, callback);
    }

    @Override
    protected String getTaskbarUIControllerName() {
        return "LauncherTaskbarUIController";
    }

    @Override
    public void onBubbleBarLocationAnimated(BubbleBarLocation location) {
        if (mControllers.navbarButtonsViewController.shouldSkipBubbleBarLocationUpdate(location)) {
            android.util.Log.w("LauncherTaskbarUIController",
                    "Skipping bubble bar location update.");
            return;
        }
        mTaskbarLauncherStateController.onBubbleBarLocationChanged(location, /* animate = */ true);
        mLauncher.setBubbleBarLocation(location);
    }

    @Override
    public void onBubbleBarLocationUpdated(BubbleBarLocation location) {
        if (mControllers.navbarButtonsViewController.shouldSkipBubbleBarLocationUpdate(location)) {
            android.util.Log.w("LauncherTaskbarUIController",
                    "Skipping bubble bar location update.");
            return;
        }
        mTaskbarLauncherStateController.onBubbleBarLocationChanged(location, /* animate = */ false);
        mLauncher.setBubbleBarLocation(location);
    }

    @Override
    public void onUnstashTaskbar() {
        // Once taskbar is unstashed, the user cannot return back to the overlay. We can
        // clear it here to set the expected state once the user goes home.
        mLauncher.resetOverlayScroll();
    }

    /**
     * Called when Launcher Activity resumed while staying at home.
     * <p>
     * Shift nav buttons up to at-home position.
     */
    public void onLauncherResume() {
        mLauncherPauseProgress.animateToValue(0.0f).start();
    }

    /**
     * Called when Launcher Activity paused while staying at home.
     * <p>
     * To avoid UI clash between taskbar & bottom sheet, shift nav buttons down to in-app position.
     */
    public void onLauncherPause() {
        mLauncherPauseProgress.animateToValue(1.0f).start();
    }

    /**
     * On launcher stop, avoid animating taskbar & overriding pre-existing animations.
     */
    public void onLauncherStop() {
        mLauncherPauseProgress.cancelAnimation();
        mLauncherPauseProgress.updateValue(0.0f);
    }

    private void onLauncherPauseProgressUpdate() {
        // If we are not aligned with hotseat, setting this will clobber the 3 button nav position.
        // So in that case, treat the progress as 0 instead.
        float pauseProgress = isIconAlignedWithHotseat() ? mLauncherPauseProgress.value : 0;
        onTaskbarInAppDisplayProgressUpdate(pauseProgress, LAUNCHER_PAUSE_PROGRESS_INDEX);
    }

    /**
     * Sets a flag to ignore the next scroll update from the -1 page (overlay).
     * <p>
     * The home button press triggers an immediate animation to the home screen, but
     * the Workspace also starts its own scroll animation which sends conflicting progress
     * updates. This flag ensures we ignore those updates, to prevent a jump in the nav bar.
     */
    @Override
    public void onNavigateHome() {
        if (isInMinusOneUi()) {
            mIgnoreOverlayUpdateOnHomePress = true;
        }
    }

    @Override
    public @Nullable RunnableList getStateTransitionEndList() {
        return mTaskbarLauncherStateController.getTransitionEndList();
    }
}
