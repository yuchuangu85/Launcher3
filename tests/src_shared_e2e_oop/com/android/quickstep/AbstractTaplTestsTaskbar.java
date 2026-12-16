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

import static android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN;

import static androidx.test.InstrumentationRegistry.getInstrumentation;

import static com.android.launcher3.util.ui.ActivityStartUtils.resolveSystemApp;
import static com.android.systemui.shared.Flags.enableRecentsInTaskbar;

import static junit.framework.TestCase.assertEquals;

import android.content.Intent;

import androidx.test.uiautomator.UiDeviceExt;

import com.android.launcher3.tapl.LauncherProcessInfo;
import com.android.launcher3.tapl.Taskbar;
import com.android.launcher3.tapl.TestHelpers;
import com.android.launcher3.util.LauncherLayoutBuilder;
import com.android.launcher3.util.LauncherLayoutInjector;

import org.junit.After;
import org.junit.Assume;

import java.util.List;

public class AbstractTaplTestsTaskbar extends AbstractQuickStepTest {

    protected static final String TEST_APP_PACKAGE =
            getInstrumentation().getContext().getPackageName();
    protected static final String CALCULATOR_APP_NAME = "Calculator";
    protected static final String CALCULATOR_APP_PACKAGE =
            resolveSystemApp(Intent.CATEGORY_APP_CALCULATOR);

    protected AutoCloseable mLauncherLayout;

    @Override
    public void setUp() throws Exception {
        Assume.assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        super.setUp();

        String packageName =
                TestHelpers.isInLauncherProcess()
                        ? "com.google.android.apps.nexuslauncher.tests"
                        : "com.google.android.apps.nexuslauncher.out_of_proc_tests";

        LauncherLayoutBuilder layoutBuilder = new LauncherLayoutBuilder().atHotseat(0)
                .putApp(packageName, "com.android.launcher3.testcomponent.BaseTestingActivity");

        mLauncherLayout = LauncherLayoutInjector.setLauncherDefaultLayout(
                mTargetContext, layoutBuilder);
        performInitialization();
        clearAllRecentTasks();
        if (startCalculatorAppDuringSetup()) {
            startAppFast(CALCULATOR_APP_PACKAGE, WINDOWING_MODE_FULLSCREEN);
            // Let app open animation to settle
            UiDeviceExt.waitForAppToBeVisible(mDevice, CALCULATOR_APP_PACKAGE);
        }
        mLauncher.getLauncherProcessInfo().enableBlockTimeout(true);
        if (mLauncher.getLauncherProcessInfo().showTaskbarIfHidden()) {
            mLauncher.waitForTaskbarToShow();
        }
    }

    @After
    public void tearDown() throws Exception {
        mLauncher.getLauncherProcessInfo().enableBlockTimeout(false);
        if (mLauncherLayout != null) {
            mLauncherLayout.close();
        }
    }

    protected boolean startCalculatorAppDuringSetup() {
        return true;
    }

    protected boolean expectTaskbarIconsMatchHotseat() {
        return true;
    }

    protected Taskbar getTaskbar() {
        Taskbar taskbar = mLauncher.getLaunchedAppState().getTaskbar();
        verifyTaskbarIconsMatchHotseat(taskbar);
        return taskbar;
    }

    protected Taskbar getHomeTaskbar() {
        Taskbar taskbar = mLauncher.getWorkspace().getTaskbar();
        verifyTaskbarIconsMatchHotseat(taskbar);
        return taskbar;
    }

    private void verifyTaskbarIconsMatchHotseat(Taskbar taskbar) {
        if (!expectTaskbarIconsMatchHotseat()) {
            return;
        }
        LauncherProcessInfo launcherProcessInfo = mLauncher.getLauncherProcessInfo();
        if (enableRecentsInTaskbar()) {
            List<String> taskbarPinnedIcons = launcherProcessInfo.getTaskbarPinnedIconNames();
            List<String> hotseatPinnedIcons = launcherProcessInfo.getHotseatPinnedIconNames();

            assertEquals("Taskbar and hotseat pinned icon counts do not match",
                    taskbarPinnedIcons.size(), hotseatPinnedIcons.size());
            assertEquals("Taskbar and Hotseat pinned icons do not match",
                    taskbarPinnedIcons, hotseatPinnedIcons);
        } else {
            List<String> taskbarIconNames = taskbar.getIconNames();
            List<String> hotseatIconNames = launcherProcessInfo.getHotseatIconNames();

            assertEquals("Taskbar and hotseat icon counts do not match",
                    taskbarIconNames.size(), hotseatIconNames.size());

            for (int i = 0; i < taskbarIconNames.size(); i++) {
                assertEquals("Taskbar and Hotseat icons do not match",
                        taskbarIconNames, hotseatIconNames);
            }
        }
    }
}
