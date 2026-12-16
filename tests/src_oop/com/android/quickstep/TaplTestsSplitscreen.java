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
package com.android.quickstep;


import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;

import static com.android.launcher3.util.ui.ActivityStartUtils.resolveSystemApp;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assume.assumeTrue;

import android.content.Intent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.launcher3.tapl.Overview;
import com.android.launcher3.tapl.SplitScreenSelect;
import com.android.launcher3.tapl.Taskbar;
import com.android.launcher3.tapl.TaskbarAppIcon;
import com.android.quickstep.util.SplitScreenTestUtils;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@LargeTest
@RunWith(AndroidJUnit4.class)
public class TaplTestsSplitscreen extends AbstractQuickStepTest {
    private static final String CALCULATOR_APP_NAME = "Calculator";
    private static final String CALCULATOR_APP_PACKAGE =
            resolveSystemApp(Intent.CATEGORY_APP_CALCULATOR);

    private static final String READ_DEVICE_CONFIG_PERMISSION =
            "android.permission.READ_DEVICE_CONFIG";

    @Override
    @Before
    public void setUp() throws Exception {
        super.setUp();

        if (mLauncher.getLauncherProcessInfo().isLargeScreen()) {
            mLauncher.getLauncherProcessInfo().enableBlockTimeout(true);
            mLauncher.getLauncherProcessInfo().showTaskbarIfHidden();
        }
        InstrumentationRegistry.getInstrumentation().getUiAutomation().adoptShellPermissionIdentity(
                READ_DEVICE_CONFIG_PERMISSION);
    }

    @After
    public void tearDown() {
        if (mLauncher.getLauncherProcessInfo().isLargeScreen()) {
            mLauncher.getLauncherProcessInfo().enableBlockTimeout(false);
        }
    }

    @Test
    public void testSplitAppFromHomeWithItself() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());

        startAppFast(CALCULATOR_APP_PACKAGE, WINDOWING_MODE_FULLSCREEN);

        mLauncher.goHome()
                .switchToAllApps()
                .getAppIcon(CALCULATOR_APP_NAME)
                .openMenu()
                .getSplitScreenMenuItem()
                .click();

        // We're staying in all apps, use same instance
        mLauncher.getAllApps()
                .getAppIcon(CALCULATOR_APP_NAME)
                .launchIntoSplitScreen();
    }

    @Test
    public void testSaveAppPairMenuItemOrActionExistsOnSplitPair() {
        clearAllRecentTasks();
        Overview overview = SplitScreenTestUtils.createAndLaunchASplitPairInOverview(mLauncher);

        assertTrue("Save app pair menu item is missing",
                overview.getCurrentTask()
                        .tapMenu()
                        .hasMenuItem("Save app pair"));
    }

    @Test
    public void testSaveAppPairMenuItemDoesNotExistOnSingleTask() {
        startAppFast(CALCULATOR_APP_PACKAGE, WINDOWING_MODE_FULLSCREEN);


        assertFalse("Save app pair menu item is erroneously appearing on single task",
                mLauncher.goHome().switchToOverview().scrollAndGetFirstFullscreenTask()
                        .tapMenu()
                        .hasMenuItem("Save app pair"));
    }

    @Test
    public void testSplitSingleTaskFromTaskbar() {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());

        clearAllRecentTasks();
        startAppFast(CALCULATOR_APP_PACKAGE, WINDOWING_MODE_FULLSCREEN);

        SplitScreenSelect overview =
                mLauncher.getLaunchedAppState()
                        .switchToOverview()
                        .getCurrentTask()
                        .tapMenu()
                        .tapSplitMenuItem();

        Taskbar taskbar = overview.getTaskbar();
        String firstAppName = taskbar.getIconNames().get(0);
        TaskbarAppIcon firstApp = taskbar.getAppIcon(firstAppName);
        firstApp.launchIntoSplitScreen();
    }
}
