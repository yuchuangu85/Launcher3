/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.quickstep.split;

import static android.app.WindowConfiguration.ACTIVITY_TYPE_HOME;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.internal.jank.Cuj.CUJ_DESKTOP_MODE_MOVE_TO_SPLIT_SCREEN;
import static com.android.launcher3.Flags.enableRecentsWindowVisibleState;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_SPLIT_LEFT_TOP;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPLIT_SELECTED_SECOND_APP;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPLIT_SELECTION_COMPLETE;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPLIT_SELECTION_EXIT_HOME;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPLIT_SELECTION_INITIATED;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR;
import static com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_BOTTOM_OR_RIGHT;
import static com.android.quickstep.RecentsFilterState.EMPTY_FILTER;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_PENDINGINTENT_PENDINGINTENT;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_PENDINGINTENT_TASK;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_SHORTCUT_TASK;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_SINGLE_INTENT_FULLSCREEN;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_SINGLE_SHORTCUT_FULLSCREEN;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_SINGLE_TASK_FULLSCREEN;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_TASK_PENDINGINTENT;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_TASK_SHORTCUT;
import static com.android.quickstep.split.SplitSelectDataHolder.SPLIT_TASK_TASK;
import static com.android.wm.shell.shared.split.SplitLaunchRequest.Builder.ORIENTATION_HORIZONTAL;
import static com.android.wm.shell.shared.split.SplitScreenConstants.KEY_EXTRA_WIDGET_INTENT;
import static com.android.wm.shell.shared.split.SplitScreenConstants.SNAP_TO_2_50_50;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.annotation.NonNull;
import android.annotation.UiThread;
import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.ActivityTaskManager;
import android.app.ActivityThread;
import android.app.PendingIntent;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ShortcutInfo;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.IBinder;
import android.os.RemoteException;
import android.os.UserHandle;
import android.util.Log;
import android.util.Pair;
import android.view.RemoteAnimationTarget;
import android.view.SurfaceControl;
import android.view.View;
import android.window.DesktopExperienceFlags;
import android.window.IRemoteTransitionFinishedCallback;
import android.window.RemoteTransition;
import android.window.RemoteTransitionStub;
import android.window.TransitionInfo;
import android.window.WindowContainerTransaction;

import androidx.annotation.AnyThread;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.internal.logging.InstanceId;
import com.android.launcher3.R;
import com.android.launcher3.SplitScreenUiState;
import com.android.launcher3.anim.PendingAnimation;
import com.android.launcher3.apppairs.AppPairIcon;
import com.android.launcher3.icons.IconProvider;
import com.android.launcher3.logging.StatsLogManager;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.ResolvedTargetInfo;
import com.android.launcher3.statehandlers.DepthController;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.taskbar.TaskbarInteractor;
import com.android.launcher3.testing.TestLogging;
import com.android.launcher3.testing.shared.TestProtocol;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.util.BackPressHandler;
import com.android.launcher3.util.ComponentKey;
import com.android.launcher3.util.SafeCloseable;
import com.android.launcher3.util.SplitConfigurationOptions.StagePosition;
import com.android.quickstep.OverviewComponentObserver;
import com.android.quickstep.RecentsAnimationCallbacks;
import com.android.quickstep.RecentsAnimationController;
import com.android.quickstep.RecentsAnimationTargets;
import com.android.quickstep.RecentsModel;
import com.android.quickstep.RemoteAnimationTargets;
import com.android.quickstep.SplitSelectionListener;
import com.android.quickstep.SystemUiProxy;
import com.android.quickstep.TaskViewUtils;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.util.ActiveGestureLog;
import com.android.quickstep.util.ExternalDisplaysKt;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.LogUtils;
import com.android.quickstep.util.ScalingWorkspaceRevealAnim;
import com.android.quickstep.util.SplitCornerRadiusUtil;
import com.android.quickstep.util.SplitTask;
import com.android.quickstep.util.SurfaceTransaction;
import com.android.quickstep.util.SurfaceTransactionApplier;
import com.android.quickstep.views.FloatingDesktopTaskView;
import com.android.quickstep.views.FloatingTaskView;
import com.android.quickstep.views.GroupedTaskView;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.quickstep.views.SplitInstructionsView;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.systemui.shared.recents.model.Task;
import com.android.systemui.shared.system.InteractionJankMonitorWrapper;
import com.android.systemui.shared.system.QuickStepContract;
import com.android.wm.shell.Flags;
import com.android.wm.shell.shared.split.SplitLaunchRequest;
import com.android.wm.shell.shared.split.SplitScreenConstants.PersistentSnapPosition;
import com.android.wm.shell.splitscreen.ISplitSelectListener;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * Represent data needed for the transient state when user has selected one app for split screen
 * and is in the process of either a) selecting a second app or b) exiting intention to invoke split
 */
public class SplitSelectStateController {
    private static final String TAG = "SplitSelectStateCtor";

    private RecentsViewContainer mContainer;
    private final RecentsModel mRecentTasksModel;
    @Nullable
    private Runnable mActivityBackCallback;
    private final SplitAnimationController mSplitAnimationController;
    private final AppPairsController mAppPairsController;
    private final SplitSelectDataHolder mSplitSelectDataHolder;
    private final StatsLogManager mStatsLogManager;
    private final SystemUiProxy mSystemUiProxy;
    private final StateManager mStateManager;
    @Nullable
    private SplitFromDesktopController mSplitFromDesktopController;
    @Nullable
    private SplitFromRunningTaskController mSplitFromRunningTaskController;
    @Nullable
    private DepthController<?, ?> mDepthController;
    private boolean mRecentsAnimationRunning;
    /** If {@code true}, animates the existing task view split placeholder view */
    private boolean mAnimateCurrentTaskDismissal;
    /**
     * Acts as a subset of {@link #mAnimateCurrentTaskDismissal}, we can't be dismissing from a
     * split pair task view without wanting to animate current task dismissal overall
     */
    private boolean mDismissingFromSplitPair;
    /** If not null, this is the TaskView we want to launch from */
    @Nullable
    private GroupedTaskView mLaunchingTaskView;
    /** If not null, this is the icon we want to launch from */
    private AppPairIcon mLaunchingIconView;

    /** True when the first selected split app is being launched in fullscreen. */
    private boolean mLaunchingFirstAppFullscreen;

    /**
     * Should be a constant from {@link com.android.internal.jank.Cuj} or -1, does not need to be
     * set for all launches. Used in conjunction with {@link #mLaunchingViewCuj} below.
     */
    private int mLaunchCuj = -1;
    private View mLaunchingViewCuj;

    private FloatingTaskView mFirstFloatingTaskView;
    private SplitInstructionsView mSplitInstructionsView;

    private final List<SplitSelectionListener> mSplitSelectionListeners = new ArrayList<>();
    /**
     * Tracks metrics from when first app is selected to split launch or cancellation. This also
     * gets passed over to shell when attempting to invoke split.
     */
    private Pair<InstanceId, com.android.launcher3.logging.InstanceId> mSessionInstanceIds;

    private boolean mIsDestroyed = false;
    private boolean mIsStagingAnimationRunning = false;

    private RecentsSurfaceManager mRecentsSurfaceManager;

    private final BackPressHandler mSplitBackHandler = new BackPressHandler() {
        @Override
        public boolean canHandleBack() {
            return isSplitSelectActive();
        }

        @Override
        public void onBackInvoked() {
            // When exiting from split selection, leave current context to go to
            // homescreen as well
            getSplitAnimationController().playPlaceholderDismissAnim(mContainer,
                    LAUNCHER_SPLIT_SELECTION_EXIT_HOME);
            if (mActivityBackCallback != null) {
                mActivityBackCallback.run();
            }
        }
    };

