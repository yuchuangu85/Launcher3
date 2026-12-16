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
package com.android.launcher3.tapl;

import static android.view.KeyEvent.KEYCODE_META_RIGHT;

import static com.android.launcher3.tapl.ImplicitCheck.TASKBAR;
import static com.android.launcher3.tapl.LauncherInstrumentation.KEYBOARD_QUICK_SWITCH_RES_ID;
import static com.android.launcher3.tapl.LauncherInstrumentation.TASKBAR_DIVIDER_CONTAINER_RES_ID;
import static com.android.launcher3.tapl.LauncherInstrumentation.TASKBAR_PINNING_SWITCH_RES_ID;
import static com.android.launcher3.tapl.LauncherInstrumentation.TASKBAR_RES_ID;
import static com.android.launcher3.tapl.LauncherInstrumentation.TASKBAR_SWITCH_OPTION_RES_ID;
import static com.android.launcher3.tapl.TaskbarAppIcon.LONG_CLICK_EVENT;

import android.graphics.Point;
import android.graphics.Rect;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.MotionEvent;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.UiObject2;

import org.junit.Assert;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Abstract interface of Taskbar.
 */
public abstract class Taskbar {

    /** The TaskbarLocation */
    public enum TaskbarLocation {
        /** Launched application. */
        LAUNCHED_APP,
        /** Overview screen with recent apps. */
        OVERVIEW,
        /** Home screen */
        HOME,
    }

    protected final LauncherInstrumentation mLauncher;

    protected Taskbar(LauncherInstrumentation launcher) {
        mLauncher = launcher;
        verifyTaskbar();
    }

