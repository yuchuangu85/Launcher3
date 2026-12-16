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

package com.android.quickstep.views

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.statehandlers.DepthController
import com.android.launcher3.util.MSDLPlayerWrapper
import com.android.quickstep.SystemUiProxy
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.google.common.util.concurrent.ListeningExecutorService
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [RecentsDismissUtils]. */
@RunWith(AndroidJUnit4::class)
class RecentsDismissUtilsTest {

    private val recentsView = mock<RecentsView<*, *>>()
    private val systemUiProxy = mock<SystemUiProxy>()
    private val uiHelperExecutor = mock<ListeningExecutorService>()
    private val activityManagerWrapper = mock<ActivityManagerWrapper>()
    private val msdlPlayerWrapper = mock<MSDLPlayerWrapper>()
    private val depthController = mock<DepthController<*, *>>()

    private lateinit var recentsDismissUtils: RecentsDismissUtils

    @Before
    fun setUp() {
        whenever(recentsView.depthController).thenReturn(depthController)

        recentsDismissUtils =
            RecentsDismissUtils(
                recentsView,
                systemUiProxy,
                uiHelperExecutor,
                activityManagerWrapper,
                msdlPlayerWrapper,
            )
    }

    @Test
    fun dismissTask_taskIdNotFound_doesNothing() {
        whenever(recentsView.getTaskViewByTaskId(TASK_ID_1)).thenReturn(null)

        recentsDismissUtils.dismissTask(TASK_ID_1, removeTask = true)

        verify(activityManagerWrapper, never()).removeTask(any())
        verify(recentsView, never()).dismissTaskView(any(), any())
    }

    @Test
    fun dismissTask_standardTaskView_callsDismissTaskView() {
        val taskView = mock<TaskView>()
        whenever(recentsView.getTaskViewByTaskId(TASK_ID_1)).thenReturn(taskView)
        whenever(taskView.isBeingDismissed).thenReturn(false)

        recentsDismissUtils.dismissTask(TASK_ID_1, removeTask = true)

        verify(recentsView).dismissTaskView(taskView, true)
    }

    @Test
    fun dismissTask_standardTaskView_isBeingDismissed_doesNothing() {
        val taskView = mock<TaskView>()
        whenever(recentsView.getTaskViewByTaskId(TASK_ID_1)).thenReturn(taskView)
        whenever(taskView.isBeingDismissed).thenReturn(true)

        recentsDismissUtils.dismissTask(TASK_ID_1, removeTask = true)

        verify(recentsView, never()).dismissTaskView(any(), any())
    }

    @Test
    fun dismissTask_desktopTaskView_notRemoveTask_removesFromExplodedViewOnly() {
        val desktopTaskView = mock<DesktopTaskView>()
        whenever(recentsView.getTaskViewByTaskId(TASK_ID_1)).thenReturn(desktopTaskView)

        recentsDismissUtils.dismissTask(TASK_ID_1, removeTask = false)

        verify(desktopTaskView).removeTaskFromExplodedView(TASK_ID_1)
        verify(activityManagerWrapper, never()).removeTask(any())
    }

    @Test
    fun dismissTask_desktopTaskView_notRunningTask_removeTask_removesTaskAndView() {
        val desktopTaskView = mock<DesktopTaskView>()
        whenever(recentsView.getTaskViewByTaskId(TASK_ID_1)).thenReturn(desktopTaskView)
        whenever(desktopTaskView.isRunningTask).thenReturn(false)

        recentsDismissUtils.dismissTask(TASK_ID_1, removeTask = true)

        verify(desktopTaskView).removeTaskFromExplodedView(TASK_ID_1)
        verify(activityManagerWrapper).removeTask(TASK_ID_1)
    }

    private companion object {
        private const val TASK_ID_1 = 101
    }
}