    private SplitScreenAppResolver mSplitScreenAppResolver;

    public SplitSelectStateController(RecentsViewContainer container,
            StateManager<?, ?> stateManager, @Nullable DepthController<?, ?> depthController,
            StatsLogManager statsLogManager, SystemUiProxy systemUiProxy, RecentsModel recentsModel,
            @Nullable Runnable activityBackCallback, SplitScreenUiState splitScreenUiState,
            SplitScreenAppResolver splitScreenAppResolver,
            @Nullable SplitFromRunningTaskController splitFromRunningTaskController,
            TaskViewUtils taskViewUtils) {
        mContainer = container;
        mStatsLogManager = statsLogManager;
        mSystemUiProxy = systemUiProxy;
        mStateManager = stateManager;
        mDepthController = depthController;
        mRecentTasksModel = recentsModel;
        mActivityBackCallback = activityBackCallback;
        mSplitAnimationController = new SplitAnimationController(this, taskViewUtils);
        mAppPairsController = new AppPairsController(mContainer, this, statsLogManager);
        mSplitSelectDataHolder = new SplitSelectDataHolder(
                mContainer.asContext(), splitScreenUiState);
        mSplitScreenAppResolver = splitScreenAppResolver;
        mSplitFromRunningTaskController = splitFromRunningTaskController;
    }

    public void onDestroy() {
        Log.d(TAG, "onDestroy: mContainer=" + mContainer + ", mIsDestroyed=" + mIsDestroyed);
        if (mIsDestroyed) {
            return;
        }
        mContainer = null;
        mIsDestroyed = true;
        mActivityBackCallback = null;
        mAppPairsController.onDestroy();
        mSplitSelectDataHolder.onDestroy();
        if (Flags.consolidateSplitKeyboardShortcutControllers()) {
            if (mSplitFromRunningTaskController != null) {
                mSplitFromRunningTaskController.onDestroy();
            }
        } else {
            if (mSplitFromDesktopController != null) {
                mSplitFromDesktopController.onDestroy();
            }
        }
        mSplitScreenAppResolver.destroy();
    }

    /**
     * @param alreadyRunningTask if set to {@link android.app.ActivityTaskManager#INVALID_TASK_ID}
     *                           then @param intent will be used to launch the initial task
     * @param intent will be ignored if @param alreadyRunningTask is set
     */
    public void setInitialTaskSelect(@Nullable Intent intent, @StagePosition int stagePosition,
            @NonNull ItemInfo itemInfo, StatsLogManager.EventEnum splitEvent,
            int alreadyRunningTask) {
        mSplitSelectDataHolder.setInitialTaskSelect(intent, stagePosition, itemInfo, splitEvent,
                alreadyRunningTask);
        createAndLogInstanceIdsForSession();
        dispatchOnSplitSelectionActive();
    }

    /**
     * To be called after first task selected from using a split shortcut from the fullscreen
     * running app.
     */
    public void setInitialTaskSelect(ActivityManager.RunningTaskInfo info,
            @StagePosition int stagePosition, @NonNull ItemInfo itemInfo,
            StatsLogManager.EventEnum splitEvent) {
        mSplitSelectDataHolder.setInitialTaskSelect(info, stagePosition, itemInfo, splitEvent);
        createAndLogInstanceIdsForSession();
        dispatchOnSplitSelectionActive();
    }


    /**
     * A version of {@link #findLastActiveTasksAndRunCallback(Predicate, List, boolean, Consumer)}
     * that always filters out desktop tasks.
     */
    public void findLastActiveTasksAndRunCallback(
            @Nullable List<ResolvedTargetInfo> resolvedTargetInfos, boolean findExactPairMatch,
            Consumer<Task[]> callback) {
        findLastActiveTasksAndRunCallback(EMPTY_FILTER, resolvedTargetInfos, findExactPairMatch,
                callback);
    }

    /**
     * Given a list of task keys, searches through active Tasks in RecentsModel to find the last
     * active instances of these tasks.
     *
     * @param resolvedTargetInfos The list of the target Activity if one is
     *                                             explicitly set. Otherwise, the ComponentKey of
     *                                             the Activity that the associated Intent.
     * @param callback The callback that will be executed on the list of found tasks.
     * @param findExactPairMatch If {@code true}, only finds tasks that contain BOTH of the wanted
     *                           tasks (i.e. searching for a running pair of tasks.)*/
    public void findLastActiveTasksAndRunCallback(Predicate<GroupTask> filter,
            @Nullable List<ResolvedTargetInfo> resolvedTargetInfos,
            boolean findExactPairMatch, Consumer<Task[]> callback) {
        mRecentTasksModel.getTasks(filter, taskGroups -> {
            if (resolvedTargetInfos == null
                    || resolvedTargetInfos.isEmpty()) {
                callback.accept(new Task[]{});
                return;
            }

            Task[] lastActiveTasks = new Task[resolvedTargetInfos.size()];

            if (findExactPairMatch) {
                if (resolvedTargetInfos.size() < 2) {
                    callback.accept(new Task[]{});
                    return;
                }

                final ResolvedTargetInfo resolvedTargetInfo1 = resolvedTargetInfos.get(0);
                final ResolvedTargetInfo resolvedTargetInfo2 = resolvedTargetInfos.get(1);
                // Loop through tasks in reverse, since they are ordered with most-recent tasks last
                for (int i = taskGroups.size() - 1; i >= 0; i--) {
                    GroupTask groupTask = taskGroups.get(i);
                    if (isInstanceOfAppPair(groupTask, resolvedTargetInfo1, resolvedTargetInfo2)) {
                        lastActiveTasks[0] = ((SplitTask) groupTask).getTopLeftTask();
                        break;
                    }
                }
            } else {
                // For each key we are looking for, add to lastActiveTasks with the corresponding
                // Task (or do nothing if not found).
                boolean foundLastActiveTask = false;
                for (int i = 0; i < resolvedTargetInfos.size(); i++) {
                    final ResolvedTargetInfo resolvedTargetInfo = resolvedTargetInfos.get(i);
                    final ComponentKey key = resolvedTargetInfo.getTargetComponentKey();
                    if (key == null) {
                        Log.d(TAG, "findLastActiveTasksAndRunCallback ComponentKey is null");
                        continue;
                    }
                    Task lastActiveTask = null;
                    // Loop through tasks in reverse, since they are ordered with recent tasks last
                    for (int j = taskGroups.size() - 1; j >= 0; j--) {
                        GroupTask groupTask = taskGroups.get(j);
                        // Account for desktop cases where there can be N tasks in the group
                        for (Task task : groupTask.getTasks()) {
                            if (isInstanceOfComponent(task, resolvedTargetInfo)
                                    && !Arrays.asList(lastActiveTasks).contains(task)) {
                                lastActiveTask = task;
                                break;
                            }
                        }
                        if (lastActiveTask != null) {
                            foundLastActiveTask = true;
                            break;
                        }
                    }

                    lastActiveTasks[i] = lastActiveTask;
                }

                if (!foundLastActiveTask && Flags.resolveTrampolineDestinationPackages()) {
                    resolveTasksFromTrampolinePackages(resolvedTargetInfos, taskGroups,
                            lastActiveTasks);
                }
            }

            callback.accept(lastActiveTasks);
        });
    }

