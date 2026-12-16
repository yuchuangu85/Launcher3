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
package com.android.quickstep.recents

import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.content.Intent
import android.platform.test.rule.AllowedDevices
import android.platform.test.rule.DeviceProduct
import android.platform.test.rule.IgnoreLimit
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Until
import com.android.internal.R
import com.android.launcher3.BuildConfig
import com.android.launcher3.tapl.BaseOverview
import com.android.launcher3.tapl.BaseOverview.ToState
import com.android.launcher3.tapl.ImplicitCheck.Companion.of
import com.android.launcher3.tapl.ImplicitCheck.HOMESCREEN
import com.android.launcher3.tapl.ImplicitCheck.OVERVIEW
import com.android.launcher3.util.TestConstants
import com.android.launcher3.util.rule.ScreenRecordRule.ScreenRecord
import com.android.launcher3.util.ui.ActivityStartUtils.getAppPackageName
import com.android.launcher3.util.ui.ActivityStartUtils.resolveSystemApp
import com.android.launcher3.util.ui.PortraitLandscapeRunner.PortraitLandscape
import com.android.quickstep.AbstractQuickStepTest
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Test Desktop windowing in Overview. */
@AllowedDevices(
    allowed =
        [
            DeviceProduct.CF_TABLET,
            DeviceProduct.TANGORPRO,
            DeviceProduct.CF_DESKTOP,
            DeviceProduct.BRYA,
            DeviceProduct.MOONSTONE,
            DeviceProduct.REDRIX,
            DeviceProduct.SAPPHIRE,
        ]
)
@IgnoreLimit(ignoreLimit = BuildConfig.IS_STUDIO_BUILD)
class TaplOverviewDesktopTest : AbstractQuickStepTest() {
    @Before
    fun setup() {
        mLauncher.enabledImplicitChecks = of(OVERVIEW, HOMESCREEN)
        clearAllRecentTasks()
        startTestActivities()
        mLauncher.goHome()
    }

    @Test
    fun testAllTasksRemovalFromCloseButtonInExplodedView() {
        mLauncher.workspace
            .switchToOverview()
            // Move last launched TEST_ACTIVITY_2 into Desktop
            .moveTestActivityToDesk(TEST_ACTIVITY_2)
            .switchToOverview()
            // Scroll back to TEST_ACTIVITY_1, then move it into Desktop
            .apply { flingForward() }
            .moveTestActivityToDesk(TEST_ACTIVITY_1)
            .switchToOverview()
            .currentTask
            .tapCloseDesktopThumbnailView("TestActivity$TEST_ACTIVITY_1")
            .tapCloseDesktopThumbnailView("TestActivity$TEST_ACTIVITY_2")
    }

    @Test
    fun testActivateIndividualTaskFromExplodedView() {
        mLauncher.workspace
            .switchToOverview()
            // Move last launched TEST_ACTIVITY_2 into Desktop
            .moveTestActivityToDesk(TEST_ACTIVITY_2)
            .switchToOverview()
            // Scroll back to TEST_ACTIVITY_1, then move it into Desktop
            .apply { flingForward() }
            .moveTestActivityToDesk(TEST_ACTIVITY_1)
            .switchToOverview()
            .currentTask
            // Tap on the thumbnail of [TEST_ACTIVITY_2] to activate its window.
            .tapOnDesktopThumbnailView("TestActivity$TEST_ACTIVITY_2")
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }

