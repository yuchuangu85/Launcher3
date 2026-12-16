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

import static com.android.app.animation.Interpolators.ACCELERATE_2;
import static com.android.app.animation.Interpolators.DECELERATE;
import static com.android.app.animation.Interpolators.INSTANT;
import static com.android.app.animation.Interpolators.LINEAR;
import static com.android.launcher3.Flags.enableRecentsEmptyMessageFadeAnim;
import static com.android.launcher3.Flags.gesturePapercutsPart1;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_DESKTOP;
import static com.android.launcher3.LauncherAnimUtils.VIEW_BACKGROUND_COLOR;
import static com.android.launcher3.MotionEventsUtils.isTrackpadMultiFingerSwipe;
import static com.android.launcher3.OverviewFlags.useTaskbarUiStateForTaskDimension;
import static com.android.launcher3.desktop.DesktopStateProvider.getDesktopState;
import static com.android.launcher3.util.MultiPropertyFactory.MULTI_PROPERTY_VALUE;
import static com.android.quickstep.AbsSwipeUpHandler.RECENTS_ATTACH_DURATION;
import static com.android.quickstep.GestureState.GestureEndTarget.HOME;
import static com.android.quickstep.GestureState.GestureEndTarget.LAST_TASK;
import static com.android.quickstep.GestureState.GestureEndTarget.NEW_TASK;
import static com.android.quickstep.GestureState.GestureEndTarget.RECENTS;
import static com.android.quickstep.fallback.RecentsStateUtilsKt.toRecentsState;
import static com.android.quickstep.util.RecentsAtomicAnimationFactory.INDEX_RECENTS_ATTACHED_ALPHA_ANIM;
import static com.android.quickstep.util.RecentsAtomicAnimationFactory.INDEX_RECENTS_FADE_ANIM;
import static com.android.quickstep.util.RecentsAtomicAnimationFactory.INDEX_RECENTS_TRANSLATE_X_ANIM;
import static com.android.quickstep.views.EmptyRecentsMessageView.STATE_ALPHA;
import static com.android.quickstep.views.RecentsView.ADJACENT_PAGE_HORIZONTAL_OFFSET;
import static com.android.quickstep.views.RecentsView.RUNNING_TASK_ATTACH_ALPHA;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Color;
import android.graphics.PointF;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.RemoteAnimationTarget;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.R;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.statehandlers.DepthController;
import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.statemanager.BaseState;
import com.android.launcher3.statemanager.StatefulContainer;
import com.android.launcher3.taskbar.TaskbarInteractor;
import com.android.launcher3.taskbar.TaskbarUiState;
import com.android.launcher3.taskbar.TaskbarUiStateMonitor;
import com.android.launcher3.util.ImmediateAnimator;
import com.android.launcher3.util.ListenableRef;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.launcher3.util.WindowBounds;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.orientation.RecentsPagedOrientationHandler;
import com.android.quickstep.util.AnimatorControllerWithResistance;
import com.android.quickstep.util.ContextInitListener;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.systemui.shared.recents.model.ThumbnailData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;