    /**
     * Attempts to resolve tasks by looking up their destination packages if the initial component
     * key lookup fails. This is useful for cases where an app uses a trampoline activity.
     *
     * @param resolvedTargetInfos The list of the target Activity information.
     * @param taskGroups The list of active task groups from RecentsModel.
     * @param lastActiveTasks The array to populate with the found tasks.
     *                        It must not contains a task.
     */
    private void resolveTasksFromTrampolinePackages(
            @NonNull List<ResolvedTargetInfo> resolvedTargetInfos,
            @NonNull List<GroupTask> taskGroups, @NonNull Task[] lastActiveTasks) {
        for (int i = 0; i < resolvedTargetInfos.size(); i++) {
            final ResolvedTargetInfo resolvedTargetInfo = resolvedTargetInfos.get(i);
            final ComponentKey resolvedTargetComponentKey =
                    resolvedTargetInfo.getTargetComponentKey();
            if (resolvedTargetComponentKey == null) {
                continue;
            }
            final String resolvedDestinationPackage =
                    mSplitScreenAppResolver.getResolvedDestinationPackage(
                            ActivityTaskManager.getService(),
                            resolvedTargetComponentKey.componentName);
            Log.d(TAG, "findLastActiveTasksAndRunCallback originalPackageName="
                    + resolvedTargetComponentKey.componentName
                    + " DestinationPackage=" +  resolvedDestinationPackage);
            if (resolvedDestinationPackage == null) {
                continue;
            }

            Task lastActiveTask = null;
            List<Task> lastActiveTasksList = Arrays.asList(lastActiveTasks);
            // Loop through tasks in reverse, since they are ordered with recent tasks last
            for (int j = taskGroups.size() - 1; j >= 0; j--) {
                GroupTask groupTask = taskGroups.get(j);
                for (Task task : groupTask.getTasks()) {
                    if (lastActiveTasksList.contains(task)) {
                        break;
                    }

                    final AppInfo appInfo;
                    if (task == null) {
                        appInfo = null;
                    } else {
                        final ComponentKey componentKey =
                                new ComponentKey(task.key.getComponent(),
                                        UserHandle.of(task.key.userId));
                        appInfo = mSplitScreenAppResolver.resolveAppInfoByComponent(componentKey);
                    }

                    final int initialTaskId = mSplitSelectDataHolder.getInitialTaskId();
                    final int userId = resolvedTargetComponentKey.user.getIdentifier();
                    if (mSplitScreenAppResolver.isTaskAppSingleInstance(task, initialTaskId,
                            appInfo, resolvedDestinationPackage, userId)) {
                        lastActiveTask = task;
                        break;
                    }
                }
                if (lastActiveTask != null) {
                    break;
                }
            }

            lastActiveTasks[i] = lastActiveTask;
        }
    }

    /**
     * Checks if a given Task is the most recently-active Task of type componentName. Used for
     * selecting already-running Tasks for splitscreen.
     */
    private boolean isInstanceOfComponent(@Nullable Task task,
            @NonNull ResolvedTargetInfo resolvedTargetInfo) {
        // Exclude the task that is already staged
        if (task == null || task.key.id == mSplitSelectDataHolder.getInitialTaskId()) {
            return false;
        }

        return resolvedTargetInfo.matchTaskLaunchActivity(task.key.baseIntent,
                UserHandle.of(task.key.userId));
    }

    /**
     * Checks if a given GroupTask is a pair of apps that matches two given ComponentKeys. We check
     * both permutations because task order is not guaranteed in GroupTasks.
     */
    private boolean isInstanceOfAppPair(GroupTask groupTask,
            @NonNull ResolvedTargetInfo resolvedTargetInfo1,
            @NonNull ResolvedTargetInfo resolvedTargetInfo2) {
        if (groupTask instanceof SplitTask splitTask) {
            return ((isInstanceOfComponent(splitTask.getTopLeftTask(), resolvedTargetInfo1)
                    && isInstanceOfComponent(splitTask.getBottomRightTask(), resolvedTargetInfo2))
                    ||
                    (isInstanceOfComponent(splitTask.getTopLeftTask(), resolvedTargetInfo2)
                            && isInstanceOfComponent(splitTask.getBottomRightTask(),
                            resolvedTargetInfo1)));
        }
        return false;
    }

    /**
     * Listener will only get callbacks going forward from the point of registration. No
     * methods will be fired upon registering.
     */
    public void registerSplitListener(@NonNull SplitSelectionListener listener) {
        if (mSplitSelectionListeners.contains(listener)) {
            return;
        }
        mSplitSelectionListeners.add(listener);
    }

    public void unregisterSplitListener(@NonNull SplitSelectionListener listener) {
        mSplitSelectionListeners.remove(listener);
    }

    private void dispatchOnSplitSelectionExit() {
        for (SplitSelectionListener listener : mSplitSelectionListeners) {
            listener.onSplitSelectionExit(false);
        }
    }

    private void dispatchOnSplitSelectionActive() {
        for (SplitSelectionListener listener : mSplitSelectionListeners) {
            listener.onSplitSelectionActive();
        }
        if (mContainer != null) {
            mSystemUiProxy.onSplitSelectionActive(mContainer.asContext().getDisplayId());
        }
    }

    /**
     * To be called when the both split tasks are ready to be launched. Call after launcher side
     * animations are complete.
     */
    public void launchSplitTasks(@PersistentSnapPosition int snapPosition,
            @Nullable Consumer<Boolean> callback) {
        launchTasks(callback, false /* freezeTaskList */, snapPosition, mSessionInstanceIds.first);

        mStatsLogManager.logger()
                .withItemInfo(mSplitSelectDataHolder.getSecondItemInfo())
                .withInstanceId(mSessionInstanceIds.second)
                .log(LAUNCHER_SPLIT_SELECTED_SECOND_APP);
    }

    /**
     * A version of {@link #launchTasks(Consumer, boolean, int, InstanceId)} with no success
     * callback.
     */
    public void launchSplitTasks(@PersistentSnapPosition int snapPosition) {
        launchSplitTasks(snapPosition, /* callback */ null);
    }

    /**
     * A version of {@link #launchSplitTasks(int, Consumer)} that launches with default split ratio.
     */
    public void launchSplitTasks(@Nullable Consumer<Boolean> callback) {
        launchSplitTasks(SNAP_TO_2_50_50, callback);
    }

    /**
     * A version of {@link #launchSplitTasks(int, Consumer)} that launches with a default split
     * ratio and no callback.
     */
    public void launchSplitTasks() {
        launchSplitTasks(SNAP_TO_2_50_50, null);
    }

    /**
     * Use to log an event when user exists split selection when the second app **IS NOT** selected.
     * This must be called before playing any exit animations since most animations will call
     * {@link #resetState()} which removes {@link #mSessionInstanceIds}.
     */
    public void logExitReason(StatsLogManager.EventEnum splitExitEvent) {
        StatsLogManager.StatsLogger logger = mStatsLogManager.logger();
        if (mSessionInstanceIds != null) {
            logger.withInstanceId(mSessionInstanceIds.second);
        } else {
            Log.w(TAG, "Missing session instanceIds");
        }
        logger.log(splitExitEvent);
    }

    /**
     * To be called as soon as user selects the second task (even if animations aren't complete)
     * @param task The second task that will be launched.
     */
    public void setSecondTask(Task task, ItemInfo itemInfo) {
        mSplitSelectDataHolder.setSecondTask(task.key.id, itemInfo);
    }

    /**
     * To be called as soon as user selects the second app (even if animations aren't complete)
     * @param intent The second intent that will be launched.
     * @param user The user of that intent.
     */
    public void setSecondTask(
            @NonNull Intent intent, @NonNull UserHandle user, @NonNull ItemInfo itemInfo) {
        mSplitSelectDataHolder.setSecondTask(intent, user, itemInfo);
    }

