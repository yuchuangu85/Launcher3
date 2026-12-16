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

import static android.app.ActivityTaskManager.INVALID_TASK_ID;

import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION;
import static com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP;
import static com.android.launcher3.util.SplitConfigurationOptions.getLogEventForPosition;
import static com.android.quickstep.RecentsFilterState.EMPTY_FILTER;
import static com.android.window.flags.Flags.disableTaskbarIconMenuInSplitSelect;

import android.content.Intent;
import android.content.pm.LauncherApps;
import android.util.Pair;
import android.view.MotionEvent;
import android.view.View;
import android.window.RemoteTransition;

import androidx.annotation.AnyThread;
import androidx.annotation.CallSuper;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.logging.InstanceId;
import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.LauncherSettings;
import com.android.launcher3.LauncherState;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.ItemInfoWithIcon;
import com.android.launcher3.model.data.WorkspaceItemInfo;
import com.android.launcher3.taskbar.bubbles.BubbleBarController;
import com.android.launcher3.taskbar.customization.TaskbarFeatureEvaluator;
import com.android.launcher3.taskbar.customization.TaskbarSpecsEvaluator;
import com.android.launcher3.util.AsyncView;
import com.android.launcher3.util.RunnableList;
import com.android.launcher3.util.SplitConfigurationOptions;
import com.android.launcher3.util.SplitConfigurationOptions.SplitPositionOption;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.quickstep.GestureState;
import com.android.quickstep.RecentsAnimationCallbacks;
import com.android.quickstep.SystemUiProxy;
import com.android.quickstep.TopTaskTracker;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.LogUtils;
import com.android.quickstep.util.SplitTask;
import com.android.quickstep.views.TaskContainer;
import com.android.quickstep.views.TaskView;
import com.android.systemui.shared.recents.model.Task;
import com.android.systemui.shared.system.QuickStepContract.SystemUiStateFlags;
import com.android.wm.shell.shared.bubbles.BubbleBarLocation;

import java.io.PrintWriter;
import java.util.Collections;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Base class for providing different taskbar UI
 */
public class TaskbarUIController implements BubbleBarController.BubbleBarLocationListener {
    // Initialized in init.
    protected TaskbarControllers mControllers;

    protected boolean mSkipLauncherVisibilityChange;
    private boolean mAllowInitialSplitSelection;

    @CallSuper
    protected void init(TaskbarControllers taskbarControllers) {
        mControllers = taskbarControllers;
    }

    @CallSuper
    protected void onDestroy() {
        mControllers = null;
        RecentsViewInteractor recentsView = getRecentsViewInteractor();
        if (recentsView != null) {
            recentsView.setTaskLaunchListener(null);
            recentsView.setTaskLaunchCancelledRunnable(null);
            recentsView.clearSplitSelectionListener();
        }
    }

    protected TaskbarSpecsEvaluator getTaskbarSpecsEvaluator() {
        return mControllers.taskbarActivityContext.getTaskbarSpecsEvaluator();
    }

    protected boolean isTaskbarTouchable() {
        return true;
    }

    /**
     * Returns true if this controller supports adding shortcuts to the workspace.
     */
    public boolean canAddWorkspaceShortcut() {
        return false;
    }

    /**
     * Adds the specified shortcut item to the workspace.
     */
    public void addToWorkspace(
            ItemInfo item, boolean accessibility, @Nullable Consumer<Boolean> callback) {
    }

    /**
     * This should only be called by TaskbarStashController so that a TaskbarUIController can
     * disable stashing. All other controllers should use
     * {@link TaskbarStashController#supportsVisualStashing()} as the source of truth.
     */
    public boolean supportsVisualStashing() {
        return true;
    }

    protected void onStashedInAppChanged() { }

    /**
     * Called when taskbar icon layout bounds change.
     */
    protected void onIconLayoutBoundsChanged() { }

    protected String getTaskbarUIControllerName() {
        return "TaskbarUIController";
    }

    /** Called when an icon is launched. */
    public void onTaskbarIconLaunched(ItemInfo item) { }