    private void verifyTaskbar() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "expect new taskbar to be visible")) {
            mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID);
        }
        if (mLauncher.isImplicitCheckEnabled(TASKBAR)) {
            if (!mLauncher.getLauncherProcessInfo().isTransientTaskbar()) {
                Assert.assertEquals("Persistent taskbar should fill screen width",
                        mLauncher.getLauncherProcessInfo().getRealDisplaySize().x,
                        getVisibleBounds().width());
            }
        }
    }

    protected abstract TaskbarLocation getTaskbarLocation();

    /**
     * Returns an app icon with the given name. This fails if the icon is not found.
     */
    @NonNull
    public TaskbarAppIcon getAppIcon(String appName) {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get a taskbar icon")) {
            return new TaskbarAppIcon(mLauncher, mLauncher.waitForObjectInContainer(
                    mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID),
                    AppIcon.getAppIconSelector(appName, mLauncher)), getTaskbarLocation(), true);
        }
    }

    /**
     * Returns an app icon with the given name. This fails if the icon is not found.
     * Should be used for app icons which when launched do not create a new activity - for example,
     * icons that represent running tasks.
     */
    @NonNull
    public TaskbarAppIcon getAppIconForRunningApp(String appName) {
        try (LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("get a taskbar icon")) {
            return new TaskbarAppIcon(mLauncher, mLauncher.waitForObjectInContainer(
                    mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID),
                    AppIcon.getAppIconSelector(appName, mLauncher)), getTaskbarLocation(), false);
        }
    }

    /**
     * Stashes this taskbar.
     * <p>
     * The taskbar must already be unstashed and in transient mode when calling this method.
     */
    public void swipeDownToStash() {
        mLauncher.assertTrue("Taskbar is not transient, swipe down not supported",
                mLauncher.getLauncherProcessInfo().isTransientTaskbar());

        try (LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("hide the taskbar");
             LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID);

            Rect taskbarBounds = getVisibleBounds();
            int startX = taskbarBounds.centerX();
            int startY = taskbarBounds.centerY();
            int endX = startX;
            int endY = mLauncher.getLauncherProcessInfo().getRealDisplaySize().y - 1;

            mLauncher.linearGesture(startX, startY, endX, endY, 10, false,
                    LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
            LauncherInstrumentation.log("swipeDownToStash: sent linear swipe down gesture");
            try (LauncherInstrumentation.Closable c1 =
                         mLauncher.getContextTracker().addContextLayer(
                                 "expect transient taskbar to be hidden after swipe down")) {
                mLauncher.waitUntilSystemLauncherObjectGone(TASKBAR_RES_ID);
            }
        }
    }

    /**
     * Opens the Taskbar all apps page.
     */
    public TaskbarAllApps openAllAppsOnTaskbar() {
        try (LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker().addContextLayer("open taskbar all apps");
             LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {

            mLauncher.waitForObjectInContainer(
                    mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID),
                    getAllAppsButtonSelector()).click();

            return getAllApps();
        }
    }

    /**
     * Opens either Home all apps or Taskbar all apps depending on context.
     */
    public abstract AllApps openAllApps();

    /**
     * Toggles always show taskbar option
     */
    public void toggleAlwaysShowTaskbarOption() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "open taskbar divider menu and toggle always show taskbar option");
             LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            mLauncher.getLauncherProcessInfo().showTaskbarIfHidden();
            mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID);

            // Retrieve the focusable layout and click on the switch.
            UiObject2 taskbar_layout = mLauncher.clickAndGet(mLauncher.waitForLauncherObject(
                    TASKBAR_DIVIDER_CONTAINER_RES_ID),
                    TASKBAR_SWITCH_OPTION_RES_ID, LONG_CLICK_EVENT);
            for (UiObject2 child : taskbar_layout.getChildren()) {
                if (child.getResourceName() != null && child.getResourceName().contains(
                        TASKBAR_PINNING_SWITCH_RES_ID)) {
                    child.click();

                    // Wait for the popup menu to disappear after the click
                    mLauncher.waitUntilLauncherObjectGone(TASKBAR_PINNING_SWITCH_RES_ID);
                    mLauncher.waitForIdle();
                    return;
                }
            }
        }
    }

    /**
     *  Opens the Home all apps page by clicking the taskbar all apps icon. To be used to open all
     *  apps when taskbar is visible on home.
     */
    public HomeAllApps openAllAppsOnHome() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "open home all apps from taskbar");
             LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {

            mLauncher.waitForObjectInContainer(
                    mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID),
                    getAllAppsButtonSelector()).click();

            return mLauncher.getAllApps();
        }
    }

    /**
     * Opens taskbar overflow UI by clicking the taskbar overflow icon, and then opens a task in
     * overflow UI at the provided index.
     * Assumes that taskbar is currently visible, and in overflow (i.e. that the taskbar overflow
     * icon is shown).
     */
    public LaunchedAppState launchTaskFromTaskbarOverflowByRecencyIndex(int index) {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "Click on taskbar overflow button");
             LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            mLauncher.waitForSystemLauncherObject(
                    "taskbar_overflow_view").click();

            UiObject2 kqs = mLauncher.waitForSystemLauncherObject(KEYBOARD_QUICK_SWITCH_RES_ID);

            List<UiObject2> overflownApps =
                    mLauncher.waitForObjectsInContainer(kqs,
                            mLauncher.getLauncherObjectSelector("thumbnail_1"));
            mLauncher.assertTrue("Task index out of bounds " + overflownApps.size() + " " + index,
                    overflownApps.size() > index);
            UiObject2 task = overflownApps.get(overflownApps.size() - 1 - index);

            boolean isLaunchingInFreeForm =
                    mLauncher.getLauncherProcessInfo().getActiveDeskId() != -1
                            || mLauncher.getLauncherProcessInfo().isInDesktopFirstMode();
            boolean willLauncherBeStopped =
                    !isLaunchingInFreeForm
                            || !mLauncher.getLauncherProcessInfo().shouldShowHomeBehindDesktop();
            if (mLauncher.getLauncherProcessInfo().isLauncherActivityStarted()
                    && willLauncherBeStopped) {
                mLauncher.executeAndWaitForLauncherStop(task::click, "clicking a task in overflow");
            } else {
                // When switching to a desktop task (closing quick switch) and Home is being shown
                // behind desktop tasks, Launcher will remain in currently resumed state.
                // Therefore, LAUNCHER_ACTIVITY_STOPPED_MESSAGE would not be sent, and we shouldn't
                // wait for launcher stop.
                task.click();
            }

            mLauncher.waitUntilLauncherObjectGone(KEYBOARD_QUICK_SWITCH_RES_ID);
            return new LaunchedAppState(mLauncher);
        }
    }

    /** Opens the Taskbar all apps page with the meta keyboard shortcut. */
    public TaskbarAllApps openAllAppsFromKeyboardShortcut() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck()) {
            mLauncher.getDevice().pressKeyCode(KEYCODE_META_RIGHT);
            try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                    "pressed meta key")) {
                return getAllApps();
            }
        }
    }

    /** Returns {@link TaskbarAllApps} if it is open, otherwise fails. */
    public TaskbarAllApps getAllApps() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get taskbar all apps object")) {
            return new TaskbarAllApps(mLauncher, getTaskbarLocation());
        }
    }

    /** Returns a list of app icon names on the Taskbar */
    public List<String> getIconNames() {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "get all taskbar icons")) {
            return mLauncher.waitForObjectsInContainer(
                    mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID),
                    AppIcon.getAnyAppIconSelector())
                    .stream()
                    .map(UiObject2::getText)
                    .filter(text -> !TextUtils.isEmpty(text)) // Filter out the all apps button
                    .collect(Collectors.toList());
        }
    }

    private static BySelector getAllAppsButtonSelector() {
        // Look for an icon with no text
        return By.clazz(TextView.class).text("");
    }

    public Rect getVisibleBounds() {
        return mLauncher.waitForSystemLauncherObject(TASKBAR_RES_ID).getVisibleBounds();
    }

    /**
     * Touch either on the right or the left corner of the screen, 1 pixel from the bottom and
     * from the sides.
     */
    void touchBottomCorner(boolean tapRight) {
        try (LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                "tap bottom corner on the " + (tapRight ? "right" : "left"))) {
            final long downTime = SystemClock.uptimeMillis();
            final Point tapTarget = new Point(
                    tapRight
                            ?
                            getVisibleBounds().right
                                    - mLauncher.getLauncherProcessInfo().getTargetInsets().right
                                    - 1
                            : getVisibleBounds().left
                                    + 1,
                    mLauncher.getLauncherProcessInfo().getRealDisplaySize().y - 1);

            mLauncher.sendPointer(downTime, downTime, MotionEvent.ACTION_DOWN, tapTarget,
                    LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
            mLauncher.sendPointer(downTime, downTime, MotionEvent.ACTION_UP, tapTarget,
                    LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
        }
    }
}