    /**
     * To be called as soon as user selects the second app (even if animations aren't complete)
     * @param pendingIntent The second PendingIntent that will be launched.
     */
    public void setSecondTask(PendingIntent pendingIntent, ItemInfo itemInfo) {
        mSplitSelectDataHolder.setSecondTask(pendingIntent, itemInfo);
    }

    public void setSecondWidget(PendingIntent pendingIntent, Intent widgetIntent) {
        mSplitSelectDataHolder.setSecondWidget(pendingIntent, widgetIntent, null /*itemInfo*/);
    }

    /**
     * To be called when we want to launch split pairs from Overview. Split can be initiated from
     * either Overview or home, or all apps. Either both taskIds are set, or a pending intent + a
     * fill in intent with a taskId2 are set.
     * @param shellInstanceId loggingId to be used by shell, will be non-null for actions that
     *                   create a split instance, null for cases that bring existing instaces to the
     *                   foreground (quickswitch, launching previous pairs from overview)
     */
    public void launchTasks(@Nullable Consumer<Boolean> callback, boolean freezeTaskList,
            @PersistentSnapPosition int snapPosition, @Nullable InstanceId shellInstanceId) {
        TestLogging.recordEvent(
                TestProtocol.SEQUENCE_MAIN, "launchSplitTasks");
        final ActivityOptions options1 = ActivityOptions.makeBasic();
        if (freezeTaskList) {
            options1.setFreezeRecentTasksReordering();
        }

        SplitSelectDataHolder.SplitLaunchData launchData =
                mSplitSelectDataHolder.getSplitLaunchData();
        int firstTaskId = launchData.getInitialTask().getTaskId();
        int secondTaskId = launchData.getSecondTask().getTaskId();
        ShortcutInfo firstShortcut = launchData.getInitialShortcut();
        ShortcutInfo secondShortcut = launchData.getSecondShortcut();
        PendingIntent firstPI = launchData.getInitialTask().getPendingIntent();
        PendingIntent secondPI = launchData.getSecondTask().getPendingIntent();
        Intent widgetIntent = launchData.getWidgetSecondIntent();
        int firstUserId = launchData.getInitialUserId();
        int secondUserId = launchData.getSecondUserId();
        int initialStagePosition = launchData.getInitialStagePosition();
        Bundle optionsBundle = options1.toBundle();
        Bundle extrasBundle = new Bundle(1);
        extrasBundle.putParcelable(KEY_EXTRA_WIDGET_INTENT, widgetIntent);
        final RemoteTransition remoteTransition = getRemoteTransition(firstTaskId,
                secondTaskId, callback, "LaunchSplitPair");
        if (Flags.consolidateSplitKeyboardShortcutControllers()) {
            if (mSplitFromRunningTaskController != null
                    && mSplitFromRunningTaskController.getTaskInfo() != null
            ) {
                SystemUiProxy.INSTANCE.get(mContainer.asContext())
                        .onDesktopSplitSelectChoice(
                                mSplitFromRunningTaskController.getTaskInfo()
                        );
            }
        } else {
            if (mSplitFromDesktopController != null
                    && mSplitFromDesktopController.mTaskInfo != null
            ) {
                SystemUiProxy.INSTANCE.get(mContainer.asContext())
                        .onDesktopSplitSelectChoice(
                                mSplitFromDesktopController.mTaskInfo
                        );
            }
        }
        switch (launchData.getSplitLaunchType()) {
            case SPLIT_TASK_TASK -> {
                if (Flags.enable2x1Split() && Flags.enableShellModes()) {
                    // TODO For testing hardcoded to 50/50 apps
                    SplitLaunchRequest request =
                            new SplitLaunchRequest.Builder(ORIENTATION_HORIZONTAL)
                                    .addLeafByTaskId(0.5f, firstTaskId)
                                    .addLeafByTaskId(0.5f, secondTaskId)
                                    .build();
                    mSystemUiProxy.startSplitGroup(request, remoteTransition, shellInstanceId);
                } else {
                    mSystemUiProxy.startTasks(firstTaskId, optionsBundle, secondTaskId,
                            null /* options2 */, initialStagePosition, snapPosition,
                            remoteTransition, shellInstanceId);
                }
            }
            case SPLIT_TASK_PENDINGINTENT ->
                    mSystemUiProxy.startIntentAndTask(secondPI, secondUserId, optionsBundle,
                            firstTaskId, extrasBundle, initialStagePosition, snapPosition,
                            remoteTransition, shellInstanceId);
            case SPLIT_TASK_SHORTCUT ->
                    mSystemUiProxy.startShortcutAndTask(secondShortcut, optionsBundle,
                            firstTaskId, null /*options2*/, initialStagePosition, snapPosition,
                            remoteTransition, shellInstanceId);
            case SPLIT_PENDINGINTENT_TASK ->
                    mSystemUiProxy.startIntentAndTask(firstPI, firstUserId, optionsBundle,
                            secondTaskId, null /*options2*/, initialStagePosition, snapPosition,
                            remoteTransition, shellInstanceId);
            case SPLIT_PENDINGINTENT_PENDINGINTENT ->
                    mSystemUiProxy.startIntents(firstPI, firstUserId, firstShortcut,
                            optionsBundle, secondPI, secondUserId, secondShortcut, extrasBundle,
                            initialStagePosition, snapPosition, remoteTransition,
                            shellInstanceId);
            case SPLIT_SHORTCUT_TASK ->
                    mSystemUiProxy.startShortcutAndTask(firstShortcut, optionsBundle,
                            secondTaskId, null /*options2*/, initialStagePosition, snapPosition,
                            remoteTransition, shellInstanceId);
        }

    }

    /**
     * Used to launch split screen from a split pair that already exists, optionally with a custom
     * remote transition.
     * <p>
     * See {@link SplitSelectStateController#launchExistingSplitPair(
     * GroupedTaskView, int, int, int, Consumer, boolean, int, RemoteTransition)}
     */
    public void launchExistingSplitPair(@Nullable GroupedTaskView groupedTaskView,
            int firstTaskId, int secondTaskId, @StagePosition int stagePosition,
            Consumer<Boolean> callback, boolean freezeTaskList,
            @PersistentSnapPosition int snapPosition) {
        launchExistingSplitPair(
                groupedTaskView,
                firstTaskId,
                secondTaskId,
                stagePosition,
                callback,
                freezeTaskList,
                snapPosition,
                /* remoteTransition= */ null);
    }


    /**
     * Used to launch split screen from a split pair that already exists (usually accessible through
     * Overview). This is different than {@link #launchTasks(Consumer, boolean, int, InstanceId)}
     * in that this only launches split screen that are existing tasks. This doesn't determine which
     * API should be used (i.e. launching split with existing tasks vs intents vs shortcuts, etc).
     *
     * <p/>
     * NOTE: This is not to be used to launch AppPairs.
     */
    public void launchExistingSplitPair(@Nullable GroupedTaskView groupedTaskView,
            int firstTaskId, int secondTaskId, @StagePosition int stagePosition,
            Consumer<Boolean> callback, boolean freezeTaskList,
            @PersistentSnapPosition int snapPosition, @Nullable RemoteTransition remoteTransition) {
        mLaunchingTaskView = groupedTaskView;
        final ActivityOptions options1 = ActivityOptions.makeBasic();
        if (freezeTaskList) {
            options1.setFreezeRecentTasksReordering();
        }
        Bundle optionsBundle = options1.toBundle();

        final RemoteTransition transition = remoteTransition == null
                ? getRemoteTransition(
                firstTaskId, secondTaskId, callback, "LaunchExistingPair")
                : remoteTransition;
        mSystemUiProxy.startTasks(firstTaskId, optionsBundle, secondTaskId, null /* options2 */,
                stagePosition, snapPosition, transition, null /*shellInstanceId*/);

    }

