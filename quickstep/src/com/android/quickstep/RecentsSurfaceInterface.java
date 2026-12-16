/*
 * Copyright (C) 2024 The Android Open Source Project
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
import static com.android.app.animation.Interpolators.clampToProgress;
import static com.android.launcher3.OverviewFlags.enableRecentsTransitionTuning;
import static com.android.launcher3.util.MultiPropertyFactory.MULTI_PROPERTY_VALUE;
import static com.android.launcher3.util.NavigationMode.NO_BUTTON;
import static com.android.quickstep.fallback.RecentsState.BACKGROUND_APP;
import static com.android.quickstep.fallback.RecentsState.DEFAULT;
import static com.android.quickstep.fallback.RecentsState.HIDDEN;
import static com.android.quickstep.views.RecentsView.FULLSCREEN_PROGRESS;
import static com.android.quickstep.views.RecentsView.RECENTS_SCALE_PROPERTY;
import static com.android.quickstep.views.RecentsView.TASK_SECONDARY_TRANSLATION;
import static com.android.quickstep.views.RecentsViewUtils.DESKTOP_BACKGROUND_ALPHA;

import android.animation.Animator;
import android.content.Context;
import android.graphics.Rect;
import android.util.Log;
import android.view.RemoteAnimationTarget;
import android.view.SurfaceControl;
import android.view.View;
import android.view.ViewRootImpl;
import android.window.InputTransferToken;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.BaseActivity;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherAnimUtils;
import com.android.launcher3.anim.AnimatorPlaybackController;
import com.android.launcher3.anim.PendingAnimation;
import com.android.launcher3.dagger.DisplayId;
import com.android.launcher3.dagger.PerDisplayCleanupTask;
import com.android.launcher3.dagger.PerDisplaySingleton;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.secondarydisplay.SecondaryDisplayLauncher;
import com.android.launcher3.statehandlers.DepthController;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.taskbar.TaskbarInteractor;
import com.android.launcher3.util.ContextTracker;
import com.android.launcher3.util.ContextTracker.ActivityTracker;
import com.android.launcher3.util.JoinedAnimator;
import com.android.launcher3.util.ListenableRef;
import com.android.launcher3.util.MutableListenableRef;
import com.android.launcher3.util.NavigationMode;
import com.android.launcher3.util.SafeCloseable;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.quickstep.GestureState.GestureEndTarget;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.orientation.RecentsPagedOrientationHandler;
import com.android.quickstep.util.AnimatorControllerWithResistance;
import com.android.quickstep.util.ContextInitListener;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.quickstep.window.RecentsSurfaceTracker;
import com.android.systemui.shared.recents.model.ThumbnailData;

import java.util.HashMap;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

import javax.inject.Inject;

/**
 * {@link BaseContainerInterface} for the {@link RecentsSurfaceManager}.
 */
