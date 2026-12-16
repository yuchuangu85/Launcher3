/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static android.app.ActivityTaskManager.INVALID_TASK_ID;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_HOME;
import static android.app.WindowConfiguration.ACTIVITY_TYPE_RECENTS;
import static android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM;
import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.app.WindowConfiguration.windowingModeToString;
import static android.content.Intent.ACTION_CHOOSER;
import static android.content.Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS;
import static android.view.Display.INVALID_DISPLAY;

import static com.android.launcher3.OverviewFlags.enableHomeAsDefaultDeskForRecents;
import static com.android.launcher3.statehandlers.DesktopVisibilityController.INACTIVE_DESK_ID;
import static com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_TOP_OR_LEFT;
import static com.android.window.flags.Flags.notifyRecentsMinimize;
import static com.android.wm.shell.Flags.enableShellTopTaskTracking;
import static com.android.wm.shell.shared.GroupedTaskInfo.TYPE_DESK;
import static com.android.wm.shell.shared.GroupedTaskInfo.TYPE_SPLIT;

import android.app.ActivityManager.RunningTaskInfo;
import android.app.TaskInfo;
import android.content.Context;
import android.util.ArrayMap;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.annotation.VisibleForTesting;

import com.android.launcher3.dagger.ApplicationContext;
import com.android.launcher3.dagger.LauncherAppSingleton;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.taskbar.bubbles.BubbleHelper;
import com.android.launcher3.util.DaggerSingletonObject;
import com.android.launcher3.util.DaggerSingletonTracker;
import com.android.launcher3.util.SplitConfigurationOptions;
import com.android.launcher3.util.SplitConfigurationOptions.SplitStageInfo;
import com.android.launcher3.util.SplitConfigurationOptions.StagePosition;
import com.android.launcher3.util.SplitConfigurationOptions.StageType;
import com.android.launcher3.util.TraceHelper;
import com.android.quickstep.dagger.QuickstepBaseAppComponent;
import com.android.quickstep.util.DesksUtils;
import com.android.quickstep.util.ExternalDisplaysKt;
import com.android.systemui.shared.system.ActivityManagerWrapper;
import com.android.systemui.shared.system.TaskStackChangeListener;
import com.android.systemui.shared.system.TaskStackChangeListeners;
import com.android.wm.shell.shared.GroupedTaskInfo;
import com.android.wm.shell.shared.desktopmode.DesktopState;
import com.android.wm.shell.splitscreen.ISplitScreenListener;

import kotlin.collections.CollectionsKt;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.stream.Stream;

import javax.inject.Inject;

/**
 * This class tracked the top-most task and  some 'approximate' task history to allow faster
 * system state estimation during touch interaction
 */
@LauncherAppSingleton
public class TopTaskTracker extends ISplitScreenListener.Stub implements TaskStackChangeListener {
    private static final String TAG = "TopTaskTracker";
    public static DaggerSingletonObject<TopTaskTracker> INSTANCE =
            new DaggerSingletonObject<>(QuickstepBaseAppComponent::getTopTaskTracker);

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    static final int HISTORY_SIZE = 5;

    // Only used when Flags.enableShellTopTaskTracking() is disabled
    // Ordered list with first item being the most recent task.
    private final LinkedList<TaskInfo> mOrderedTaskList = new LinkedList<>();
    // TODO(b/532299977): Add displayId to SplitStageInfo and pass displayId through
    // split screen listener callbacks.
    private final SplitStageInfo mMainStagePosition = new SplitStageInfo();
    private final SplitStageInfo mSideStagePosition = new SplitStageInfo();
    private int mPinnedTaskId = INVALID_TASK_ID;

    // Only used when Flags.enableShellTopTaskTracking() is enabled
    // Mapping of display id to visible tasks.  Visible tasks are ordered from top most to bottom
    // most.
    private ArrayMap<Integer, GroupedTaskInfo> mVisibleTasks = new ArrayMap<>();

    private final Context mContext;
    private final DesktopVisibilityController mDesktopVisibilityController;
    private final DesktopState mDesktopState;
    private final DisplayController mDisplayController;
    private final ActivityManagerWrapper mActivityManagerWrapper;

