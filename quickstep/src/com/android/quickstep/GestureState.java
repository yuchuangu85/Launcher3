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

import static android.app.ActivityTaskManager.INVALID_TASK_ID;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.launcher3.MotionEventsUtils.isTrackpadFourFingerSwipe;
import static com.android.launcher3.MotionEventsUtils.isTrackpadThreeFingerSwipe;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_ALLAPPS;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_BACKGROUND;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_HOME;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_OVERVIEW;
import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_UNCHANGED;
import static com.android.quickstep.MultiStateCallback.DEBUG_STATES;
import static com.android.quickstep.fallback.RecentsState.BACKGROUND_APP;
import static com.android.quickstep.fallback.RecentsState.DEFAULT;
import static com.android.quickstep.fallback.RecentsState.HIDDEN;
import static com.android.quickstep.util.ActiveGestureErrorDetector.GestureEvent.INCORRECT_HOME_GESTURE_REQUEST;
import static com.android.quickstep.util.ActiveGestureErrorDetector.GestureEvent.SET_END_TARGET_ALL_APPS;
import static com.android.quickstep.util.ActiveGestureErrorDetector.GestureEvent.SET_END_TARGET_HOME;
import static com.android.quickstep.util.ActiveGestureErrorDetector.GestureEvent.SET_END_TARGET_NEW_TASK;
import static com.android.quickstep.util.DesksUtils.isDesktopWallpaperTask;

import android.content.ComponentName;
import android.content.Intent;
import android.os.SystemClock;
import android.view.Display;
import android.view.MotionEvent;
import android.view.RemoteAnimationTarget;
import android.window.TransitionInfo;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.launcher3.Flags;
import com.android.launcher3.statemanager.BaseState;
import com.android.launcher3.statemanager.StatefulContainer;
import com.android.quickstep.TopTaskTracker.CachedTaskInfo;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.util.ActiveGestureErrorDetector;
import com.android.quickstep.util.ActiveGestureLog;
import com.android.quickstep.util.ActiveGestureProtoLogProxy;
import com.android.quickstep.util.DesktopTask;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.systemui.shared.recents.model.ThumbnailData;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Manages the state for an active system gesture, listens for events from the system and Launcher,
 * and fires events when the states change.
 */
public class GestureState implements RecentsAnimationCallbacks.RecentsAnimationListener {

    /**
     * Defines the end targets of a gesture and the associated state.
     */
    public enum GestureEndTarget {
        HOME(true, LAUNCHER_STATE_HOME, false, false, BACKGROUND_APP, HIDDEN, RecentsState.HOME),

        RECENTS(true, LAUNCHER_STATE_OVERVIEW, true, false, BACKGROUND_APP, DEFAULT),

        NEW_TASK(false, LAUNCHER_STATE_BACKGROUND, true, true, BACKGROUND_APP, HIDDEN),

        LAST_TASK(false, LAUNCHER_STATE_BACKGROUND, true, true, BACKGROUND_APP, HIDDEN),

        ALL_APPS(true, LAUNCHER_STATE_ALLAPPS, false, false, HIDDEN, RecentsState.HOME),

        REJECT_HOME(false, LAUNCHER_STATE_UNCHANGED, false, false, BACKGROUND_APP, HIDDEN);

        GestureEndTarget(
                boolean isLauncher,
                int containerType,
                boolean recentsAttachedToAppWindow,
                boolean isForQuickSwitch,
                RecentsState... allowedStates) {
            this.isLauncher = isLauncher;
            this.containerType = containerType;
            this.recentsAttachedToAppWindow = recentsAttachedToAppWindow;
            this.isForQuickSwitch = isForQuickSwitch;
            this.allowedStates = List.of(allowedStates);
        }

        /**
         * Whether the target is in the launcher activity. Implicitly, if the end target is going
         * to Launcher, then we can not interrupt the animation to start another gesture.
         */
        public final boolean isLauncher;

        /** Used to log where the user ended up after the gesture ends */
        public final int containerType;

        /** Whether RecentsView should be attached to the window as we animate to this target */
        public final boolean recentsAttachedToAppWindow;

        /** Whether this end target is used as part of a quick switch gesture */
        public final boolean isForQuickSwitch;

