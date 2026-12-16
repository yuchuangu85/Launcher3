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
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
@EnableFlags(Flags.FLAG_ENABLE_TASKBAR_REMOTE_APPS)
class TaskbarRemoteAppsButtonContainerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 3) val taskbarModeRule = TaskbarModeRule(context)

    private val packageProvider by lazy { context.base.appComponent.remoteAppsPackageProvider }
    private lateinit var buttonContainer: TaskbarRemoteAppsButtonContainer

    @Before
    fun setUp() {
        doReturn(listOf(createResolveInfo()))
            .whenever(context.base.packageManager)
            .queryIntentActivities(any<Intent>(), any<Int>())

        packageProvider.update()
        UI_HELPER_EXECUTOR.submit {}.get()

        doReturn(ApplicationInfo().apply { packageName = TEST_PACKAGE })
            .whenever(context.base.packageManager)
            .getApplicationInfo(eq(TEST_PACKAGE), any<Int>())

        runOnTaskbarUiThreadSync {
            buttonContainer = TaskbarRemoteAppsButtonContainer(taskbarUnitTestRule.activityContext)

            // NOTE: Needed to associate a display with the view.
            taskbarUnitTestRule.activityContext.dragLayer.addView(buttonContainer)
        }
    }

    @After
    fun tearDown() {
        buttonContainer?.run {
            runOnTaskbarUiThreadSync {
                taskbarUnitTestRule.activityContext.dragLayer.removeView(this)
            }
        }
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    fun testClickListener() {
        val callbacks = mock<TaskbarViewCallbacks>()

        runOnTaskbarUiThreadSync {
            buttonContainer.setUpCallbacks(callbacks)
            buttonContainer.performClick()
        }

        verify(callbacks).triggerRemoteAppsButtonClick(buttonContainer)
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    fun testUpdateActivated() {
        // Case: Initial state.
        assertThat(buttonContainer.isActivated).isFalse()

        // Case: Task on different display.
        val taskId = 1
        var displayId = buttonContainer.display.displayId + 1
        updatePackageInfo(taskList = listOf(RemoteAppsPackageTask(taskId, displayId)))
        assertThat(buttonContainer.isActivated).isFalse()

        // Case: Task on same display.
        displayId = buttonContainer.display.displayId
        updatePackageInfo(taskList = listOf(RemoteAppsPackageTask(taskId, displayId)))
        assertThat(buttonContainer.isActivated).isTrue()

        // Case: No task.
        updatePackageInfo(taskList = emptyList())
        assertThat(buttonContainer.isActivated).isFalse()
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    fun testUpdateTheme() {
        assertThat(buttonContainer.background).isNull()
        assertThat(buttonContainer.backgroundTintList).isNull()
        assertThat(buttonContainer.foregroundTintList).isNull()

        var isMonochrome = true
        var icon = RemoteAppsPackageIcon(TEST_ICON, isMonochrome)
        updatePackageInfo(icon = icon)

        assertThat(buttonContainer.background).isNotNull()
        assertThat(buttonContainer.backgroundTintList).isNotNull()
        assertThat(buttonContainer.foregroundTintList).isNotNull()

        isMonochrome = false
        icon = RemoteAppsPackageIcon(TEST_ICON, isMonochrome)
        updatePackageInfo(icon = icon)

        assertThat(buttonContainer.background).isNull()
        assertThat(buttonContainer.backgroundTintList).isNull()
        assertThat(buttonContainer.foregroundTintList).isNull()
    }

    private fun updatePackageInfo(
        icon: RemoteAppsPackageIcon = RemoteAppsPackageIcon(TEST_ICON, isMonochrome = false),
        intent: Intent = Intent(),
        label: CharSequence = TEST_LABEL,
        taskList: List<RemoteAppsPackageTask> = emptyList(),
    ): RemoteAppsPackageInfo {
        val packageInfo = RemoteAppsPackageInfo(icon, intent, label, taskList)
        runOnTaskbarUiThreadSync { buttonContainer.update(packageInfo) }
        return packageInfo
    }

    private fun createResolveInfo() =
        ResolveInfo().apply {
            activityInfo =
                ActivityInfo().apply {
                    packageName = TEST_PACKAGE
                    name = TEST_ACTIVITY
                    applicationInfo = ApplicationInfo().apply { packageName = TEST_PACKAGE }
                }
        }

    private companion object {
        const val TEST_PACKAGE = "com.test.package"
        const val TEST_ACTIVITY = "TestActivity"
        const val TEST_LABEL = "Remote App"
        val TEST_ICON = Color.RED.toDrawable().constantState!!
    }
}
