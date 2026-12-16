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

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.TaskKeyUtil
import com.android.systemui.shared.recents.model.Task
import java.util.function.Consumer
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarUIControllerTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val recentsViewInteractor: RecentsViewInteractor = mock()
    private val taskbarUIController =
        object : TaskbarUIController() {
            override fun getRecentsViewInteractor(): RecentsViewInteractor? =
                this@TaskbarUIControllerTest.recentsViewInteractor
        }
    private lateinit var task: Task
    private lateinit var taskKey: Task.TaskKey

    private val itemInfo = WorkspaceItemInfo()

    private val view by lazy { View(context) }

    @Before
    fun setup() {
        taskbarUnitTestRule.activityContext.setUIController(taskbarUIController)

        taskKey =
            TaskKeyUtil.createTaskKey(
                taskId = 1,
                sourceComponent = ComponentName("com.example", "Activity"),
                userId = Process.myUserHandle().identifier,
            )
        val taskInfo = ActivityManager.RecentTaskInfo()
        taskInfo.taskId = 1
        taskInfo.id = 1
        task = Task.from(taskKey, taskInfo, false)
    }

    @Test
    fun moveRunningTaskToSplitSelection_notSameTask_fallback() {
        val initialTaskId = 1
        val clickedTaskId = 2
        whenever(recentsViewInteractor.initialTaskId).thenReturn(initialTaskId)

        val localTaskKey =
            TaskKeyUtil.createTaskKey(
                taskId = clickedTaskId,
                sourceComponent = ComponentName("com.example", "Activity"),
                userId = Process.myUserHandle().identifier,
            )
        val taskInfo = ActivityManager.RecentTaskInfo()
        taskInfo.taskId = clickedTaskId
        taskInfo.id = clickedTaskId
        val localTask = Task.from(localTaskKey, taskInfo, false)

        itemInfo.runtimeStatusFlags =
            itemInfo.runtimeStatusFlags or ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE

        taskbarUIController.moveRunningTaskToSplitSelection(localTask, itemInfo, view)

        verify(recentsViewInteractor)
            .confirmSplitSelect(
                containerTaskView = eq(null),
                task = eq(localTask),
                drawable = anyOrNull(),
                secondView = eq(view),
                thumbnail = anyOrNull(),
                intent = eq(null),
                user = eq(null),
                itemInfo = eq(itemInfo),
            )
    }

    @Test
    fun moveRunningTaskToSplitSelection_sameTask_notMultiInstance_fallback() {
        val initialTaskId = 1
        whenever(recentsViewInteractor.initialTaskId).thenReturn(initialTaskId)
        itemInfo.runtimeStatusFlags =
            itemInfo.runtimeStatusFlags and ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE.inv()

        taskbarUIController.moveRunningTaskToSplitSelection(task, itemInfo, view)

        verify(recentsViewInteractor)
            .confirmSplitSelect(
                containerTaskView = eq(null),
                task = eq(task),
                drawable = anyOrNull(),
                secondView = eq(view),
                thumbnail = anyOrNull(),
                intent = eq(null),
                user = eq(null),
                itemInfo = eq(itemInfo),
            )
    }

    @Test
    fun moveRunningTaskToSplitSelection_sameTask_multiInstance_foundTask() {
        val initialTaskId = 1
        whenever(recentsViewInteractor.initialTaskId).thenReturn(initialTaskId)
        itemInfo.runtimeStatusFlags =
            itemInfo.runtimeStatusFlags or ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE

        val foundTaskInfo = ActivityManager.RecentTaskInfo()
        foundTaskInfo.taskId = 2
        val foundTaskKey = Task.TaskKey(foundTaskInfo)
        val foundTask = Task.from(foundTaskKey, foundTaskInfo, false)

        val captor = argumentCaptor<Consumer<Array<Task?>>>()

        taskbarUIController.moveRunningTaskToSplitSelection(task, itemInfo, view)

        verify(recentsViewInteractor)
            .findLastActiveTasksAndRunCallback(any(), any(), eq(false), captor.capture())

        captor.lastValue.accept(arrayOf<Task?>(foundTask))

        verify(recentsViewInteractor)
            .confirmSplitSelect(
                containerTaskView = eq(null),
                task = eq(foundTask),
                drawable = anyOrNull(),
                secondView = eq(view),
                thumbnail = anyOrNull(),
                intent = eq(null),
                user = eq(null),
                itemInfo = eq(itemInfo),
            )
    }

    @Test
    fun moveRunningTaskToSplitSelection_sameTask_multiInstance_noTaskFound() {
        val initialTaskId = 1
        whenever(recentsViewInteractor.initialTaskId).thenReturn(initialTaskId)
        itemInfo.runtimeStatusFlags =
            itemInfo.runtimeStatusFlags or ItemInfoWithIcon.FLAG_SUPPORTS_MULTI_INSTANCE

        val intent = Intent("test_action")
        itemInfo.intent = intent
        itemInfo.user = Process.myUserHandle()

        val captor = argumentCaptor<Consumer<Array<Task?>>>()

        taskbarUIController.moveRunningTaskToSplitSelection(task, itemInfo, view)

        verify(recentsViewInteractor)
            .findLastActiveTasksAndRunCallback(any(), any(), eq(false), captor.capture())

        captor.lastValue.accept(arrayOfNulls<Task>(1))

        val intentCaptor = argumentCaptor<Intent>()
        verify(recentsViewInteractor)
            .confirmSplitSelect(
                containerTaskView = eq(null),
                task = eq(null),
                drawable = anyOrNull(),
                secondView = eq(view),
                thumbnail = eq(null),
                intent = intentCaptor.capture(),
                user = eq(itemInfo.user),
                itemInfo = eq(itemInfo),
            )

        val capturedIntent = intentCaptor.lastValue
        assert((capturedIntent.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
        assert((capturedIntent.flags and Intent.FLAG_ACTIVITY_MULTIPLE_TASK) != 0)
    }

    @Test
    fun setUserIsNotGoingHome_afterDestroy_doesNotCrash() {
        taskbarUIController.onDestroy()
        taskbarUIController.setUserIsNotGoingHome(true)
    }

    @Test
    fun toggleAllApps_controllersNull_doesNotCrash() {
        val controller = TaskbarUIController()
        // mControllers is null by default when init is not called
        controller.toggleAllApps(true)
        controller.toggleAllApps(false)
    }
}
