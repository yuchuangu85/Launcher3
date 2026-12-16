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

import static com.google.common.truth.Truth.assertThat;
import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import androidx.annotation.NonNull;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.LargeTest;

import com.android.launcher3.LauncherState;
import com.android.launcher3.tapl.ImplicitCheck;
import com.android.launcher3.tapl.Overview;
import com.android.launcher3.tapl.OverviewTask;
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests;
import com.android.launcher3.util.ui.PortraitLandscapeRunner.PortraitLandscape;
import com.android.quickstep.AbstractQuickStepTest;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.Comparator;
import java.util.Optional;

@LargeTest
@AllowInRecentsSurfaceTests
@RunWith(AndroidJUnit4.class)
public class TaplOverviewDismissTest extends AbstractQuickStepTest {

    @Before
    public void setUp() throws Exception {
        mLauncher.setEnabledImplicitChecks(ImplicitCheck.of(ImplicitCheck.OVERVIEW));
        super.setUp();
        clearAllRecentTasks();
    }

    @Test
    @PortraitLandscape
    public void testDismissCancel() throws Exception {
        // Start 3 fullscreen tasks.
        startTestAppsWithCheck();
        Overview overview = mLauncher.goHome().switchToOverview();
        assertIsInState("Launcher internal state didn't switch to Overview",
                LauncherState.OVERVIEW);

        OverviewTask task = overview.scrollAndGetFirstFullscreenTask();

        final int numTasks = overview.getTaskCount();
        assertWithMessage("overview.getCurrentTask() returned null (2)").that(task).isNotNull();

        task.dismissCancel();

        assertWithMessage("Canceling dismissing a task removed a task from Overview")
                .that(overview.getTaskCount())
                .isEqualTo(numTasks);
    }

    @Test
    @PortraitLandscape
    public void testDismissBottomRow() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        // Start 4 fullscreen tasks.
        startTestAppsWithCheck();
        startTestActivity(3, WINDOWING_MODE_FULLSCREEN);

        Overview overview = mLauncher.goHome().switchToOverview();
        assertIsInState("Launcher internal state didn't switch to Overview",
                LauncherState.OVERVIEW);

        overview.scrollAndGetFirstFullscreenTask();

        final int numTasks = overview.getTaskCount();
        Optional<OverviewTask> bottomTask = overview.getCurrentTasksForLargeScreen().stream().max(
                Comparator.comparingInt(OverviewTask::getTaskCenterY));
        assertWithMessage("bottomTask null").that(bottomTask.isPresent()).isTrue();

