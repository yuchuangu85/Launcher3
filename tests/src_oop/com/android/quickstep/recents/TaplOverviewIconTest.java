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

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.platform.test.annotations.PlatinumTest;

import com.android.launcher3.tapl.ImplicitCheck;
import com.android.launcher3.tapl.Overview;
import com.android.launcher3.tapl.OverviewTask.OverviewTaskContainer;
import com.android.launcher3.tapl.OverviewTaskMenu;
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests;
import com.android.quickstep.AbstractQuickStepTest;
import com.android.quickstep.util.SplitScreenTestUtils;

import org.junit.Before;
import org.junit.Test;

/**
 * This test run in both Out of process (Oop) and in-process (Ipc).
 * Tests the app Icon in overview.
 */
@AllowInRecentsSurfaceTests
public class TaplOverviewIconTest extends AbstractQuickStepTest {

    @Before
    @Override
    public void setUp() throws Exception {
        mLauncher.setEnabledImplicitChecks(ImplicitCheck.of(ImplicitCheck.OVERVIEW));
        super.setUp();
    }

    @PlatinumTest(focusArea = "launcher")
    @Test
    public void testOverviewActionsMenu() {
        startTestAppsWithCheck();

        OverviewTaskMenu menu = mLauncher.goHome().switchToOverview()
                .scrollAndGetFirstFullscreenTask().tapMenu();

        assertNotNull("Tapping App info menu item returned null", menu.tapAppInfoMenuItem());
    }

    private void startTestAppsWithCheck() {
        startFullScreenTestApps();
    }

    @Test
    public void testSplitTaskTapBothIconMenus() {
        clearAllRecentTasks();
        Overview overview = SplitScreenTestUtils.createAndLaunchASplitPairInOverview(mLauncher);

        OverviewTaskMenu taskMenu = overview.scrollAndGetFirstFullscreenTask().tapMenu();
        assertTrue("App info item not appearing in expanded task menu.",
                taskMenu.hasMenuItem("App info"));
        taskMenu.touchOutsideTaskMenuToDismiss();

        OverviewTaskMenu splitMenu = overview.scrollAndGetFirstFullscreenTask().tapMenu(
                        OverviewTaskContainer.SPLIT_BOTTOM_OR_RIGHT);
        assertTrue("App info item not appearing in expanded split task's menu.",
                splitMenu.hasMenuItem("App info"));
        splitMenu.touchOutsideTaskMenuToDismiss();
    }
}
