/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.quickstep.recents;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;
import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.launcher3.tapl.ImplicitCheck.OVERVIEW;
import static com.android.launcher3.tapl.ImplicitCheck.TASKBAR;
import static com.android.launcher3.tapl.ImplicitCheck.of;
import static com.android.launcher3.util.ui.ActivityStartUtils.getAppPackageName;
import static com.android.launcher3.util.ui.ActivityStartUtils.startExcludeFromRecentsTestActivity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeFalse;
import static org.junit.Assume.assumeTrue;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Until;

import com.android.launcher3.tapl.BaseOverview;
import com.android.launcher3.tapl.Overview;
import com.android.launcher3.tapl.OverviewActions;
import com.android.launcher3.util.TestConstants;
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests;
import com.android.launcher3.util.ui.PortraitLandscapeRunner.PortraitLandscape;
import com.android.quickstep.AbstractQuickStepTest;
import com.android.quickstep.NavigationModeSwitchRule;
import com.android.quickstep.NavigationModeSwitchRule.NavigationModeSwitch;
import com.android.quickstep.TaskbarModeSwitchRule.TaskbarModeSwitch;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.IOException;

@LargeTest
@AllowInRecentsSurfaceTests
@RunWith(AndroidJUnit4.class)
public class TaplOverviewTest extends AbstractQuickStepTest {
    private static final String EXCLUDED_ACTIVITY_NAME = "ExcludeFromRecentsTestActivity";

    @Before
    public void setUp() throws Exception {
        mLauncher.setEnabledImplicitChecks(of(OVERVIEW));
        super.setUp();
        clearAllRecentTasks();
    }

    @Test
    @PortraitLandscape
    public void testOverview() throws Exception {
        startFullScreenTestAppsWithCheck();
        // mLauncher.pressHome() also tests an important case of pressing home while in background.
        Overview overview = mLauncher.goHome().switchToOverview();

        // Test flinging forward and backward.
        overview.flingForward();
        overview.getVisibleTaskByName("TestActivity2");

        overview.flingBackward();
        if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
            // If in desktop first mode, the rightmost task is desktop.
            assertTrue("Rightmost task is not desktop", overview.getCurrentTask().isDesktop());
            overview.scrollForwardByOneTask();
        }
        overview.getVisibleTaskByName("TestActivity4");

        // Test opening a task.
        overview.getCurrentTask().open();
        assertTrue(
                "Test activity didn't open from Overview",
                mDevice.wait(Until.hasObject(By.pkg(getAppPackageName()).text("TestActivity4")),
                TestConstants.DEFAULT_UI_TIMEOUT));

        // Test dismissing a task.
        final int numTasks = getRecentTaskCount();
        mLauncher.goHome().switchToOverview().scrollAndGetFirstFullscreenTask().dismiss();
        assertEquals("Dismissing a task didn't remove 1 task from Overview",
                numTasks - 1, getRecentTaskCount());