public abstract class BaseContainerInterface<STATE_TYPE extends BaseState<STATE_TYPE>,
        CONTAINER_TYPE extends RecentsViewContainer & StatefulContainer<STATE_TYPE>> {

    public boolean rotationSupportedByActivity = false;
    @NonNull protected final STATE_TYPE mBackgroundState;
    @NonNull protected final TaskAnimationManager mTaskAnimationManager;

    protected BaseContainerInterface(
            @NonNull STATE_TYPE backgroundState,
            @NonNull TaskAnimationManager taskAnimationManager) {
        mBackgroundState = backgroundState;
        mTaskAnimationManager = taskAnimationManager;
    }

    @UiThread
    @Nullable
    public abstract <T extends RecentsView<?,?>> T getVisibleRecentsView();

    @UiThread
    public abstract boolean switchToRecentsIfLauncherIsVisible(
            Animator.AnimatorListener animatorListener);

    @Nullable
    public abstract CONTAINER_TYPE getCreatedContainer();

    /**
     * Returns a {@link ListenableRef} to the container instance, allowing callers to observe
     * container lifecycle changes and creation without eagerly forcing its instantiation.
     */
    @NonNull
    public abstract ListenableRef<? extends CONTAINER_TYPE> getContainerRef();

    /**
     * Returns the depth controller associated with this container.
     */
    @Nullable
    public abstract DepthController<?, ?> getDepthController();

    @Nullable
    protected Runnable mOnInitBackgroundStateUICallback = null;

    public boolean isInLiveTileMode() {
        CONTAINER_TYPE container = getCreatedContainer();

        return container != null
                && container.getStateManager().getState() == stateFromGestureEndTarget(RECENTS)
                && container.isStarted()
                && mTaskAnimationManager.isRecentsAnimationRunning();
    }

    /**
     * Returns whether the container is currently in the Overview (Recents) state.
     */
    public boolean isInOverview() {
        CONTAINER_TYPE container = getCreatedContainer();
        if (container == null) {
            return false;
        }
        RecentsState state = toRecentsState(container.getStateManager().getState());

        return state != null && state.isInOverview();
    }

    public abstract void onAssistantVisibilityChanged(float assistantVisibility);

    public abstract boolean isResumed();

    public abstract boolean isStarted();
    public boolean deferStartingActivity(
            @NonNull RecentsAnimationDeviceState deviceState, MotionEvent ev) {
        final CONTAINER_TYPE container = getCreatedContainer();
        final TaskbarUiState taskbarUiState = container != null
                ? TaskbarUiStateMonitor.INSTANCE.get(container.asContext())
                .getTaskbarUiState(ev.getDisplayId())
                : null;
        boolean isEventOverBubbleBarStashHandle =
                isEventOverBubbleBarView(taskbarUiState, ev);
        boolean isEventOverAnyTaskbarItem =
                isEventOverAnyTaskbarView(taskbarUiState, ev);
        return deviceState.isInDeferredGestureRegion(ev)
                || deviceState.isImeRenderingNavButtons()
                || isTrackpadMultiFingerSwipe(ev)
                || isEventOverBubbleBarStashHandle
                || isEventOverAnyTaskbarItem;
    }

    /**
     * Returns the color of the scrim behind overview when at rest in this state.
     * Return {@link Color#TRANSPARENT} for no scrim.
     */
    protected abstract int getOverviewScrimColorForState(CONTAINER_TYPE container,
            STATE_TYPE state);

    public abstract int getSwipeUpDestinationAndLength(
            DeviceProfile dp, Context context, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler);

    @Nullable
    public abstract TaskbarInteractor getTaskbarInteractor();

    public boolean shouldHandleBackGesture() {
        return false;
    }

    public void updateDisallowBack() {}

    public interface AnimationFactory<STATE_TYPE extends BaseState<STATE_TYPE>,
            CONTAINER_TYPE extends RecentsViewContainer & StatefulContainer<STATE_TYPE>> {

        /**
         * Creates the animation controller and state machine interface for the transition
         * between the active task/workspace and the Overview (Recents) container.
         *
         * @param transitionLength The total length/duration of the transition in milliseconds.
         * @param runningOverHome True if current gesture transition is running over Home screen.
         * @param isTrackpad True if gesture was initiated by a multi-finger trackpad swipe.
         */
        void createContainerInterface(
                long transitionLength, boolean runningOverHome, boolean isTrackpad);

        /**
         * @param attached Whether to show RecentsView alongside the app window. If false, recents
         *                 will be hidden by some property we can animate, e.g. alpha.
         * @param animate Whether to animate recents to/from its new attached state.
         * @param updateRunningTaskAlpha Whether to update the running task's attached alpha
         */
        default void setRecentsAttachedToAppWindow(
                boolean attached, boolean animate, boolean updateRunningTaskAlpha) {
            CONTAINER_TYPE container = getContainer();
            if (container == null) {
                return;
            }
            if (isRecentsAttachedToAppWindow() == attached && animate) {
                return;
            }
            container.getStateManager()
                    .cancelStateElementAnimation(INDEX_RECENTS_FADE_ANIM);
            container.getStateManager()
                    .cancelStateElementAnimation(INDEX_RECENTS_TRANSLATE_X_ANIM);
            if (updateRunningTaskAlpha) {
                container.getStateManager()
                        .cancelStateElementAnimation(INDEX_RECENTS_ATTACHED_ALPHA_ANIM);
            }

            AnimatorSet animatorSet = new AnimatorSet();
            animatorSet.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationStart(Animator animation) {
                    super.onAnimationStart(animation);
                    onAttachedToWindowStateUpdated(attached);
                }});

            long animationDuration = animate ? RECENTS_ATTACH_DURATION : 0;
            Animator fadeAnim = container.getStateManager()
                    .createStateElementAnimation(INDEX_RECENTS_FADE_ANIM, attached ? 1f : 0f);
            fadeAnim.setInterpolator(attached ? INSTANT : ACCELERATE_2);
            fadeAnim.setDuration(animationDuration);
            animatorSet.play(fadeAnim);

            float fromTranslation = ADJACENT_PAGE_HORIZONTAL_OFFSET.get(
                    container.getOverviewPanel());
            float toTranslation = attached ? 0f : 1f;
            Animator translationAnimator = container.getStateManager().createStateElementAnimation(
                    INDEX_RECENTS_TRANSLATE_X_ANIM, fromTranslation, toTranslation);
            translationAnimator.setDuration(animationDuration);
            animatorSet.play(translationAnimator);

            if (updateRunningTaskAlpha) {
                float fromAlpha = RUNNING_TASK_ATTACH_ALPHA.get(container.getOverviewPanel());
                float toAlpha = attached ? 1f : 0f;
                Animator runningTaskAttachAlphaAnimator = container.getStateManager()
                        .createStateElementAnimation(
                                INDEX_RECENTS_ATTACHED_ALPHA_ANIM, fromAlpha, toAlpha);
                runningTaskAttachAlphaAnimator.setDuration(animationDuration);
                animatorSet.play(runningTaskAttachAlphaAnimator);
            }
            animatorSet.start();
        }

        default CONTAINER_TYPE getContainer() {
            return null;
        }

        default void onAttachedToWindowStateUpdated(boolean isAttachedToWindow) { }

        default boolean isRecentsAttachedToAppWindow() {
            return false;
        }

        default boolean hasRecentsEverAttachedToAppWindow() {
            return false;
        }

        /** Called when the gesture ends and we know what state it is going towards */
        default void setEndTarget(GestureState.GestureEndTarget endTarget) { }
    }

    public abstract BaseContainerInterface.AnimationFactory prepareRecentsUI(
            @NonNull CONTAINER_TYPE container,
            boolean activityVisible,
            Consumer<AnimatorControllerWithResistance> callback);

    public abstract ContextInitListener createActivityInitListener(
            Predicate<Boolean> onInitListener);
    /**
     * Returns the expected STATE_TYPE from the provided GestureEndTarget.
     */
    public abstract STATE_TYPE stateFromGestureEndTarget(
            @NonNull GestureState.GestureEndTarget endTarget);

    public abstract void switchRunningTaskViewToScreenshot(HashMap<Integer,
            ThumbnailData> thumbnailDatas, Runnable runnable);

    public abstract void closeOverlay();

    public abstract Rect getOverviewWindowBounds(
            Rect homeBounds, RemoteAnimationTarget target);

    public abstract void onLaunchTaskFailed();

    public abstract void onExitOverview(Runnable exitRunnable);

    /**
     * @return {@code true} iff the launcher's -1 page is showing
     */
    public boolean isLauncherOverlayShowing() {
        return false;
    }

    /** Called when the animation to home has fully settled. */
    public void onSwipeUpToHomeComplete() {}

    /**
     * Sets a callback to be run when an activity launch happens while launcher is not yet resumed.
     */
    public void setOnDeferredActivityLaunchCallback(Runnable r) {}
    /**
     * @return Whether the gesture in progress should be cancelled.
     */
    public boolean shouldCancelCurrentGesture(int displayId) {
        CONTAINER_TYPE container = getCreatedContainer();
        return container != null
                && TaskbarUiStateMonitor.INSTANCE.get(container.asContext())
                .getTaskbarUiState(displayId).isTaskbarOrBubbleBarDraggingItem();
    }

    public void runOnInitBackgroundStateUI(Runnable callback) {
        StatefulContainer container = getCreatedContainer();
        if (container != null
                && container.getStateManager().getState() == mBackgroundState) {
            callback.run();
            onInitBackgroundStateUI();
            return;
        }
        mOnInitBackgroundStateUICallback = callback;
    }

    /**
     * Called when the gesture ends and the animation starts towards the given target. Used to add
     * an optional additional animation with the same duration.
     */
    public @Nullable ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureState.GestureEndTarget endTarget,
            long duration,
            @Nullable RecentsAnimationCallbacks callbacks) {
        if (endTarget == RECENTS) {
            CONTAINER_TYPE container = getCreatedContainer();
            if (container == null) {
                return null;
            }
            ArrayList<Animator> animators = new ArrayList<>();
            STATE_TYPE state = stateFromGestureEndTarget(endTarget);
            RecentsState recentsState = toRecentsState(state);

            animators.add(ObjectAnimator.ofArgb(
                    container.getScrimView(),
                    VIEW_BACKGROUND_COLOR,
                    getOverviewScrimColorForState(container, state)));
            if (enableRecentsEmptyMessageFadeAnim() && recentsState != null) {
                animators.add(ObjectAnimator.ofFloat(
                        ((RecentsView<?, ?>) container.getOverviewPanel())
                                .getEmptyRecentsMessageView(),
                        STATE_ALPHA,
                        recentsState.canShowEmptyMessage() ? 1f : 0f));
            }

            AnimatorSet animatorSet = new AnimatorSet();
            if (!gesturePapercutsPart1()) {
                // Original linear scrim animation
                animatorSet.setInterpolator(LINEAR);
            } else {
                // Synchronized decelerate scrim + depth animation
                DepthController<?, ?> depthController = getDepthController();
                if (depthController != null) {
                    animators.add(ObjectAnimator.ofFloat(
                            depthController.getStateDepth(),
                            MULTI_PROPERTY_VALUE,
                            state.getDepth(container)));
                }

                animatorSet.setInterpolator(DECELERATE);
            }
            animatorSet.setDuration(duration);
            animatorSet.playTogether(animators);

            return new ImmediateAnimator(animatorSet);
        }
        return null;
    }

    /**
     * Schedule a {@link FrameHandler} on taskbar's root view before ending the recents animation to
     * LAST_TASK. This method is called when the animation to the target has finished, but right
     * before updating the state. (This is a hack to ensure Taskbar draws its background first to
     * avoid flickering.)
     *
     * @return true if {@link FrameHandler} is successfully posted and vice versa.
     */
    public boolean onSettledOnEndTarget(Runnable callback, Executor executor) {
        TaskbarInteractor taskbarInteractor = getTaskbarInteractor();
        if (taskbarInteractor != null) {
            return taskbarInteractor.postOnRootViewDraw(callback, executor);
        }
        return false;
    }

    /**
     * Called when the current gesture transition is cancelled.
     * @param activityVisible Whether the user can see the changes we make here, so try to animate.
     * @param endTarget If the gesture ended before we got cancelled, where we were headed.
     */
    public void onTransitionCancelled(boolean activityVisible,
            @Nullable GestureState.GestureEndTarget endTarget) {
        CONTAINER_TYPE container = getCreatedContainer();
        if (container == null) {
            return;
        }
        STATE_TYPE startState = container.getStateManager().getRestState();
        final var context = container.asContext();
        DesktopVisibilityController desktopVisibilityController =
                DesktopVisibilityController.INSTANCE.get(context);
        if (desktopVisibilityController.isInDesktopModeAndNotInOverview(context.getDisplayId())
                && endTarget == null) {
            // When tapping on the Taskbar in Desktop mode, reset to BackgroundApp to avoid the
            // home screen icons flickering.
            endTarget = LAST_TASK;
        } else if (!desktopVisibilityController.isInDesktopMode(context.getDisplayId())
                && (endTarget == null
                || endTarget == LAST_TASK
                || endTarget == NEW_TASK)) {
            // Fallback case to prevent leaving the user in the BackgroundApp state, where the
            // recents view is visible and interactable.
            endTarget = HOME;
        }
        if (endTarget != null) {
            // In the case where home is always shown behind desktop, ensure that we reset to
            // Normal home state, and set `activityVisible` to false so we don't animate home
            // because home is already showing.
            if (getDesktopState(context).shouldShowHomeBehindDesktop(context.getDisplayId())) {
                endTarget = HOME;
                activityVisible = false;
            }
            // We were on our way to this state when we got canceled, end there instead.
            startState = stateFromGestureEndTarget(endTarget);
        }

        container.getStateManager().goToState(startState, activityVisible);
    }

    public final void calculateTaskSize(Context context, DeviceProfile dp, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler) {
        if (dp.getDeviceProperties().isLargeScreen()) {
            calculateLargeTileSize(context, dp, outRect);
        } else {
            Resources res = context.getResources();
            float maxScale = res.getFloat(R.dimen.overview_max_scale);
            int taskMargin = dp.getOverviewProfile().getTaskMarginPx();
            // In fake orientation, OverviewActions is hidden and we only leave a margin there.
            int overviewActionsClaimedSpace = orientationHandler.isLayoutNaturalToLauncher()
                    ? dp.getOverviewActionsClaimedSpace()
                    : dp.getOverviewProfile().getActionsTopMarginPx();
            calculateTaskSizeInternal(
                    context,
                    dp,
                    /* claimedSpaceAbove= */0,
                    overviewActionsClaimedSpace,
                    res.getDimensionPixelSize(R.dimen.overview_minimum_next_prev_size) + taskMargin,
                    maxScale,
                    Gravity.CENTER,
                    outRect,
                    orientationHandler);
        }
    }

    private void calculateLargeTileSize(Context context, DeviceProfile dp, Rect outRect) {
        Resources res = context.getResources();
        float maxScale = res.getFloat(R.dimen.overview_max_scale);
        Rect gridRect = new Rect();
        calculateGridSize(dp, gridRect);
        calculateTaskSizeInternal(dp, gridRect, maxScale, Gravity.CENTER, outRect);
    }

    private void calculateTaskSizeInternal(Context context, DeviceProfile dp, int claimedSpaceAbove,
            int claimedSpaceBelow, int minimumHorizontalPadding, float maxScale, int gravity,
            Rect outRect, RecentsPagedOrientationHandler orientationHandler) {
        Rect potentialTaskRect = new Rect(0, 0, dp.getDeviceProperties().getWidthPx(), dp.getDeviceProperties().getHeightPx());

        Rect insets;
        if (orientationHandler.isLayoutNaturalToLauncher()) {
            insets = dp.getInsets();
        } else {
            Rect portraitInsets = dp.getInsets();
            DisplayController displayController = DisplayController.INSTANCE.get(context);
            @Nullable List<WindowBounds> windowBounds =
                    displayController.getInfo().getCurrentBounds();
            Rect deviceRotationInsets = windowBounds != null
                    ? windowBounds.get(orientationHandler.getRotation()).insets
                    : new Rect();
            // Obtain the landscape/seascape insets, and rotate it to portrait perspective.
            orientationHandler.rotateInsets(deviceRotationInsets, outRect);
            // Then combine with portrait's insets to leave space for status bar/nav bar in
            // either orientations.
            outRect.set(
                    Math.max(outRect.left, portraitInsets.left),
                    Math.max(outRect.top, portraitInsets.top),
                    Math.max(outRect.right, portraitInsets.right),
                    Math.max(outRect.bottom, portraitInsets.bottom)
            );
            insets = outRect;
        }
        potentialTaskRect.inset(insets);

        outRect.set(
                minimumHorizontalPadding,
                claimedSpaceAbove,
                minimumHorizontalPadding,
                claimedSpaceBelow);
        // Rotate the paddings to portrait perspective,
        orientationHandler.rotateInsets(outRect, outRect);
        potentialTaskRect.inset(outRect);

        calculateTaskSizeInternal(dp, potentialTaskRect, maxScale, gravity, outRect);
    }

    private void calculateTaskSizeInternal(DeviceProfile dp,
            Rect potentialTaskRect, float targetScale, int gravity, Rect outRect) {
        PointF taskDimension = getTaskDimension(dp);

        float scale = Math.min(
                potentialTaskRect.width() / taskDimension.x,
                potentialTaskRect.height() / taskDimension.y);
        scale = Math.min(scale, targetScale);
        int outWidth = Math.round(scale * taskDimension.x);
        int outHeight = Math.round(scale * taskDimension.y);

        Gravity.apply(gravity, outWidth, outHeight, potentialTaskRect, outRect);
    }

    private static PointF getTaskDimension(DeviceProfile dp) {
        PointF dimension = new PointF();
        getTaskDimension(dp, dimension);
        return dimension;
    }

    /**
     * Gets the dimension of the task in the current system state.
     */
    public static void getTaskDimension(DeviceProfile dp, PointF out) {
        out.x = dp.getDeviceProperties().getWidthPx();
        out.y = dp.getDeviceProperties().getHeightPx();

        if (useTaskbarUiStateForTaskDimension()) {
            Context context = dp.getDisplayInfo().context;
            TaskbarUiState uiState = TaskbarUiStateMonitor.INSTANCE.get(context)
                    .getTaskbarUiState(context.getDisplayId());
            out.y -= uiState.getStableTaskbarHeight();
        } else {
            if (dp.inv.deviceType != TYPE_DESKTOP && dp.getDeviceProperties().isLargeScreen()
                    && !dp.getTaskbarProfile().isTransientTaskbar()) {
                out.y -= dp.getTaskbarProfile().getHeight();
            }
        }
    }

    /**
     * Calculates the overview grid size for the provided device configuration.
     */
    public final void calculateGridSize(DeviceProfile dp, Rect outRect) {
        Rect insets = dp.getInsets();
        int bottomMargin = dp.getOverviewActionsClaimedSpace();
        int sideMargin = dp.getOverviewProfile().getGridSideMargin();

        outRect.set(0, 0, dp.getDeviceProperties().getWidthPx(), dp.getDeviceProperties().getHeightPx());
        outRect.inset(Math.max(insets.left, sideMargin), insets.top,
                Math.max(insets.right, sideMargin), Math.max(insets.bottom, bottomMargin));
    }

    /**
     * Calculates the overview grid non-focused task size for the provided device configuration.
     */
    public final void calculateGridTaskSize(Context context, DeviceProfile dp, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler) {
        Resources res = context.getResources();
        Rect potentialTaskRect = new Rect();
        calculateLargeTileSize(context, dp, potentialTaskRect);

        float rowHeight = (potentialTaskRect.height()
                - dp.getOverviewProfile().getRowSpacing()) / 2f;

        PointF taskDimension = getTaskDimension(dp);
        float scale = rowHeight / taskDimension.y;
        int outWidth = Math.round(scale * taskDimension.x);
        int outHeight = Math.round(scale * taskDimension.y);

        int gravity = Gravity.TOP;
        gravity |= orientationHandler.getRecentsRtlSetting(res) ? Gravity.RIGHT : Gravity.LEFT;
        Gravity.apply(gravity, outWidth, outHeight, potentialTaskRect, outRect);
    }

    /**
     * Calculates the modal taskView size for the provided device configuration
     */
    public final void calculateModalTaskSize(Context context, DeviceProfile dp, Rect outRect,
            RecentsPagedOrientationHandler orientationHandler) {
        calculateTaskSize(context, dp, outRect, orientationHandler);
        int minimumHorizontalPadding = 0;
        if (!dp.getDeviceProperties().isLargeScreen()) {
            float maxScale = context.getResources().getFloat(R.dimen.overview_modal_max_scale);
            minimumHorizontalPadding =
                    Math.round((dp.getDeviceProperties().getAvailableWidthPx() - outRect.width() * maxScale) / 2);
        }
        calculateTaskSizeInternal(
                context,
                dp,
                dp.getOverviewProfile().getTaskMarginPx(),
                getModalClaimedSpaceBelow(dp, outRect, dp.getDeviceProperties().isLargeScreen()),
                minimumHorizontalPadding,
                1f /*maxScale*/,
                Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM,
                outRect,
                orientationHandler);
    }

    private boolean isEventOverBubbleBarView(
            @Nullable TaskbarUiState taskbarUiState, MotionEvent ev) {
        return taskbarUiState != null && taskbarUiState.isEventOverBubbleBarViews(ev);
    }

    private boolean isEventOverAnyTaskbarView(
            @Nullable TaskbarUiState taskbarUiState, MotionEvent ev) {
        return taskbarUiState != null && taskbarUiState.isEventOverAnyTaskbarItem(ev);
    }

    private static int getModalClaimedSpaceBelow(DeviceProfile dp, Rect outRect,
            boolean isGridOnlyOverview) {
        if (isGridOnlyOverview) {
            int modalTaskbarHeight = dp.getTaskbarProfile().isTransientTaskbar()
                    ? dp.getTaskbarProfile().getStashedTaskbarHeight()
                    : dp.getTaskbarProfile().getHeight();
            return dp.getOverviewProfile().getActionsTopMarginPx()
                    + dp.getOverviewProfile().getActionsHeight()
                    + modalTaskbarHeight
                    + dp.getOverviewProfile().getActionsTopMarginPx();
        } else {
            return dp.getDeviceProperties().getHeightPx() - outRect.bottom - dp.getInsets().bottom;
        }
    }

    protected void onInitBackgroundStateUI() {
        if (mOnInitBackgroundStateUICallback != null) {
            mOnInitBackgroundStateUICallback.run();
            mOnInitBackgroundStateUICallback = null;
        }
    }
}
