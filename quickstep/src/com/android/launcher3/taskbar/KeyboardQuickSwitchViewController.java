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
package com.android.launcher3.taskbar;

import static android.window.DesktopModeFlags.ENABLE_TASKBAR_OVERFLOW;

import static com.android.launcher3.desktop.DesktopAppLaunchTransition.AppLaunchType.UNMINIMIZE;
import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.res.Resources;
import android.util.Log;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.animation.AnimationUtils;
import android.window.OnBackInvokedCallback;
import android.window.RemoteTransition;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.jank.Cuj;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.anim.AnimatorListeners;
import com.android.launcher3.desktop.DesktopAppLaunchTransition;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.taskbar.overlay.TaskbarOverlayContext;
import com.android.launcher3.taskbar.overlay.TaskbarOverlayDragLayer;
import com.android.launcher3.testing.shared.TestProtocol;
import com.android.launcher3.views.BaseDragLayer;
import com.android.quickstep.FocusState;
import com.android.quickstep.SystemUiProxy;
import com.android.quickstep.util.DesktopTask;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.SingleTask;
import com.android.quickstep.util.SlideInRemoteTransition;
import com.android.systemui.shared.recents.model.Task;
import com.android.systemui.shared.recents.model.ThumbnailData;
import com.android.systemui.shared.system.InteractionJankMonitorWrapper;
import com.android.systemui.shared.system.QuickStepContract;
import com.android.window.flags.Flags;
import com.android.wm.shell.shared.desktopmode.DesktopModeTransitionSource;
import com.android.wm.shell.shared.desktopmode.DesktopTaskToFrontReason;

import java.io.PrintWriter;
import java.util.List;
import java.util.function.Consumer;

/**
 * Handles initialization of the {@link KeyboardQuickSwitchView} and supplies it with the list of
 * tasks.
 */
public class KeyboardQuickSwitchViewController {

    @NonNull private final ViewCallbacks mViewCallbacks = new ViewCallbacks();
    @NonNull private final TaskbarControllers mControllers;
    @NonNull private final TaskbarOverlayContext mOverlayContext;
    @NonNull private final KeyboardQuickSwitchView mKeyboardQuickSwitchView;
    @NonNull private final KeyboardQuickSwitchController.ControllerCallbacks mControllerCallbacks;
    @NonNull private final TaskbarActivityContext mContext;

    @Nullable private Animator mCloseAnimation;

    private int mCurrentFocusIndex = -1;
    private boolean mOnDesktop;
    private boolean mWasOpenedFromTaskbar;
    private boolean mDetachingFromWindow = false;

    protected KeyboardQuickSwitchViewController(
            @NonNull TaskbarControllers controllers,
            @NonNull TaskbarOverlayContext overlayContext,
            @NonNull KeyboardQuickSwitchView keyboardQuickSwitchView,
            @NonNull KeyboardQuickSwitchController.ControllerCallbacks controllerCallbacks) {
        mControllers = controllers;
        mOverlayContext = overlayContext;
        mKeyboardQuickSwitchView = keyboardQuickSwitchView;
        mControllerCallbacks = controllerCallbacks;

        mContext = mControllers.taskbarActivityContext;
    }

    protected int getCurrentFocusedIndex() {
        return mCurrentFocusIndex;
    }

    protected boolean wasOpenedFromTaskbar() {
        return mWasOpenedFromTaskbar;
    }

