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

package com.android.quickstep;

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;

import android.app.Activity;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import com.android.launcher3.tapl.Overview;
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests;
import com.android.launcher3.util.ui.PortraitLandscapeRunner.PortraitLandscape;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

@AllowInRecentsSurfaceTests
@LargeTest
@RunWith(AndroidJUnit4.class)
public class TaplOverviewFocusTest extends AbstractQuickStepTest {

    @Before
    public void setUp() throws Exception {
        super.setUp();
        clearAllRecentTasks();
    }

    /**
     * Verifies that launcher does receive window focus, after showing overview on launcher home,
     * and then dismissing it.
     */
    @Test
    @PortraitLandscape
    public void testLauncherFocusAfterDismissingOverview() {
        startTestActivity(2, WINDOWING_MODE_FULLSCREEN);

        Overview overview = mLauncher.goHome().switchToOverview();

        overview.touchOutsideFirstTask();

        waitForLauncherCondition("Launcher should be focused after dismissing overview",
                Activity::hasWindowFocus);
    }
}