        /**
         * Allowlist of RecentsStates we expect to reach during a successful gesture to this end
         * target. We treat any other states as invalid and treat the gesture as failed.
         * <p>
         * NOTE: we do not enforce that all these states should be reached.
         */
        public final List<RecentsState> allowedStates;
    }

    private static final String TAG = "GestureState";

    private static final List<String> STATE_NAMES = new ArrayList<>();
    public static final GestureState DEFAULT_STATE = new GestureState();

    private static int FLAG_COUNT = 0;
    private static int getNextStateFlag(String name) {
        if (DEBUG_STATES) {
            STATE_NAMES.add(name);
        }
        int index = 1 << FLAG_COUNT;
        FLAG_COUNT++;
        return index;
    }

    // Called when the end target as been set
    public static final int STATE_END_TARGET_SET =
            getNextStateFlag("STATE_END_TARGET_SET");

    // Called when the end target animation has finished
    public static final int STATE_END_TARGET_ANIMATION_FINISHED =
            getNextStateFlag("STATE_END_TARGET_ANIMATION_FINISHED");

    // Called when the recents animation has been requested to start
    public static final int STATE_RECENTS_ANIMATION_INITIALIZED =
            getNextStateFlag("STATE_RECENTS_ANIMATION_INITIALIZED");

    // Called when the recents animation is started and the TaskAnimationManager has been updated
    // with the controller and targets
    public static final int STATE_RECENTS_ANIMATION_STARTED =
            getNextStateFlag("STATE_RECENTS_ANIMATION_STARTED");

    // Called when the recents animation is canceled
    public static final int STATE_RECENTS_ANIMATION_CANCELED =
            getNextStateFlag("STATE_RECENTS_ANIMATION_CANCELED");

    // Called when the recents animation finishes
    public static final int STATE_RECENTS_ANIMATION_FINISHED =
            getNextStateFlag("STATE_RECENTS_ANIMATION_FINISHED");

    // Always called when the recents animation ends (regardless of cancel or finish)
    public static final int STATE_RECENTS_ANIMATION_ENDED =
            getNextStateFlag("STATE_RECENTS_ANIMATION_ENDED");

    // Called when RecentsView stops scrolling and settles on a TaskView.
    public static final int STATE_RECENTS_SCROLLING_FINISHED =
            getNextStateFlag("STATE_RECENTS_SCROLLING_FINISHED");

    // Called when the gesture is ended (handler is invalidated)
    public static final int STATE_GESTURE_ENDED = getNextStateFlag("STATE_GESTURE_ENDED");

    // Needed to interact with the current activity
    private final Intent mHomeIntent;
    private final Intent mOverviewIntent;
    private final BaseContainerInterface mContainerInterface;
    private final MultiStateCallback mStateCallback;
    private final int mGestureId;
    private final int mDisplayId;

    public enum TrackpadGestureType {
        NONE,
        THREE_FINGER,
        FOUR_FINGER;

        public static TrackpadGestureType getTrackpadGestureType(MotionEvent event) {
            if (isTrackpadThreeFingerSwipe(event)) {
                return TrackpadGestureType.THREE_FINGER;
            }
            if (isTrackpadFourFingerSwipe(event)) {
                return TrackpadGestureType.FOUR_FINGER;
            }

            return TrackpadGestureType.NONE;
        }
    }

    private TrackpadGestureType mTrackpadGestureType = TrackpadGestureType.NONE;
    private CachedTaskInfo mRunningTask;
    private GestureEndTarget mEndTarget;
    private RemoteAnimationTarget[] mLastAppearedTaskTargets;
    private Set<Integer> mPreviouslyAppearedTaskIds = new HashSet<>();
    @Nullable
    private GroupTask mLastStartedTasks = null;
    private HashMap<Integer, ThumbnailData> mRecentsAnimationCanceledSnapshots;

    /** The time when the swipe up gesture is triggered. */
    private final long mSwipeUpStartTimeNs = SystemClock.uptimeNanos();

    private GestureEndTarget mAtomicEndTarget;
    private boolean mIsInExtendedSlopRegion;
    private boolean mIsTaskbarAlreadyOpen;
    private boolean mIsTaskbarAllAppsOpen;

