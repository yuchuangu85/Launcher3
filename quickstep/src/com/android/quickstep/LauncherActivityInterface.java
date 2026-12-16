/*
 * Copyright (C) 2019 The Android Open Source Project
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
package com.android.quickstep;

import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.app.animation.Interpolators.LINEAR;
import static com.android.launcher3.LauncherState.ALL_APPS;
import static com.android.launcher3.LauncherState.BACKGROUND_APP;
import static com.android.launcher3.LauncherState.NORMAL;
import static com.android.launcher3.LauncherState.OVERVIEW;
import static com.android.launcher3.OverviewFlags.enableDismissWidgetPickerAsSystemDialog;
import static com.android.launcher3.OverviewFlags.enableHomeAsDefaultDeskForRecents;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.MultiPropertyFactory.MULTI_PROPERTY_VALUE;
import static com.android.window.flags.Flags.enableHomeScreenPeeking;

import android.animation.Animator;
import android.content.Context;
import android.graphics.Rect;
import android.view.RemoteAnimationTarget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import com.android.app.displaylib.PerDisplayRepository;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherAnimUtils;
import com.android.launcher3.LauncherState;
import com.android.launcher3.anim.PendingAnimation;
import com.android.launcher3.dagger.LauncherAppSingleton;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.statehandlers.LauncherDepthController;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.states.StateAnimationConfig;
import com.android.launcher3.taskbar.TaskbarInteractor;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.util.ContextTracker.ActivityTracker;
import com.android.launcher3.util.DaggerSingletonObject;
import com.android.launcher3.util.JoinedAnimator;
import com.android.launcher3.util.NavigationMode;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.quickstep.GestureState.GestureEndTarget;
import com.android.quickstep.dagger.QuickstepBaseAppComponent;
import com.android.quickstep.orientation.RecentsPagedOrientationHandler;
import com.android.quickstep.util.AnimatorControllerWithResistance;
import com.android.quickstep.util.ContextInitListener;
import com.android.quickstep.util.LayoutUtils;
import com.android.quickstep.views.RecentsView;
import com.android.systemui.plugins.shared.LauncherOverlayManager;
import com.android.wm.shell.shared.desktopmode.DesktopState;

import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.inject.Inject;

/**
 * {@link BaseActivityInterface} for the in-launcher recents.
 */
