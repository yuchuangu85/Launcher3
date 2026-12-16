/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.quickstep

import android.platform.test.rule.AllowedDevices
import android.platform.test.rule.DeviceProduct
import com.android.launcher3.util.rule.ScreenRecordRule
import com.android.launcher3.util.ui.BaseLauncherTaplTest.AllowInRecentsSurfaceTests
import com.android.quickstep.TaskbarModeSwitchRule.TaskbarModeSwitch
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test

@AllowInRecentsSurfaceTests
@AllowedDevices(allowed = [DeviceProduct.TANGORPRO, DeviceProduct.CF_TABLET])
class TaplTaskbarPinningTest : AbstractTaplTestsTaskbar() {

    @get:Rule val screenRecordRule = ScreenRecordRule()

    override fun tearDown() {
        clearAllRecentTasks()
        mLauncher.launcherProcessInfo.clearLauncherData()
        super.tearDown()
    }

    @Test
    @TaskbarModeSwitch(mode = TaskbarModeSwitchRule.Mode.TRANSIENT)
    fun testPinningUnpinningTransientTaskbar_whenInOverview() {
        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isTrue()
        // Pinning
        mLauncher.goHome().switchToOverview().apply {
            taskbar!!.toggleAlwaysShowTaskbarOption()
            assertTaskbarVisible()
        }
        mLauncher.goHome()

        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isFalse()

        // unpinning
        mLauncher.goHome().switchToOverview().apply {
            taskbar!!.toggleAlwaysShowTaskbarOption()
            assertTaskbarVisible()
        }
        mLauncher.goHome()

        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isTrue()
    }

    @Test
    @TaskbarModeSwitch(mode = TaskbarModeSwitchRule.Mode.TRANSIENT)
    fun testPinningUnpinningTransientTaskbar_whenInApp() {
        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isTrue()

        // Pinning
        mLauncher.launchedAppState.taskbar.toggleAlwaysShowTaskbarOption()
        mLauncher.goHome()

        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isFalse()

        // unpinning
        startAppFast(CALCULATOR_APP_PACKAGE)
        mLauncher.launchedAppState.taskbar.toggleAlwaysShowTaskbarOption()
        mLauncher.goHome()

        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isTrue()
    }

    @Test
    @TaskbarModeSwitch(mode = TaskbarModeSwitchRule.Mode.TRANSIENT)
    fun testPinningUnpinningTransientTaskbar_whenInDesktopMode() {
        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isTrue()
        mLauncher.goHome().switchToOverview().currentTask.tapMenu().tapDesktopMenuItem()
        assertThat(mLauncher.launcherProcessInfo.isTransientTaskbar).isFalse()
        mLauncher.launchedAppState.apply {
            // unpinning
            taskbar.toggleAlwaysShowTaskbarOption()
            assertTaskbarHidden()
            // pinning
            hoverScreenBottomEdgeToUnstashTaskbar()
            taskbar.toggleAlwaysShowTaskbarOption()
            assertTaskbarVisible()
        }
    }
}