    public GestureState(OverviewComponentObserver componentObserver, int displayId, int gestureId) {
        mDisplayId = displayId;
        mHomeIntent = componentObserver.getHomeIntent(displayId);
        mOverviewIntent = componentObserver.getOverviewIntent();
        mContainerInterface = componentObserver.getContainerInterface(displayId);
        mStateCallback = new MultiStateCallback(
                STATE_NAMES.toArray(new String[0]), GestureState::getTrackedEventForState);
        mGestureId = gestureId;
    }

    public GestureState(GestureState other) {
        mDisplayId = other.mDisplayId;
        mHomeIntent = other.mHomeIntent;
        mOverviewIntent = other.mOverviewIntent;
        mContainerInterface = other.mContainerInterface;
        mStateCallback = other.mStateCallback;
        mGestureId = other.mGestureId;
        mRunningTask = other.mRunningTask;
        mEndTarget = other.mEndTarget;
        mLastAppearedTaskTargets = other.mLastAppearedTaskTargets;
        mPreviouslyAppearedTaskIds = other.mPreviouslyAppearedTaskIds;
        mLastStartedTasks = other.mLastStartedTasks;
        mIsTaskbarAlreadyOpen = other.mIsTaskbarAlreadyOpen;
        mIsTaskbarAllAppsOpen = other.mIsTaskbarAllAppsOpen;
    }

    public GestureState() {
        // Do nothing, only used for initializing the gesture state prior to user unlock
        mDisplayId = Display.DEFAULT_DISPLAY;
        mHomeIntent = new Intent();
        mOverviewIntent = new Intent();
        mContainerInterface = null;
        mStateCallback = new MultiStateCallback(
                STATE_NAMES.toArray(new String[0]), GestureState::getTrackedEventForState);
        mGestureId = -1;
    }

    /**
     * @return true if the taskbar was already open when the gesture started.
     */
    public boolean isTaskbarAlreadyOpen() {
        return mIsTaskbarAlreadyOpen;
    }

    /**
     * Sets whether the taskbar was already open when the gesture started.
     */
    public void setTaskbarAlreadyOpen(boolean taskbarAlreadyOpen) {
        mIsTaskbarAlreadyOpen = taskbarAlreadyOpen;
    }

    /**
     * @return true if the taskbar all apps was open when the gesture started.
     */
    public boolean isTaskbarAllAppsOpen() {
        return mIsTaskbarAllAppsOpen;
    }

    /**
     * Sets whether the taskbar all apps was open when the gesture started.
     */
    public void setTaskbarAllAppsOpen(boolean taskbarAllAppsOpen) {
        mIsTaskbarAllAppsOpen = taskbarAllAppsOpen;
    }

    @Nullable
    private static ActiveGestureErrorDetector.GestureEvent getTrackedEventForState(int stateFlag) {
        if (stateFlag == STATE_END_TARGET_ANIMATION_FINISHED) {
            return ActiveGestureErrorDetector.GestureEvent.STATE_END_TARGET_ANIMATION_FINISHED;
        } else if (stateFlag == STATE_RECENTS_SCROLLING_FINISHED) {
            return ActiveGestureErrorDetector.GestureEvent.STATE_RECENTS_SCROLLING_FINISHED;
        } else if (stateFlag == STATE_RECENTS_ANIMATION_CANCELED) {
            return ActiveGestureErrorDetector.GestureEvent.STATE_RECENTS_ANIMATION_CANCELED;
        } else if (stateFlag == STATE_GESTURE_ENDED) {
            return ActiveGestureErrorDetector.GestureEvent.STATE_GESTURE_ENDED;
        }
        return null;
    }

    public static boolean displaySupportsHomeGesture(int displayId) {
        // The reject home transition runs if home is invoked on a display which lacks a home.
        return displayId == DEFAULT_DISPLAY;
    }

    /**
     * @return whether the gesture state has the provided {@param stateMask} flags set.
     */
    public boolean hasState(int stateMask) {
        return mStateCallback.hasStates(stateMask);
    }

    /**
     * Sets the given {@param stateFlag}s.
     */
    public void setState(int stateFlag) {
        mStateCallback.setState(stateFlag);
    }

    /**
     * Adds a callback for when the states matching the given {@param stateMask} is set.
     */
    public void runOnceAtState(int stateMask, Runnable callback) {
        mStateCallback.runOnceAtState(stateMask, callback);
    }

    /**
     * Returns the intent for the Home component.
     */
    public Intent getHomeIntent() {
        return mHomeIntent;
    }