    /** Returns true if a split launch is currently ongoing. */
    public boolean isSplitLaunchOngoing() {
        return mLaunchingTaskView != null || isBothSplitAppsConfirmed();
    }

    /** Returns true if a split launch is ongoing for the specified task ID. */
    public boolean isSplitLaunchOngoing(int taskId) {
        return (mLaunchingTaskView != null && mLaunchingTaskView.containsTaskId(taskId))
                || isBothSplitAppsConfirmed();
    }

    /**
     * Launches the initially selected task/intent in fullscreen (note the same SystemUi APIs are
     * used as {@link #launchSplitTasks(int, Consumer)} because they are overloaded to launch both
     * split and fullscreen tasks)
     */
    public void launchInitialAppFullscreen(Consumer<Boolean> callback) {
        final ActivityOptions options1 = ActivityOptions.makeBasic();
        SplitSelectDataHolder.SplitLaunchData launchData =
                mSplitSelectDataHolder.getFullscreenLaunchData();
        int firstTaskId = launchData.getInitialTask().getTaskId();
        int secondTaskId = launchData.getSecondTask().getTaskId();
        PendingIntent firstPI = launchData.getInitialTask().getPendingIntent();
        int firstUserId = launchData.getInitialUserId();
        int initialStagePosition = launchData.getInitialStagePosition();
        ShortcutInfo initialShortcut = launchData.getInitialShortcut();
        Bundle optionsBundle = options1.toBundle();

        final RemoteSplitLaunchTransitionRunner animationRunner =
                new RemoteSplitLaunchTransitionRunner(firstTaskId, secondTaskId, callback);
        final RemoteTransition remoteTransition = new RemoteTransition(animationRunner,
                ActivityThread.currentActivityThread().getApplicationThread(),
                "LaunchAppFullscreen");
        InstanceId instanceId = mSessionInstanceIds.first;
        switch (launchData.getSplitLaunchType()) {
            case SPLIT_SINGLE_TASK_FULLSCREEN -> mSystemUiProxy.startTasks(firstTaskId,
                    optionsBundle, secondTaskId, null /* options2 */, initialStagePosition,
                    SNAP_TO_2_50_50, remoteTransition, instanceId);
            case SPLIT_SINGLE_INTENT_FULLSCREEN -> mSystemUiProxy.startIntentAndTask(firstPI,
                    firstUserId, optionsBundle, secondTaskId, null /*options2*/,
                    initialStagePosition, SNAP_TO_2_50_50, remoteTransition, instanceId);
            case SPLIT_SINGLE_SHORTCUT_FULLSCREEN -> mSystemUiProxy.startShortcutAndTask(
                    initialShortcut, optionsBundle, firstTaskId, null /* options2 */,
                    initialStagePosition, SNAP_TO_2_50_50, remoteTransition, instanceId);
        }
    }

    @VisibleForTesting
    void initSplitFromRunningTaskController(SplitFromRunningTaskController controller) {
        mSplitFromRunningTaskController = controller;
        controller.init(this);
    }

    /**
     * Init {@code SplitFromDesktopController} from {@link QuickstepLauncher} or from
     * {@link RecentsSurfaceManager}
     */
    public void initSplitFromDesktopController(RecentsViewContainer recentsViewContainer) {
        initSplitFromDesktopController(new SplitFromDesktopController(recentsViewContainer));
    }

    @VisibleForTesting
    void initSplitFromDesktopController(SplitFromDesktopController controller) {
        mSplitFromDesktopController = controller;
    }

    private RemoteTransition getRemoteTransition(int firstTaskId, int secondTaskId,
            @Nullable Consumer<Boolean> callback, String transitionName) {
        final RemoteSplitLaunchTransitionRunner animationRunner =
                new RemoteSplitLaunchTransitionRunner(firstTaskId, secondTaskId, callback);
        return new RemoteTransition(animationRunner,
                ActivityThread.currentActivityThread().getApplicationThread(), transitionName);
    }

    /**
     * Will initialize {@link #mSessionInstanceIds} if null and log the first split event from
     * {@link #mSplitSelectDataHolder}
     */
    private void createAndLogInstanceIdsForSession() {
        if (mSessionInstanceIds != null) {
            Log.w(TAG, "SessionIds should be null");
        }
        // Log separately the start of the session and then the first app selected
        mSessionInstanceIds = LogUtils.getShellShareableInstanceId();
        mStatsLogManager.logger()
                .withInstanceId(mSessionInstanceIds.second)
                .log(LAUNCHER_SPLIT_SELECTION_INITIATED);

        mStatsLogManager.logger()
                .withItemInfo(mSplitSelectDataHolder.getItemInfo())
                .withInstanceId(mSessionInstanceIds.second)
                .log(mSplitSelectDataHolder.getSplitEvent());
    }

    public @StagePosition int getActiveSplitStagePosition() {
        return mSplitSelectDataHolder.getInitialStagePosition();
    }

    public StatsLogManager.EventEnum getSplitEvent() {
        return mSplitSelectDataHolder.getSplitEvent();
    }

    public void setRecentsAnimationRunning(boolean running) {
        mRecentsAnimationRunning = running;
    }

    public boolean isAnimateCurrentTaskDismissal() {
        return mAnimateCurrentTaskDismissal;
    }

    public void setAnimateCurrentTaskDismissal(boolean animateCurrentTaskDismissal) {
        mAnimateCurrentTaskDismissal = animateCurrentTaskDismissal;
    }

    public boolean isDismissingFromSplitPair() {
        return mDismissingFromSplitPair;
    }

    public void setDismissingFromSplitPair(boolean dismissingFromSplitPair) {
        mDismissingFromSplitPair = dismissingFromSplitPair;
    }

    public SplitAnimationController getSplitAnimationController() {
        return mSplitAnimationController;
    }

    /**
     * Set params to invoke a trace session for the given view and CUJ when we begin animating the
     * split launch AFTER we get a response from Shell.
     */
    public void setLaunchingCuj(View launchingView, int launchCuj) {
        mLaunchingViewCuj = launchingView;
        mLaunchCuj = launchCuj;
    }

    /**
     * Requires Shell Transitions
     */
    private class RemoteSplitLaunchTransitionRunner extends RemoteTransitionStub {

        private final int mInitialTaskId;
        private final int mSecondTaskId;
        private Consumer<Boolean> mFinishCallback;

        RemoteSplitLaunchTransitionRunner(int initialTaskId, int secondTaskId,
                @Nullable Consumer<Boolean> callback) {
            mInitialTaskId = initialTaskId;
            mSecondTaskId = secondTaskId;
            mFinishCallback = callback;
        }