@PerDisplaySingleton
public final class RecentsSurfaceInterface extends
        BaseContainerInterface<RecentsState, RecentsSurfaceManager> {

    private static final String TAG = "RecentsSurfaceInterface";

    @NonNull private final ActivityTracker<BaseActivity> mLauncherActivityTracker;
    private final PerDisplayCleanupTask mCleanupTask;
    private final int mDisplayId;

    @NonNull private final RecentsSurfaceTracker mRecentsSurfaceTracker;
    @NonNull private final MutableListenableRef<RecentsSurfaceManager> mRecentsSurfaceManager =
            new MutableListenableRef<>(null);

    @NonNull private RecentsState mTargetState = BACKGROUND_APP;

    @Nullable private MutableListenableRef<InputTransferToken> mHostInputTransferTokenRef;

    @Inject
    public RecentsSurfaceInterface(
            @NonNull RecentsSurfaceTracker recentsSurfaceTracker,
            @NonNull TaskAnimationManager taskAnimationManager,
            @NonNull ActivityTracker<Launcher> launcherActivityTracker,
            @NonNull ActivityTracker<SecondaryDisplayLauncher> secondaryDisplayLauncherTracker,
            @NonNull PerDisplayCleanupTask cleanupTask,
            @DisplayId int displayId) {
        super(BACKGROUND_APP, taskAnimationManager);
        mLauncherActivityTracker = (ActivityTracker<BaseActivity>) (displayId == DEFAULT_DISPLAY
                ? launcherActivityTracker : secondaryDisplayLauncherTracker);
        mCleanupTask = cleanupTask;
        mDisplayId = displayId;
        mRecentsSurfaceTracker = recentsSurfaceTracker;
    }

    /** 2 */
    @Override
    public int getSwipeUpDestinationAndLength(DeviceProfile dp, Context context, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler) {
        calculateTaskSize(context, dp, outRect, orientationHandler);
        if (dp.isVerticalBarLayout() && DisplayController.getNavigationMode(context) != NO_BUTTON) {
            return dp.isSeascape()
                    ? outRect.left : (dp.getDeviceProperties().getWidthPx() - outRect.right);
        } else {
            return dp.getDeviceProperties().getHeightPx() - outRect.bottom;
        }
    }

    /** 5 */
    @Override
    public void onAssistantVisibilityChanged(float visibility) {
        // This class becomes active when the screen is locked.
        // Rather than having it handle assistant visibility changes, the assistant visibility is
        // set to zero prior to this class becoming active.
    }

    /** 6 */
    @Override
    public AnimationFactory<RecentsState, RecentsSurfaceManager> prepareRecentsUI(
            @NonNull RecentsSurfaceManager container,
            boolean activityVisible,
            Consumer<AnimatorControllerWithResistance> callback) {
        notifyRecentsOfOrientation(container);
        DefaultAnimationFactory factory =
                new DefaultAnimationFactory(container, callback) {
                    @Override
                    protected void createBackgroundToOverviewAnim(
                            RecentsSurfaceManager container, PendingAnimation pa) {
                        super.createBackgroundToOverviewAnim(container, pa);
                        if (container.getDepthController() == null) {
                            return;
                        }

                        // Animate the blur and wallpaper zoom
                        float fromDepthRatio = BACKGROUND_APP.getDepth(container);
                        float toDepthRatio = DEFAULT.getDepth(container);
                        pa.addFloat(container.getDepthController().stateDepth,
                                new LauncherAnimUtils.ClampedProperty<>(
                                        MULTI_PROPERTY_VALUE, fromDepthRatio, toDepthRatio),
                                fromDepthRatio, toDepthRatio, LINEAR);
                    }
                };
        factory.initBackgroundStateUI();
        return factory;
    }

    @Override
    public ContextInitListener<RecentsSurfaceManager> createActivityInitListener(
            Predicate<Boolean> onInitListener) {
        return new ContextInitListener<>(
                (activity, alreadyOnHome) -> onInitListener.test(alreadyOnHome),
                mRecentsSurfaceTracker);
    }

    @NonNull
    @Override
    public ListenableRef<RecentsSurfaceManager> getContainerRef() {
        return mRecentsSurfaceManager;
    }

    @Nullable
    @Override
    public RecentsSurfaceManager getCreatedContainer() {
        return mRecentsSurfaceManager.getValue();
    }


    @Override
    public TaskbarInteractor getTaskbarInteractor() {
        RecentsSurfaceManager container = getCreatedContainer();
        return container == null ? null : container.getTaskbarInteractor();
    }

    @Override
    public Rect getOverviewWindowBounds(Rect homeBounds, RemoteAnimationTarget target) {
        // TODO: Remove this once b/77875376 is fixed
        return target.screenSpaceBounds;
    }

    @Nullable
    @Override
    public <T extends RecentsView<?, ?>> T getVisibleRecentsView() {
        RecentsSurfaceManager container = getCreatedContainer();
        if (container == null || !container.isStarted()) {
            return null;
        }
        return container.getOverviewPanel();
    }

    @Override
    public boolean switchToRecentsIfLauncherIsVisible(Animator.AnimatorListener animatorListener) {
        return false;
    }

    @Override
    protected int getOverviewScrimColorForState(RecentsSurfaceManager container,
                                                RecentsState state) {
        return state.getScrimColor(container.asContext());
    }

    @Override
    public void onExitOverview(Runnable exitRunnable) {
        RecentsSurfaceManager container = getCreatedContainer();
        final StateManager<RecentsState, RecentsSurfaceManager> stateManager =
                container != null ? container.getStateManager() : null;
        if (stateManager == null || stateManager.getState() == HIDDEN) {
            exitRunnable.run();
            notifyRecentsOfOrientation();
            return;
        }

        stateManager.addStateListener(
                new StateManager.StateListener<>() {
                    @Override
                    public void onStateTransitionComplete(RecentsState toState) {
                        // Are we going from Recents to Workspace?
                        if (toState == HIDDEN) {
                            exitRunnable.run();
                            notifyRecentsOfOrientation();
                            stateManager.removeStateListener(this);
                        }
                    }
                });
    }

    @Override
    public void onLaunchTaskFailed() {
        RecentsSurfaceManager container = getCreatedContainer();
        if (container == null) {
            return;
        }
        container.getStateManager().goToState(DEFAULT);
    }

    @Override
    public RecentsState stateFromGestureEndTarget(@NonNull GestureEndTarget endTarget) {
        return switch (endTarget) {
            case RECENTS -> DEFAULT;
            case NEW_TASK, LAST_TASK -> BACKGROUND_APP;
            default -> HIDDEN;
        };
    }

    @Override
    public @Nullable ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureEndTarget endTarget,
            long duration,
            @Nullable RecentsAnimationCallbacks callbacks) {
        TaskbarInteractor taskbarInteractor = getTaskbarInteractor();
        ThreadedAnimator superAnimator = super.getParallelAnimationToGestureEndTarget(
                endTarget, duration, callbacks);
        if (taskbarInteractor == null || callbacks == null) {
            return superAnimator;
        }
        ThreadedAnimator taskbarAnimator =
                taskbarInteractor.getParallelAnimationToGestureEndTarget(
                        endTarget, duration, callbacks);
        if (taskbarAnimator == null) {
            return superAnimator;
        }
        if (superAnimator == null) {
            return taskbarAnimator;
        }
        return new JoinedAnimator(superAnimator, taskbarAnimator);
    }

    @Override
    @Nullable
    public DepthController<RecentsState, RecentsSurfaceManager> getDepthController() {
        RecentsSurfaceManager container = getCreatedContainer();
        return container == null ? null : container.getDepthController();
    }

    @Override
    public boolean isLauncherOverlayShowing() {
        if (mDisplayId != DEFAULT_DISPLAY) return false;
        Launcher launcher = mLauncherActivityTracker.getCreatedContext();

        return launcher != null && launcher.getWorkspace().isOverlayShown();
    }

    @Override
    public void updateDisallowBack() {
        super.updateDisallowBack();
        if (mDisplayId != DEFAULT_DISPLAY) return;
        Launcher launcher = mLauncherActivityTracker.getCreatedContext();
        if (launcher == null) {
            return;
        }
        launcher.updateDisallowBack();
    }

    @Override
    public boolean shouldHandleBackGesture() {
        RecentsSurfaceManager container = getCreatedContainer();
        return container != null && container.isStarted();
    }

    public boolean isResumed() {
        return isStarted();
    }

    public boolean isStarted() {
        RecentsSurfaceManager container = getCreatedContainer();
        return container != null && container.isStarted();
    }

    public void setRecentsSurfaceManager(@Nullable RecentsSurfaceManager recentsSurfaceManager) {
        mRecentsSurfaceManager.dispatchValue(recentsSurfaceManager);
    }

    @Nullable
    public SurfaceControl getOverviewOverlay() {
        RecentsSurfaceManager container = getCreatedContainer();
        return container == null ? null : container.getOverviewOverlay();
    }

    private void notifyRecentsOfOrientation() {
        notifyRecentsOfOrientation(getCreatedContainer());
    }

    private void notifyRecentsOfOrientation(@Nullable RecentsSurfaceManager container) {
        if (container == null) {
            return;
        }
        // reset layout on swipe to home
        ((RecentsView) container.getOverviewPanel()).reapplyActiveRotation();
    }

    /**
     * Closes any overlays.
     */
    public void closeOverlay() {
        Optional.ofNullable(getTaskbarInteractor()).ifPresent(
                TaskbarInteractor::hideOverlayWindow);
    }

    public void switchRunningTaskViewToScreenshot(
            HashMap<Integer, ThumbnailData> thumbnailDatas, Runnable runnable) {
        RecentsSurfaceManager container = getCreatedContainer();
        if (container == null) {
            return;
        }
        RecentsView recentsView = container.getOverviewPanel();
        if (recentsView == null) {
            if (runnable != null) {
                runnable.run();
            }
            return;
        }
        recentsView.switchToScreenshot(thumbnailDatas, runnable);
    }

    @NonNull
    public ListenableRef<InputTransferToken> getLauncherInputTransferToken() {
        if (mHostInputTransferTokenRef != null) {
            return mHostInputTransferTokenRef;
        }
        mHostInputTransferTokenRef = new MutableListenableRef<>(null);
        ContextTracker.SchedulerCallback<BaseActivity> initCallback = (context, isHomeStarted) -> {
            View rootView = context.getRootView();
            if (rootView == null) {
                Log.e(TAG, "Context init callback ran with null root view");
                return true;
            }
            ViewRootImpl viewRootImpl = rootView.getViewRootImpl();
            if (viewRootImpl == null) {
                Log.e(TAG, "Context init callback ran with null view root impl");
                return true;
            }
            View.OnAttachStateChangeListener onAttachStateChangeListener =
                    new View.OnAttachStateChangeListener() {
                        @Override
                        public void onViewAttachedToWindow(@NonNull View v) {
                            mHostInputTransferTokenRef.dispatchValue(
                                    viewRootImpl.getInputTransferToken());
                        }

                        @Override
                        public void onViewDetachedFromWindow(@NonNull View v) {
                            mHostInputTransferTokenRef.dispatchValue(null);
                        }
                    };
            SafeCloseable cleanUpCallback = () -> {
                Log.i(TAG, "Cleaning up mHostInputTransferTokenRef at displayId=" + mDisplayId);
                rootView.removeOnAttachStateChangeListener(onAttachStateChangeListener);
                if (mHostInputTransferTokenRef != null) {
                    mHostInputTransferTokenRef.dispatchValue(null);
                    mHostInputTransferTokenRef = null;
                }
            };

            mHostInputTransferTokenRef.dispatchValue(
                    rootView.isAttachedToWindow() ? viewRootImpl.getInputTransferToken() : null);

            rootView.addOnAttachStateChangeListener(onAttachStateChangeListener);
            mCleanupTask.addCloseable(cleanUpCallback);
            context.closeOnDestroy(cleanUpCallback);

            return false;
        };

        mLauncherActivityTracker.registerCallback(
                initCallback,
                "BaseWindowInterface.getLauncherInputTransferToken: displayId=" + mDisplayId);
        mCleanupTask.addTask(() -> mLauncherActivityTracker.unregisterCallback(
                initCallback, "Cleaning up BaseWindowInterface at displayId=" + mDisplayId));

        return mHostInputTransferTokenRef;
    }

    /**
     * todo: Create an abstract animation factory to handle both activity and window implementations
     * todo: move new factory into BaseContainerInterface and cleanup.
     */

    class DefaultAnimationFactory implements AnimationFactory<RecentsState, RecentsSurfaceManager> {

        private final RecentsSurfaceManager mContainer;
        private final RecentsState mStartState;
        private final Consumer<AnimatorControllerWithResistance> mCallback;

        private boolean mIsAttachedToWindow;
        private boolean mHasEverAttachedToWindow;

        DefaultAnimationFactory(@NonNull RecentsSurfaceManager container,
                Consumer<AnimatorControllerWithResistance> callback) {
            mContainer = container;
            mCallback = callback;

            mStartState = mContainer.getStateManager().getState();
        }

        protected RecentsSurfaceManager initBackgroundStateUI() {
            RecentsState resetState = mStartState;
            if (mStartState.shouldDisableRestore()) {
                resetState = mContainer.getStateManager().getRestState();
            }
            mContainer.getStateManager().setRestState(resetState);
            mContainer.getStateManager().goToState(mBackgroundState, false);
            onInitBackgroundStateUI();
            return mContainer;
        }

        @Override
        public void createContainerInterface(
                long transitionLength, boolean runningOverHome, boolean isTrackpad) {
            PendingAnimation pa = new PendingAnimation(transitionLength * 2);
            createBackgroundToOverviewAnim(mContainer, pa);
            AnimatorPlaybackController controller = pa.createPlaybackController();
            mContainer.getStateManager().setCurrentUserControlledAnimation(controller);

            // Since we are changing the start position of the UI, reapply the state, at the end
            controller.setEndAction(() -> {
                mContainer.getStateManager().goToState(
                        controller.getInterpolatedProgress() > 0.5 ? mTargetState
                                : mBackgroundState,
                        /* animated= */ false);
            });

            RecentsView recentsView = mContainer.getOverviewPanel();
            AnimatorControllerWithResistance controllerWithResistance =
                    AnimatorControllerWithResistance.createForRecents(
                            controller,
                            mContainer,
                            recentsView.getPagedViewOrientedState(),
                            mContainer.getDeviceProfile(),
                            recentsView,
                            RECENTS_SCALE_PROPERTY,
                            recentsView,
                            TASK_SECONDARY_TRANSLATION,
                            runningOverHome,
                            isTrackpad);
            mCallback.accept(controllerWithResistance);

            // Creating the activity controller animation sometimes reapplies the launcher state
            // (because we set the animation as the current state animation), so we reapply the
            // attached state here as well to ensure recents is shown/hidden appropriately.
            if (DisplayController.getNavigationMode(mContainer)
                    == NavigationMode.NO_BUTTON) {
                setRecentsAttachedToAppWindow(mIsAttachedToWindow, false, false);
            }
        }

        @Override
        public RecentsSurfaceManager getContainer() {
            return mContainer;
        }

        @Override
        public void onAttachedToWindowStateUpdated(boolean isAttachedToWindow) {
            mIsAttachedToWindow = isAttachedToWindow;
            if (isAttachedToWindow) {
                mHasEverAttachedToWindow = true;
            }
        }

        @Override
        public boolean isRecentsAttachedToAppWindow() {
            return mIsAttachedToWindow;
        }

        @Override
        public boolean hasRecentsEverAttachedToAppWindow() {
            return mHasEverAttachedToWindow;
        }

        @Override
        public void setEndTarget(GestureState.GestureEndTarget endTarget) {
            mTargetState = stateFromGestureEndTarget(endTarget);
        }

        protected void createBackgroundToOverviewAnim(RecentsSurfaceManager container,
                                                      PendingAnimation pa) {
            //  Scale down recents from being full screen to being in overview.
            RecentsView recentsView = container.getOverviewPanel();
            pa.addFloat(recentsView, RECENTS_SCALE_PROPERTY,
                    recentsView.getMaxScaleForFullScreen(), 1, LINEAR);
            pa.addFloat(recentsView, FULLSCREEN_PROGRESS, 1, 0, LINEAR);
            if (enableRecentsTransitionTuning()) {
                pa.addFloat(recentsView, DESKTOP_BACKGROUND_ALPHA, 0, 1,
                        clampToProgress(LINEAR, 0f, 0.2f));
            }
        }
    }
}
