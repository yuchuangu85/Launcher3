/*
 * Copyright (C) 2018 The Android Open Source Project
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

package com.android.launcher3.tapl;

import static android.view.KeyEvent.KEYCODE_ESCAPE;

import static com.android.launcher3.tapl.ImplicitCheck.OVERVIEW;
import static com.android.launcher3.tapl.LauncherInstrumentation.DEFAULT_POLL_INTERVAL;
import static com.android.launcher3.tapl.LauncherInstrumentation.LAUNCH_TASKS_FROM_RECENTS;
import static com.android.launcher3.tapl.LauncherInstrumentation.EVENT_ON_BACK_INVOKED;
import static com.android.launcher3.tapl.LauncherInstrumentation.TASKBAR_RES_ID;
import static com.android.launcher3.tapl.LauncherInstrumentation.WAIT_TIME_MS;
import static com.android.launcher3.tapl.LauncherInstrumentation.eventListToString;
import static com.android.launcher3.tapl.LauncherInstrumentation.is3PLauncher;
import static com.android.launcher3.tapl.LauncherInstrumentation.log;
import static com.android.launcher3.tapl.TestHelpers.getOverviewPackageName;
import static com.android.launcher3.testing.shared.TestProtocol.NORMAL_STATE_ORDINAL;
import static com.android.launcher3.testing.shared.TestProtocol.testLogD;

import static org.junit.Assert.assertEquals;

import android.graphics.Rect;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiObject2;

import com.android.launcher3.testing.shared.TestProtocol;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Common overview panel for both Launcher and fallback recents
 */
public class BaseOverview extends LauncherInstrumentation.VisibleContainer {
    private static final String TAG = "BaseOverview";
    private static final Pattern EVENT_ALT_ESC_UP = Pattern.compile(
            "Key event: KeyEvent.*?action=ACTION_UP.*?keyCode=KEYCODE_ESCAPE.*?metaState=0");
    private static final Pattern EVENT_ENTER_DOWN = Pattern.compile(
            "Key event: KeyEvent.*?action=ACTION_DOWN.*?keyCode=KEYCODE_ENTER");

    private static final int FLINGS_FOR_DISMISS_LIMIT = 40;


    BaseOverview(LauncherInstrumentation launcher) {
        this(launcher, /*launchedFromApp=*/false);
    }

    BaseOverview(LauncherInstrumentation launcher, boolean launchedFromApp) {
        super(launcher);
        verifyActiveContainer();
        if (mLauncher.isImplicitCheckEnabled(OVERVIEW)) {
            verifyActionsViewVisibility();
        }
    }

    @Override
    protected LauncherInstrumentation.ContainerType getContainerType() {
        return LauncherInstrumentation.ContainerType.FALLBACK_OVERVIEW;
    }

    protected static BySelector getTaskSelector() {
        return By.res(Pattern.compile(
                getOverviewPackageName()
                        + ":id/(task_view_single|task_view_grouped|task_view_desktop)"));
    }

    protected static BySelector getNonDesktopTaskSelector() {
        return By.res(Pattern.compile(
                getOverviewPackageName()
                        + ":id/(task_view_single|task_view_grouped)"));
    }