    protected void openQuickSwitchView(
            @NonNull List<GroupTask> tasks,
            boolean updateTasks,
            int currentFocusIndexOverride,
            boolean onDesktop,
            boolean wasOpenedFromTaskbar) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.TAG_KEYBOARD_QUICKSWITCH_FLAKY,
                    "KeyboardQuickSwitchViewController.openQuickSwitchView: overrideIndex="
                            + currentFocusIndexOverride);
        }
        final boolean isTransientTaskBar = mContext.isTransientTaskbar();
        positionView(wasOpenedFromTaskbar, isTransientTaskBar);

        // Keep the taskbar unstashed if the KQS is opened.
        if (wasOpenedFromTaskbar && isTransientTaskBar) {
            mControllers.taskbarStashController.updateTaskbarTimeout(/* isAutohideSuspended= */
                    true);
        }

        mOverlayContext.getDragLayer().addView(mKeyboardQuickSwitchView);
        mOnDesktop = onDesktop;
        mWasOpenedFromTaskbar = wasOpenedFromTaskbar;

        if (ENABLE_TASKBAR_OVERFLOW.isTrue() && wasOpenedFromTaskbar) {
            mKeyboardQuickSwitchView.enableScrollArrowSupport();
        }

        mKeyboardQuickSwitchView.applyLoadPlan(
                mOverlayContext,
                tasks,
                updateTasks,
                currentFocusIndexOverride,
                mViewCallbacks,
                /* useAnimationStartDelay= */ !wasOpenedFromTaskbar);
    }

    protected void updateQuickSwitchView(
            @NonNull List<GroupTask> tasks,
            int currentFocusIndexOverride,
            boolean useAnimationStartDelay) {
        mKeyboardQuickSwitchView.applyLoadPlan(
                mOverlayContext,
                tasks,
                /* updateTasks= */ true,
                currentFocusIndexOverride,
                mViewCallbacks,
                useAnimationStartDelay);
    }

    protected void positionView(boolean wasOpenedFromTaskbar, boolean isTransientTaskbar) {
        if (!wasOpenedFromTaskbar) {
            // Keep the default positioning.
            return;
        }

        BaseDragLayer.LayoutParams lp = new BaseDragLayer.LayoutParams(
                mKeyboardQuickSwitchView.getLayoutParams());
        final Resources resources = mKeyboardQuickSwitchView.getResources();
        final int marginHorizontal = resources.getDimensionPixelSize(
                R.dimen.keyboard_quick_switch_margin_ends);

        final DeviceProfile dp = mContext.getDeviceProfile();
        // Calculate the additional margin space that the KQS should move up for the transient
        // taskbar. The value of spaceForTaskbar is the distance between the bottom of the KQS
        // view with 0 bottom margin to the top of the transient taskbar view.
        final int spaceForTaskbar = isTransientTaskbar ? dp.getTaskbarProfile().getHeight()
                + dp.getTaskbarProfile().getBottomMargin()
                - dp.getTaskbarProfile().getStashedTaskbarHeight() : 0;
        final int marginBottom = spaceForTaskbar + resources.getDimensionPixelSize(
                R.dimen.keyboard_quick_switch_margin_bottom);

        lp.setMargins(marginHorizontal, 0, marginHorizontal, marginBottom);
        lp.width = BaseDragLayer.LayoutParams.WRAP_CONTENT;
        lp.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        mKeyboardQuickSwitchView.setLayoutParams(lp);
    }

    protected void updateLayoutForSurface(
            int currentFocusIndexOverride, boolean updateLayoutFromTaskbar) {
        mKeyboardQuickSwitchView.animateOpen(currentFocusIndexOverride, !updateLayoutFromTaskbar);
    }

    boolean isCloseAnimationRunning() {
        return mCloseAnimation != null;
    }

    protected void closeQuickSwitchView(boolean animate) {
        if (TestProtocol.sDebugTracing) {
            Log.d(TestProtocol.TAG_KEYBOARD_QUICKSWITCH_FLAKY,
                    "KeyboardQuickSwitchViewController.closeQuickSwitchView: animate=" + animate);
        }
        if (isCloseAnimationRunning()) {
            if (!animate) {
                // Intentionally call end() instead of cancel() to immediately fast-forward the
                // animation to its final state. Cancel the CUJ beforehand so we do not record a
                // misleading jank trace for a fast-forwarded/truncated close animation.
                InteractionJankMonitorWrapper.cancel(
                        Cuj.CUJ_LAUNCHER_KEYBOARD_QUICK_SWITCH_CLOSE);
                mCloseAnimation.end();
            }
            // Let currently-running animation finish.
            return;
        }
        mControllerCallbacks.onCloseStarted();
        if (!animate) {
            InteractionJankMonitorWrapper.cancel(Cuj.CUJ_LAUNCHER_KEYBOARD_QUICK_SWITCH_OPEN);
            onCloseComplete(/* success= */ false);
            return;
        }
        mCloseAnimation = mKeyboardQuickSwitchView.getCloseAnimation();

        mCloseAnimation.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationStart(Animator animation) {
                super.onAnimationStart(animation);
                InteractionJankMonitorWrapper.begin(
                        mKeyboardQuickSwitchView, Cuj.CUJ_LAUNCHER_KEYBOARD_QUICK_SWITCH_CLOSE);
            }
        });
        mCloseAnimation.addListener(AnimatorListeners.forEndCallback(this::onCloseComplete));
        mCloseAnimation.start();
    }

    /** Launches the currently-focused task. */
    protected void launchFocusedTask() {
        if (mCurrentFocusIndex != -1) {
            launchTaskAt(mCurrentFocusIndex);
            return;
        }

        // If the user quick switches too quickly, updateCurrentFocusIndex might not have run.
        launchTaskAt(mControllerCallbacks.isFirstTaskRunning()
                && mKeyboardQuickSwitchView.getTaskCount() > 1 ? 1 : 0);
    }

    private void launchTaskAt(int index) {
        if (isCloseAnimationRunning()) {
            // Ignore taps on task views and alt key unpresses while the close animation is running.
            return;
        }

        // Even with a valid index, this can be null if the user tries to quick switch before the
        // views have been added in the KeyboardQuickSwitchView.
        GroupTask task = mControllerCallbacks.getTaskAt(index);
        if (task == null) {
            return;
        }

        if (mControllerCallbacks.isTaskRunning(task)) {
            // Ignore attempts to run the selected task if it is already running.
            return;
        }

        RemoteTransition slideInTransition = getSlideInTransition();
        int taskId = task.getTasks().getFirst().key.id;
        SystemUiProxy systemUiProxy = SystemUiProxy.INSTANCE.get(mContext);

        // All DesktopTasks, irrespective of whether desktop mode is active, are launched here as
        // the class DesktopTask is used in a special way by KQS view for showing thumbnails of
        // freeform tasks.
        if (task instanceof DesktopTask desktopTask) {
            // canUnminimizeDesktopTask API expects the task to be a single task, so convert it.
            boolean canUnminimizeDesktopTask = mContext.canUnminimizeDesktopTask(
                    new SingleTask(desktopTask.getTasks().getFirst()));
            int currentDeskId = DesktopVisibilityController.INSTANCE.get(mContext)
                    .getActiveDeskId(desktopTask.getDisplayId());

            // Use the custom un-minimize desktop transition if we are on the same desktop but the
            // app we want to launch is currently minimized.
            RemoteTransition remoteTransition;
            if (currentDeskId == desktopTask.getDeskId() && canUnminimizeDesktopTask) {
                remoteTransition = getUnminimizeTransition();
            } else {
                remoteTransition = slideInTransition;
            }

            UI_HELPER_EXECUTOR.execute(
                    () -> systemUiProxy.activateDesk(desktopTask.getDeskId(),
                            Flags.enableAltTabDeskSwitchAnimationsInShell() ? /* transition= */ null
                                    : remoteTransition,
                            taskId, DesktopModeTransitionSource.KEYBOARD_SHORTCUT));
            return;
        }

        // Use the special API if user wants to switch to a fullscreen app while in desktop.
        if (mOnDesktop && task instanceof SingleTask) {
            UI_HELPER_EXECUTOR.execute(
                    () -> systemUiProxy.moveToFullscreen(taskId,
                            DesktopModeTransitionSource.KEYBOARD_SHORTCUT,
                            Flags.enableAltTabDeskSwitchAnimationsInShell() ? /* transition= */ null
                                    : slideInTransition));
            return;
        }

        // For all other cases, let TaskbarActivityContext handle launching the task.
        mContext.handleGroupTaskLaunch(
                task,
                slideInTransition,
                mOnDesktop,
                DesktopTaskToFrontReason.ALT_TAB,
                mKeyboardQuickSwitchView.getTaskAt(index),
                DesktopModeTransitionSource.KEYBOARD_SHORTCUT);
    }

    private RemoteTransition getSlideInTransition() {
        return new RemoteTransition(new SlideInRemoteTransition(
                Utilities.isRtl(mContext.getResources()),
                mContext.getDeviceProfile().getOverviewProfile().getPageSpacing(),
                QuickStepContract.getWindowCornerRadius(mContext),
                AnimationUtils.loadInterpolator(
                        mContext, android.R.interpolator.fast_out_extra_slow_in)),
                "SlideInTransition");
    }

    private RemoteTransition getUnminimizeTransition() {
        return new RemoteTransition(
                new DesktopAppLaunchTransition(
                        mContext,
                        DisplayController.INSTANCE.get(mContext),
                        UNMINIMIZE,
                        Cuj.CUJ_DESKTOP_MODE_KEYBOARD_QUICK_SWITCH_APP_LAUNCH,
                        getTaskbarUiThread(),
                        TaskbarIconPositionLocator.Companion.createTaskbarIconLocator(
                                mContext.getTaskbarProvider())
                ),
                "DesktopKeyboardQuickSwitchUnminimize");
    }

    private void onCloseComplete(boolean success) {
        mCloseAnimation = null;

        if (success) {
            InteractionJankMonitorWrapper.end(Cuj.CUJ_LAUNCHER_KEYBOARD_QUICK_SWITCH_CLOSE);
        } else {
            InteractionJankMonitorWrapper.cancel(Cuj.CUJ_LAUNCHER_KEYBOARD_QUICK_SWITCH_CLOSE);
        }

        // Reset the view callbacks to prevent `onDetachedFromWindow` getting called in response to
        // the `removeView(mKeyboardQuickSwitchView)` call.
        mKeyboardQuickSwitchView.resetViewCallbacks();
        if (!mDetachingFromWindow) {
            mOverlayContext.getDragLayer().removeView(mKeyboardQuickSwitchView);
        }
        mControllerCallbacks.onCloseComplete();
    }

    protected void onDestroy() {
        closeQuickSwitchView(false);
    }

    public void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(prefix + "KeyboardQuickSwitchViewController:");
        pw.println(prefix + "\thasFocus=" + mKeyboardQuickSwitchView.hasFocus());
        pw.println(prefix + "\tisCloseAnimationRunning=" + isCloseAnimationRunning());
        pw.println(prefix + "\tmCurrentFocusIndex=" + mCurrentFocusIndex);
        pw.println(prefix + "\tmOnDesktop=" + mOnDesktop);
        pw.println(prefix + "\tmWasOpenedFromTaskbar=" + mWasOpenedFromTaskbar);
        pw.println(prefix + "\tdisplayId=" + mContext.getDisplayId());
    }

    /**
     * @return True if the MotionEvent is over the {@link KeyboardQuickSwitchView}.
     */
    protected boolean isEventOverKeyboardQuickSwitch(TaskbarOverlayDragLayer dl, MotionEvent ev) {
        return dl.isEventOverView(mKeyboardQuickSwitchView, ev);
    }

    class ViewCallbacks implements FocusState.FocusChangeListener {
        public final OnBackInvokedCallback onBackInvokedCallback = () -> closeQuickSwitchView(true);

        boolean onKeyUp(int keyCode, KeyEvent event, boolean isRTL, boolean allowTraversal) {
            if (keyCode != KeyEvent.KEYCODE_TAB
                    && keyCode != KeyEvent.KEYCODE_DPAD_RIGHT
                    && keyCode != KeyEvent.KEYCODE_DPAD_LEFT
                    && keyCode != KeyEvent.KEYCODE_GRAVE
                    && keyCode != KeyEvent.KEYCODE_ESCAPE
                    && keyCode != KeyEvent.KEYCODE_ENTER) {
                return false;
            }
            if (keyCode == KeyEvent.KEYCODE_GRAVE || keyCode == KeyEvent.KEYCODE_ESCAPE) {
                closeQuickSwitchView(true);
                return true;
            }
            if (keyCode == KeyEvent.KEYCODE_ENTER) {
                launchTaskAt(mCurrentFocusIndex);
                return true;
            }
            if (!allowTraversal) {
                return false;
            }
            boolean traverseBackwards = (keyCode == KeyEvent.KEYCODE_TAB && event.isShiftPressed())
                    || (keyCode == KeyEvent.KEYCODE_DPAD_RIGHT && isRTL)
                    || (keyCode == KeyEvent.KEYCODE_DPAD_LEFT && !isRTL);
            int taskCount = mKeyboardQuickSwitchView.getTaskCount();
            int toIndex = mCurrentFocusIndex == -1
                    // Focus the second-most recent app if possible
                    ? (taskCount > 1 ? 1 : 0)
                    : (traverseBackwards
                            // focus a more recent task or loop back to the opposite end
                            ? Math.max(0, mCurrentFocusIndex == 0
                                    ? taskCount - 1 : mCurrentFocusIndex - 1)
                            // focus a less recent app or loop back to the opposite end
                            : ((mCurrentFocusIndex + 1) % taskCount));

            if (mCurrentFocusIndex == toIndex) {
                return true;
            }
            mKeyboardQuickSwitchView.animateFocusMove(mCurrentFocusIndex, toIndex);

            return true;
        }

        void updateCurrentFocusIndex(int index) {
            mCurrentFocusIndex = index;
        }

        void launchTaskAt(int index) {
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.TAG_KEYBOARD_QUICKSWITCH_FLAKY,
                        "ViewCallbacks.launchTaskAt: index=" + index);
            }
            mCurrentFocusIndex = index;
            mContext.launchKeyboardFocusedTask();
        }

        void updateThumbnailInBackground(
                Task task, boolean isTaskRunning, Consumer<ThumbnailData> callback) {
            mControllerCallbacks.updateThumbnailInBackground(
                    task, isTaskRunning, callback);
        }

        void updateIconInBackground(Task task, Consumer<Task> callback) {
            mControllerCallbacks.updateIconInBackground(task, callback);
        }

        boolean isAspectRatioSquare() {
            return mControllerCallbacks.isAspectRatioSquare();
        }

        boolean isLandscape() {
            return mControllerCallbacks.isLandscape();
        }

        void onViewDetchedFromWindow() {
            if (TestProtocol.sDebugTracing) {
                Log.d(TestProtocol.TAG_KEYBOARD_QUICKSWITCH_FLAKY,
                        "ViewCallbacks.onViewDetchedFromWindow");
            }
            mDetachingFromWindow = true;
            closeQuickSwitchView(false);
            mDetachingFromWindow = false;
        }

        @Override
        public void onFocusedDisplayChanged(int displayId) {
            if (mContext.getDisplayId() != displayId) {
                closeQuickSwitchView(/* animate= */ true);
            }
        }

        boolean isTaskRunning(@Nullable GroupTask task) {
            return mControllerCallbacks.isTaskRunning(task);
        }
    }
}
