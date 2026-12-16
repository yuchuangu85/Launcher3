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

package com.android.launcher3.taskbar

import android.content.Intent
import android.content.Intent.FLAG_ACTIVITY_NEW_TASK
import android.content.Intent.URI_INTENT_SCHEME
import android.graphics.Color
import androidx.core.graphics.drawable.toDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Utilities
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageIcon
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageInfo
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageProvider.Companion.EXTRA_IS_FULL_SCREEN
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageProvider.Companion.REMOTE_APPS_INTENT_ACTION
import com.android.launcher3.taskbar.remoteapps.TaskbarRemoteAppsButtonContainer
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.google.common.truth.Truth.assertThat
import kotlin.test.Test
import org.junit.Before
import org.junit.Rule
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.inOrder
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.stubbing.OngoingStubbing

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskbarViewCallbacksTest {

    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 4) val taskbarModeRule = TaskbarModeRule(context)

    private lateinit var activityContext: TaskbarActivityContext
    private lateinit var callbacks: TaskbarViewCallbacks
    private lateinit var controllers: TaskbarControllers

    @Before
    fun setUp() {
        activityContext = spy(taskbarUnitTestRule.activityContext)
        controllers = activityContext.controllers
        callbacks = getOnTaskbarUiThread {
            TaskbarViewCallbacks(activityContext, controllers, mock<TaskbarView>())
        }
    }

    @Test
    fun testTriggerRemoteAppsButtonClick() {
        testTriggerRemoteAppsButtonClick(
            isFullScreen = false,
            isInOverviewUi = false,
            recentsViewInteractor = null,
        )
    }

    @Test
    fun testTriggerRemoteAppsButtonClick_inFullScreen() {
        testTriggerRemoteAppsButtonClick(
            isFullScreen = true,
            isInOverviewUi = false,
            recentsViewInteractor = null,
        )
    }

    @Test
    fun testTriggerRemoteAppsButtonClick_inOverviewUi() {
        testTriggerRemoteAppsButtonClick(
            isFullScreen = false,
            isInOverviewUi = true,
            recentsViewInteractor = null,
        )
    }

    @Test
    fun testTriggerRemoteAppsButtonClick_inOverviewUi_withRecentsViewInteractor() {
        val recentsViewInteractor =
            mock<RecentsViewInteractor> {
                on { switchToScreenshot(any()) } doRunArgAtIndex 0
                on { finishRecentsAnimation(any(), any(), any()) } doRunArgAtIndex 2
            }

        testTriggerRemoteAppsButtonClick(
            isFullScreen = false,
            isInOverviewUi = true,
            recentsViewInteractor = recentsViewInteractor,
        )

        inOrder(controllers.uiController, recentsViewInteractor) {
            verify(controllers.uiController).setSkipNextRecentsAnimEnd()
            verify(recentsViewInteractor).switchToScreenshot(any())
            verify(recentsViewInteractor).finishRecentsAnimation(eq(true), eq(false), any())
        }
    }

    private fun testTriggerRemoteAppsButtonClick(
        isFullScreen: Boolean,
        isInOverviewUi: Boolean,
        recentsViewInteractor: RecentsViewInteractor?,
    ) {
        // Mock activity context.
        activityContext.stub {
            doNothing().whenever(it).startActivity(any())
            doReturn(!isFullScreen).whenever(it).isTaskbarShowingDesktopTasks
        }

        // Mock package info.
        val icon = RemoteAppsPackageIcon(Color.RED.toDrawable().constantState!!, false)
        val intent = Intent(REMOTE_APPS_INTENT_ACTION).addFlags(FLAG_ACTIVITY_NEW_TASK)
        val packageInfo = RemoteAppsPackageInfo(icon, intent, "label", emptyList())

        // Mock remote apps button.
        val (remoteAppsButton, remoteAppsButtonBounds) =
            getOnTaskbarUiThread {
                TaskbarRemoteAppsButtonContainer(activityContext)
                    .apply { update(packageInfo) }
                    .apply { layout(1, 2, 3, 4) }
                    .let { Pair(it, Utilities.getViewBounds(it)) }
            }

        // Mock UI controller.
        controllers.uiController =
            mock<TaskbarUIController> {
                on { it.isInOverviewUi } doReturn isInOverviewUi
                on { it.recentsViewInteractor } doReturn recentsViewInteractor
            }

        // Trigger button click.
        runOnTaskbarUiThreadSync { callbacks.triggerRemoteAppsButtonClick(remoteAppsButton) }

        // Verify intent.
        with(argumentCaptor<Intent>()) {
            verify(activityContext).startActivity(capture())
            assertThat(firstValue).isNotNull()
            assertThat(firstValue.toUri(URI_INTENT_SCHEME))
                .isEqualTo(
                    Intent(intent)
                        .putExtra(EXTRA_IS_FULL_SCREEN, isFullScreen)
                        .apply { sourceBounds = remoteAppsButtonBounds }
                        .toUri(URI_INTENT_SCHEME)
                )
        }
    }

    private infix fun <T> OngoingStubbing<T>.doRunArgAtIndex(index: Int) = doAnswer {
        it.getArgument<Runnable>(index).run()
        null
    }
}