    /**
     * Returns the intent for the Overview component.
     */
    public Intent getOverviewIntent() {
        return mOverviewIntent;
    }

    /**
     * Returns the intent used to start Recents transition.
     */
    public Intent getLaunchIntent() {
        boolean useHomeIntentForWindow =
                mContainerInterface.getCreatedContainer() instanceof RecentsSurfaceManager;
        return useHomeIntentForWindow ? getHomeIntent() : getOverviewIntent();
    }

    /**
     * @return the interface to the activity handing the UI updates for this gesture.
     */
    public <S extends BaseState<S>, T extends RecentsViewContainer & StatefulContainer<S>>
            BaseContainerInterface<S, T> getContainerInterface() {
        return mContainerInterface;
    }

    /**
     * @return the id for this particular gesture.
     */
    public int getGestureId() {
        return mGestureId;
    }

    /**
     * @return the id for the display this particular gesture was performed on.
     */
    public int getDisplayId() {
        return mDisplayId;
    }

    /**
     * Sets if the gesture is is from the trackpad, if so, whether 3-finger, or 4-finger
     */
    public void setTrackpadGestureType(TrackpadGestureType trackpadGestureType) {
        mTrackpadGestureType = trackpadGestureType;
    }

    public boolean isTrackpadGesture() {
        return mTrackpadGestureType != TrackpadGestureType.NONE;
    }

    /**
     * @return whether the active transition animation for this gesture is in a state where
     *         subsequent gestures should be ignored.
     */
    public boolean shouldIgnoreNewGesture() {
        return Flags.blockTrackpadInterruptionToOverview()
                && hasState(STATE_RECENTS_ANIMATION_INITIALIZED)
                && isTrackpadGesture()
                && getEndTarget() == GestureEndTarget.RECENTS
                && !hasState(STATE_GESTURE_ENDED);
    }

    public boolean isThreeFingerTrackpadGesture() {
        return mTrackpadGestureType == TrackpadGestureType.THREE_FINGER;
    }

    public boolean isFourFingerTrackpadGesture() {
        return mTrackpadGestureType == TrackpadGestureType.FOUR_FINGER;
    }

    /**
     * Requests that handling for this gesture should use a synthetic transition.
     * <p>
     * This is only needed in scenarios where a real transition can not be created due to no
     * changes in the WM hierarchy, e.g. starting recents transition with home intent when you are
     * already over the same home.
     */
    public boolean useSyntheticRecentsTransition() {
        ComponentName baseRunningActivity = mRunningTask.getLegacyBaseTask() != null
                ? mRunningTask.getLegacyBaseTask().baseActivity : null;
        return Objects.equals(baseRunningActivity, getLaunchIntent().getComponent());
    }

    /**
     * @return the running task for this gesture.
     */
    @Nullable
    public CachedTaskInfo getRunningTask() {
        return mRunningTask;
    }

    /**
     * @param getMultipleTasks Whether multiple tasks or not are to be returned (for split)
     * @return the running task ids for this gesture.
     */
    public int[] getRunningTaskIds(boolean getMultipleTasks) {
        if (mRunningTask == null) {
            return new int[]{INVALID_TASK_ID, INVALID_TASK_ID};
        } else {
            if (com.android.wm.shell.Flags.enableShellTopTaskTracking()) {
                return mRunningTask.topGroupedTaskIds();
            } else {
                int cachedTasksSize = mRunningTask.mAllCachedTasks.size();
                int count = Math.min(cachedTasksSize, getMultipleTasks ? 2 : 1);
                int[] runningTaskIds = new int[count];
                for (int i = 0; i < count; i++) {
                    runningTaskIds[i] = mRunningTask.mAllCachedTasks.get(i).taskId;
                }
                return runningTaskIds;
            }
        }
    }

    /**
     * @see #getRunningTaskIds(boolean)
     * @return the single top-most running taskId for this gesture
     */
    public int getTopRunningTaskId() {
        var taskIds = getRunningTaskIds(/* getMultipleTasks = */ false);
        return taskIds.length != 0 ? taskIds[0] : INVALID_TASK_ID;
    }

    /**
     * Updates the running task for the gesture to be the given {@param runningTask}.
     */
    public void updateRunningTask(@NonNull CachedTaskInfo runningTask) {
        mRunningTask = runningTask;
    }

