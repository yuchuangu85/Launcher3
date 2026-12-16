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

package com.android.launcher3.taskbar.remoteapps

import android.content.Intent
import android.graphics.Color
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
@EnableFlags(Flags.FLAG_ENABLE_TASKBAR_REMOTE_APPS)
class TaskbarRemoteAppsControllerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private lateinit var packageProvider: RemoteAppsPackageProvider

    private val controller by taskbarUnitTestRule.delegate { it.taskbarRemoteAppsController.get() }

    @Before
    fun setUp() {
        packageProvider = context.base.appComponent.remoteAppsPackageProvider
    }

    @Test
    fun controller_canBeCreated() {
        assertThat(controller).isNotNull()
    }

    @Test
    fun packageAvailabilityChanged_updatesVisibility() {
        val controllers = taskbarUnitTestRule.activityContext.controllers
        runOnTaskbarUiThreadSync {
            val icon = RemoteAppsPackageIcon(TEST_ICON, isMonochrome = false)
            val packageInfo = RemoteAppsPackageInfo(icon, Intent(), TEST_LABEL, emptyList())
            controllers.taskbarViewController.updateRemoteAppsButton(packageInfo)
        }

        val container = controllers.taskbarViewController.remoteAppsButtonContainer
        assertThat(container).isNotNull()
        assertThat(container?.parent).isNotNull()
    }

    private companion object {
        const val TEST_LABEL = "Remote App"
        val TEST_ICON = Color.RED.toDrawable().constantState!!
    }
}