@LauncherAppSingleton
public final class LauncherActivityInterface extends
        BaseActivityInterface<LauncherState, QuickstepLauncher> {

    public static final DaggerSingletonObject<LauncherActivityInterface> INSTANCE =
            new DaggerSingletonObject<>(QuickstepBaseAppComponent::getLauncherActivityInterface);

    private final DesktopState mDesktopState;
    private final TopTaskTracker mTopTaskTracker;
    private final SystemUiProxy mSystemUiProxy;
    private final DesktopVisibilityController mDesktopVisibilityController;
    private final ActivityTracker<Launcher> mActivityTracker;

    @Inject
    public LauncherActivityInterface(
            @NonNull DesktopState desktopState,
            @NonNull TopTaskTracker topTaskTracker,
            @NonNull SystemUiProxy systemUiProxy,
            @NonNull PerDisplayRepository<TaskAnimationManager> taskAnimationManagerRepo,
            @NonNull DesktopVisibilityController desktopVisibilityController,
            @NonNull ActivityTracker<Launcher> activityTracker
    ) {
        super(true, OVERVIEW, BACKGROUND_APP, taskAnimationManagerRepo.get(DEFAULT_DISPLAY));
        mDesktopState = desktopState;
        mTopTaskTracker = topTaskTracker;
        mSystemUiProxy = systemUiProxy;
        mDesktopVisibilityController = desktopVisibilityController;
        mActivityTracker = activityTracker;
    }

    @Override
    public int getSwipeUpDestinationAndLength(DeviceProfile dp, Context context, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler) {
        calculateTaskSize(context, dp, outRect, orientationHandler);
        if (dp.isVerticalBarLayout()
                && DisplayController.getNavigationMode(context) != NavigationMode.NO_BUTTON) {
            return dp.isSeascape() ? outRect.left : (dp.getDeviceProperties().getWidthPx() - outRect.right);
        } else {
            return LayoutUtils.getShelfTrackingDistance(context, dp, orientationHandler, this);
        }
    }

    @Override
    public void onSwipeUpToHomeComplete() {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return;
        }
        // When going to home, the state animator we use has SKIP_OVERVIEW because we assume that
        // setRecentsAttachedToAppWindow() will handle animating Overview instead. Thus, at the end
        // of the animation, we should ensure recents is at the correct position for NORMAL state.
        // For example, when doing a long swipe to home, RecentsView may be scaled down. This is
        // relatively expensive, so do it on the next frame instead of critical path.
        MAIN_EXECUTOR.getHandler().post(launcher.getStateManager()::reapplyState);

        launcher.getRootView().setForceHideBackArrow(false);
        notifyRecentsOfOrientation();
    }

    @Override
    public void onAssistantVisibilityChanged(float visibility) {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return;
        }
        launcher.onAssistantVisibilityChanged(visibility);
    }

    @Override
    public AnimationFactory prepareRecentsUI(
            @NonNull QuickstepLauncher container,
            boolean activityVisible,
            Consumer<AnimatorControllerWithResistance> callback) {
        notifyRecentsOfOrientation();
        DefaultAnimationFactory factory = new DefaultAnimationFactory(container, callback) {
            @Override
            protected void createBackgroundToOverviewAnim(QuickstepLauncher activity,
                    PendingAnimation pa) {
                super.createBackgroundToOverviewAnim(activity, pa);

                // Animate the blur and wallpaper zoom
                float fromDepthRatio = BACKGROUND_APP.getDepth(activity);
                float toDepthRatio = OVERVIEW.getDepth(activity);
                pa.addFloat(getDepthController().stateDepth,
                        new LauncherAnimUtils.ClampedProperty<>(
                                MULTI_PROPERTY_VALUE, fromDepthRatio, toDepthRatio),
                        fromDepthRatio, toDepthRatio, LINEAR);
                if (activity.shouldUseWorkspaceFadeAnimation()) {
                    activity.getWorkspace()
                            .setStateWithAnimation(OVERVIEW, new StateAnimationConfig(), pa);
                }
            }
        };

        QuickstepLauncher launcher = factory.initBackgroundStateUI();
        // Since all apps is not visible, we can safely reset the scroll position.
        // This ensures then the next swipe up to all-apps starts from scroll 0.
        launcher.getAppsView().reset(false /* animate */, true /* clearScrim */);
        return factory;
    }

    @Override
    public ContextInitListener<Launcher> createActivityInitListener(
            Predicate<Boolean> onInitListener) {
        return new ContextInitListener<>(
                (activity, alreadyOnHome) -> onInitListener.test(alreadyOnHome),
                mActivityTracker);
    }

    @Override
    public void setOnDeferredActivityLaunchCallback(Runnable r) {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return;
        }
        launcher.setOnDeferredActivityLaunchCallback(r);
    }

    @Override
    @SuppressWarnings("unchecked")
    protected ActivityTracker<QuickstepLauncher> getActivityTracker() {
        return (ActivityTracker) mActivityTracker;
    }

    @Nullable
    @Override
    public LauncherDepthController getDepthController() {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return null;
        }
        return launcher.getDepthController();
    }

    @Nullable
    @Override
    public TaskbarInteractor getTaskbarInteractor() {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return null;
        }
        return launcher.getTaskbarInteractor();
    }

    @Nullable
    @Override
    public RecentsView getVisibleRecentsView() {
        QuickstepLauncher launcher = getVisibleLauncher();
        RecentsView recentsView =
                launcher != null && launcher.getStateManager().getState().isRecentsViewVisible
                        ? launcher.getOverviewPanel() : null;
        if (recentsView == null || (!launcher.hasBeenResumed()
                && recentsView.getRunningTaskViewId() == -1)) {
            // If live tile has ended, return null.
            return null;
        }
        return recentsView;
    }

    @Nullable
    @UiThread
    private QuickstepLauncher getVisibleLauncher() {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return null;
        }
        if (launcher.isStarted() && (isInLiveTileMode() || launcher.hasBeenResumed())) {
            return launcher;
        }
        if (isInMinusOne()) {
            return launcher;
        }
        if (enableDismissWidgetPickerAsSystemDialog()
                && launcher.getActivityComponent().getWidgetPickerTracker().isWidgetPickerOpen()) {
            return launcher;
        }

        return null;
    }

    @Override
    public boolean switchToRecentsIfLauncherIsVisible(Animator.AnimatorListener animatorListener) {
        QuickstepLauncher launcher = getVisibleLauncher();
        if (launcher == null) {
            return false;
        }
        if ((mDesktopState.shouldShowHomeBehindDesktop(launcher.getDisplayId())
                || enableHomeScreenPeeking())
                && isInDesktopMode(launcher.getDisplayId())) {
            return false;
        }
        if (isInLiveTileMode()) {
            RecentsView recentsView = getVisibleRecentsView();
            if (recentsView == null) {
                return false;
            }
        }

        closeOverlay();
        launcher.getStateManager().goToState(OVERVIEW,
                launcher.getStateManager().shouldAnimateStateChange(),
                animatorListener);
        return true;
    }

    private boolean isInDesktopMode(int displayId) {
        if (enableHomeAsDefaultDeskForRecents()) {
            return mTopTaskTracker
                    .getCachedTopTask(/* filterOnlyVisibleRecents= */ false, displayId)
                    .isDesktopTask();
        } else {
            return mDesktopVisibilityController.isInDesktopMode(displayId);
        }
    }


    @Override
    public void onExitOverview(Runnable exitRunnable) {
        final StateManager<LauncherState, Launcher> stateManager =
                getCreatedContainer().getStateManager();
        stateManager.addStateListener(
                new StateManager.StateListener<LauncherState>() {
                    @Override
                    public void onStateTransitionComplete(LauncherState toState) {
                        // Are we going from Recents to Workspace?
                        if (toState == LauncherState.NORMAL) {
                            exitRunnable.run();
                            notifyRecentsOfOrientation();
                            stateManager.removeStateListener(this);
                        }
                    }
                });
    }

    private void notifyRecentsOfOrientation() {
        // reset layout on swipe to home
        ((RecentsView) getCreatedContainer().getOverviewPanel()).reapplyActiveRotation();
    }

    @Override
    public Rect getOverviewWindowBounds(Rect homeBounds, RemoteAnimationTarget target) {
        return homeBounds;
    }

    private boolean isInMinusOne() {
        QuickstepLauncher launcher = getCreatedContainer();

        return launcher != null
                && launcher.getStateManager().getState() == NORMAL
                && !launcher.isStarted()
                && mTopTaskTracker.getCachedTopTask(false, launcher.getDisplayId()).isHomeTask();
    }

    @Override
    public void onLaunchTaskFailed() {
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return;
        }
        launcher.getStateManager().goToState(OVERVIEW);
    }

    @Override
    public void closeOverlay() {
        super.closeOverlay();
        QuickstepLauncher launcher = getCreatedContainer();
        if (launcher == null) {
            return;
        }
        LauncherOverlayManager om = launcher.getOverlayManager();
        if (!mSystemUiProxy.getHomeVisibilityState().isHomeVisible()) {
            om.hideOverlay(false /* animate */);
        } else {
            om.hideOverlay(150);
        }
    }

    @Override
    public @Nullable ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureEndTarget endTarget,
            long duration,
            @Nullable RecentsAnimationCallbacks callbacks) {
        TaskbarInteractor interactor = getTaskbarInteractor();
        ThreadedAnimator superAnimator = super.getParallelAnimationToGestureEndTarget(
                endTarget, duration, callbacks);
        if (interactor == null || callbacks == null) {
            return superAnimator;
        }
        ThreadedAnimator taskbarAnimator = interactor
                .getParallelAnimationToGestureEndTarget(endTarget, duration, callbacks);
        if (superAnimator == null) {
            return taskbarAnimator;
        } else if (taskbarAnimator == null) {
            return superAnimator;
        } else {
            return new JoinedAnimator(superAnimator, taskbarAnimator);
        }
    }

    @Override
    protected int getOverviewScrimColorForState(QuickstepLauncher activity, LauncherState state) {
        return state.getWorkspaceScrimColor(activity);
    }

    @Override
    public LauncherState stateFromGestureEndTarget(@NonNull GestureEndTarget endTarget) {
        return switch (endTarget) {
            case RECENTS -> OVERVIEW;
            case NEW_TASK, LAST_TASK -> BACKGROUND_APP;
            case ALL_APPS -> ALL_APPS;
            default -> NORMAL;
        };
    }

    @Override
    public boolean isLauncherOverlayShowing() {
        Launcher launcher = mActivityTracker.getCreatedContext();

        return launcher != null && launcher.getWorkspace().isOverlayShown();
    }
}