        bottomTask.get().dismiss();
        assertWithMessage("Dismissing a bottomTask didn't remove 1 bottomTask from Overview")
                .that(overview.getTaskCount())
                .isEqualTo(numTasks - 1);
    }

    @Test
    @PortraitLandscape
    public void testDismissLastGridRow() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        // Start 5 fullscreen tasks.
        startTestAppsWithCheck();
        startTestActivity(3, WINDOWING_MODE_FULLSCREEN);
        startTestActivity(4, WINDOWING_MODE_FULLSCREEN);
        Overview overview = mLauncher.goHome().switchToOverview();
        assertIsInState("Launcher internal state didn't switch to Overview",
                LauncherState.OVERVIEW);

        overview.flingForwardUntilClearAllVisible();

        assertThat(overview.getTopRowTaskCount()).isAtLeast(2);
        assertThat(overview.getBottomRowTaskCount()).isAtLeast(1);
        assertWithMessage("Grid overview should have unequal row counts")
                .that(overview.getTopRowTaskCount())
                .isNotEqualTo(overview.getBottomRowTaskCount());

        assertWithMessage("Clear All not visible.").that(overview.isClearAllVisible()).isTrue();
        Optional<OverviewTask> lastGridTask = overview.getCurrentTasksForLargeScreen().stream().min(
                Comparator.comparingInt(OverviewTask::getTaskCenterX));
        assertWithMessage("lastGridTask null.").that(lastGridTask.isPresent()).isTrue();

        lastGridTask.get().dismiss();
        // After dismissing the task creating the gap, the grid closes the gap to the
        // "Clear All" button, bringing off-screen tasks into view.
        assertThat(overview.getTopRowTaskCount()).isEqualTo(2);
        assertThat(overview.getBottomRowTaskCount()).isEqualTo(2);
        assertWithMessage("Clear All not visible.").that(overview.isClearAllVisible()).isTrue();
    }

    @Test
    @PortraitLandscape
    // When dismissing multiple apps, the apps off screen should "re-balance" i.e. re-arrange
    // themselves evenly across both top and bottom rows.
    public void gridRebalancesOffScreenAfterDismissingMultipleApps() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        // Start 11 fullscreen tasks.
        // Launch enough apps so some are offscreen.
        for (int i = 2; i <= 12; i++) {
            startTestActivity(i, WINDOWING_MODE_FULLSCREEN);
        }
        Overview overview = mLauncher.goHome().switchToOverview();

        OverviewTask task = overview.scrollAndGetFirstFullscreenTask();

        assertThat(overview.getTopRowTaskCount()).isAtLeast(2);
        assertThat(overview.getBottomRowTaskCount()).isAtLeast(2);

        // Dismiss 2 tasks from the top row.
        assertIsInState(
                "Launcher internal state didn't remain in Overview", LauncherState.OVERVIEW);
        task.dismiss();
        assertIsInState(
                "Launcher internal state didn't remain in Overview", LauncherState.OVERVIEW);
        overview.getCurrentTask().dismiss();

        // Assert that the two row counts are no more than 1 apart, therefore were re-balanced.
        assertWithMessage("Grid did not re-balance after multiple dismissals")
                .that(Math.abs(overview.getTopRowTaskCount() - overview.getBottomRowTaskCount()))
                .isAtMost(1);
    }

    @Test
    @PortraitLandscape
    // When dismissing multiple apps, the apps on screen should not "re-balance" i.e. dismissing
    // 2 apps from the top row, will move the top row along 2 and so it will not be balanced
    // across the bottom row.
    public void gridDoesNotRebalanceOnScreenAfterDismissingMultipleApps() throws Exception {
        assumeTrue("Ignoring test because device does not have a large screen",
                mLauncher.getLauncherProcessInfo().isLargeScreen());
        // Start 6 fullscreen tasks.
        // Launch 6 apps so 3 are in each row.
        int appsInBothRowsCount = 6;
        for (int i = 2; i <= appsInBothRowsCount + 1; i++) {
            startTestActivity(i, WINDOWING_MODE_FULLSCREEN);
        }
        Overview overview = mLauncher.goHome().switchToOverview();

        OverviewTask task = overview.scrollAndGetFirstFullscreenTask();

        assertThat(overview.getTopRowTaskCount()).isAtLeast(2);
        assertThat(overview.getBottomRowTaskCount()).isAtLeast(2);

        int initialTopRowCount = overview.getTopRowTaskCount();
        int initialBottomRowCount = overview.getBottomRowTaskCount();

        // Dismiss 2 tasks from the top row.
        assertIsInState("Launcher internal state didn't remain in Overview",
                LauncherState.OVERVIEW);
        task.dismiss();

        assertIsInState("Launcher internal state didn't remain in Overview",
                LauncherState.OVERVIEW);
        overview.getCurrentTask().dismiss();

        assertWithMessage("Grid should have 2 fewer tasks on the top row")
                .that(overview.getTopRowTaskCount())
                .isEqualTo(initialTopRowCount - 2);
        assertWithMessage("Grid should have the same number of tasks on the bottom row")
                .that(overview.getBottomRowTaskCount())
                .isEqualTo(initialBottomRowCount);
    }

    private void startTestAppsWithCheck() throws Exception {
        startFullScreenTestApps();
        expectLaunchedAppState();
    }
    private void assertIsInState(
            @NonNull String failureMessage, @NonNull LauncherState expectedState) {
        assertWithMessage(failureMessage).that(isInState(() -> expectedState)).isTrue();
    }

    private void expectLaunchedAppState() {
        executeOnLauncher(launcher -> assertWithMessage(
                "Launcher activity is the top activity; expecting another activity to be the top "
                        + "one")
                .that(isInLaunchedApp(launcher))
                .isTrue());
    }
}