    /**
     * Updates the last task that appeared during this gesture.
     */
    public void updateLastAppearedTaskTargets(RemoteAnimationTarget[] lastAppearedTaskTargets) {
        mLastAppearedTaskTargets = lastAppearedTaskTargets;
        for (RemoteAnimationTarget target : lastAppearedTaskTargets) {
            if (target == null) {
                continue;
            }
            mPreviouslyAppearedTaskIds.add(target.taskId);
        }
    }

    /**
     * @return The id of the task that appeared during this gesture.
     */
    public int[] getLastAppearedTaskIds() {
        if (mLastAppearedTaskTargets == null) {
            return new int[]{INVALID_TASK_ID, INVALID_TASK_ID};
        } else {
            return Arrays.stream(mLastAppearedTaskTargets)
                    .mapToInt(target -> target != null ? target.taskId : INVALID_TASK_ID).toArray();
        }
    }

    public void updatePreviouslyAppearedTaskIds(Set<Integer> previouslyAppearedTaskIds) {
        mPreviouslyAppearedTaskIds = previouslyAppearedTaskIds;
    }

    public Set<Integer> getPreviouslyAppearedTaskIds() {
        return mPreviouslyAppearedTaskIds;
    }

    /**
     * Updates the last task that we started via startActivityFromRecents() during this gesture.
     */
    public void setLastStartedTasks(@Nullable GroupTask lastStartedTasks) {
        mLastStartedTasks = lastStartedTasks;
    }

    /**
     * @return The task that was most recently started during this gesture, or -1 if
     * no task has been started yet (i.e. we haven't settled on a new task).
     */
    @Nullable
    public GroupTask getLastStartedTasks() {
        return mLastStartedTasks;
    }

    /**
     * @return the end target for this gesture (if known).
     */
    public GestureEndTarget getEndTarget() {
        return mEndTarget;
    }

    /**
     * Sets the end target of this gesture and immediately notifies the state changes.
     */
    public void setEndTarget(GestureEndTarget target) {
        setEndTarget(target, true /* isAtomic */);
    }

    /**
     * Sets the end target of this gesture, but if {@param isAtomic} is {@code false}, then the
     * caller must explicitly set {@link #STATE_END_TARGET_ANIMATION_FINISHED} themselves.
     */
    public void setEndTarget(GestureEndTarget target, boolean isAtomic) {
        mEndTarget = target;
        mStateCallback.setState(STATE_END_TARGET_SET);
        ActiveGestureProtoLogProxy.logSetEndTarget(mEndTarget.name());
        switch (mEndTarget) {
            case HOME:
                ActiveGestureLog.INSTANCE.trackEvent(SET_END_TARGET_HOME);
                if (!displaySupportsHomeGesture(mDisplayId)) {
                    ActiveGestureLog.INSTANCE.trackEvent(INCORRECT_HOME_GESTURE_REQUEST);
                }
                break;
            case REJECT_HOME:
                if (displaySupportsHomeGesture(mDisplayId)) {
                    ActiveGestureLog.INSTANCE.trackEvent(INCORRECT_HOME_GESTURE_REQUEST);
                }
                break;
            case NEW_TASK:
                ActiveGestureLog.INSTANCE.trackEvent(SET_END_TARGET_NEW_TASK);
                break;
            case ALL_APPS:
                ActiveGestureLog.INSTANCE.trackEvent(SET_END_TARGET_ALL_APPS);
                break;
            case LAST_TASK:
            case RECENTS:
            default:
                // No-Op
        }
        if (isAtomic) {
            mStateCallback.setState(STATE_END_TARGET_ANIMATION_FINISHED);
        }
    }

    /**
     * Indicates if the gesture is handling an atomic event like a click and not a
     * user controlled gesture.
     */
    public void setHandlingAtomicEvent(GestureEndTarget target) {
        mAtomicEndTarget = target;
    }

    /**
     * Returns true if the gesture is handling an atomic event like a click and not a
     * user controlled gesture.
     */
    public boolean isHandlingAtomicEvent() {
        return mAtomicEndTarget != null;
    }

    /**
     * Returns the end target of the atomic event.  If not handling an atomic event, returns null.
     */
    public GestureEndTarget getAtomicEndTarget() {
        return mAtomicEndTarget;
    }

