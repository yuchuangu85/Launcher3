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

import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.platform.test.annotations.LargeTest
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.tapl.ImplicitCheck.Companion.of
import com.android.launcher3.tapl.ImplicitCheck.HOMESCREEN
import com.android.launcher3.tapl.ImplicitCheck.OVERVIEW
import com.android.launcher3.util.rule.ScreenRecordRule.ScreenRecord
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests
import com.android.quickstep.AbstractQuickStepTest
import com.android.quickstep.util.ExternalDisplayTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
@AllowInRecentsSurfaceTests
class TaplOverviewExternalDisplayTest : AbstractQuickStepTest() {

    @Before
    override fun setUp() {
        mLauncher.enabledImplicitChecks = of(OVERVIEW, HOMESCREEN)
        super.setUp()
        clearAllRecentTasks()
        startTestActivity(2, WINDOWING_MODE_FREEFORM)
        startTestActivity(3, WINDOWING_MODE_FREEFORM)
    }

    @Test
    @ExternalDisplayTest
    @ScreenRecord // b/512846486
    fun testOpeningCurrentTaskFromOverview() {
        val task = baseContainer.switchToOverview().currentTask
        assertThat(task).isNotNull()
        assertThat(task.open()).isNotNull()
        assertTestActivityIsRunning(3, "Test Activity didn't open from Overview")
    }

    @Test
    @ExternalDisplayTest
    @ScreenRecord // b/512846486
    fun testStartAppsAndGoToOverview() {
        mLauncher.launchedAppState.switchToOverview()
        assertThat(mLauncher.launcherProcessInfo.recentTasks.size).isEqualTo(2)
    }

    @Test
    @ExternalDisplayTest
    @ScreenRecord // b/512846486
    fun testDismissAllTasksFromOverview() {
        baseContainer.switchToOverview().dismissAllTasks()
        assertThat(mLauncher.launcherProcessInfo.recentTasks).isEmpty()
    }
}