        @Override
        public void startAnimation(IBinder transition, TransitionInfo transitionInfo,
                SurfaceControl.Transaction t,
                IRemoteTransitionFinishedCallback finishedCallback) {
            final Runnable finishAdapter = () ->  {
                try {
                    finishedCallback.onTransitionFinished(null /* wct */, null /* sct */);
                } catch (RemoteException e) {
                    Log.e(TAG, "Failed to call transition finished callback", e);
                }
            };

            MAIN_EXECUTOR.execute(() -> {
                if (mIsDestroyed || mContainer == null) {
                    Log.w(TAG, "startAnimation: Activity destroyed before starting animation");
                    finishAdapter.run();
                    cleanup(false /*success*/);
                    return;
                }
                // Only animate from taskView if it's already visible
                boolean shouldLaunchFromTaskView = mLaunchingTaskView != null
                        && mLaunchingTaskView.getRecentsView() != null
                        && mLaunchingTaskView.getRecentsView().isTaskViewVisible(
                        mLaunchingTaskView);
                if (mLaunchingViewCuj != null && mLaunchCuj != -1) {
                    InteractionJankMonitorWrapper.begin(mLaunchingViewCuj, mLaunchCuj);
                }
                mSplitAnimationController.playSplitLaunchAnimation(
                        shouldLaunchFromTaskView ? mLaunchingTaskView : null,
                        mLaunchingIconView,
                        mInitialTaskId,
                        mSecondTaskId,
                        null /* apps */,
                        null /* wallpapers */,
                        null /* nonApps */,
                        mStateManager,
                        mDepthController,
                        transitionInfo, t, () -> {
                            finishAdapter.run();
                            cleanup(true /*success*/);
                        },
                        QuickStepContract.getWindowCornerRadius(mContainer.asContext()),
                        SplitCornerRadiusUtil.INSTANCE.getDividerInnerCornerRadius(
                                mContainer.asContext()));
            });
        }

        @Override
        public void onTransitionConsumed(IBinder transition, boolean aborted)
                throws RemoteException {
            MAIN_EXECUTOR.execute(() -> {
                cleanup(false /*success*/);
            });
        }

        /**
         * Must be called on UI thread.
         * @param success if launching the split apps occurred successfully or not
         */
        @UiThread
        private void cleanup(boolean success) {
            if (mFinishCallback != null) {
                mFinishCallback.accept(success);
                mFinishCallback = null;
            }
            resetState();
        }
    }

    /**
     * To be called whenever we exit split selection state. This should be the
     * central way split is getting reset, which should then go through the callbacks to reset
     * other state.
     */
    public void resetState() {
        mSplitSelectDataHolder.resetState();
        if (!mIsDestroyed) {
            mContainer.<RecentsView>getOverviewPanel().resetDesktopTaskFromSplitSelectState();
        }
        dispatchOnSplitSelectionExit();
        mRecentsAnimationRunning = false;
        mLaunchingTaskView = null;
        mLaunchingIconView = null;
        mAnimateCurrentTaskDismissal = false;
        mDismissingFromSplitPair = false;
        mFirstFloatingTaskView = null;
        mSplitInstructionsView = null;
        mLaunchingFirstAppFullscreen = false;

        if (mLaunchCuj != -1) {
            InteractionJankMonitorWrapper.end(mLaunchCuj);
        }
        mLaunchCuj = -1;
        mLaunchingViewCuj = null;

        if (mSessionInstanceIds != null) {
            mStatsLogManager.logger()
                    .withInstanceId(mSessionInstanceIds.second)
                    .log(LAUNCHER_SPLIT_SELECTION_COMPLETE);
        }
        if (Flags.consolidateSplitKeyboardShortcutControllers()) {
            if (mSplitFromRunningTaskController != null) mSplitFromRunningTaskController.resetState();
        } else {
            if (mSplitFromDesktopController != null) mSplitFromDesktopController.resetState();
        }
        mSessionInstanceIds = null;
        mIsStagingAnimationRunning = false;
    }

    public void setStagingAnimationRunning(boolean running) {
        mIsStagingAnimationRunning = running;
    }

    public boolean isStagingAnimationRunning() {
        return mIsStagingAnimationRunning;
    }

    /**
     * @return {@code true} if first task has been selected and waiting for the second task to be
     *         chosen
     */
    @AnyThread
    public boolean isSplitSelectActive() {
        return mSplitSelectDataHolder.isSplitSelectActive();
    }

    /**
     * @return {@code true} if the first and second task have been chosen and split is waiting to
     *          be launched
     */
    public boolean isBothSplitAppsConfirmed() {
        return mSplitSelectDataHolder.isBothSplitAppsConfirmed();
    }

    public boolean isLaunchingFirstAppFullscreen() {
        return mLaunchingFirstAppFullscreen;
    }

    public int getInitialTaskId() {
        return mSplitSelectDataHolder.getInitialTaskId();
    }

    public int getSecondTaskId() {
        return mSplitSelectDataHolder.getSecondTaskId();
    }

    /**
     * Returns the {@link ActivityManager.RunningTaskInfo} of the initial task if split was
     * initiated from a running task.
     */
    @Nullable
    public ActivityManager.RunningTaskInfo getTaskInfo() {
        if (Flags.consolidateSplitKeyboardShortcutControllers()) {
            if (mSplitFromRunningTaskController != null) {
                return mSplitFromRunningTaskController.getTaskInfo();
            }
        } else {
            if (mSplitFromDesktopController != null) {
                return mSplitFromDesktopController.mTaskInfo;
            }
        }
        return null;
    }

    public void setLaunchingFirstAppFullscreen() {
        mLaunchingFirstAppFullscreen = true;
    }
    public void setFirstFloatingTaskView(FloatingTaskView floatingTaskView) {
        mFirstFloatingTaskView = floatingTaskView;
    }

    public void setSplitInstructionsView(SplitInstructionsView splitInstructionsView) {
        mSplitInstructionsView = splitInstructionsView;
    }

    @Nullable
    public FloatingTaskView getFirstFloatingTaskView() {
        return mFirstFloatingTaskView;
    }

    @Nullable
    public SplitInstructionsView getSplitInstructionsView() {
        return mSplitInstructionsView;
    }

    public AppPairsController getAppPairsController() {
        return mAppPairsController;
    }

    public void setLaunchingIconView(AppPairIcon launchingIconView) {
        mLaunchingIconView = launchingIconView;
    }

    public BackPressHandler getSplitBackHandler() {
        return mSplitBackHandler;
    }

    public void dump(String prefix, PrintWriter writer) {
        if (mSplitSelectDataHolder != null) {
            mSplitSelectDataHolder.dump(prefix, writer);
        }
    }

    public class SplitFromDesktopController {
        private static final String TAG = "SplitFromDesktopController";
        private static final boolean SPLIT_SELECT_ON_EXTERNAL_DISPLAY_ENABLED =
                DesktopExperienceFlags.ENABLE_NON_DEFAULT_DISPLAY_SPLIT_BUGFIX.isTrue();
        private final QuickstepLauncher mLauncher;
        private final OverviewComponentObserver mOverviewComponentObserver;
        private final int mSplitPlaceholderSize;
        private final int mSplitPlaceholderInset;
        private ActivityManager.RunningTaskInfo mTaskInfo;
        private Drawable mAppIcon;
        @Nullable
        private RecentsAnimationController mRecentsAnimationController;
        private final Context mContext;

        private SafeCloseable mSplitSelectListenerCleanup;
        private boolean mShowingRecentsSurface;

        public SplitFromDesktopController(RecentsViewContainer recentsViewContainer) {
            mContainer = recentsViewContainer;
            if (recentsViewContainer instanceof QuickstepLauncher) {
                mLauncher = (QuickstepLauncher) recentsViewContainer;
                mRecentsSurfaceManager = null;
            } else {
                mRecentsSurfaceManager = (RecentsSurfaceManager) recentsViewContainer;
                mLauncher = null;
            }
            mContext = mContainer.asContext();
            mOverviewComponentObserver = OverviewComponentObserver.INSTANCE.get(mContext);
            mSplitPlaceholderSize = mContext.getResources()
                    .getDimensionPixelSize(R.dimen.split_placeholder_size);
            mSplitPlaceholderInset = mContext.getResources()
                    .getDimensionPixelSize(R.dimen.split_placeholder_inset);
            mSplitSelectListenerCleanup = SystemUiProxy.INSTANCE.get(mContext)
                    .getSplitSelectListeners().register(new DesktopSplitSelectListenerImpl(this));
        }