    /**
     * @return whether the current gesture is still running a recents animation to a state in the
     *         Launcher or Recents activity.
     */
    public boolean isRunningAnimationToLauncher() {
        return isRecentsAnimationRunning() && mEndTarget != null && mEndTarget.isLauncher;
    }

    /**
     * @return whether the recents animation is started but not yet ended
     */
    public boolean isRecentsAnimationRunning() {
        return mStateCallback.hasStates(STATE_RECENTS_ANIMATION_STARTED)
                && !mStateCallback.hasStates(STATE_RECENTS_ANIMATION_ENDED);
    }

    @Override
    public void onRecentsAnimationStart(RecentsAnimationController controller,
            RecentsAnimationTargets targets, TransitionInfo info) {
        mStateCallback.setState(STATE_RECENTS_ANIMATION_STARTED);
    }

    @Override
    public void onRecentsAnimationCanceled(HashMap<Integer, ThumbnailData> thumbnailDatas) {
        mRecentsAnimationCanceledSnapshots = thumbnailDatas;
        mStateCallback.setState(STATE_RECENTS_ANIMATION_CANCELED);
        mStateCallback.setState(STATE_RECENTS_ANIMATION_ENDED);
        if (mRecentsAnimationCanceledSnapshots != null) {
            mRecentsAnimationCanceledSnapshots = null;
        }
    }

    @Override
    public void onRecentsAnimationFinished(RecentsAnimationController controller) {
        mStateCallback.setState(STATE_RECENTS_ANIMATION_FINISHED);
        mStateCallback.setState(STATE_RECENTS_ANIMATION_ENDED);
    }

    /**
     * Set whether it's in long press nav handle (LPNH)'s extended touch slop region, e.g., second
     * stage region in order to continue respect LPNH and ignore other touch slop logic.
     * This will only be set to true when flag ENABLE_LPNH_TWO_STAGES is turned on.
     */
    public void setIsInExtendedSlopRegion(boolean isInExtendedSlopRegion) {
        if (DeviceConfigWrapper.get().getEnableLpnhTwoStages()) {
            mIsInExtendedSlopRegion = isInExtendedSlopRegion;
        }
    }

    /**
     * Returns whether it's in LPNH's extended touch slop region. This is only valid when flag
     * ENABLE_LPNH_TWO_STAGES is turned on.
     */
    public boolean isInExtendedSlopRegion() {
        return mIsInExtendedSlopRegion;
    }

    /**
     * Returns and clears the canceled animation thumbnail data. This call only returns a value
     * while STATE_RECENTS_ANIMATION_CANCELED state is being set, and the caller is responsible for
     * calling {@link RecentsAnimationController#cleanupScreenshot()}.
     */
    @Nullable
    HashMap<Integer, ThumbnailData> consumeRecentsAnimationCanceledSnapshot() {
        if (mRecentsAnimationCanceledSnapshots != null) {
            HashMap<Integer, ThumbnailData> data =
                    new HashMap<>(mRecentsAnimationCanceledSnapshots);
            mRecentsAnimationCanceledSnapshots = null;
            return data;
        }
        return null;
    }

    /** Returns if the target was part of the last started tasks */
    public boolean isTargetLastStarted(RemoteAnimationTarget targetCompat) {
        if (mLastStartedTasks == null) {
            return false;
        }
        if (mLastStartedTasks instanceof DesktopTask
                && isDesktopWallpaperTask(targetCompat.taskInfo)) {
            return true;
        }
        return mLastStartedTasks.containsTask(targetCompat.taskId);
    }

    long getSwipeUpStartTimeNs() {
        return mSwipeUpStartTimeNs;
    }

    public void dump(String prefix, PrintWriter pw) {
        pw.println(prefix + "GestureState:");
        pw.println(prefix + "\tdisplayID=" + mDisplayId);
        pw.println(prefix + "\tgestureID=" + mGestureId);
        pw.println(prefix + "\trunningTask=" + mRunningTask);
        pw.println(prefix + "\tendTarget=" + mEndTarget);
        pw.println(prefix + "\tlastAppearedTaskTargetId="
                + Arrays.toString(mLastAppearedTaskTargets));
        pw.println(prefix + "\tlastStartedTasks=" + mLastStartedTasks);
        pw.println(prefix + "\tisRecentsAnimationRunning=" + isRecentsAnimationRunning());
    }
}