        // Tap on the thumbnail of [TEST_ACTIVITY_1] to activate its window.
        mLauncher
            .goHome()
            .switchToOverview()
            .currentTask
            .tapOnDesktopThumbnailView("TestActivity$TEST_ACTIVITY_1")
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }

        // Tap on the empty space in overview should not bring back [TEST_ACTIVITY_2]
        mLauncher.goHome().switchToOverview().currentTask.tapOnEmptySpaceInDesktopTaskView()
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }
    }

    @Test
    @PortraitLandscape
    fun enterDesktopViaOverviewMenu() {
        // Move last launched TEST_ACTIVITY_2 into Desktop
        mLauncher.workspace.switchToOverview().moveTestActivityToDesk(TEST_ACTIVITY_2)
        // Scroll back to TEST_ACTIVITY_1, then move it into Desktop
        mLauncher
            .goHome()
            .switchToOverview()
            .apply { flingForward() }
            .moveTestActivityToDesk(TEST_ACTIVITY_1)
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }

        // Launch static DesktopTaskView without live tile in Overview
        val desktopTask =
            mLauncher.goHome().switchToOverview().getTestActivityTask(TEST_ACTIVITIES).open()
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }

        // Launch live-tile DesktopTaskView
        desktopTask.switchToOverview().getTestActivityTask(TEST_ACTIVITIES).open()
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }

        // Launch static DesktopTaskView with live tile in Overview
        mLauncher.goHome()
        startTestActivity(TEST_ACTIVITY_EXTRA, WINDOWING_MODE_FULLSCREEN)
        mLauncher.launchedAppState
            .switchToOverview()
            .apply { flingBackward() }
            .getTestActivityTask(TEST_ACTIVITIES)
            .open()
        TEST_ACTIVITIES.forEach { assertTestAppLaunched(it) }
    }

    @Test
    @PortraitLandscape
    fun testCreateMultiDesktopsViaAddDesktopButton() {
        // Tap add desk button to create a desk.
        var overview = mLauncher.workspace.switchToOverview().ensureOneDesk()

        val deskLimit = mLauncher.resources.getInteger(R.integer.config_maxDesktopWindowingDesks)

        // Fling and tap add desk button again to create more desks until limit is reached
        repeat(deskLimit - 1) { overview = overview.createDesk() }

        // Button should disappear after desk limit is reached
        overview.flingToFirstTask().verifyAddDesktopButtonVisibility(/* isVisible= */ false)
    }

    @Test
    @PortraitLandscape
    fun testEmptyDesk() {
        mLauncher.workspace
            .switchToOverview()
            // Ensure there is at least one desk
            .ensureOneDesk()
            .apply { flingBackward() }
            .currentTask
            // Launch the empty desk
            .open()
            // Go back to Overview from the empty desk
            .switchToOverview()
            // Relaunch it
            .currentTask
            .open()
            // Launch an app from the taskbar
            .taskbar
            .openAllApps()
            .getAppIcon(CALCULATOR_APP_NAME)
            .launch(CALCULATOR_APP_PACKAGE)
            // Verify that the app is now running inside the desktop.
            .assertAppInDesktop(CALCULATOR_APP_PACKAGE)
    }

    @Test
    @PortraitLandscape
    fun testSwitchMultiDesktopsViaOverview() {
        val overview =
            mLauncher.workspace
                .switchToOverview()
                // Ensure there is at least one desk
                .ensureOneDesk()
                // Create one non-empty desk
                .createAnNonEmptyDesk()
                // Create one more empty desk
                .createDesk()

        // From each desk, launch it and switch to Overview and then tap a different desktop tile
        // to switch between the desks, and verify the correct desk is launched.
        val deskCount = overview.desktopTasksCount
        // Fling to the right-most desk, and enumerate desks from it.
        var currentOverview = overview.apply { flingBackward() }
        for (i in 0 until deskCount) {
            val task = currentOverview.currentTask
            assertTrue("Current task should be a desktop", task.isDesktop)
            // Retrieving deskId before associated UiObject for task becomes stale.
            val deskId = task.deskId
            val launchedDesk = task.open()
            assertEquals(
                "Active desk ID doesn't match opened task's desk ID",
                deskId,
                mLauncher.launcherProcessInfo.activeDeskId,
            )
            // Go back to overview and scroll the distance of one task for the next iteration
            if (i < deskCount - 1) {
                currentOverview = launchedDesk.switchToOverview().scrollForwardByOneTask()
            }
        }
    }

    @Test
    @PortraitLandscape
    @ScreenRecord // b/536778687
    fun testQuickSwitchBetweenDesksForwardAndBackward() {
        // Create two empty desks and 1 non-empty desk, and keep record of deskId.
        var overview =
            mLauncher.workspace.switchToOverview().ensureOneDesk().apply { flingBackward() }
        val desk1Id = overview.currentTask.deskId

        overview = overview.createDesk().apply { flingBackward() }
        val desk2Id = overview.currentTask.deskId

        overview = overview.createDesk().apply { flingBackward() }
        val desk3Id = overview.currentTask.deskId

        // Start from Desk 3
        var launchedDesk =
            overview.currentTask.open().also { startTestActivity(TEST_ACTIVITY_EXTRA) }
        assertWithMessage("The active desk should be Desk 3")
            .that(mLauncher.launcherProcessInfo.activeDeskId)
            .isEqualTo(desk3Id)

        // Quick switch backward
        launchedDesk = launchedDesk.quickSwitchToPreviousApp(ToState.DESK)
        assertWithMessage("The active desk should be Desk 2 after switching backward")
            .that(mLauncher.launcherProcessInfo.activeDeskId)
            .isEqualTo(desk2Id)
        launchedDesk = launchedDesk.quickSwitchToPreviousApp(ToState.DESK)
        assertWithMessage("The active desk should be Desk 1 after switching backward")
            .that(mLauncher.launcherProcessInfo.activeDeskId)
            .isEqualTo(desk1Id)

        // Quick switch forward
        launchedDesk = launchedDesk.quickSwitchToPreviousAppSwipeLeft(ToState.DESK)
        assertWithMessage("The active desk should be Desk 2 after switching forward")
            .that(mLauncher.launcherProcessInfo.activeDeskId)
            .isEqualTo(desk2Id)
        launchedDesk.quickSwitchToPreviousAppSwipeLeft(ToState.DESK)
        assertWithMessage("The active desk should be Desk 3 after switching forward")
            .that(mLauncher.launcherProcessInfo.activeDeskId)
            .isEqualTo(desk3Id)
    }

    @Test
    @PortraitLandscape
    fun testDismissMultipleDesksViaSwipeUpGesture() {
        // There will be 3 desks(including the first default one) in desktop-first mode,
        // or 2 desks otherwise.
        var overview =
            mLauncher.workspace
                .switchToOverview()
                // Create one non-empty desk
                .createAnNonEmptyDesk()
                // Create an empty desk
                .createDesk()

        // Fling to the right-most desk to start dismissing via swipe-up gesture
        overview = overview.apply { flingBackward() }
        for (i in 0 until 2) {
            val task = overview.currentTask
            assertThat(task.isDesktop).isTrue()
            task.dismiss()
        }
    }

    @Test
    @PortraitLandscape
    fun dismissAllFullscreenTasks_thenDesktopIsCentered() {
        // Create DesktopTaskView
        mLauncher.goHome().switchToOverview().moveTestActivityToDesk(TEST_ACTIVITY_2)

        // Create a new task activity to be the focused task
        mLauncher.goHome()
        startTestActivity(TEST_ACTIVITY_EXTRA)

        val overview = mLauncher.goHome().switchToOverview()

        overview.scrollAndGetFirstFullscreenTask()

        // Dismiss all fullscreen tasks
        overview.getTestActivityTask(TEST_ACTIVITY_EXTRA).dismiss()
        overview.getTestActivityTask(TEST_ACTIVITY_1).dismiss()

        // Dismiss DesktopTaskView
        val desktopTask = overview.currentTask
        assertWithMessage("The current task is not a Desktop.").that(desktopTask.isDesktop).isTrue()
        assertThat(overview.getTaskCount()).isEqualTo(1)

        // The last desktop task in desktop-first mode is not dismissible
        if (!mLauncher.launcherProcessInfo.isInDesktopFirstMode) {
            desktopTask.dismiss()
            assertEquals("Still have tasks after dismissing all", 0, recentTaskCount)
        }
    }

    @Test
    @PortraitLandscape
    fun dismissTasks_whenDesktopTask_IsInTheCenter() {
        // Create extra activity to be DesktopTaskView
        startTestActivity(TEST_ACTIVITY_EXTRA, WINDOWING_MODE_FULLSCREEN)

        // Open first fullscreen task and go back to Overview to validate whether it has adjacent
        // tasks in its both sides (grid task on left and desktop tasks at its right side)
        val firstFullscreenTaskOpened =
            mLauncher
                .goHome()
                .switchToOverview()
                .moveTestActivityToDesk(TEST_ACTIVITY_EXTRA)
                .switchToOverview()
                .getTestActivityTask(TEST_ACTIVITY_2)
                .open()

        // Fling to desktop task and dismiss the first fullscreen task to check repositioning of
        // grid tasks.
        val overview = firstFullscreenTaskOpened.switchToOverview().apply { flingBackward() }
        val desktopTask = overview.currentTask
        assertWithMessage("The current task is not a Desktop.").that(desktopTask.isDesktop).isTrue()

        // Get first fullscreen task (previously opened task) then dismiss this task
        overview.getTestActivityTask(TEST_ACTIVITY_2).dismiss()

        if (mLauncher.launcherProcessInfo.isInDesktopFirstMode) {
            // If in desktop-first mode, the last desktop task is not dismissible, so we need to
            // manually dismiss the test activity in the last desktop task and scroll forward to
            // the non-desktop task.
            desktopTask.tapCloseDesktopThumbnailView("TestActivity$TEST_ACTIVITY_EXTRA")
            overview.scrollForwardByOneTask()
        } else {
            // Dismiss DesktopTask to validate whether the new task will take its position
            desktopTask.dismiss()
        }

        // Dismiss last fullscreen task
        overview.getTestActivityTask(TEST_ACTIVITY_1).dismiss()

        val overviewAfterDismiss =
            if (mLauncher.launcherProcessInfo.isInDesktopFirstMode) overview
            else mLauncher.getWorkspace().switchToOverview()
        assertWithMessage("Overview was not empty after dismissing all")
            .that(overviewAfterDismiss.isEmpty())
            .isTrue()
    }

    @Test
    @PortraitLandscape
    fun testDismissDeskViaTaskMenuClearButton() {
        // There will be 3 desks(including the first default one) in desktop-first mode,
        // or 2 desks otherwise.
        var overview =
            mLauncher.workspace
                .switchToOverview()
                // Create an empty desk
                .createDesk()
                // Create a non-empty desk
                .createAnNonEmptyDesk()

        // Fling to the right-most desk to start dismissing via task menu
        overview = overview.apply { flingBackward() }
        for (i in 0 until 2) {
            val task = overview.currentTask
            assertThat(task.isDesktop).isTrue()
            task.dismissViaMenu()
            overview = mLauncher.overview
        }

        assertThat(overview.desktopTasksCount)
            .isEqualTo(if (mLauncher.launcherProcessInfo.isInDesktopFirstMode) 1 else 0)
    }

    private fun startTestActivities() {
        TEST_ACTIVITIES.forEach { startTestActivity(it, WINDOWING_MODE_FULLSCREEN) }
    }

    private fun assertTestAppLaunched(index: Int) {
        assertWithMessage("TestActivity$index not opened in Desktop")
            .that(
                mDevice.wait(
                    Until.hasObject(By.pkg(getAppPackageName()).text("TestActivity$index")),
                    TestConstants.DEFAULT_UI_TIMEOUT,
                )
            )
            .isTrue()
    }

    private fun BaseOverview.moveTestActivityToDesk(activityIndex: Int) =
        apply { scrollAndGetFirstFullscreenTask() }
            .getTestActivityTask(activityIndex)
            .tapMenu()
            .tapDesktopMenuItem()
            .also { assertTestAppLaunched(activityIndex) }

    private fun BaseOverview.createAnNonEmptyDesk() =
        createDesk()
            .apply { flingBackward() }
            .currentTask
            .open()
            .also { startAppFast(CALCULATOR_APP_PACKAGE) }
            .switchToOverview()

    // Ensures there is at least one desktop task. Creates one if there are none.
    private fun BaseOverview.ensureOneDesk(): BaseOverview =
        if (desktopTasksCount > 0) this else createDesk()

    companion object {
        const val TEST_ACTIVITY_1 = 2
        const val TEST_ACTIVITY_2 = 3
        const val TEST_ACTIVITY_EXTRA = 4
        val TEST_ACTIVITIES = listOf(TEST_ACTIVITY_1, TEST_ACTIVITY_2)
        const val CALCULATOR_APP_NAME = "Calculator"
        val CALCULATOR_APP_PACKAGE: String = resolveSystemApp(Intent.CATEGORY_APP_CALCULATOR)
    }
}