    public View getRootView() {
        return mControllers.taskbarActivityContext.getDragLayer();
    }

    /**
     * Manually closes the overlay window.
     */
    public void hideOverlayWindow() {
        if (mControllers == null) {
            return;
        }
        mControllers.keyboardQuickSwitchController.closeQuickSwitchView();
        boolean isTransientTaskbar = mControllers.taskbarActivityContext.isTransientTaskbar();
        if (!isTransientTaskbar || mControllers.taskbarAllAppsController.isOpen()) {
            mControllers.taskbarOverlayController.hideWindow();
        }
    }

    /**
     * User expands PiP to full-screen (or split-screen) mode, try to hide the Taskbar.
     */
    public void onExpandPip() {
        if (mControllers != null) {
            final TaskbarStashController stashController = mControllers.taskbarStashController;

            stashController.updateStateForFlag(FLAG_IN_APP, true);
            stashController.applyState();
        }
    }

    /**
     * SysUI flags updated, see QuickStepContract.SYSUI_STATE_* values.
     */
    public void updateStateForSysuiFlags(@SystemUiStateFlags long sysuiFlags) {
    }

    /**
     * Returns {@code true} iff taskbar is stashed.
     */
    public boolean isTaskbarStashed() {
        return mControllers.taskbarStashController.isStashed();
    }

    /**
     * Returns {@code true} iff taskbar All Apps is open.
     */
    public boolean isTaskbarAllAppsOpen() {
        return mControllers.taskbarAllAppsController.isOpen();
    }

    /**
     * Called at the end of the swipe gesture on Transient taskbar.
     */
    public void startTranslationSpring() {
        mControllers.taskbarActivityContext.startTranslationSpring();
    }

    /**
     * @return if we should allow taskbar to auto stash
     */
    @AnyThread
    public boolean shouldAllowTaskbarToAutoStash() {
        return mControllers.taskbarActivityContext.shouldAllowTaskbarToAutoStash();
    }

    public TaskbarIconPositionLocator.TaskbarProvider getTaskbarProvider() {
        return mControllers.taskbarActivityContext.getTaskbarProvider();
    }

    public TaskbarFeatureEvaluator getTaskbarFeatureEvaluator() {
        return mControllers.taskbarActivityContext.getTaskbarFeatureEvaluator();
    }

    public void setAllowInitialSplitSelection(boolean allowInitialSplitSelection) {
        mAllowInitialSplitSelection = allowInitialSplitSelection;
    }

    public boolean getAllowInitialSplitSelection() {
        if (!disableTaskbarIconMenuInSplitSelect()) {
            return mAllowInitialSplitSelection;
        }
        return mControllers.taskbarInteractionPolicyController.getAllowInitialSplitSelection();
    }

    /**
     * @param ev MotionEvent in screen coordinates.
     * @return Whether any Taskbar item could handle the given MotionEvent if given the chance.
     */
    public boolean isEventOverAnyTaskbarItem(MotionEvent ev) {
        return mControllers.taskbarViewController.isEventOverAnyItem(ev)
                || mControllers.navbarButtonsViewController.isEventOverAnyItem(ev);
    }

    /** Checks if the given {@link MotionEvent} is over the bubble bar views. */
    public boolean isEventOverBubbleBarViews(MotionEvent ev) {
        return mControllers.bubbleControllers.map(
                bubbleControllers ->
                        bubbleControllers.bubbleStashController.isEventOverBubbleBarViews(ev))
                .orElse(false);
    }

    /**
     * Returns true if icons should be aligned to hotseat in the current transition.
     */
    public boolean isIconAlignedWithHotseat() {
        return false;
    }

    /**
     * Returns true if hotseat icons are on top of view hierarchy when aligned in the current state.
     */
    public boolean isHotseatIconOnTopWhenAligned() {
        return true;
    }

    public boolean isAnimatingToHotseat() {
        return false;
    }

    /**
     * Skips to the end of the animation to Hotseat - should only be used if
     * {@link #isAnimatingToHotseat()} returns true.
     */
    public void endAnimationToHotseat() {}

