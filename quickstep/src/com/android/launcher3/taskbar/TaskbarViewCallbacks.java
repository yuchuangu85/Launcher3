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

package com.android.launcher3.taskbar;

import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_LAUNCH_OMNI_SUCCESSFUL_META;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_TASKBAR_ALLAPPS_BUTTON_LONG_PRESS;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_TASKBAR_ALLAPPS_BUTTON_TAP;
import static com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR;
import static com.android.launcher3.taskbar.TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW;
import static com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageProvider.EXTRA_IS_FULL_SCREEN;

import android.annotation.SuppressLint;
import android.app.contextualsearch.ContextualSearchConfig;
import android.app.contextualsearch.ContextualSearchManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Rect;
import android.view.GestureDetector;
import android.view.HapticFeedbackConstants;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Flags;
import com.android.launcher3.Utilities;
import com.android.launcher3.taskbar.bubbles.BubbleBarViewController;
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageInfo;
import com.android.launcher3.taskbar.remoteapps.TaskbarRemoteAppsButtonContainer;
import com.android.launcher3.testing.TestLogging;
import com.android.launcher3.testing.shared.TestProtocol;
import com.android.launcher3.touch.CustomActionsListener;
import com.android.quickstep.TopTaskTracker;
import com.android.quickstep.util.ContextualSearchInvoker;
import com.android.wm.shell.shared.bubbles.BubbleBarLocation;

/**
 * Callbacks for {@link TaskbarView} to interact with its controller.
 */
public class TaskbarViewCallbacks {

    private final TaskbarActivityContext mActivity;
    private final TaskbarControllers mControllers;
    private final TaskbarView mTaskbarView;
    private final GestureDetector mGestureDetector;
    private final Rect mTempRect = new Rect();
    private final CustomActionsListener mCustomActionsListener;

    public TaskbarViewCallbacks(TaskbarActivityContext activity, TaskbarControllers controllers,
            TaskbarView taskbarView) {
        mActivity = activity;
        mControllers = controllers;
        mTaskbarView = taskbarView;
        mGestureDetector = new GestureDetector(activity, new TaskbarViewGestureListener());
        mCustomActionsListener = new TaskbarCustomActionsListener(mActivity);
    }

    public View.OnClickListener getIconOnClickListener() {
        return mActivity.getItemOnClickListener();
    }

    public CustomActionsListener getIconCustomActionsListener() {
        return mCustomActionsListener;
    }

    /** Trigger All Apps button click action. */
    public void triggerAllAppsButtonClick(View v) {
        mActivity.getStatsLogManager().logger().log(LAUNCHER_TASKBAR_ALLAPPS_BUTTON_TAP);
        if (mActivity.showDesktopTaskbarForFreeformDisplay()) {
            // If the taskbar can be shown on the home screen, use mAllAppsToggler to toggle all
            // apps, which will toggle the launcher activity all apps when on home screen.
            mControllers.uiController.toggleAllApps(true);
        } else {
            mControllers.taskbarAllAppsController.toggle();
        }
    }

    /** Trigger All Apps button long click action. */
    public void triggerAllAppsButtonLongClick() {
        mActivity.getStatsLogManager().logger().log(LAUNCHER_TASKBAR_ALLAPPS_BUTTON_LONG_PRESS);

        mTaskbarView.getAllAppsButtonContainer().getBoundsOnScreen(mTempRect);
        ContextualSearchConfig config = new ContextualSearchConfig.Builder()
                .setSourceBounds(mTempRect)
                .setDisplayId(mActivity.getDisplayId())
                .build();
        boolean contextualSearchInvoked = new ContextualSearchInvoker(mActivity)
                .show(ContextualSearchManager.ENTRYPOINT_LONG_PRESS_META, config);
        if (contextualSearchInvoked) {
            mActivity.toggleTaskbarStash();
            String runningPackage = TopTaskTracker.INSTANCE.get(mActivity).getCachedTopTask(
                            /* filterOnlyVisibleRecents= */ true,
                            mActivity.getDisplayId())
                    .getPackageName();
            mActivity.getStatsLogManager()
                .logger()
                .withPackageName(runningPackage)
                .log(LAUNCHER_LAUNCH_OMNI_SUCCESSFUL_META);
        }
    }

    /** Triggers the remote apps button click action. */
    public void triggerRemoteAppsButtonClick(TaskbarRemoteAppsButtonContainer view) {
        final @Nullable RemoteAppsPackageInfo packageInfo = view.getPackageInfo();
        if (packageInfo == null) {
            return;
        }

        final Runnable startActivity = () -> {
            final Intent intent = new Intent(packageInfo.getIntent());
            intent.putExtra(EXTRA_IS_FULL_SCREEN, !mActivity.isTaskbarShowingDesktopTasks());
            intent.setSourceBounds(Utilities.getViewBounds(view));
            mActivity.startActivity(intent);
        };

        final @Nullable RecentsViewInteractor recents = getRecentsViewInteractorIfInOverview();
        if (recents == null) {
            startActivity.run();
            return;
        }

        mControllers.uiController.setSkipNextRecentsAnimEnd();
        recents.switchToScreenshot(() ->
                recents.finishRecentsAnimation(
                    /* toHome= */ true,
                    /* shouldPip= */ false,
                    /* onFinishComplete= */ startActivity));
    }