    /**
     * Flings forward (left) and waits the fling's end.
     */
    public void flingForward() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            flingForwardImpl();
        }
    }

    /**
     * Scrolls forward (left) by the width of one task.
     */
    public BaseOverview scrollForwardByOneTask() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "scrolling forward by one task in overview")) {
            final OverviewTask currentTask = getCurrentTask();
            final int taskWidth = currentTask.getUiObject().getVisibleBounds().width();
            final int pageSpacing = mLauncher.getLauncherProcessInfo().getOverviewPageSpacing();
            final int scrollDistance =
                    taskWidth + pageSpacing + mLauncher.getTouchSlop();

            final UiObject2 overview = verifyActiveContainer();
            mLauncher.scrollLeftByDistance(overview, scrollDistance);
        }
        return this;
    }

    /**
     * Scrolls to the first fullscreen task, skipping any desktop tasks if present.
     */
    @NonNull
    public OverviewTask scrollAndGetFirstFullscreenTask() {
        OverviewTask currentTask = getCurrentTask();
        while (currentTask.isDesktop()) {
            OverviewTask previousTask = currentTask;
            scrollForwardByOneTask();
            currentTask = getCurrentTask();
            mLauncher.assertTrue("Unable to find a non-desktop fullscreen task",
                    !currentTask.isDesktop() || !currentTask.equals(previousTask));
        }
        return currentTask;
    }

    private void flingForwardImpl() {
        try (LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("fling forward in overview")) {
            log("Overview.flingForward before fling");
            final UiObject2 overview = verifyActiveContainer();
            final int leftMargin =
                    mLauncher.getLauncherProcessInfo().getTargetInsets().left
                            + mLauncher.getEdgeSensitivityWidth();
            mLauncher.scroll(overview, Direction.LEFT, new Rect(leftMargin + 1, 0, 0, 0), 20,
                    false);
            if (!mLauncher.isImplicitCheckEnabled(OVERVIEW)) return;

            try (LauncherInstrumentation.Closable c2 =
                         mLauncher.getContextTracker().addContextLayer("flung forwards")) {
                verifyActiveContainer();
                verifyActionsViewVisibility();
            }
        }
    }

    /**
     * Flings backward (right) and waits the fling's end.
     */
    public void flingBackward() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            flingBackwardImpl();
        }
    }

    private void flingBackwardImpl() {
        try (LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("fling backward in overview")) {
            log("Overview.flingBackward before fling");
            final UiObject2 overview = verifyActiveContainer();
            final int rightMargin =
                    mLauncher.getLauncherProcessInfo().getTargetInsets().right
                            + mLauncher.getEdgeSensitivityWidth();
            mLauncher.scroll(
                    overview, Direction.RIGHT, new Rect(0, 0, rightMargin + 1, 0), 20, false);
            if (!mLauncher.isImplicitCheckEnabled(OVERVIEW)) return;

            try (LauncherInstrumentation.Closable c2 =
                         mLauncher.getContextTracker().addContextLayer("flung backwards")) {
                verifyActiveContainer();
                verifyActionsViewVisibility();
            }
        }
    }

    /**
     * Flings to the 1st (right-most) task in Overview.
     */
    public BaseOverview flingToFirstTask() {
        UiObject2 rightMostTask = getRightMostTaskOnScreen();
        while (rightMostTask != null && !isFirstTask(rightMostTask)) {
            flingBackwardImpl();
            rightMostTask = getRightMostTaskOnScreen();
        }
        mLauncher.assertNotNull("Unable to find the rightmost task", rightMostTask);
        return new BaseOverview(mLauncher);
    }

    private boolean isFirstTask(@NonNull UiObject2 task) {
        return mLauncher.getLauncherProcessInfo().getRealDisplaySize().x
                - task.getVisibleBounds().right
                > mLauncher.getLauncherProcessInfo().getOverviewPageSpacing();
    }

    /**
     * Dismissed all tasks by scrolling to Clear-all button and pressing it.
     * <p>
     * NOTE: Fails if there are already no recent tasks. If a test needs to start with an empty task
     * list, check {@link #hasTasks} before calling this since the previous test may have already
     * cleared the task list.
     */
    public void dismissAllTasks() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "dismissing all tasks")) {
            final BySelector clearAllSelector = mLauncher.getOverviewObjectSelector("clear_all");
            flingForwardUntilClearAllVisibleImpl();

            final Runnable clickClearAll = () ->
                    mLauncher.waitForObjectInContainer(verifyActiveContainer(),
                            clearAllSelector).click();

            if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
                // In desktop-first mode clear-all does not go to a home
                mLauncher.executeAndWaitForEvent(clickClearAll,
                        event -> TestProtocol.DISMISS_ANIMATION_ENDS_MESSAGE
                                .equals(event.getClassName()),
                        () -> "'Clear All' didn't complete",
                        "clicking 'Clear All'");
            } else {
                // When the recents window is enabled, there is no RecentsActivity to send
                // LAUNCHER_ACTIVITY_STOPPED_MESSAGE in the 3P launcher case.
                if (is3PLauncher()
                        && !mLauncher.getLauncherProcessInfo()
                                .isRecentsSurfaceEnabled(is3PLauncher())) {
                    mLauncher.executeAndWaitForLauncherStop(
                            clickClearAll,
                            "clicking 'Clear All'");
                } else {
                    boolean[] isNormalState = new boolean[]{false};
                    boolean[] isDismissEnded = new boolean[]{false};
                    final List<Integer> actualEvents = new ArrayList<>();
                    mLauncher.executeAndWaitForEvent(
                            clickClearAll,
                            event -> {
                                if (!isNormalState[0] && mLauncher.isSwitchToStateEvent(event,
                                        NORMAL_STATE_ORDINAL, actualEvents)) {
                                    isNormalState[0] = true;
                                }
                                if (!isDismissEnded[0]
                                        && TestProtocol.DISMISS_ANIMATION_ENDS_MESSAGE.equals(
                                        event.getClassName())) {
                                    isDismissEnded[0] = true;
                                }

                                return isNormalState[0] && isDismissEnded[0];
                            },
                            () -> {
                                StringBuilder failureMessage = new StringBuilder();
                                if (!isNormalState[0]) {
                                    failureMessage.append(
                                            "Failed to receive event for state change to Normal. "
                                                    + "Actual events: ").append(
                                            eventListToString(actualEvents));
                                }
                                if (!isDismissEnded[0]) {
                                    failureMessage.append(
                                            "Failed to receive dismiss animation ends message.");
                                }
                                return failureMessage.toString();
                            },
                            "clicking 'Clear All'");
                }
                mLauncher.waitUntilLauncherObjectGone(clearAllSelector);
            }
        }
    }

    /**
     * Scrolls until Clear-all button is visible.
     */
    public void flingForwardUntilClearAllVisible() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            flingForwardUntilClearAllVisibleImpl();
        }
    }

    private void flingForwardUntilClearAllVisibleImpl() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "flinging forward to clear all")) {
            final BySelector clearAllSelector = mLauncher.getOverviewObjectSelector("clear_all");
            for (int i = 0; i < FLINGS_FOR_DISMISS_LIMIT && !verifyActiveContainer().hasObject(
                    clearAllSelector); ++i) {
                flingForwardImpl();
            }
        }
    }

    /**
     * Touch to the right of current task. This should dismiss overview and go back to Workspace.
     */
    public Workspace touchOutsideFirstTask() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "touching outside the focused task")) {

            if (getTaskCount() < 1) {
                throw new IllegalStateException(
                        "Need to have at least 1 tasks");
            }

            final UiObject2 currentTask = flingToFirstTask().getRightMostTaskOnScreen();

            // For desktop, the expected event is TASK_START_EVENT_DESKTOP instead of NULL, so
            // update the expected event. (http://shortn/_nuARBXxYyD)
            if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
                mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);
            }

            mLauncher.runToState(
                    () -> mLauncher.touchOutsideContainer(currentTask,
                            /* tapRight= */ true,
                            /* halfwayToEdge= */ false),
                    NORMAL_STATE_ORDINAL,
                    "touching outside of first task");

            return new Workspace(mLauncher);
        }
    }

    /**
     * Touch between two tasks
     */
    public void touchBetweenTasks() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "touching outside the focused task")) {
            if (getTaskCount() < 2) {
                throw new IllegalStateException(
                        "Need to have at least 2 tasks");
            }

            final UiObject2 currentTask = flingToFirstTask().getRightMostTaskOnScreen();

            mLauncher.touchOutsideContainer(currentTask,
                    /* tapRight= */ false,
                    /* halfwayToEdge= */ false);
        }
    }

    /**
     * Touch either on the right or the left corner of the screen, 1 pixel from the bottom and
     * from the sides.
     */
    public void touchTaskbarBottomCorner(boolean tapRight) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            Taskbar taskbar = new OverviewTaskbar(this);
            if (mLauncher.getLauncherProcessInfo().isTransientTaskbar()) {
                mLauncher.runToState(
                        () -> taskbar.touchBottomCorner(tapRight),
                        NORMAL_STATE_ORDINAL,
                        "touching taskbar");
                // Tapping outside Transient Taskbar returns to Workspace, wait for that state.
                new Workspace(mLauncher);
            } else {
                taskbar.touchBottomCorner(tapRight);
                if (!mLauncher.isImplicitCheckEnabled(OVERVIEW)) return;

                // Should stay in Overview.
                verifyActiveContainer();
                verifyActionsViewVisibility();
            }
        }
    }

    /**
     * Scrolls the current task via flinging forward until it is off screen.
     *
     * If only one task is present, it is only partially scrolled off screen and will still be
     * the current task.
     */
    public void scrollCurrentTaskOffScreen() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "scroll current task off screen in overview")) {
            verifyActiveContainer();

            OverviewTask task = getCurrentTask();
            mLauncher.assertNotNull("current task is null", task);
            mLauncher.scrollLeftByDistance(verifyActiveContainer(),
                    mLauncher.getLauncherProcessInfo().getRealDisplaySize().x
                            - task.getUiObject().getVisibleBounds().left
                            + mLauncher.getLauncherProcessInfo().getOverviewPageSpacing());

            if (!mLauncher.isImplicitCheckEnabled(OVERVIEW)) return;

            try (LauncherInstrumentation.Closable c2 =
                         mLauncher.getContextTracker()
                                 .addContextLayer("scrolled task off screen")) {
                verifyActiveContainer();
                verifyActionsViewVisibility();

                if (getTaskCount() > 1) {
                    if (mLauncher.getLauncherProcessInfo().isLargeScreen()) {
                        mLauncher.assertTrue("current task is not grid height",
                                getCurrentTask().getVisibleHeight() == mLauncher
                                        .getLauncherProcessInfo()
                                        .getOverviewGridTaskSize().height());
                    }
                    mLauncher.assertTrue("Current task not scrolled off screen",
                            !getCurrentTask().equals(task));
                }
            }
        }
    }

    /**
     * Gets the current task in the carousel, or fails if the carousel is empty.
     *
     * @return the task in the middle of the visible tasks list.
     */
    @NonNull
    public OverviewTask getCurrentTask() {
        UiObject2 currentTask = getCurrentTaskUnchecked();
        mLauncher.assertNotNull("Unable to find a task", currentTask);
        return new OverviewTask(mLauncher, currentTask, this);
    }

    @Nullable
    private UiObject2 getCurrentTaskUnchecked() {
        final List<UiObject2> taskViews = getTasks();
        if (taskViews.isEmpty()) {
            return null;
        }

        // The widest, and most top-right task should be the current task
        return Collections.max(taskViews,
                Comparator.comparingInt((UiObject2 t) -> t.getVisibleBounds().width())
                        .thenComparing(getTaskPositionComparator()));
    }

    /**
     * Gets the top-right most task on screen.
     */
    @Nullable
    private UiObject2 getRightMostTaskOnScreen() {
        final List<UiObject2> taskViews = getTasks();
        if (taskViews.isEmpty()) {
            return null;
        }

        // The most top-right task.
        return Collections.max(taskViews, getTaskPositionComparator());
    }

    private Comparator<UiObject2> getTaskPositionComparator() {
        return Comparator.comparingInt((UiObject2 t) -> t.getVisibleCenter().x)
                .thenComparing(Comparator.comparing(
                        (UiObject2 t) -> t.getVisibleCenter().y).reversed());
    }

    /**
     * Returns an overview task that contains the specified task.
     *
     * @param name the name of the app that the task represents
     */
    public OverviewTask getVisibleTaskByName(String name) {
        return getVisibleTasksByNames(Collections.singleton(name));
    }

    /**
     * @return true if a task with the specified name is visible in Overview
     */
    public boolean isTaskVisibleByName(String name) {
        // TODO(b/239452415): Use equals instead of descContains
        return mLauncher.getDevice()
                .findObject(getTaskSelector().hasDescendant(By.descContains(name))) != null;
    }

    /**
     * @return true if there are no tasks present or just an empty desk
     */
    public boolean isEmpty() {
        if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
            assertEquals(1, getTaskCount());
            OverviewTask task = getCurrentTask();
            return task.isDesktop() && !task.hasDesktopTasks();
        } else {
            return isEmptyRecentsVisible();
        }
    }

    /**
     * Returns an overview task that contains the specified tasks. Asserts the task exists.
     *
     * @param names the name of the app that the task represents
     */
    @NonNull
    public OverviewTask getVisibleTasksByNames(Collection<String> names) {
        BySelector combinedSelector = getTaskSelector();

        for (String name : names) {
            // TODO(b/239452415): Use equals instead of descContains
            combinedSelector = combinedSelector.hasDescendant(By.descContains(name));
        }

        UiObject2 task = mLauncher.getDevice().findObject(combinedSelector);
        mLauncher.assertNotNull("Unable to find a task with test activities " + names
                + " from the task list", task);
        return new OverviewTask(mLauncher, task, this);
    }

    /**
     * Returns an overview task that contains the specified test activity in its thumbnails.
     *
     * @param activityIndex index of TestActivity to match against
     */
    @NonNull
    public OverviewTask getTestActivityTask(int activityIndex) {
        return getTestActivityTask(Collections.singleton(activityIndex));
    }

    /**
     * Returns an overview task that contains all the specified test activities in its thumbnails.
     *
     * @param activityNumbers collection of indices of TestActivity to match against
     */
    @NonNull
    public OverviewTask getTestActivityTask(Collection<Integer> activityNumbers) {
        return getVisibleTasksByNames(
                activityNumbers.stream().map(activityNumber ->
                        "TestActivity" + activityNumber).toList());
    }

    /**
     * Returns a list of all tasks fully visible in the large screen grid overview.
     */
    @NonNull
    public List<OverviewTask> getCurrentTasksForLargeScreen() {
        final List<UiObject2> taskViews = getTasks();
        mLauncher.assertNotEquals("Unable to find a task", 0, taskViews.size());

        final int gridTaskWidth =
                mLauncher.getLauncherProcessInfo().getOverviewGridTaskSize().width();

        return taskViews.stream().filter(t -> t.getVisibleBounds().width() == gridTaskWidth).map(
                t -> new OverviewTask(mLauncher, t, this)).collect(Collectors.toList());
    }

    @NonNull
    private List<UiObject2> getTasks() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get overview tasks")) {
            verifyActiveContainer();
            return mLauncher.getDevice().findObjects(getTaskSelector());
        }
    }

    @NonNull
    private List<UiObject2> getNonDesktopTasks() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get overview non-desktop tasks")) {
            verifyActiveContainer();
            return mLauncher.getDevice().findObjects(getNonDesktopTaskSelector());
        }
    }

    /**
     * Returns the visual task count currently visible in Overview.
     */
    public int getTaskCount() {
        return getTasks().size();
    }

    /**
     * Returns the number of tasks currently visible in the top row.
     */
    public int getTopRowTaskCount() {
        return getTaskCountOnRow(/* isTopRow= */ true);
    }

    /**
     * Returns the number of tasks currently visible in the bottom row.
     */
    public int getBottomRowTaskCount() {
        return getTaskCountOnRow(/* isTopRow= */ false);
    }

    private int getTaskCountOnRow(boolean isTopRow) {
        List<UiObject2> gridTasks = getNonDesktopTasks();
        if (gridTasks.isEmpty()) {
            return 0;
        }
        int targetY = isTopRow
                ? gridTasks.stream().mapToInt(t -> t.getVisibleCenter().y).min().getAsInt()
                : gridTasks.stream().mapToInt(t -> t.getVisibleCenter().y).max().getAsInt();
        return (int) gridTasks.stream()
                .filter(t -> t.getVisibleCenter().y == targetY).count();
    }

    /**
     * Returns whether Overview has tasks.
     */
    public boolean hasTasks() {
        return getTasks().size() > 0;
    }

    /**
     * Gets Overview Actions.
     *
     * @return The Overview Actions
     */
    @NonNull
    public OverviewActions getOverviewActions() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get overview actions")) {
            verifyActiveContainer();
            UiObject2 overviewActions = mLauncher.waitForOverviewObject("action_buttons");
            return new OverviewActions(overviewActions, mLauncher);
        }
    }

    /**
     * Returns if clear all button is visible.
     */
    public boolean isClearAllVisible() {
        return mLauncher.hasSystemLauncherObject("clear_all");
    }

    /**
     * Returns if empty recents is visible.
     */
    public boolean isEmptyRecentsVisible() {
        return mLauncher.hasSystemLauncherObject("empty_recents_message_view");
    }

    /**
     * Clicks the 'Add desktop' button to create a new empty desk.
     */
    public BaseOverview createDesk() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "click add desktop button")) {
            final BaseOverview overview = flingToFirstTask();
            try (LauncherInstrumentation.Closable c1 =
                         mLauncher.getContextTracker().addContextLayer(
                    "scrolled to add desktop button")) {
                int desktopTasksCount = overview.getDesktopTasksCount();
                mLauncher.waitForOverviewObject("add_desktop_button").click();
                mLauncher.assertTrue("Failed to verify the num of desks, expected num is: "
                        + (desktopTasksCount + 1) + ", but get: " + overview.getDesktopTasksCount(),
                        mLauncher.waitAndGet(() ->
                                        overview.getDesktopTasksCount() == desktopTasksCount + 1,
                                WAIT_TIME_MS, DEFAULT_POLL_INTERVAL));
                return new BaseOverview(mLauncher);
            }
        }
    }

    /**
     * Returns the number of desktops in Overview.
     */
    public int getDesktopTasksCount() {
        return (int) getTasks().stream()
                .filter(task -> OverviewTask.getType(task) == OverviewTask.TaskViewType.DESKTOP)
                .count();
    }

    /**
     * Returns the taskbar if it's a large screen, or {@code null} otherwise.
     */
    @Nullable
    public Taskbar getTaskbar() {
        if (!mLauncher.getLauncherProcessInfo().isLargeScreen()) {
            return null;
        }
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get the taskbar")) {
            mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID);

            return new OverviewTaskbar(this);
        }
    }

    /**
     * Returns the bubble bar.
     * The bubble bar must already be visible when calling this method.
     */
    public BubbleBar getBubbleBar() {
        return mLauncher.getBubbleBar();
    }

    protected boolean isActionsViewVisible() {
        if (!hasTasks() || isClearAllVisible()) {
            testLogD(TAG, "Not expecting an actions bar: no tasks/'Clear all' is visible");
            return false;
        }
        boolean isLargeScreen = mLauncher.getLauncherProcessInfo().isLargeScreen();
        if (isLargeScreen) {
            testLogD(TAG, "Not expecting an actions bar: device has a grid-only Overview");
            return false;
        }
        OverviewTask task = getCurrentTask();
        if (task.isGrouped()) {
            testLogD(TAG, "Not expecting an actions bar: device is phone and task is split");
            // Overview actions aren't visible for split screen tasks, except for save app pair
            // button on large screens.
            return false;
        }
        if (task.isDesktop()) {
            testLogD(TAG, "Not expecting an actions bar: device is phone and task is desktop");
            // Overview actions aren't visible for desktop tasks.
            return false;
        }
        testLogD(TAG, "Expecting an actions bar");
        return true;
    }

    /**
     * Represents the possible states to transition to from Overview.
     */
    public enum ToState {
        HOME,
        APP,
        DESK
    }

    /**
     * Presses the esc key to dismiss Overview.
     */
    public Workspace dismissByEscKey(ToState toState) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            if (toState == ToState.DESK) {
                mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);
            }
            mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, EVENT_ALT_ESC_UP);
            mLauncher.executeAndWaitForOverviewExit(
                    () -> mLauncher.getDevice().pressKeyCode(KEYCODE_ESCAPE),
                    "pressing esc key",
                    toState);
            try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                    "pressed esc key")) {
                return mLauncher.getWorkspace();
            }
        }
    }

    /**
     * Presses back to dismiss Overview and go back to Workspace.
     */
    public Workspace pressBackToWorkspace() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "pressing back to workspace")) {
            if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
                mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);
            }
            mLauncher.executeAndWaitForOverviewExit(
                    () -> mLauncher.pressBackImpl(),
                    "pressing back",
                    ToState.HOME);
            return new Workspace(mLauncher);
        }
    }

    /**
     * Presses back to dismiss Overview and go back to the launched app.
     */
    public LaunchedAppState pressBackToLaunchedApp() {
        // Check EVENT_ON_BACK_INVOKED post events because the signal is expected after launch
        return getCurrentTask().launch(
                () -> mLauncher.pressBackImpl(/* expectBackEvent= */ false), "pressing back",
                /* additionalPreEvents= */ List.of(),
                /* additionalPostEvents= */ List.of(EVENT_ON_BACK_INVOKED));
    }

    private void verifyActionsViewVisibility() {
        // If no running tasks, no need to verify actions view visibility.
        if (getTasks().isEmpty()) {
            return;
        }

        boolean isActionsViewVisible = isActionsViewVisible();
        try (LauncherInstrumentation.Closable ignored =
                     mLauncher.getContextTracker().addContextLayer(
                "assert overview actions view visibility=" + isActionsViewVisible)) {
            if (isActionsViewVisible) {
                mLauncher.waitForOverviewObject("action_buttons");
            } else {
                mLauncher.waitUntilOverviewObjectGone("action_buttons");
            }
        }
    }


    /**
     * Verifies that the 'Add desktop' button is visible if it is expected.
     */
    public void verifyAddDesktopButtonVisibility(boolean isVisible) {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "assert add desktop button visibility="
                        + isVisible
        )) {
            if (isVisible) {
                mLauncher.waitForOverviewObject("add_desktop_button");
            } else {
                mLauncher.waitUntilOverviewObjectGone("add_desktop_button");
            }
        }
    }

    /**
     * Returns Overview focused task if it exists.
     *
     * @throws IllegalStateException if not run on a large screen device.
     */
    OverviewTask getFocusedTaskForLargeScreen() {
        if (!mLauncher.getLauncherProcessInfo().isLargeScreen()) {
            throw new IllegalStateException("Must be run on a large screen device.");
        }
        final List<UiObject2> taskViews = getTasks();
        if (taskViews.isEmpty()) {
            return null;
        }
        Rect focusTaskSize = mLauncher.getLauncherProcessInfo().getOverviewTaskSize();
        int focusedTaskHeight = focusTaskSize.height();
        for (UiObject2 task : taskViews) {
            OverviewTask overviewTask = new OverviewTask(mLauncher, task, this);
            // Desktop tasks can't be focused tasks, but are the same size.
            if (overviewTask.isDesktop()) {
                continue;
            }
            if (overviewTask.getVisibleHeight() == focusedTaskHeight) {
                return overviewTask;
            }
        }
        return null;
    }

    /**
     * Invalidates the live tile task, indicating that the live tile is no longer active.
     */
    public BaseOverview stopLiveTile() {
        mLauncher.getLauncherProcessInfo().finishRecentsAnimation();
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "stopping live tile")) {
            return new BaseOverview(mLauncher, /*launchedFromApp=*/ false);
        }
    }

    /**
     * Waits for the taskbar to be visible, or fails.
     */
    public void assertTaskbarVisible() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "waiting for taskbar to be visible")) {
            mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID);
        }
    }
}
