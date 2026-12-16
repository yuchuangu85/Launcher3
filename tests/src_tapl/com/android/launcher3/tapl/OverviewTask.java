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

import static com.android.launcher3.tapl.BaseOverview.ToState;
import static com.android.launcher3.tapl.ImplicitCheck.OVERVIEW;
import static com.android.launcher3.tapl.LauncherInstrumentation.LAUNCH_TASKS_FROM_RECENTS;
import static com.android.launcher3.tapl.OverviewTask.OverviewTaskContainer.DEFAULT;
import static com.android.launcher3.tapl.OverviewTask.OverviewTaskContainer.DESKTOP;
import static com.android.launcher3.tapl.OverviewTask.OverviewTaskContainer.SPLIT_BOTTOM_OR_RIGHT;
import static com.android.launcher3.tapl.OverviewTask.OverviewTaskContainer.SPLIT_TOP_OR_LEFT;
import static com.android.launcher3.tapl.TestHelpers.getOverviewPackageName;
import static com.android.launcher3.testing.shared.TestProtocol.NORMAL_STATE_ORDINAL;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import android.view.KeyEvent;
import android.view.MotionEvent;

import androidx.annotation.NonNull;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiObject2;

import com.android.launcher3.testing.shared.TestProtocol;

import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A recent task in the overview panel carousel.
 */
public final class OverviewTask {
    private static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    private static final String DESKTOP_TASK_THUMBNAIL_VIEW_HEADER = "task_header_view";
    private static final String DESKTOP_TASK_THUMBNAIL_VIEW_HEADER_CLOSE_BUTTON =
            "header_close_button";
    private static final Pattern EVENT_ENTER_UP = Pattern.compile(
            "Key event: KeyEvent.*?action=ACTION_UP.*?keyCode=KEYCODE_ENTER");
    static final Pattern SPLIT_SELECT_EVENT = Pattern.compile("enterSplitSelect");
    static final Pattern SPLIT_START_EVENT = Pattern.compile("launchSplitTasks");
    private final LauncherInstrumentation mLauncher;
    @NonNull
    private final UiObject2 mTask;
    private final TaskViewType mType;
    private final BaseOverview mOverview;

    OverviewTask(LauncherInstrumentation launcher, @NonNull UiObject2 task, BaseOverview overview) {
        mLauncher = launcher;
        mLauncher.assertNotNull("task must not be null", task);
        mTask = task;
        mOverview = overview;
        mType = getType(task);
        verifyActiveContainer();
    }

    private void verifyActiveContainer() {
        mOverview.verifyActiveContainer();
    }

    /**
     * Returns the height of the visible task, or the combined height of two tasks in split with a
     * divider between.
     */
    int getVisibleHeight() {
        if (isGrouped()) {
            return getCombinedSplitTaskHeight();
        }

        return getTaskSnapshot(isDesktop() ? DESKTOP : DEFAULT).getVisibleBounds().height();
    }

    /**
     * Calculates the visible height for split tasks, containing 2 snapshot tiles and a divider.
     */
    private int getCombinedSplitTaskHeight() {
        UiObject2 taskSnapshot1 = getTaskSnapshot(SPLIT_TOP_OR_LEFT);
        UiObject2 taskSnapshot2 = getTaskSnapshot(SPLIT_BOTTOM_OR_RIGHT);

        // If the split task is partly off screen, taskSnapshot1 can be invisible.
        if (taskSnapshot1 == null) {
            return taskSnapshot2.getVisibleBounds().height();
        }

        int top = Math.min(
                taskSnapshot1.getVisibleBounds().top, taskSnapshot2.getVisibleBounds().top);
        int bottom = Math.max(
                taskSnapshot1.getVisibleBounds().bottom, taskSnapshot2.getVisibleBounds().bottom);

        return bottom - top;
    }

    public int getTaskCenterX() {
        return mTask.getVisibleCenter().x;
    }

    public int getTaskCenterY() {
        return mTask.getVisibleCenter().y;
    }

    float getExactCenterX() {
        return mTask.getVisibleBounds().exactCenterX();
    }

    UiObject2 getUiObject() {
        return mTask;
    }

    /**
     * Returns whether the underlying task view is focused.
     */
    public boolean isFocused() {
        return mTask.isFocused();
    }