    /** @return true if haptic feedback should occur when long pressing the all apps button. */
    public boolean isAllAppsButtonHapticFeedbackEnabled(Context context) {
        return true;
    }

    @SuppressLint("ClickableViewAccessibility")
    public View.OnTouchListener getTaskbarTouchListener() {
        return (view, event) -> mGestureDetector.onTouchEvent(event);
    }

    public View.OnLongClickListener getTaskbarDividerLongClickListener() {
        return v -> {
            TestLogging.recordEvent(TestProtocol.SEQUENCE_MAIN, "onTaskbarItemLongClick");
            mControllers.taskbarPinningController.showPinningView(v, getDividerCenterX());
            return true;
        };
    }

    public View.OnTouchListener getTaskbarDividerRightClickListener() {
        return (v, event) -> {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)
                    && event.getAction() == MotionEvent.ACTION_DOWN
                    && event.getButtonState() == MotionEvent.BUTTON_SECONDARY) {
                mControllers.taskbarPinningController.showPinningView(v, getDividerCenterX());
                return true;
            }
            return false;
        };
    }

    /** Returns on click listener for the taskbar divider view. */
    public View.OnClickListener getTaskbarDividerOnClickListener() {
        return v -> {
            mActivity.collapseSysUiPanels();
        };
    }

    public View.OnLongClickListener getIconOnLongClickListener() {
        return mControllers.taskbarDragController.getDragOnLongClickListener();
    }

    /** Gets the hover listener for the provided icon view. */
    public View.OnHoverListener getIconOnHoverListener(View icon) {
        return new TaskbarHoverToolTipController(mActivity, mTaskbarView, icon);
    }

    /**
     * Returns an {@link View.OnHoverListener} for the taskbar view.
     */
    public View.OnHoverListener getTaskbarHoverListener() {
        return (v, event) -> {
            if (event.getAction() == MotionEvent.ACTION_HOVER_ENTER) {
                mControllers.taskbarAutohideSuspendController.updateFlag(
                        FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR, true);
            } else if (event.getAction() == MotionEvent.ACTION_HOVER_EXIT) {
                mControllers.taskbarAutohideSuspendController.updateFlag(
                        FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR, false);
            }
            return false;
        };
    }

    /** Callback invoked before Taskbar icons are laid out. */
    void onPreLayoutChildren() {
        mControllers.taskbarViewController.updateTaskbarIconTranslationXForPinning();
    }

    /** Callback invoked after Taskbar icons are laid out. */
    void onPostLayoutChildren() {
        mControllers.taskbarViewController.updateTaskbarIconTranslationXForBubbleBar();
    }

    /**
     * Notifies launcher to update icon alignment.
     */
    public void notifyIconLayoutBoundsChanged() {
        mControllers.taskbarViewController.notifyIconLayoutBoundsChanged();
    }

    /** Prepares and starts a delayed position-only transition for Taskbar icon reordering. */
    public void beginDelayedReorderTransition() {
        mControllers.taskbarViewController.beginDelayedReorderTransition();
    }

    /** Ends all active TransitionManager transitions on TaskbarView. */
    public void endTransitions() {
        mControllers.taskbarViewController.endTransitions();
    }

    /**
     * Notifies the taskbar scrim when the visibility of taskbar changes.
     */
    public void notifyVisibilityChanged() {
        mControllers.taskbarScrimViewController.onTaskbarVisibilityChanged(
                mTaskbarView.getVisibility());
    }

    /**
     * Get current location of bubble bar, if it is visible.
     * Returns {@code null} if bubble bar is not shown.
     */
    @Nullable
    public BubbleBarLocation getBubbleBarLocationIfVisible() {
        BubbleBarViewController bubbleBarViewController =
                mControllers.bubbleControllers.map(c -> c.bubbleBarViewController).orElse(null);
        if (bubbleBarViewController != null && bubbleBarViewController.isBubbleBarVisible()) {
            return bubbleBarViewController.getBubbleBarLocation();
        }
        return null;
    }

    /**
     * Get the max bubble bar collapsed width for the current bubble bar visibility state. Used to
     * reserve space for the bubble bar when transitioning taskbar view into overflow.
     */
    public float getBubbleBarMaxCollapsedWidthIfVisible() {
        return mControllers.bubbleControllers
                .filter(c -> !c.bubbleBarViewController.isHiddenForNoBubbles())
                .map(c -> c.bubbleBarViewController.getCollapsedWidthWithMaxVisibleBubbles())
                .orElse(0f);
    }

    int getBubbleBarHorizontalMargin() {
        return mControllers.bubbleControllers
                .filter(c -> !c.bubbleBarViewController.isHiddenForNoBubbles())
                .map(c -> c.bubbleBarViewController.getHorizontalMargin())
                .orElse(0);
    }

    /** Returns true if bubble bar controllers are present. */
    public boolean isBubbleBarEnabled() {
        return mControllers.bubbleControllers.isPresent();
    }

    int getIconSpacingOffsetForPinnedNonDesktop() {
        return mControllers.taskbarViewController.getIconSpacingOffsetForPinnedNonDesktop();
    }

    /** Returns on click listener for the taskbar overflow view. */
    public View.OnClickListener getRecentsOverflowOnClickListener() {
        return v -> {
            mActivity.collapseSysUiPanels();
            toggleKeyboardQuickSwitchView();
        };
    }

    /** Returns on long click listener for the taskbar overflow view. */
    public View.OnLongClickListener getRecentsOverflowOnLongClickListener() {
        return v -> {
            toggleKeyboardQuickSwitchView();
            return true;
        };
    }

    /** Returns on click listener for the taskbar overflow view. */
    public View.OnClickListener getPinnedOverflowOnClickListener() {
        return v -> {
            mActivity.collapseSysUiPanels();
            togglePinnedOverflowView(v);
        };
    }

    /** Returns on long click listener for the taskbar overflow view. */
    public View.OnLongClickListener getPinnedOverflowOnLongClickListener() {
        return v -> {
            togglePinnedOverflowView(v);
            return true;
        };
    }

    void updateDescriptionWithRunningState(BubbleTextView btv) {
        mControllers.taskbarViewController.updateDescriptionWithRunningState(btv);
    }

    private void toggleKeyboardQuickSwitchView() {
        if (mTaskbarView.getTaskbarRecentsOverflowView() != null) {
            mTaskbarView.getTaskbarRecentsOverflowView().setIsActive(
                    !mTaskbarView.getTaskbarRecentsOverflowView().getIsActive());
            mControllers.taskbarAutohideSuspendController
                    .updateFlag(FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW,
                            mTaskbarView.getTaskbarRecentsOverflowView().getIsActive());
        }
        mControllers.keyboardQuickSwitchController.toggleQuickSwitchViewForTaskbar(
                mControllers.taskbarViewController.getShownTaskIds(),
                this::onKeyboardQuickSwitchViewClosed);
    }

    private void onKeyboardQuickSwitchViewClosed() {
        if (mTaskbarView.getTaskbarRecentsOverflowView() != null) {
            mTaskbarView.getTaskbarRecentsOverflowView().setIsActive(false);
        }
        mControllers.taskbarAutohideSuspendController.updateFlag(
                FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW, false);
    }

    private void togglePinnedOverflowView(View view) {
        if (!(view instanceof TaskbarOverflowView)
                || mTaskbarView.getTaskbarPinnedOverflowView() == null) {
            return;
        }
        TaskbarOverflowView overflowView = (TaskbarOverflowView) view;
        overflowView.setIsActive(!overflowView.getIsActive());
        mControllers.taskbarAutohideSuspendController
                .updateFlag(FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW,
                        overflowView.getIsActive());
        mControllers.taskbarViewController.getOverflownAppsContainerController()
                .toggleOverflownAppsView(overflowView);
    }

    protected void onOverflownAppsContainerClosed() {
        TaskbarOverflowView overflowView = mTaskbarView.getTaskbarHotseatIconsContainer() != null
                ? mTaskbarView.getTaskbarHotseatIconsContainer().getOverflowView()
                : mTaskbarView.getTaskbarPinnedOverflowView();

        if (overflowView != null) {
            overflowView.setIsActive(false);
        }
        mControllers.taskbarAutohideSuspendController.updateFlag(
                FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW, false);
    }

    private float getDividerCenterX() {
        View divider = mTaskbarView.getVisibleTaskbarDividerViewContainer();

        if (divider == null) {
            return 0.0f;
        }
        return divider.getX() + (float) divider.getWidth() / 2;
    }

    private @Nullable RecentsViewInteractor getRecentsViewInteractorIfInOverview() {
        final TaskbarUIController uiController = mControllers.uiController;
        return uiController.isInOverviewUi() ? uiController.getRecentsViewInteractor() : null;
    }

    private class TaskbarViewGestureListener extends GestureDetector.SimpleOnGestureListener {
        @Override
        public boolean onDown(@NonNull MotionEvent event) {
            if (event.isFromSource(InputDevice.SOURCE_MOUSE)
                    && event.getButtonState() == MotionEvent.BUTTON_SECONDARY) {
                maybeShowPinningView(event);
            }
            return true;
        }

        @Override
        public boolean onSingleTapUp(@NonNull MotionEvent event) {
            mActivity.collapseSysUiPanels();
            return true;
        }

        @Override
        public void onLongPress(@NonNull MotionEvent event) {
            if (Flags.enableCursorDrivenWorkflows() && event.isFromSource(
                    InputDevice.SOURCE_MOUSE)) {
                return;
            }
            if (maybeShowPinningView(event)) {
                mTaskbarView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            }
        }

        /** Returns true if the taskbar pinning popup view was shown for {@code event}. */
        private boolean maybeShowPinningView(@NonNull MotionEvent event) {
            if (!mActivity.isPinnedTaskbar() || mTaskbarView.isEventOverAnyItem(event)) {
                return false;
            }
            mControllers.taskbarPinningController.showPinningView(mTaskbarView, event.getRawX());
            return true;
        }
    }
}