        void onDestroy() {
            if (mSplitSelectListenerCleanup != null) {
                mSplitSelectListenerCleanup.close();
                mSplitSelectListenerCleanup = null;
            }
        }

        /**
         * Return whether this instance of {@link SplitSelectStateController} is capable of running
         * the animation for this {@link android.app.ActivityManager.RunningTaskInfo}.
         * <p>
         * If the task is on the default display, it returns true if this controller is associated
         * with the main Launcher activity ({@code mLauncher} is not null).
         * If the task is on an external display, it returns true if the task's display ID matches
         * the display ID of the context associated with this controller.
         */
        public boolean ableToStartSplitSelectAnimation(ActivityManager.RunningTaskInfo taskInfo) {
            int displayId = ExternalDisplaysKt.getSafeDisplayId(taskInfo);
            if (displayId == DEFAULT_DISPLAY) {
                return mLauncher != null;
            } else {
                return displayId == mContext.getDisplayId();
            }
        }

        /**
         * Enter split select from desktop mode.
         * @param taskInfo the desktop task to move to split stage
         * @param splitPosition the stage position used for this transition
         * @param taskBounds the bounds of the task, used for {@link FloatingTaskView} animation
         */
        public void enterSplitSelect(ActivityManager.RunningTaskInfo taskInfo,
                int splitPosition, Rect taskBounds, boolean startRecents,
                @Nullable WindowContainerTransaction withRecentsWct,
                boolean skipHomeRevealAnimation) {
            Log.v(TAG, "enterSplitSelect, startRecents=" + startRecents);

            mTaskInfo = taskInfo;
            PackageManager pm = mContext.getPackageManager();
            IconProvider provider = new IconProvider(mContext);
            int displayId = ExternalDisplaysKt.getSafeDisplayId(taskInfo);

            ComponentName activityToLoad = mTaskInfo.realActivity != null
                    ? mTaskInfo.realActivity : mTaskInfo.baseActivity;

            try {
                mAppIcon = provider.getIcon(pm.getActivityInfo(activityToLoad,
                     PackageManager.ComponentInfoFlags.of(0)));
            } catch (PackageManager.NameNotFoundException e) {
                final String packageName = activityToLoad.getPackageName();
                Log.w(TAG, "Package not found: " + packageName, e);
            }

            final DesktopSplitRecentsAnimation animation = new DesktopSplitRecentsAnimation(
                    splitPosition, taskBounds);
            final TaskbarInteractor taskbarInteractor = mContainer.getTaskbarInteractor();

            final Runnable updateTaskbarRunnable = () -> {
                if (taskbarInteractor != null) {
                    taskbarInteractor.updateTaskbarLauncherStateGoingHome();
                }
            };
            if (startRecents) {
                RecentsAnimationCallbacks callbacks = new RecentsAnimationCallbacks(mContainer);
                callbacks.addListener(new RecentsAnimationCallbacks.RecentsAnimationListener() {
                    @Override
                    public void onRecentsAnimationStart(RecentsAnimationController controller,
                            RecentsAnimationTargets targets,
                            @Nullable TransitionInfo transitionInfo) {
                        mRecentsAnimationController = controller;
                        animation.start(targets, () -> {
                            controller.finish(
                                    /* toHome= */ true,
                                    updateTaskbarRunnable,
                                    /* sendUserLeaveHint= */ false,
                                    /* reason= */ new ActiveGestureLog.CompoundString(
                                            "SplitSelectStateController"
                                                    + ".enterSplitController"));
                        }, skipHomeRevealAnimation);
                    }
                });

                Intent intent = (SPLIT_SELECT_ON_EXTERNAL_DISPLAY_ENABLED
                        && displayId != DEFAULT_DISPLAY)
                        ? mOverviewComponentObserver.getHomeIntent(displayId)
                        : mOverviewComponentObserver.getOverviewIntent();

                UI_HELPER_EXECUTOR.execute(() -> {
                    // Transition from app to enter stage split in launcher with recents animation
                    final ActivityOptions options = ActivityOptions.makeBasic();
                    options.setPendingIntentBackgroundActivityStartMode(
                            ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_ALWAYS);
                    options.setTransientLaunch();
                    options.setLaunchDisplayId(displayId);
                    SystemUiProxy.INSTANCE.get(mContext)
                            .startRecentsTransition(
                                    intent, options,
                                    callbacks, false /* useSyntheticRecentsTransition */,
                                    withRecentsWct,
                                    displayId);
                });

            } else {
                animation.start(/* targets= */null, updateTaskbarRunnable, skipHomeRevealAnimation);
            }
        }

        /** Reset controller state after a split-select transition is finished. */
        public void resetState() {
            mTaskInfo = null;
            mAppIcon = null;
            if (mRecentsSurfaceManager != null) {
                if (enableRecentsWindowVisibleState()) {
                    mRecentsSurfaceManager.goToRecentsState(
                            RecentsState.HIDDEN,
                            /* animated= */ false,
                            /* listener= */ null);
                } else if (mShowingRecentsSurface) {
                    mRecentsSurfaceManager.hideRecentsSurface();
                    mShowingRecentsSurface = false;
                }
            }
        }

        private class DesktopSplitRecentsAnimation {
            private final Rect mTempRect = new Rect();
            private final RectF mTaskBounds = new RectF();
            private final int mSplitPosition;

            DesktopSplitRecentsAnimation(int splitPosition, Rect taskBounds) {
                mSplitPosition = splitPosition;
                mTaskBounds.set(taskBounds);
            }