    @Inject
    public TopTaskTracker(
            @ApplicationContext Context context,
            DaggerSingletonTracker tracker,
            SystemUiProxy systemUiProxy,
            DesktopVisibilityController desktopVisibilityController,
            DesktopState desktopState,
            DisplayController displayController,
            ActivityManagerWrapper activityManagerWrapper) {
        if (!enableShellTopTaskTracking()) {
            mMainStagePosition.stageType = SplitConfigurationOptions.STAGE_TYPE_MAIN;
            mSideStagePosition.stageType = SplitConfigurationOptions.STAGE_TYPE_SIDE;

            TaskStackChangeListeners.getInstance().registerTaskStackListener(this);
            tracker.addCloseable(() ->
                    TaskStackChangeListeners.getInstance().unregisterTaskStackListener(this));

            tracker.addCloseable(systemUiProxy.getSplitScreenListeners().register(this));
        }

        mContext = context;
        mDesktopVisibilityController = desktopVisibilityController;
        mDesktopState = desktopState;
        mDisplayController = displayController;
        mActivityManagerWrapper = activityManagerWrapper;
    }

    @Override
    public void onTaskRemoved(int taskId) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        if (mOrderedTaskList.removeIf(rto -> rto.taskId == taskId)) {
            Log.d(TAG, "onTaskRemoved: " + taskId);
        }
    }

    @Override
    public void onTaskMovedToFront(RunningTaskInfo taskInfo) {
        handleTaskMovedToFront(taskInfo);
    }

    void handleTaskMovedToFront(TaskInfo taskInfo) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        Log.d(TAG, "handleTaskMovedToFront: " + taskInfo);
        mOrderedTaskList.removeIf(rto -> rto.taskId == taskInfo.taskId);
        mOrderedTaskList.addFirst(taskInfo);

        // Workaround for b/372067617, b/390564114, if the home task or any fullscreen occluding
        // task is brought to front, then mark other tasks behind as not-visible
        if (taskInfo.getActivityType() == ACTIVITY_TYPE_HOME
                || (taskInfo.getWindowingMode() == WINDOWING_MODE_FULLSCREEN
                        && !taskInfo.isActivityStackTransparent)) {
            // We've moved the task to the front of the list above, so only iterate the tasks after
            for (int i = 1; i < mOrderedTaskList.size(); i++) {
                final TaskInfo info = mOrderedTaskList.get(i);
                if (info.displayId != taskInfo.displayId) {
                    // Only fall through to reset visibility for tasks on the same display as the
                    // home task being brought forward
                    continue;
                }
                info.isVisible = false;
                info.isVisibleRequested = false;
            }
        }

        if (CollectionsKt.count(mOrderedTaskList,
                task -> task.getWindowingMode() != WINDOWING_MODE_FREEFORM)
                > HISTORY_SIZE) {
            // If we grow in size, remove the last taskInfo which is not part of the split task.
            Iterator<TaskInfo> itr = mOrderedTaskList.descendingIterator();
            while (itr.hasNext()) {
                TaskInfo info = itr.next();
                if (info.taskId != taskInfo.taskId
                        && info.taskId != mMainStagePosition.taskId
                        && info.taskId != mSideStagePosition.taskId
                        && info.getWindowingMode() != WINDOWING_MODE_FREEFORM) {
                    itr.remove();
                    return;
                }
            }
        }
    }

    void handleTaskMinimized(TaskInfo taskInfo) {
        if (enableShellTopTaskTracking() || !notifyRecentsMinimize()) {
            return;
        }

        Log.d(TAG, "handleTaskMinimized: " + taskInfo);
        final boolean removed = mOrderedTaskList.removeIf(rto -> rto.taskId == taskInfo.taskId);
        if (removed) {
            mOrderedTaskList.addLast(taskInfo);
        }
    }

    /**
     * Called when the set of visible tasks have changed.
     */
    public void onVisibleTasksChanged(GroupedTaskInfo[] visibleTasks) {
        if (!enableShellTopTaskTracking()) {
            return;
        }

        // Clear existing tasks for each display
        mVisibleTasks.clear();

        // Update the visible tasks on each display
        Log.d(TAG, "onVisibleTasksChanged:");
        for (GroupedTaskInfo groupedTask : visibleTasks) {
            Log.d(TAG, "\t" + groupedTask);
            GroupedTaskInfo baseGroupedTask = groupedTask.getBaseGroupedTask();
            int displayId;
            if (baseGroupedTask.isBaseType(TYPE_DESK)) {
                displayId = baseGroupedTask.getDeskDisplayId();
            } else {
                displayId = baseGroupedTask.getTaskInfo1().getDisplayId();
            }
            mVisibleTasks.put(displayId, groupedTask);
        }
    }

    @Override
    public void onStagePositionChanged(@StageType int stage, @StagePosition int position) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        if (stage == SplitConfigurationOptions.STAGE_TYPE_MAIN) {
            mMainStagePosition.stagePosition = position;
        } else {
            mSideStagePosition.stagePosition = position;
        }
    }

    public void onTaskChanged(RunningTaskInfo taskInfo) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        for (int i = 0; i < mOrderedTaskList.size(); i++) {
            if (mOrderedTaskList.get(i).taskId == taskInfo.taskId) {
                mOrderedTaskList.set(i, taskInfo);
                break;
            }
        }
    }

    @Override
    public void onTaskStageChanged(int taskId, @StageType int stage, boolean visible) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        // If a task is not visible anymore or has been moved to undefined, stop tracking it.
        if (!visible || stage == SplitConfigurationOptions.STAGE_TYPE_UNDEFINED) {
            if (mMainStagePosition.taskId == taskId) {
                mMainStagePosition.taskId = INVALID_TASK_ID;
            } else if (mSideStagePosition.taskId == taskId) {
                mSideStagePosition.taskId = INVALID_TASK_ID;
            } // else it's an un-tracked child
            return;
        }

        if (stage == SplitConfigurationOptions.STAGE_TYPE_MAIN) {
            mMainStagePosition.taskId = taskId;
        } else {
            mSideStagePosition.taskId = taskId;
        }
    }

    @Override
    public void onActivityPinned(String packageName, int userId, int taskId, int stackId) {
        if (enableShellTopTaskTracking()) {
            return;
        }

        mPinnedTaskId = taskId;
    }

    @Override
    public void onActivityUnpinned() {
        if (enableShellTopTaskTracking()) {
            return;
        }

        mPinnedTaskId = INVALID_TASK_ID;
    }

    /**
     * Return the running split task ids on the specified display. Index 0 will be task in left/top
     * position, index 1 in right/bottom position, or an empty array if display is not in
     * splitscreen.
     */
    public int[] getRunningSplitTaskIds(int displayId) {
        if (enableShellTopTaskTracking()) {
            final GroupedTaskInfo visibleTasks = mVisibleTasks.get(displayId);
            final GroupedTaskInfo splitTaskInfo =
                    visibleTasks != null && visibleTasks.isBaseType(TYPE_SPLIT)
                            ? visibleTasks.getBaseGroupedTask()
                            : null;
            if (splitTaskInfo != null && splitTaskInfo.getSplitBounds() != null) {
                return new int[] {
                        splitTaskInfo.getSplitBounds().leftTopTaskId,
                        splitTaskInfo.getSplitBounds().rightBottomTaskId
                };
            }
            return new int[0];
        } else {
            if (mMainStagePosition.taskId == INVALID_TASK_ID
                    || mSideStagePosition.taskId == INVALID_TASK_ID) {
                return new int[]{};
            }
            TaskInfo mainStageTask = CollectionsKt.firstOrNull(mOrderedTaskList,
                    it -> it.taskId == mMainStagePosition.taskId);
            TaskInfo sideStageTask = CollectionsKt.firstOrNull(mOrderedTaskList,
                    it -> it.taskId == mSideStagePosition.taskId);
            if (mainStageTask == null || sideStageTask == null
                    || mainStageTask.displayId != displayId
                    || sideStageTask.displayId != displayId) {
                return new int[]{};
            }
            int[] out = new int[2];
            if (mMainStagePosition.stagePosition == STAGE_POSITION_TOP_OR_LEFT) {
                out[0] = mMainStagePosition.taskId;
                out[1] = mSideStagePosition.taskId;
            } else {
                out[1] = mMainStagePosition.taskId;
                out[0] = mSideStagePosition.taskId;
            }
            return out;
        }
    }

    /**
     * Dumps the list of tasks in top task tracker.
     */
    public void dump(PrintWriter pw) {
        pw.println("TopTaskTracker:");
        if (enableShellTopTaskTracking()) {
            mVisibleTasks.forEach((displayId, tasks) ->
                    pw.println("  visibleTasks(" + displayId + "): " + tasks));
        } else {
            pw.println("  orderedTaskList:");
            mOrderedTaskList.forEach(task -> pw.println("    " + getTaskInfoDumpString(task)));
            pw.println("  mPinnedTaskId: " + mPinnedTaskId);
        }
    }

    private String getTaskInfoDumpString(TaskInfo taskInfo) {
        if (taskInfo == null) {
            return null;
        }
        final boolean isExcluded = taskInfo.baseIntent != null
                && (taskInfo.baseIntent.getFlags() & FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) != 0;
        return "id=" + taskInfo.taskId
                + " displayId=" + taskInfo.displayId
                + " winMode=" + windowingModeToString(taskInfo.getWindowingMode())
                + " visReq=" + taskInfo.isVisibleRequested
                + " vis=" + taskInfo.isVisible
                + " excluded=" + isExcluded
                + " pinned=" + (taskInfo.taskId == mPinnedTaskId)
                + " bubble=" + BubbleHelper.isBubbleTask(taskInfo)
                + " baseIntent="
                + (taskInfo.baseIntent != null && taskInfo.baseIntent.getComponent() != null
                ? taskInfo.baseIntent.getComponent().flattenToShortString()
                : "null");
    }

    /**
     * Returns the CachedTaskInfo for the top most task
     */
    @NonNull
    @UiThread
    public CachedTaskInfo getCachedTopTask(boolean filterOnlyVisibleRecents, int displayId) {
        if (enableShellTopTaskTracking()) {
            // TODO(b/346588978): Currently ignore filterOnlyVisibleRecents, but perhaps make this
            //  an explicit filter For things to ignore (ie. PIP/Bubbles/Assistant/etc/so that this
            //  is explicit)
            // TODO(b/530898022): Handle non-desk home as default desk when flag is enabled.
            return new CachedTaskInfo(mVisibleTasks.get(displayId));
        } else {
            final List<TaskInfo> tasks;
            if (filterOnlyVisibleRecents) {
                // Since we only know about the top most task, any filtering may not be applied on
                // the cache. The second to top task may change while the top task is still the
                // same.
                TaskInfo[] runningTasks = TraceHelper.allowIpcs("getCachedTopTask.true", () ->
                        mActivityManagerWrapper.getRunningTasks(true));

                // `tasks` ends up as null in launcher robo tests, so fixing the symptom here for
                //  now instead of introducing a mock / stub.
                // TODO: b/441128304 - Fix this through changes in non-prod code.
                if (runningTasks == null) {
                    runningTasks = new TaskInfo[0];
                }

                tasks = Arrays.stream(runningTasks).filter(
                        info -> ExternalDisplaysKt.getSafeDisplayId(info)
                                == displayId).toList();
            } else {
                if (CollectionsKt.none(mOrderedTaskList, it -> it.displayId == displayId)) {
                    RunningTaskInfo[] runningTasks = TraceHelper.allowIpcs(
                            /* rpcName = */ "getCachedTopTask.false",
                            () -> mActivityManagerWrapper.getRunningTasks(
                                    false /* filterOnlyVisibleRecents */));
                    mOrderedTaskList.clear();
                    Collections.addAll(mOrderedTaskList, runningTasks);
                    Log.d(TAG, "reinitialize mOrderedTaskList: " + mOrderedTaskList);
                }

                Stream<TaskInfo> taskStream = mOrderedTaskList.stream()
                        // Strip the pinned task and recents task.
                        .filter(t -> t.taskId != mPinnedTaskId && !isRecentsTask(t));
                taskStream = taskStream.filter(
                        info -> ExternalDisplaysKt.getSafeDisplayId(info) == displayId);
                taskStream = taskStream.takeWhile(
                        taskInfo -> !DesksUtils.isDesktopWallpaperTask(taskInfo));
                taskStream = taskStream.filter(taskInfo -> !BubbleHelper.isBubbleTask(taskInfo));
                tasks = taskStream.toList();
            }

            TaskInfo topTask = tasks.isEmpty() ? null : tasks.getFirst();

            int activeDeskId = isOnHomeAsDefaultDesk(topTask, displayId)
                    ? mDesktopVisibilityController.getDefaultDeskId(displayId)
                    : mDesktopVisibilityController.getActiveDeskId(displayId);

            return new CachedTaskInfo(tasks, mContext, displayId, activeDeskId);
        }
    }

    private boolean isOnHomeAsDefaultDesk(TaskInfo topTask, int displayId) {
        return isHomeTask(topTask)
                && mDesktopState.shouldShowHomeBehindDesktop(displayId)
                && mDisplayController.getInfoForDisplay(displayId).isInDesktopFirstMode()
                && enableHomeAsDefaultDeskForRecents();
    }

    /**
     * Returns true if the evaluated task is home task.
     * @param task task to be evaluated
     */
    public static boolean isHomeTask(TaskInfo task) {
        return task != null && task.configuration.windowConfiguration
                .getActivityType() == ACTIVITY_TYPE_HOME;
    }

    private static boolean isRecentsTask(TaskInfo task) {
        return task != null && task.configuration.windowConfiguration
                .getActivityType() == ACTIVITY_TYPE_RECENTS;
    }

    /**
     * Class to provide information about a task which can be safely cached and do not change
     * during the lifecycle of the task.
     */
    public static class CachedTaskInfo {
        // Only used when enableShellTopTaskTracking() is disabled.
        private int mDisplayId = INVALID_DISPLAY;
        // Only used when enableShellTopTaskTracking() is disabled
        @Nullable
        private final TaskInfo mTopTask;
        @Nullable
        public final List<TaskInfo> mAllCachedTasks;

        // Only used when enableShellTopTaskTracking() is enabled
        @Nullable
        private final GroupedTaskInfo mVisibleTasks;

        private Context mContext;
        private final int mActiveDeskId;

        // Only used when enableShellTopTaskTracking() is enabled
        CachedTaskInfo(@Nullable GroupedTaskInfo visibleTasks) {
            mAllCachedTasks = null;
            mTopTask = null;
            mVisibleTasks = visibleTasks;
            mActiveDeskId = INACTIVE_DESK_ID;
        }

        // Only used when enableShellTopTaskTracking() is disabled
        CachedTaskInfo(@NonNull List<TaskInfo> allCachedTasks, Context context,
                int displayId, int activeDeskId) {
            mDisplayId = displayId;
            mVisibleTasks = null;
            mAllCachedTasks = allCachedTasks;
            mTopTask = allCachedTasks.isEmpty() ? null : allCachedTasks.get(0);
            mContext = context;
            mActiveDeskId = activeDeskId;
        }

        /**
         * Returns the "base" task that is used the as the representative running task of the set
         * of tasks initially provided.
         *
         * Not for general use, as in other windowing modes (ie. split/desktop) the caller should
         * not make assumptions about there being a single base task.
         * TODO(346588978): Try to remove all usage of this if possible
         */
        @Nullable
        public TaskInfo getLegacyBaseTask() {
            if (enableShellTopTaskTracking()) {
                return mVisibleTasks != null
                        ? mVisibleTasks.getBaseGroupedTask().getTaskInfo1()
                        : null;
            } else {
                return mTopTask;
            }
        }

        /**
         * Returns the top task id.
         */
        public int getTaskId() {
            if (enableShellTopTaskTracking()) {
                // Callers should use topGroupedTaskContainsTask() instead
                return INVALID_TASK_ID;
            } else {
                return mTopTask != null ? mTopTask.taskId : INVALID_TASK_ID;
            }
        }

        /**
         * Returns the top grouped task ids if Flags.enableShellTopTaskTracking() is true, otherwise
         * an empty array.
         */
        public int[] topGroupedTaskIds() {
            if (enableShellTopTaskTracking()) {
                if (mVisibleTasks == null) {
                    return new int[0];
                }
                List<TaskInfo> groupedTasks = mVisibleTasks.getTaskInfoList();
                return groupedTasks.stream().mapToInt(
                        groupedTask -> groupedTask.taskId).toArray();
            } else {
                // Not used
                return new int[0];
            }
        }

        /**
         * Returns whether the top grouped task contains the given {@param taskId} if
         * Flags.enableShellTopTaskTracking() is true, otherwise it checks the top task as reported
         * from TaskStackListener.
         */
        public boolean topGroupedTaskContainsTask(int taskId) {
            if (enableShellTopTaskTracking()) {
                return mVisibleTasks != null && mVisibleTasks.containsTask(taskId);
            } else {
                return mTopTask != null && mTopTask.taskId == taskId;
            }
        }

        /**
         * Returns true if this represents the task chooser activity
         */
        public boolean isRootChooseActivity() {
            final TaskInfo baseTask = getLegacyBaseTask();
            return baseTask != null && ACTION_CHOOSER.equals(baseTask.baseIntent.getAction());
        }

        /**
         * Returns true if this represents the HOME activity type task
         */
        public boolean isHomeTask() {
            final TaskInfo baseTask = getLegacyBaseTask();
            return TopTaskTracker.isHomeTask(baseTask);
        }

        /**
         * Returns true if this represents the RECENTS activity type task
         */
        public boolean isRecentsTask() {
            final TaskInfo baseTask = getLegacyBaseTask();
            return TopTaskTracker.isRecentsTask(baseTask);
        }

        /**
         *
         * @return True if this represents a desktop task.
         */
        public boolean isDesktopTask() {
            GroupedTaskInfo placeholder = getPlaceholderGroupedTaskInfo(/* splitTaskIds= */ null);
            return placeholder != null && placeholder.isBaseType(TYPE_DESK);
        }

        /**
         * If the given task holds an activity that is excluded from recents, and there
         * is another running task that is not excluded from recents, returns that underlying task.
         */
        public @Nullable CachedTaskInfo getVisibleNonExcludedTask() {
            if (enableShellTopTaskTracking()) {
                // Callers should not need this when the full set of visible tasks are provided
                return null;
            }
            if (mTopTask == null
                    || (mTopTask.baseIntent.getFlags() & FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) == 0) {
                // Not an excluded task.
                return null;
            }
            if (mActiveDeskId != INACTIVE_DESK_ID) {
                // Excluded overlays are handled by DesktopTaskView to be hidden in exploded view,
                // so no need to return the underlying tasks here.
                return null;
            }
            List<TaskInfo> visibleNonExcludedTasks = mAllCachedTasks.stream()
                    .filter(t -> t.isVisible
                            && (t.baseIntent.getFlags() & FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS) == 0
                            && t.getActivityType() != ACTIVITY_TYPE_HOME
                            && t.getActivityType() != ACTIVITY_TYPE_RECENTS)
                    .toList();
            return visibleNonExcludedTasks.isEmpty() ? null
                    : new CachedTaskInfo(visibleNonExcludedTasks, mContext, mDisplayId,
                            mActiveDeskId);
        }

        /**
         * Returns {@link TaskInfo} array corresponding to the provided task ids which can be
         * used as a placeholder until the true object is loaded by the model. Only used when
         * enableShellTopTaskTracking() is disabled.
         */
        private TaskInfo[] getSplitPlaceholderTasksInfo(int[] splitTaskIds) {
            TaskInfo[] result = new TaskInfo[splitTaskIds.length];
            if (mTopTask == null) {
                return result;
            }
            for (int i = 0; i < splitTaskIds.length; i++) {
                final int index = i;
                int taskId = splitTaskIds[i];
                mAllCachedTasks.forEach(rti -> {
                    if (rti.taskId == taskId) {
                        result[index] = rti;
                    }
                });
            }
            return result;
        }

        // TODO(346588978): Update this to return more than a single task once the callers
        //  are refactored.
        // TODO(b/530918940): Update getPlaceHolderGroupedTaskInfo to not ask for splitTaskIds
        /**
         * Returns a {@link GroupedTaskInfo} which can be used as a placeholder until the true
         * object is loaded by the model.
         *
         * @param splitTaskIds provide if it is for split, which represents the task ids of the
         *                     paired tasks. Otherwise, provide null.
         */
        public @Nullable GroupedTaskInfo getPlaceholderGroupedTaskInfo(
                @Nullable int[] splitTaskIds) {
            if (enableShellTopTaskTracking()) {
                if (mVisibleTasks == null) {
                    return null;
                }
                return mVisibleTasks.getBaseGroupedTask();
            } else {
                if (splitTaskIds != null && splitTaskIds.length >= 2) {
                    TaskInfo[] splitTasksInfo = getSplitPlaceholderTasksInfo(splitTaskIds);
                    if (splitTasksInfo[0] == null || splitTasksInfo[1] == null) {
                        return null;
                    }
                    return GroupedTaskInfo.forSplitTasks(splitTasksInfo[0],
                            splitTasksInfo[1], /* splitBounds = */ null,
                            /* taskExtras = */ null);
                } else {
                    final TaskInfo baseTaskInfo = getLegacyBaseTask();
                    if (mActiveDeskId != INACTIVE_DESK_ID) {
                        return GroupedTaskInfo.forDeskTasks(mActiveDeskId, mDisplayId,
                                mAllCachedTasks,
                                /* minimizedFreeformTaskIds = */ Collections.emptySet(),
                                /* taskExtras = */ null);
                    } else if (baseTaskInfo != null) {
                        return GroupedTaskInfo.forFullscreenTasks(baseTaskInfo,
                                /* taskExtras = */ null);
                    } else {
                        return null;
                    }
                }
            }
        }

        @Nullable
        public String getPackageName() {
            final TaskInfo baseTask = getLegacyBaseTask();
            if (baseTask == null || baseTask.baseActivity == null) {
                return null;
            }
            return baseTask.baseActivity.getPackageName();
        }
    }
}