    /** Returns {@code true} if Taskbar is currently within overview. */
    protected boolean isInOverviewUi() {
        return false;
    }


    /**
     * Closes any open floating views in the Launcher activity.
     */
    protected void closeOpenLauncherViews() {
    }

    /**
     * Toggles all apps UI. Default implementation opens Taskbar All Apps, but may be overridden to
     * open different Alls Apps variant depending on the context.
     * @param focusSearch indicates whether All Apps should be opened with search input focused.
     */
    protected void toggleAllApps(boolean focusSearch) {
        if (mControllers == null) {
            return;
        }
        if (focusSearch) {
            mControllers.taskbarAllAppsController.toggleSearch();
        } else {
            mControllers.taskbarAllAppsController.toggle();
        }
    }

    /**
     * Return true only if drags originating from taskbar window is dragging an item. Drag
     * originating from all apps using {@link TaskbarOverlayContext} is excluded.
     */
    public boolean isDraggingItem() {
        boolean bubblesDragging = false;
        if (mControllers.bubbleControllers.isPresent()) {
            bubblesDragging =
                    mControllers.bubbleControllers.get().bubbleDragController.isDragging();
        }
        return mControllers.taskbarDragController.isDragging() || bubblesDragging;
    }

    @CallSuper
    protected void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(String.format(
                "%sTaskbarUIController: using an instance of %s",
                prefix,
                getTaskbarUIControllerName()));
    }

    /**
     * Returns RecentsViewInteractor. Overwritten in LauncherTaskbarUIController and
     * FallbackTaskbarUIController with Launcher-specific implementations. Returns null for other
     * UI controllers (like DesktopTaskbarUIController) that don't have a RecentsView.
     */
    public @Nullable RecentsViewInteractor getRecentsViewInteractor() {
        return null;
    }

    @Nullable
    public SplitPositionOption getSupportedSplitPosition() {
        if (mControllers == null) return null;
        boolean canShowSplitOptions = mControllers.taskbarStashController.isInOverview()
                || !mControllers.taskbarDesktopModeController.shouldShowDesktopTasksInTaskbar(
                mControllers.taskbarActivityContext.getDisplayId());

        if (!canShowSplitOptions) return null;
        return com.android.launcher3.Utilities.getSplitPositionOption(
                mControllers.taskbarActivityContext.getDeviceProfile());
    }

    private void startInitialSplitSelection(
            SplitConfigurationOptions.SplitSelectSource splitSelectSource) {
        RecentsViewInteractor recentsView = getRecentsViewInteractor();
        if (recentsView == null) return;

        recentsView.findLastActiveTasksAndRunCallback(
                EMPTY_FILTER,
                Collections.singletonList(splitSelectSource.getItemInfo().getResolvedTargetInfo()),
                false /* findExactPairMatch */,
                foundTasks -> {
                    @Nullable Task foundTask = foundTasks[0];
                    splitSelectSource.alreadyRunningTaskId = foundTask == null
                            ? INVALID_TASK_ID
                            : foundTask.key.id;
                    splitSelectSource.animateCurrentTaskDismissal = foundTask != null;
                    recentsView.initiateSplitSelect(splitSelectSource);
                }
        );
    }

    /** Starts split selection */
    public void startSplitSelection(SplitConfigurationOptions.SplitSelectSource splitSelectSource) {
        TaskbarActivityContext target = mControllers.taskbarActivityContext;

        // Add callbacks depending on what type of Taskbar context we're in (Taskbar or AllApps)
        target.onSplitScreenMenuButtonClicked();
        AbstractFloatingView.closeAllOpenViews(target);

        // TODO(b/538019049): revisit launcher state settings for `getAllowInitialSplitSelection`
        TopTaskTracker.CachedTaskInfo topTask = TopTaskTracker.INSTANCE.get(target)
                .getCachedTopTask(/* filterOnlyVisibleRecents= */ true, target.getDisplayId());
        boolean hasRunningTask = topTask != null
                && topTask.getLegacyBaseTask() != null
                && !topTask.isHomeTask()
                && !topTask.isRecentsTask();

        if (getAllowInitialSplitSelection() || !hasRunningTask) {
            startInitialSplitSelection(splitSelectSource);
            return;
        }

        ItemInfo itemInfo = splitSelectSource.getItemInfo();

        // - Immediately launch split with the running app
        Pair<InstanceId, com.android.launcher3.logging.InstanceId> instanceIds =
                LogUtils.getShellShareableInstanceId();
        target.getStatsLogManager().logger()
                .withItemInfo(itemInfo)
                .withInstanceId(instanceIds.second)
                .log(getLogEventForPosition(splitSelectSource.position.stagePosition));

        if (itemInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT) {
            WorkspaceItemInfo workspaceItemInfo = (WorkspaceItemInfo) itemInfo;
            SystemUiProxy.INSTANCE.get(target).startShortcut(
                    workspaceItemInfo.getIntent().getPackage(),
                    workspaceItemInfo.getDeepShortcutId(),
                    splitSelectSource.position.stagePosition,
                    null,
                    workspaceItemInfo.user,
                    instanceIds.first);
        } else {
            SystemUiProxy.INSTANCE.get(target).startIntent(
                    target.getSystemService(LauncherApps.class).getMainActivityLaunchIntent(
                            itemInfo.getIntent().getComponent(),
                            null,
                            itemInfo.user),
                    itemInfo.user.getIdentifier(),
                    new Intent(),
                    splitSelectSource.position.stagePosition,
                    null,
                    instanceIds.first);
        }
    }

    /**
     * Adds the provided `task` as a second app in splitscreen.
     */
    public void moveRunningTaskToSplitSelection(@NonNull Task task, @Nullable ItemInfo itemInfo,
            View startingView) {
        // When launching from Taskbar, set FLAG_IN_APP immediately to reduce potential visual noise
        // during the app open transition.
        if (mControllers.taskbarStashController != null) {

            mControllers.taskbarStashController.updateStateForFlag(FLAG_IN_APP, true);
            mControllers.taskbarStashController.applyState();
        }

        RecentsViewInteractor recents = getRecentsViewInteractor();
        if (recents == null) {
            return;
        }
        int initialTaskId = recents.getInitialTaskId();

        if (task.key.id == initialTaskId && itemInfo instanceof ItemInfoWithIcon infoWithIcon
                && infoWithIcon.supportsMultiInstance()) {
            // Clicked task is already staged, find another instance
            Predicate<GroupTask> filter = groupTask -> {
                for (Task t : groupTask.getTasks()) {
                    if (t.key.id == initialTaskId) {
                        return false;
                    }
                }
                return true;
            };

            recents.findLastActiveTasksAndRunCallback(
                    filter,
                    Collections.singletonList(infoWithIcon.getResolvedTargetInfo()),
                    false /* findExactPairMatch */,
                    foundTasks -> {
                        Task foundTask = foundTasks[0];
                        if (foundTask != null) {
                            // Reuse background task
                            recents.confirmSplitSelect(
                                    null /* containerTaskView */,
                                    foundTask,
                                    task.icon,
                                    startingView,
                                    foundTask.thumbnail != null
                                                    ? foundTask.thumbnail.getThumbnail()
                                            : null,
                                    null /* intent */,
                                    null /* user */,
                                    itemInfo);
                        } else {
                            // No other task, start intent
                            Intent intent = itemInfo.getIntent();
                            Intent launchIntent = new Intent(intent)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    .addFlags(Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
                            recents.confirmSplitSelect(
                                    null /* containerTaskView */,
                                    null /* task */,
                                    task.icon,
                                    startingView,
                                    null /* thumbnail */,
                                    launchIntent,
                                    itemInfo.user,
                                    itemInfo);
                        }
                    });
            return;
        }

        // Fallback to existing behavior if not the same task or doesn't support
        // multi-instance
        recents.confirmSplitSelect(
                null /* containerTaskView */,
                task /* task */,
                task.icon,
                startingView,
                task.thumbnail != null ? task.thumbnail.getThumbnail() : null /* thumbnail */,
                null /* intent */,
                null /* user */,
                itemInfo);
    }

    /**
     * Uses the clicked Taskbar icon to launch a second app for splitscreen.
     */
    public void triggerSecondAppForSplit(ItemInfoWithIcon info, Intent intent, View startingView,
            Predicate<GroupTask> filter) {
        // When launching from Taskbar, e.g. from Overview, set FLAG_IN_APP immediately
        // to reduce potential visual noise during the app open transition.
        if (mControllers.taskbarStashController != null) {

            mControllers.taskbarStashController.updateStateForFlag(FLAG_IN_APP, true);
            mControllers.taskbarStashController.applyState();
        }

        RecentsViewInteractor recents = getRecentsViewInteractor();
        recents.findLastActiveTasksAndRunCallback(
                filter,
                Collections.singletonList(info.getResolvedTargetInfo()),
                false /* findExactPairMatch */,
                foundTasks -> {
                    @Nullable Task foundTask = foundTasks[0];
                    if (foundTask != null) {
                        // Use AsyncView to find the TaskView on the main thread
                        AsyncView<TaskView> asyncTaskView =
                                recents.getTaskViewByTaskId(foundTask.key.id);
                        asyncTaskView.postCallbackWithNull(foundTaskView -> {
                            if (foundTaskView != null) {
                                TaskContainer taskContainer =
                                        foundTaskView.getTaskContainerById(foundTask.key.id);
                                recents.confirmSplitSelect(
                                        foundTaskView,
                                        foundTask,
                                        taskContainer.getIconView().getDrawable(),
                                        taskContainer.getSnapshotView(),
                                        taskContainer.getThumbnail(),
                                        null /* intent */,
                                        null /* user */,
                                        info);
                            } else {
                                // Task is running but card is not in Recents. Use fallbacks.
                                recents.confirmSplitSelect(
                                        null /* containerTaskView */,
                                        foundTask,
                                        info.newIcon(mControllers.taskbarActivityContext),
                                        startingView,
                                        null /* thumbnail */,
                                        null /* intent */,
                                        null /* user */,
                                        info);
                            }
                        });
                    } else {
                        // No running app of that type, create a new instance as second app.
                        recents.confirmSplitSelect(
                                null /* containerTaskView */,
                                null /* task */,
                                info.newIcon(mControllers.taskbarActivityContext),
                                startingView,
                                null /* thumbnail */,
                                intent,
                                info.user,
                                info);
                    }
                }
        );
    }

    /**
     * Opens the Keyboard Quick Switch View.
     *
     * This will set the focus to the first task from the right (from the left in RTL)
     */
    public void openQuickSwitchView() {
        mControllers.keyboardQuickSwitchController.openQuickSwitchView();
    }

    /** Launches the focused task and closes the Keyboard Quick Switch View. */
    public void launchFocusedTask() {
        mControllers.keyboardQuickSwitchController.launchFocusedTask();
        mControllers.keyboardQuickSwitchController.closeQuickSwitchView();
    }

    /**
     * Launches the given task in split-screen.
     */
    public void launchSplitTasks(
            @NonNull SplitTask splitTask, @Nullable RemoteTransition remoteTransition) {
        RecentsViewInteractor recentsViewInteractor = getRecentsViewInteractor();
        if (recentsViewInteractor == null) {
            return;
        }

        recentsViewInteractor.launchSplitTask(splitTask, remoteTransition);
    }

    /**
     * Returns the matching view (if any) in the taskbar.
     * @param view The view to match.
     */
    public @Nullable View findMatchingView(View view) {
        if (!(view.getTag() instanceof ItemInfo)) {
            return null;
        }
        ItemInfo info = (ItemInfo) view.getTag();
        if (info.container != CONTAINER_HOTSEAT && info.container != CONTAINER_HOTSEAT_PREDICTION) {
            return null;
        }

        // Taskbar has the same items as the hotseat and we can use screenId to find the match.
        int screenId = info.screenId;
        View[] views = mControllers.taskbarViewController.getIconViews();
        for (int i = views.length - 1; i >= 0; --i) {
            if (views[i] != null
                    && views[i].getTag() instanceof ItemInfo
                    && ((ItemInfo) views[i].getTag()).screenId == screenId) {
                return views[i];
            }
        }
        return null;
    }

    /**
     * Callback for when launcher state transition completes after user swipes to home.
     * @param finalState The final state of the transition.
     */
    public void onStateTransitionCompletedAfterSwipeToHome(LauncherState finalState) {
        // Overridden
    }

    /** Called when Taskbar's All Apps is closed. */
    public void onTaskbarAllAppsClosed() { }

    public boolean isStateTransitionToAllAppsInProgress() {
        return false;
    }

    /**
     * Refreshes the resumed state of this ui controller.
     */
    public void refreshResumedState() {}

    /** Adjusts the hotseat for the bubble bar. */
    public void adjustHotseatForBubbleBar(boolean isBubbleBarVisible) {}

    /**
     * Launches the focused task in the Keyboard Quick Switch view through the OverviewCommandHelper
     * <p>
     * Use this helper method when the focused task may be the overview task.
     */
    public void launchKeyboardFocusedTask() {
        mControllers.navButtonController.hideOverview();
    }

    /**
     * Adjusts the taskbar based on the visibility of the launcher.
     * @param isVisible True if launcher is visible, false otherwise.
     */
    public void onLauncherVisibilityChanged(boolean isVisible) {

        mControllers.taskbarStashController.updateStateForFlag(FLAG_IN_APP, !isVisible);
        mControllers.taskbarStashController.applyState();
    }

    /**
     * Request for UI controller to ignore animations for the next callback for the end of recents
     * animation
     */
    public void setSkipNextRecentsAnimEnd() {
        // Overridden
    }

    /**
     * Sets whether the user is going home based on the current gesture.
     */
    public void setUserIsNotGoingHome(boolean isNotGoingHome) {
        if (mControllers != null) {
            mControllers.taskbarStashController.setUserIsNotGoingHome(isNotGoingHome);
        }
    }

    /**
     * Sets whether to prevent taskbar from reacting to launcher visibility during the recents
     * transition animation.
     */
    public void setSkipLauncherVisibilityChange(boolean skip) {
        mSkipLauncherVisibilityChange = skip;
    }

    /** Sets whether the hotseat is stashed */
    public void stashHotseat(boolean stash) {
    }

    @Override
    public void onBubbleBarLocationAnimated(BubbleBarLocation location) {
    }

    @Override
    public void onBubbleBarLocationUpdated(BubbleBarLocation location) {
    }

    /** Un-stash the hotseat instantly */
    public void unStashHotseatInstantly() {
    }

    /**
     * Called when the taskbar is unstashing when user performs swipe-up gesture or hovers on the
     * taskbar with the mouse.
     */
    public void onUnstashTaskbar() {
    }

    /** Called when the user navigates home using the home button. */
    public void onNavigateHome() {
    }

    /**
     * Returns {@code true} if the current UI state is considered the home screen.
     */
    public boolean isOnHomeScreen() {
        return false;
    }

    /**
     * Called at the end of a gesture (see {@link GestureState.GestureEndTarget}).
     * @param endTarget Where the gesture animation is going to.
     * @param callbacks callbacks to track the recents animation lifecycle. The state change is
     *                 automatically reset once the recents animation finishes
     * @return An optional Animator to play in parallel with the default gesture end animation.
     */
    public @Nullable ThreadedAnimator getParallelAnimationToGestureEndTarget(
            GestureState.GestureEndTarget endTarget,
            long duration,
            @NonNull RecentsAnimationCallbacks callbacks) {
        return null;
    }

    /** Returns a RunnableList that will be executed when the state transition animation ends. */
    public @Nullable RunnableList getStateTransitionEndList() {
        return null;
    }
}