        // Test dismissing all tasks.
        mLauncher.getOverview().dismissAllTasks();
        if (!mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
            overview = mLauncher.getWorkspace().switchToOverview();
        } else {
            overview = mLauncher.getOverview();
        }
        assertTrue("Overview was not empty after dismissing all", overview.isEmpty());
    }

    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testOpenOverviewFromHome() throws Exception {
        startFullScreenTestAppsWithCheck();
        mLauncher.goHome().switchToOverview();
    }

    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testOpenOverviewFromApp() throws Exception {
        startFullScreenTestAppsWithCheck();
        mLauncher.getLaunchedAppState().switchToOverview();
    }

    @Test
    @NavigationModeSwitch(mode = NavigationModeSwitchRule.Mode.THREE_BUTTON)
    @PortraitLandscape
    public void testPressBackFromHomeOverviewReturnsToHome() {
        startTestActivity(3);
        mLauncher.goHome().switchToOverview().pressBackToWorkspace();
    }

    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testPressBackFromAppOverviewReturnsToApp() {
        startTestActivity(3);
        mLauncher.getLaunchedAppState().switchToOverview().pressBackToLaunchedApp();
        assertTestActivityIsRunning(3,
                "TestActivity3 should be running after pressing back from Overview");
    }

    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testPressBackFromAppOverviewRecentsAnimationFinishedReturnsToApp() {
        startTestActivity(3);
        BaseOverview overview = mLauncher.getLaunchedAppState().switchToOverview();

        overview.stopLiveTile().pressBackToLaunchedApp();
        assertTestActivityIsRunning(3,
                "TestActivity3 should be running after pressing back from Overview");
    }

    @Test
    public void testOpenOverviewFromExcludeFromRecentsApps() {
        startExcludeFromRecentsTestActivity(DEFAULT_DISPLAY, WINDOWING_MODE_FULLSCREEN);
        mLauncher.getLaunchedAppState().switchToOverview();
        mLauncher.getOverview().getVisibleTaskByName(EXCLUDED_ACTIVITY_NAME);

        // Going home should clear out the excludeFromRecents task.
        assertTrue(mLauncher.goHome().switchToOverview().isEmpty());
    }

    @Test
    @PortraitLandscape
    public void testOverviewDeadzones() throws Exception {
        startFullScreenTestAppsWithCheck();

        Overview overview = mLauncher.goHome().switchToOverview();

        // It should not dismiss overview when tapping between tasks
        overview.touchBetweenTasks();
        overview = mLauncher.getOverview();

        // Dismiss when tapping to the right of the focused task
        overview.touchOutsideFirstTask();
        mLauncher.getWorkspace();
    }

    @Test
    @PortraitLandscape
    @TaskbarModeSwitch
    public void testTaskbarDeadzonesForTablet() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());

        startFullScreenTestAppsWithCheck();
        mLauncher.getEnabledImplicitChecks().add(TASKBAR);

        Overview overview = mLauncher.goHome().switchToOverview();

        if (mLauncher.getLauncherProcessInfo().isTransientTaskbar()) {
            // On transient taskbar, it should dismiss when tapping outside taskbar bounds.
            overview.touchTaskbarBottomCorner(/* tapRight= */ false);
            overview = mLauncher.getWorkspace().switchToOverview();

            // On transient taskbar, it should dismiss when tapping outside taskbar bounds.
            overview.touchTaskbarBottomCorner(/* tapRight= */ true);
        } else {
            // On persistent taskbar, it should not dismiss when tapping the taskbar
            overview.touchTaskbarBottomCorner(/* tapRight= */ false);

            // On persistent taskbar, it should not dismiss when tapping the taskbar
            overview.touchTaskbarBottomCorner(/* tapRight= */ true);
        }
    }

    /**
     * Smoke test for action buttons: Presses all the buttons and makes sure no crashes occur.
     */
    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testOverviewScreenshotAction() throws Exception {
        assumeFalse("Ignoring test because device has a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        startFullScreenTestAppsWithCheck();
        OverviewActions actionsView = mLauncher.goHome().switchToOverview().getOverviewActions();
        actionsView.clickAndDismissScreenshot();
    }

    /**
     * Smoke test for action buttons: Presses all the buttons and makes sure no crashes occur.
     */
    @Test
    @NavigationModeSwitch
    @PortraitLandscape
    public void testOverviewSelectAction() throws Exception {
        assumeFalse("Ignoring test because device has a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        startFullScreenTestAppsWithCheck();
        OverviewActions actionsView = mLauncher.goHome().switchToOverview().getOverviewActions();
        actionsView.clickSelect().clickClose();
    }

    private void startFullScreenTestAppsWithCheck() throws IOException {
        startFullScreenTestApps();
        assertTrue("Expected at least 3 apps in the task list", getRecentTaskCount() >= 3);
    }
}