            void start(
                    @Nullable RecentsAnimationTargets targets,
                    @NonNull Runnable finishController,
                    boolean skipHomeRevealAnimation) {
                final StatsLogManager.LauncherEvent launcherDesktopSplitEvent =
                        mSplitPosition == STAGE_POSITION_BOTTOM_OR_RIGHT
                                ? LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM
                                : LAUNCHER_DESKTOP_MODE_SPLIT_LEFT_TOP;
                setInitialTaskSelect(mTaskInfo, mSplitPosition,
                        null, launcherDesktopSplitEvent);

                if (mRecentsSurfaceManager != null) {
                    if (enableRecentsWindowVisibleState()) {
                        mRecentsSurfaceManager.goToRecentsState(
                                RecentsState.RECENTS_SURFACE_VISIBLE,
                                /* animated= */ false,
                                /* listener= */ null);
                    } else if (!mShowingRecentsSurface) {
                        mRecentsSurfaceManager.showRecentsSurface(null);
                        mShowingRecentsSurface = true;
                    }
                }

                final SurfaceTransactionApplier surfaceApplier =
                        new SurfaceTransactionApplier(mContainer.getDragLayer());

                final RecentsView recentsView = mContainer.getOverviewPanel();
                recentsView.getPagedOrientationHandler().getInitialSplitPlaceholderBounds(
                        mSplitPlaceholderSize, mSplitPlaceholderInset,
                        mContainer.getDeviceProfile(), getActiveSplitStagePosition(), mTempRect);

                final PendingAnimation anim = new PendingAnimation(
                        SplitAnimationTimings.TABLET_HOME_TO_SPLIT.getDuration());
                List<FloatingDesktopTaskView> closingTaskViews =
                        setUpClosingWindowViews(anim, targets);
                final FloatingTaskView floatingTaskView = setUpStagingTaskView(anim);

                setStagingAnimationRunning(true);
                anim.addListener(new AnimatorListenerAdapter() {
                    @Override
                    public void onAnimationStart(Animator animation) {
                        InteractionJankMonitorWrapper.begin(
                                floatingTaskView, CUJ_DESKTOP_MODE_MOVE_TO_SPLIT_SCREEN);
                        SystemUiProxy.INSTANCE.get(mContext)
                                .onSplitSelectAnimationStarted(mTaskInfo.taskId);
                        if (targets == null) {
                            return;
                        }
                        SurfaceTransaction transaction = new SurfaceTransaction();
                        // Hide all app targets, to allow Launcher to use views to
                        // animate the apps
                        for (RemoteAnimationTarget target : targets.apps) {
                            transaction.getTransaction().hide(target.leash);
                        }
                        showHomeTarget(transaction, targets);
                        surfaceApplier.scheduleApply(transaction);
                    }
                    @Override
                    public void onAnimationEnd(Animator animation) {
                        setStagingAnimationRunning(false);
                        InteractionJankMonitorWrapper.end(CUJ_DESKTOP_MODE_MOVE_TO_SPLIT_SCREEN);
                        for (FloatingDesktopTaskView taskView : closingTaskViews) {
                            mContainer.getDragLayer().removeView(taskView);
                        }
                        finishController.run();
                    }
                    @Override
                    public void onAnimationCancel(Animator animation) {
                        setStagingAnimationRunning(false);
                        InteractionJankMonitorWrapper.cancel(CUJ_DESKTOP_MODE_MOVE_TO_SPLIT_SCREEN);
                        mContainer.getDragLayer().removeView(floatingTaskView);
                        getSplitAnimationController().removeSplitInstructionsView(mContainer);
                        for (FloatingDesktopTaskView taskView : closingTaskViews) {
                            mContainer.getDragLayer().removeView(taskView);
                        }
                        finishController.run();
                        resetState();
                    }
                });
                anim.add(getSplitAnimationController()
                        .getShowSplitInstructionsAnim(mContainer).buildAnim());
                boolean skipHomeReveal = Flags.enableAppHandleOnFoldable()
                        && skipHomeRevealAnimation;
                if (mContainer instanceof QuickstepLauncher && !skipHomeReveal) {
                    // TODO: b/438065072 - Support createHomeRevealAnimation in non-default display
                    //  when there is no launcher.
                    anim.add(createHomeRevealAnimation());
                }
                anim.buildAnim().start();
            }

            private List<FloatingDesktopTaskView> setUpClosingWindowViews(
                    PendingAnimation anim, RemoteAnimationTargets targets) {
                if (targets == null) {
                    return Collections.emptyList();
                }
                RemoteAnimationTarget[] appTargets = Arrays.stream(targets.apps)
                        // Fetch all closing freeform targets, except the staging task
                        .filter(target ->
                                target.taskInfo != null
                                        && target.taskInfo.isFreeform()
                                        && target.taskInfo.taskId != mTaskInfo.taskId
                                        && target.mode == RemoteAnimationTarget.MODE_CLOSING)
                        .toArray(RemoteAnimationTarget[]::new);
                List<FloatingDesktopTaskView> floatingTaskViews = new ArrayList<>();
                // Targets are ordered top-to-bottom, so iterate backwards here to add bottom task
                // views first as newly added views are added in front.
                for (int i = appTargets.length - 1; i >= 0; i--) {
                    RemoteAnimationTarget appTarget = appTargets[i];
                    RectF startBounds = new RectF(appTarget.localBounds);
                    final FloatingDesktopTaskView taskView =
                            FloatingDesktopTaskView.Companion.create(
                                    mContainer, startBounds, getTaskThumbnail(appTarget.taskInfo));
                    taskView.setAlpha(1);
                    taskView.addClosingAnimation(mContainer, anim);
                    floatingTaskViews.add(taskView);
                }
                return floatingTaskViews;
            }

            private FloatingTaskView setUpStagingTaskView(PendingAnimation anim) {
                FloatingTaskView floatingTaskView = FloatingTaskView.getFloatingTaskView(
                        mContainer, mContainer.getDragLayer(),
                        getTaskThumbnail(mTaskInfo),
                        mAppIcon, /* positionOut= */ new RectF());
                floatingTaskView.setOnClickListener(view -> {
                    InteractionJankMonitorWrapper.cancel(CUJ_DESKTOP_MODE_MOVE_TO_SPLIT_SCREEN);
                    SystemUiProxy.INSTANCE.get(mContext).onDesktopSplitSelectChoice(mTaskInfo);
                    getSplitAnimationController()
                            .playAnimPlaceholderToFullscreen(mContainer, view,
                                    Optional.of(() -> resetState()));
                });
                floatingTaskView.setUseFitXYThumbnailScale();
                floatingTaskView.setAlpha(1);
                floatingTaskView.addStagingAnimation(anim, mTaskBounds, mTempRect,
                        true /* fadeWithThumbnail */, true /* isStagedTask */);
                setFirstFloatingTaskView(floatingTaskView);
                return floatingTaskView;
            }

            private @Nullable Bitmap getTaskThumbnail(ActivityManager.RunningTaskInfo taskInfo) {
                if (taskInfo == null) return null;
                if (mRecentsAnimationController == null) return null;
                return mRecentsAnimationController.screenshotTask(taskInfo.taskId).getThumbnail();
            }

            private AnimatorSet createHomeRevealAnimation() {
                return new ScalingWorkspaceRevealAnim(mLauncher, /* siblingAnimation= */ null,
                        /* windowTargetRect= */ null, false /* startImminent */,
                        true /* forceScalingAnimation */, true /* playAlphaReveal */,
                        true /* playBlur */)
                        .getAnimators();
            }

            private static void showHomeTarget(
                    SurfaceTransaction transaction, RemoteAnimationTargets targets) {
                RemoteAnimationTarget homeTarget = Arrays.stream(targets.unfilteredApps)
                        .filter(target -> target.taskInfo != null
                                && target.taskInfo.topActivityType == ACTIVITY_TYPE_HOME)
                        .findAny()
                        .orElse(null);
                if (homeTarget == null) return;
                transaction.getTransaction().setAlpha(homeTarget.leash, 1f);
            }
        }
    }

    /**
     * Wrapper for the ISplitSelectListener stub to prevent lingering references to the launcher
     * activity via the controller.
     */
    @VisibleForTesting
    static class DesktopSplitSelectListenerImpl extends ISplitSelectListener.Stub {

        private final SplitFromDesktopController mController;

        DesktopSplitSelectListenerImpl(@NonNull SplitFromDesktopController controller) {
            mController = controller;
        }

        @Override
        public void onRequestSplitSelect(ActivityManager.RunningTaskInfo taskInfo,
                int splitPosition, Rect taskBounds, boolean startRecents,
                @Nullable WindowContainerTransaction withRecentsWct,
                boolean skipHomeRevealAnimation) {

            if (!mController.ableToStartSplitSelectAnimation(taskInfo)) {
                Log.v(TAG, "onRequestSplitSelect, controller not able to start "
                        + "animation for taskId: " + taskInfo.taskId);
                return;
            }
            MAIN_EXECUTOR.execute(() ->  mController.enterSplitSelect(
                    taskInfo, splitPosition, taskBounds, startRecents, withRecentsWct,
                    skipHomeRevealAnimation));
        }
    }
}