    /**
     * Presses the enter key to launch this task.
     */
    public LaunchedAppState launchByEnterKey() {
        mLauncher.assertTrue("Cannot launch non-focused task with enter", isFocused());
        return launch(
                () -> mLauncher.assertTrue(
                        "Failed to press enter",
                        mLauncher.getDevice().pressKeyCode(KeyEvent.KEYCODE_ENTER)),
                "pressing enter",
                /* additionalPreEvents= */ List.of(EVENT_ENTER_UP),
                /* additionalPostEvents= */ List.of());
    }

    /**
     * Returns the task snapshot (thumbnail) for the given `OverviewTaskContainer`.
     */
    private UiObject2 getTaskSnapshot(OverviewTaskContainer overviewTaskContainer) {
        UiObject2 taskContentView = mTask.findObject(
                mLauncher.getOverviewObjectSelector(overviewTaskContainer.taskContentViewRes));
        BySelector snapshotSelector = mLauncher.getOverviewObjectSelector("snapshot");
        return mTask.findObject(snapshotSelector);
    }

    /**
     * Dismisses the task by swiping up.
     */
    public void dismiss() {
        dismiss(this::dismissBySwipingUp);
    }

    /**
     * Dismisses the task using the provided dismisser.
     * @param dismisser The runnable that executes the dismiss action.
     */
    public void dismiss(Runnable dismisser) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "dismiss an overview task")) {
            verifyActiveContainer();
            int taskCountBeforeDismiss = mOverview.getTaskCount();
            mLauncher.assertNotEquals("Unable to find a task", 0, taskCountBeforeDismiss);
            if (taskCountBeforeDismiss == 1) {
                mLauncher.runToState(dismisser, NORMAL_STATE_ORDINAL, "dismissing last task");
                new Workspace(mLauncher);
                return;
            }

            boolean taskWasFocused = mLauncher.getLauncherProcessInfo().isLargeScreen()
                    && !isDesktop()
                    && getVisibleHeight()
                        == mLauncher.getLauncherProcessInfo().getOverviewTaskSize().height();
            List<Integer> originalTasksCenterX =
                    getCurrentTasksCenterXList().stream().sorted().toList();
            boolean isClearAllVisibleBeforeDismiss = mOverview.isClearAllVisible();

            mLauncher.executeAndWaitForLauncherEvent(
                    dismisser,
                    event -> TestProtocol.DISMISS_ANIMATION_ENDS_MESSAGE.equals(
                            event.getClassName()),
                    () -> "Didn't receive a dismiss animation ends message",
                    "dismissing task");

            if (!mLauncher.isImplicitCheckEnabled(OVERVIEW)) return;

            long numNonDesktopTasks = mOverview.getCurrentTasksForLargeScreen()
                    .stream().filter(t -> !t.isDesktop()).count();

            try (LauncherInstrumentation.Closable c2 =
                         mLauncher.getContextTracker().addContextLayer("dismissed")) {
                if (taskWasFocused && numNonDesktopTasks > 0) {
                    mLauncher.assertNotNull("No task became focused",
                            mOverview.getFocusedTaskForLargeScreen());
                }
                if (!isClearAllVisibleBeforeDismiss) {
                    List<Integer> currentTasksCenterX =
                            getCurrentTasksCenterXList().stream().sorted().toList();
                    if (originalTasksCenterX.size() == currentTasksCenterX.size()) {
                        // Check for the same number of visible tasks before and after to
                        // avoid asserting on cases of shifting all tasks to close the distance
                        // between clear all and tasks at the end of the grid.
                        mLauncher.assertTrue("Task centers not aligned",
                                originalTasksCenterX.equals(currentTasksCenterX));
                    }
                }
            }
        }
    }

    /**
     * Dismisses the task by tapping on the "Clear" option in the task menu.
     */
    public void dismissViaMenu() {
        dismiss(() -> tapMenu().tapClearMenuItem());
    }

    private void dismissBySwipingUp() {
        verifyActiveContainer();
        // Dismiss the task via flinging it up.
        final Rect taskBounds = mLauncher.getVisibleBounds(mTask);
        final int centerX = taskBounds.centerX();
        final int centerY = taskBounds.centerY();
        // Magnetic detach interpolates during the attached region with y = 0.3x. We must account
        // for this in the dismiss length to ensure the task is dragged far enough to dismiss.
        int magneticDetachLength = mLauncher.getLauncherProcessInfo().getMagneticDetachThreshold();
        int lengthTaskWillTravel =
                (int) ((magneticDetachLength * 0.3f) + (centerY - magneticDetachLength));
        int minimumDismissLength = taskBounds.bottom / 2;
        int extraDismissLength = Math.max(minimumDismissLength - lengthTaskWillTravel, 0);
        // Bound touch to a max of the bottom of the task, account for extra required dismiss length
        final int startY = Math.min(centerY + extraDismissLength, taskBounds.bottom);
        mLauncher.linearGesture(centerX, startY, centerX, 0, 10, false,
                LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
    }

    private List<Integer> getCurrentTasksCenterXList() {
        return mLauncher.getLauncherProcessInfo().isLargeScreen()
                ? mOverview.getCurrentTasksForLargeScreen().stream()
                .map(OverviewTask::getTaskCenterX)
                .collect(Collectors.toList())
                : List.of(mOverview.getCurrentTask().getTaskCenterX());
    }

    /**
     * Starts dismissing the task by swiping up, then cancels, and task springs back to start.
     */
    public void dismissCancel() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "start dismissing an overview task then cancel")) {
            verifyActiveContainer();
            int taskCountBeforeDismiss = mOverview.getTaskCount();
            mLauncher.assertNotEquals("Unable to find a task", 0, taskCountBeforeDismiss);

            final Rect taskBounds = mLauncher.getVisibleBounds(mTask);
            final int centerX = taskBounds.centerX();
            final int centerY = taskBounds.centerY();
            final int endCenterY = centerY - (taskBounds.height() / 4);
            mLauncher.executeAndWaitForLauncherEvent(
                    // Set slowDown to true so we do not fling the task at the end of the drag, as
                    // we want it to cancel and return back to the origin.
                    () -> mLauncher.linearGesture(centerX, centerY, centerX, endCenterY,
                            /* steps= */ 10, /* slowDown= */ true,
                            LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER),
                    event -> TestProtocol.DISMISS_ANIMATION_ENDS_MESSAGE.equals(
                            event.getClassName()),
                    () -> "Canceling swipe to dismiss did not end with task at origin.",
                    "cancel swiping to dismiss");

        }
    }

    /**
     * Clicks the task.
     */
    public LaunchedAppState open() {
        return launch(() -> mTask.click(), "clicking an overview task",
                /* additionalPreEvents= */ List.of(),
                /* additionalPostEvents= */ List.of());
    }

    /**
     * Launches the task by performing the given action and verifying the transition.
     */
    LaunchedAppState launch(
            Runnable action, String actionName,
            List<Pattern> additionalPreEvents, List<Pattern> additionalPostEvents) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            verifyActiveContainer();
            final boolean isDesktopTask = mType == TaskViewType.DESKTOP;
            final boolean hasDesktopTasks = hasDesktopTasks();
            for (Pattern preEvent : additionalPreEvents) {
                mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, preEvent);
            }
            mLauncher.executeAndWaitForOverviewExit(
                    action, actionName,
                    isDesktopTask ? ToState.DESK : ToState.APP);

            try {
                if (mOverview.getContainerType()
                        == LauncherInstrumentation.ContainerType.SPLIT_SCREEN_SELECT) {
                    mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, SPLIT_START_EVENT);

                    try (LauncherInstrumentation.Closable c =
                                 mLauncher.getContextTracker().addContextLayer(
                                         "launched splitscreen")) {

                        BySelector divider = By.res(SYSTEMUI_PACKAGE, "docked_divider_handle");
                        mLauncher.waitForSystemUiObject(divider);
                        return new LaunchedAppState(mLauncher);
                    }
                } else {
                    mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);

                    if (isDesktopTask) {
                        try (LauncherInstrumentation.Closable ignored =
                                     mLauncher.getContextTracker().addContextLayer(
                                             "launched desktop")) {
                            if (hasDesktopTasks) {
                                mLauncher.waitForSystemUiObject("desktop_mode_caption");
                            } else {
                                // For an empty desk, wait for the persistent taskbar to appear.
                                mLauncher.assertTrue("Timed out waiting for persistent taskbar",
                                        mLauncher.waitAndGet(
                                            () -> !mLauncher
                                                    .getLauncherProcessInfo().isTransientTaskbar(),
                                            LauncherInstrumentation.WAIT_TIME_MS,
                                            LauncherInstrumentation.DEFAULT_POLL_INTERVAL));
                            }
                        }
                    }
                    return new LaunchedAppState(mLauncher, isDesktopTask);
                }
            } finally {
                for (Pattern postEvent : additionalPostEvents) {
                    mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, postEvent);
                }
            }
        }
    }

    boolean hasDesktopTasks() {
        if (!isDesktop()) {
            return false;
        }
        // A desk has content if it contains any thumbnail headers.
        return !mTask.findObjects(By.res(getOverviewPackageName(),
                DESKTOP_TASK_THUMBNAIL_VIEW_HEADER)).isEmpty();
    }

    /** Taps the task menu. Returns the task menu object. */
    @NonNull
    public OverviewTaskMenu tapMenu() {
        return tapMenu(DEFAULT);
    }

    /** Taps the task menu of the split task. Returns the split task's menu object. */
    @NonNull
    public OverviewTaskMenu tapMenu(OverviewTaskContainer task) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("tap the task menu")) {
            mLauncher.waitForObjectInContainer(mTask, task.iconAppRes).click();

            try (LauncherInstrumentation.Closable c1 =
                         mLauncher.getContextTracker().addContextLayer("tapped the task menu")) {
                return new OverviewTaskMenu(mLauncher);
            }
        }
    }

    /** Returns the number of the thumbnail views in the desktop task view tile. */
    private int getDesktopThumbnailViewCount() {
        mLauncher.assertTrue("Current task is not desktop task", isDesktop());
        String thumbnailSelector = ":id/snapshot";
        return mLauncher.waitForObjectsInContainer(mTask,
                By.res(getOverviewPackageName() + thumbnailSelector)).size();
    }

    /**
     * Closes the Task of [activityName] from the desktop task view tile.
     * @param activityName activity name to be used to find the thumbnail.
     */
    public OverviewTask tapCloseDesktopThumbnailView(String activityName) {
        mLauncher.assertTrue("Current task is not desktop task", isDesktop());

        int thumbnailViewCount = getDesktopThumbnailViewCount();
        mLauncher.assertTrue("There should be at least one thumbnail view.",
                thumbnailViewCount > 0);

        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "wanted to tap the close button")) {
            UiObject2 thumbnailViewHeader = getDesktopThumbnailViewHeader(activityName);
            mLauncher.waitForObjectInContainer(
                    thumbnailViewHeader, DESKTOP_TASK_THUMBNAIL_VIEW_HEADER_CLOSE_BUTTON).click();
            if (thumbnailViewCount > 1) {
                // There still should be other thumbnail views in the desktop task view, check its
                // count.
                int newThumbnailViewCount = getDesktopThumbnailViewCount();
                mLauncher.assertEquals("Had " + thumbnailViewCount + " thumbnail views "
                                + "before, now have "
                                + newThumbnailViewCount + " thumbnail views after clicking close. ",
                        thumbnailViewCount - 1, newThumbnailViewCount);
            } else {
                mLauncher.waitUntilOverviewObjectGone(":id/snapshot");
            }
            return new OverviewTask(mLauncher, mTask, mOverview);
        }
    }

    /**
     * Taps on the Task of [activityName] from the desktop task view tile.
     * Returns the launched app state.
     * @param activityName activity name to be used to find the thumbnail.
     */
    public LaunchedAppState tapOnDesktopThumbnailView(String activityName) {
        mLauncher.assertTrue("Current task is not desktop task", isDesktop());

        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "wanted to tap on the thumbnail view")) {
            UiObject2 thumbnailView = getDesktopThumbnailView(activityName);
            mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);
            mLauncher.executeAndWaitForOverviewExit(
                    thumbnailView::click,
                    "clicking on a desktop thumbnail view",
                    ToState.DESK);
            return new LaunchedAppState(mLauncher, /* inDesktopMode= */ true);
        }
    }

    /**
     * Taps on the empty space of the DesktopTaskView which activates the desktop.
     */
    public LaunchedAppState tapOnEmptySpaceInDesktopTaskView() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "wanted to tap on the empty space in the desktop task view")) {
            mLauncher.assertTrue("This task must be a desktop task.", isDesktop());

            final Rect taskViewBounds = mTask.getVisibleBounds();
            // Start with a point in the bottom-right, just inside the container bounds. It should
            // not collide with any UI elements.
            final Point tapPoint = new Point(taskViewBounds.right - 1, taskViewBounds.bottom - 1);
            mLauncher.expectEvent(TestProtocol.SEQUENCE_MAIN, LAUNCH_TASKS_FROM_RECENTS);
            mLauncher.executeAndWaitForOverviewExit(
                    () -> {
                        final long downTime = SystemClock.uptimeMillis();
                        mLauncher.sendPointer(
                                downTime,
                                downTime,
                                MotionEvent.ACTION_DOWN,
                                tapPoint,
                                LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
                        mLauncher.sendPointer(
                                downTime,
                                downTime,
                                MotionEvent.ACTION_UP,
                                tapPoint,
                                LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
                    },
                    "tapping on the empty space in the desktop task view",
                    ToState.DESK);
            return new LaunchedAppState(mLauncher, /* inDesktopMode= */ true);
        }
    }

    /**
     * Returns the thumbnail view for [activityName]. Fails the test if not found or if the
     * current task is not a desktop task.
     */
    @NonNull
    private UiObject2 getDesktopThumbnailView(String activityName) {
        mLauncher.assertTrue("Current task is not a desktop task.", isDesktop());

        String thumbnailSelector = ":id/snapshot";
        UiObject2 activityThumbnail = mLauncher.waitForObjectBySelector(
                By.res(getOverviewPackageName() + thumbnailSelector)
                        .descContains(activityName));
        return activityThumbnail;
    }

    /**
     * Returns the thumbnail view header for [activityName]. Fails the test if not found or if the
     * current task is not a desktop task.
     */
    @NonNull
    private UiObject2 getDesktopThumbnailViewHeader(String activityName) {
        mLauncher.assertTrue("Current task is not a desktop task.", isDesktop());

        // 1. Find the specific thumbnail view for the activity within the DesktopTaskView.
        // This call will fail the test if the thumbnail is not found.
        UiObject2 activityThumbnail = getDesktopThumbnailView(activityName);

        // 2. Find its header. Note the TaskThumbnailView and its header TaskHeaderView are sibling
        // views. Find the header via their parent view.
        UiObject2 activityThumbnailHeader = mLauncher.waitForObjectInContainer(
                activityThumbnail.getParent(), DESKTOP_TASK_THUMBNAIL_VIEW_HEADER);
        return activityThumbnailHeader;
    }

    /**
     * Returns whether the given String is contained in this Task's contentDescription. Also returns
     * true if both Strings are null.
     */
    public boolean containsContentDescription(String expected,
            OverviewTaskContainer overviewTaskContainer) {
        UiObject2 taskSnapshot = getTaskSnapshot(overviewTaskContainer);
        String actual = taskSnapshot != null ? taskSnapshot.getContentDescription() : null;
        if (actual == null && expected == null) {
            return true;
        }
        if (actual == null || expected == null) {
            return false;
        }
        return actual.contains(expected);
    }

    /**
     * Returns whether the given String is contained in this Task's contentDescription. Also returns
     * true if both Strings are null
     */
    public boolean containsContentDescription(String expected) {
        return containsContentDescription(expected, DEFAULT);
    }

    /**
     * Returns the TaskView type of the task. It will return whether the task is a single TaskView,
     * a GroupedTaskView or a DesktopTaskView.
     */
    static TaskViewType getType(UiObject2 task) {
        String resourceName = task.getResourceName();
        if (resourceName.endsWith("task_view_grouped")) {
            return TaskViewType.GROUPED;
        } else if (resourceName.endsWith("task_view_desktop")) {
            return TaskViewType.DESKTOP;
        } else {
            return TaskViewType.SINGLE;
        }
    }

    boolean isGrouped() {
        return mType == TaskViewType.GROUPED;
    }

    public boolean isDesktop() {
        return mType == TaskViewType.DESKTOP;
    }

    /**
     * Returns the desk id of the desktop task.
     */
    public int getDeskId() {
        mLauncher.assertTrue("Current task is not a desktop task.", isDesktop());
        return mLauncher.getLauncherProcessInfo().getDeskId(mTask.getVisibleBounds());
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        OverviewTask that = (OverviewTask) o;
        return Objects.equals(mTask, that.mTask);
    }

    @Override
    public int hashCode() {
        return Objects.hash(mTask);
    }

    /**
     * Enum used to specify which resource name should be used depending on the type of the task.
     */
    public enum OverviewTaskContainer {
        // The main task when the task is not split.
        DEFAULT("task_content_view", "icon"),
        // The first task in split task.
        SPLIT_TOP_OR_LEFT("task_content_view", "icon"),
        // The second task in split task.
        SPLIT_BOTTOM_OR_RIGHT("bottomright_task_content_view", "bottomRight_icon"),
        // The desktop task.
        DESKTOP("background", "icon");

        public final String taskContentViewRes;
        public final String iconAppRes;

        OverviewTaskContainer(String taskContentViewRes, String iconAppRes) {
            this.taskContentViewRes = taskContentViewRes;
            this.iconAppRes = iconAppRes;
        }
    }

    enum TaskViewType {
        SINGLE,
        GROUPED,
        DESKTOP
    }
}
