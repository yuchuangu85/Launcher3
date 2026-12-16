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

import android.app.ActivityOptions
import android.app.StatusBarManager
import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.app.WindowConfiguration.WINDOWING_MODE_UNDEFINED
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherApps
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import android.window.RemoteTransition
import androidx.lifecycle.LifecycleEventObserver
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags.FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK
import com.android.launcher3.Flags.FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS
import com.android.launcher3.LauncherSettings
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.TaskItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.shortcuts.ShortcutKey
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.TaskbarStashController.FLAG_IN_APP
import com.android.launcher3.taskbar.rules.MockedRecentsModelHelper
import com.android.launcher3.taskbar.rules.SandboxParams
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.DESKTOP_TASKBAR
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext_ModifiedComponent
import com.android.launcher3.util.DaggerSingletonObject
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.util.NavigationMode
import com.android.launcher3.util.TaskKeyUtil
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.quickstep.RecentsModel
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SlideInRemoteTransition
import com.android.quickstep.util.SplitTask
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.recents.model.Task.TaskKey
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_QUICK_ACTIONS_SHOWING
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.window.flags.Flags
import com.android.wm.shell.shared.bubbles.FakeBubbleFeatureConfig
import com.android.wm.shell.shared.desktopmode.DesktopModeTransitionSource
import com.android.wm.shell.shared.desktopmode.DesktopState
import com.android.wm.shell.shared.desktopmode.FakeDesktopState
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Assert
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = TaskbarWindowSandboxContext_ModifiedComponent::class)
class TaskbarActivityContextTest {

    private val mockRecentsModelHelper: MockedRecentsModelHelper = MockedRecentsModelHelper()
    private val fakeDesktopState: FakeDesktopState = FakeDesktopState()
    private lateinit var systemUiProxy: SystemUiProxy

    @BindValue val recentsModel: RecentsModel by mockRecentsModelHelper
    @BindValue val activityManagerWrapper: ActivityManagerWrapper = mock()
    @BindValue val desktopState: DesktopState = fakeDesktopState

    private var originalTopTaskTrackerInstance: DaggerSingletonObject<TopTaskTracker>? = null
    private lateinit var mockCachedTaskInfo: TopTaskTracker.CachedTaskInfo
    private lateinit var mockTopTaskTracker: TopTaskTracker

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()

    @get:Rule(order = 1)
    val context =
        TaskbarWindowSandboxContext.create(
            params =
                SandboxParams(builderBase = mutatedComponentBuilder()) {
                    systemUiProxy = it.systemUiProxy
                }
        )
    @get:Rule(order = 2) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 4) val animatorTestRule = TaskbarAnimatorTestRule(this)

    private val activityContext by taskbarUnitTestRule::activityContext
    private val mockRecentsViewInteractor: RecentsViewInteractor = mock()
    private val uiController: TaskbarUIController = mock {
        on { recentsViewInteractor } doReturn mockRecentsViewInteractor
    }
    private val desktopVisibilityController: DesktopVisibilityController
        get() = DesktopVisibilityController.INSTANCE[context]

    private lateinit var spiedActivityContext: Context
    private lateinit var launcherAppsService: LauncherApps

    @Before
    fun setUp() {
        mockCachedTaskInfo = mock()
        mockTopTaskTracker = mock {
            on { getCachedTopTask(any<Boolean>(), any<Int>()) } doReturn mockCachedTaskInfo
            on { getRunningSplitTaskIds(any<Int>()) } doReturn intArrayOf()
        }
        originalTopTaskTrackerInstance = TopTaskTracker.INSTANCE
        TopTaskTracker.INSTANCE = mock { on { get(any()) } doReturn mockTopTaskTracker }

        activityContext.setUIController(uiController)

        spiedActivityContext =
            checkNotNull(
                    taskbarUnitTestRule.taskbarManager.getPerDisplayResourceForTest(
                        context.displayId
                    )
                )
                .windowContext
        launcherAppsService = context.base.spyServiceForChildren<LauncherApps>()
    }

    @After
    fun tearDown() {
        originalTopTaskTrackerInstance?.let { TopTaskTracker.INSTANCE = it }
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @DisableFlags(com.android.window.flags.Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH)
    fun recentFullscreenAppTaskbarIconClicked_onFreeFormDisplay_resumesRecentTask() {
        whenever(activityManagerWrapper.startActivityFromRecents(any<TaskKey>(), any()))
            .thenReturn(true)
        val singleFullscreenTask = SingleTask(createTask("fakePackage1", WINDOWING_MODE_FULLSCREEN))
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        mockRecentsModelHelper.updateRecentTasks(
            listOf(
                SingleTask(createTask("fakePackage2", WINDOWING_MODE_FULLSCREEN)),
                singleFullscreenTask,
            )
        )

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val taskKeyCaptor = argumentCaptor<TaskKey>()
        val activityOptionsCaptor = argumentCaptor<ActivityOptions>()
        verify(activityManagerWrapper)
            .startActivityFromRecents(taskKeyCaptor.capture(), activityOptionsCaptor.capture())
        assertSame(singleFullscreenTask.task.key, taskKeyCaptor.lastValue)
        Assert.assertTrue(
            activityOptionsCaptor.lastValue.remoteTransition.remoteTransition
                is SlideInRemoteTransition
        )

        verify(systemUiProxy, never()).showDesktopApp(any(), any(), any())
        verify(systemUiProxy, never()).startLaunchIntentTransition(any(), any(), any())
        verify(spiedActivityContext, never()).startActivity(any<Intent>(), any<Bundle>())
        verify(launcherAppsService, never())
            .startMainActivity(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH)
    fun recentFullscreenAppTaskbarIconClicked_onFreeFormDisplay_doNotSlideIn() {
        val singleFullscreenTask = SingleTask(createTask("fakePackage1"))
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        mockRecentsModelHelper.updateRecentTasks(
            listOf(SingleTask(createTask("fakePackage2")), singleFullscreenTask)
        )

        val spyActivityContext = spy(activityContext)
        whenever(spyActivityContext.isInDesktopMode).thenReturn(true)

        runOnTaskbarUiThreadSync {
            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val taskKeyCaptor = argumentCaptor<TaskKey>()
        val activityOptionsCaptor = argumentCaptor<ActivityOptions>()
        verify(activityManagerWrapper)
            .startActivityFromRecents(taskKeyCaptor.capture(), activityOptionsCaptor.capture())
        assertSame(singleFullscreenTask.task.key, taskKeyCaptor.lastValue)
        assertThat(activityOptionsCaptor.lastValue.remoteTransition).isNull()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH)
    fun recentFullscreenAppTaskbarIconClicked_onFreeFormDisplay_notInDesktopMode_slideIn() {
        val spyActivityContext = spy(activityContext)
        whenever(spyActivityContext.isInDesktopMode).thenReturn(false)

        val singleFullscreenTask = SingleTask(createTask("fakePackage1"))
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        mockRecentsModelHelper.updateRecentTasks(
            listOf(SingleTask(createTask("fakePackage2")), singleFullscreenTask)
        )

        runOnTaskbarUiThreadSync {
            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val taskKeyCaptor = argumentCaptor<TaskKey>()
        val activityOptionsCaptor = argumentCaptor<ActivityOptions>()
        verify(activityManagerWrapper)
            .startActivityFromRecents(taskKeyCaptor.capture(), activityOptionsCaptor.capture())
        assertSame(singleFullscreenTask.task.key, taskKeyCaptor.lastValue)
        Assert.assertTrue(
            activityOptionsCaptor.lastValue.remoteTransition.remoteTransition
                is SlideInRemoteTransition
        )
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH,
        Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
    )
    fun runningFullscreenTaskbarIconClicked_onFreeFormDisplay_doNotSlideIn() {
        val singleFullscreenTask = SingleTask(createTask("fakePackage1", WINDOWING_MODE_FULLSCREEN))
        val icon = View(context).apply { tag = singleFullscreenTask }

        val spyActivityContext = spy(activityContext)
        doReturn(true).whenever(spyActivityContext).isInDesktopMode()

        runOnTaskbarUiThreadSync {
            spyActivityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        val taskKeyCaptor = argumentCaptor<Int>()
        val remoteTransitionCaptor = argumentCaptor<RemoteTransition>()
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
        verify(systemUiProxy)
            .moveToFullscreen(
                taskKeyCaptor.capture(),
                eq(DesktopModeTransitionSource.TASKBAR),
                remoteTransitionCaptor.capture(),
            )
        assertSame(singleFullscreenTask.task.key.id, taskKeyCaptor.lastValue)
        assertThat(remoteTransitionCaptor.lastValue).isNull()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH,
        Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
    )
    fun runningSplitTaskbarIconClicked_onFreeFormDisplay_doNotSlideIn() {
        val leftTask = createTask("splitTaskLeft", WINDOWING_MODE_FULLSCREEN)
        val rightTask = createTask("splitTaskRight", WINDOWING_MODE_FULLSCREEN)
        val splitTask = SplitTask(leftTask, rightTask, null)
        val icon = View(context).apply { tag = splitTask }

        val spyActivityContext = spy(activityContext)
        doReturn(true).whenever(spyActivityContext).isInDesktopMode()

        runOnTaskbarUiThreadSync {
            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val taskCaptor = argumentCaptor<SplitTask>()
        val transitionCaptor = argumentCaptor<RemoteTransition>()
        verify(uiController).launchSplitTasks(taskCaptor.capture(), transitionCaptor.capture())
        assertThat(taskCaptor.lastValue).isEqualTo(splitTask)
        assertThat(transitionCaptor.lastValue).isNull()
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        Flags.FLAG_ENABLE_TASKBAR_DESK_TO_FULLSCREEN_SWITCH,
        Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
    )
    fun runningFullscreenTaskbarIconClicked_onEmptyHomeFreeformDisplay_doNotSlideIn() {
        val singleFullscreenTask = SingleTask(createTask("fakePackage1", WINDOWING_MODE_FULLSCREEN))
        val icon = View(context).apply { tag = singleFullscreenTask }

        val spyActivityContext = spy(activityContext)
        doReturn(false).whenever(spyActivityContext).isInDesktopMode()
        doReturn(true).whenever(spyActivityContext).showDesktopTaskbarForFreeformDisplay()
        whenever(uiController.isOnHomeScreen).thenReturn(true)

        runOnTaskbarUiThreadSync {
            spyActivityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        val taskKeyCaptor = argumentCaptor<Int>()
        val remoteTransitionCaptor = argumentCaptor<RemoteTransition>()
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
        verify(systemUiProxy)
            .moveToFullscreen(
                taskKeyCaptor.capture(),
                eq(DesktopModeTransitionSource.TASKBAR),
                remoteTransitionCaptor.capture(),
            )
        assertSame(singleFullscreenTask.task.key.id, taskKeyCaptor.lastValue)
        assertThat(remoteTransitionCaptor.lastValue).isNull()
    }

    /**
     * Verifies that clicking a taskbar icon for an app already running while in desktop mode
     * correctly uses the Shell's activateDesk API.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClicked_runningFreeformTask_activatesDesk() {
        val task = createTask("freeformapppackage", WINDOWING_MODE_FREEFORM)
        val desktopTask = DesktopTask(deskId = 0, context.displayId, listOf(task))
        val icon = View(context).apply { tag = SingleTask(desktopTask.tasks.last()) }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(systemUiProxy)
            .activateDesk(
                eq(0),
                anyOrNull(),
                eq(task.key.id),
                eq(DesktopModeTransitionSource.TASKBAR),
            )
        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
    }

    /**
     * Verifies that clicking an All Apps icon for an app already running while in desktop mode
     * activates the desk and does not minimize the app.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS)
    fun onTaskbarIconClicked_allAppsAppInfo_runningFreeformTask_activatesDesk_doesNotMinimize() {
        val task = createTask("freeformapppackage", WINDOWING_MODE_FREEFORM)
        val desktopTask = DesktopTask(deskId = 0, context.displayId, listOf(task))
        val appInfo =
            AppInfo().apply {
                intent = task.key.baseIntent
                componentName = task.key.component
                container = LauncherSettings.Favorites.CONTAINER_ALL_APPS
            }
        val icon = View(context).apply { tag = appInfo }

        whenever(mockCachedTaskInfo.topGroupedTaskContainsTask(task.key.id)).thenReturn(true)

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(systemUiProxy)
            .activateDesk(
                eq(0),
                anyOrNull(),
                eq(task.key.id),
                eq(DesktopModeTransitionSource.TASKBAR),
            )
        verify(systemUiProxy, never()).minimizeDesktopApp(any())
        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
    }

    /**
     * Verifies that clicking a search result icon for an app already running while in desktop mode
     * activates the desk and does not minimize the app.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS)
    fun onTaskbarIconClicked_searchResultAppInfo_runningFreeformTask_activatesDesk_doesNotMinimize() {
        val task = createTask("freeformapppackage", WINDOWING_MODE_FREEFORM)
        val desktopTask = DesktopTask(deskId = 0, context.displayId, listOf(task))
        val appInfo =
            AppInfo().apply {
                intent = task.key.baseIntent
                componentName = task.key.component
                container = LauncherSettings.Favorites.EXTENDED_CONTAINERS
            }
        val icon = View(context).apply { tag = appInfo }

        whenever(mockCachedTaskInfo.topGroupedTaskContainsTask(task.key.id)).thenReturn(true)

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(systemUiProxy)
            .activateDesk(
                eq(0),
                anyOrNull(),
                eq(task.key.id),
                eq(DesktopModeTransitionSource.TASKBAR),
            )
        verify(systemUiProxy, never()).minimizeDesktopApp(any())
        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
    }

    /**
     * Verifies that clicking a hotseat icon for an app already running as the top task while in
     * desktop mode minimizes the desktop app.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_TASKBAR_ICON_DESKTOP_CLICKS)
    fun onTaskbarIconClicked_hotseatAppInfo_runningTopFreeformTask_minimizesDesktopApp() {
        val task = createTask("freeformapppackage", WINDOWING_MODE_FREEFORM)
        val desktopTask = DesktopTask(deskId = 0, context.displayId, listOf(task))
        val appInfo =
            AppInfo().apply {
                intent = task.key.baseIntent
                componentName = task.key.component
                container = LauncherSettings.Favorites.CONTAINER_HOTSEAT
            }
        val icon = View(context).apply { tag = appInfo }

        whenever(mockCachedTaskInfo.topGroupedTaskContainsTask(task.key.id)).thenReturn(true)

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(systemUiProxy).minimizeDesktopApp(eq(task.key.id))
        verify(systemUiProxy, never()).activateDesk(any(), anyOrNull(), any(), any())
        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
    }

    /**
     * Verifies that clicking a taskbar icon for an app already running in desktop while in
     * fullscreen mode does not provide custom (remote) slide in animation.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        com.android.window.flags.Flags.FLAG_ENABLE_SHELL_SLIDE_IN_FOR_RUNNING_TASK_FROM_TASKBAR,
    )
    fun onTaskbarIconClicked_runningFreeformTask_fromFullscreen_shellSlideInEnabled_transitionIsNull() {
        val task = createTask("freeformapppackage", WINDOWING_MODE_FREEFORM)
        val desktopTask = DesktopTask(deskId = 0, context.displayId, listOf(task))
        val icon = View(context).apply { tag = SingleTask(desktopTask.tasks.last()) }

        val spyActivityContext = spy(activityContext)
        whenever(spyActivityContext.isInDesktopMode).thenReturn(false)

        runOnTaskbarUiThreadSync {
            spyActivityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(desktopTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            spyActivityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(systemUiProxy)
            .activateDesk(
                eq(0),
                /* transition = */ eq(null),
                eq(task.key.id),
                eq(DesktopModeTransitionSource.TASKBAR),
            )
    }

    /**
     * Verifies that clicking a taskbar icon with a [TaskItemInfo] tag for an app already running in
     * fullscreen while in desktop mode correctly uses the moveToFullscreen API.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClicked_runningFullscreenTaskItemInfo_movedToFullscreen() {
        val task = createTask("fullscreenapppackage", WINDOWING_MODE_FULLSCREEN)
        val singleFullscreenTask = SingleTask(task)
        val workspaceItemInfo = WorkspaceItemInfo().apply { intent = task.key.baseIntent }
        val taskItemInfo = TaskItemInfo(task.key.id, workspaceItemInfo)
        val icon = View(context).apply { tag = taskItemInfo }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
        verify(systemUiProxy)
            .moveToFullscreen(eq(task.key.id), eq(DesktopModeTransitionSource.TASKBAR), anyOrNull())
    }

    /**
     * Verifies that clicking a taskbar icon for an app already running in fullscreen while in
     * desktop mode correctly uses the moveToFullscreen API.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClicked_runningFullscreenTask_movedToFullscreen() {
        val task = createTask("fullscreenapppackage", WINDOWING_MODE_FULLSCREEN)
        val singleFullscreenTask = SingleTask(task)
        val icon = View(context).apply { tag = singleFullscreenTask }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }
        // Starting an activity is posted to the UI helper executor, so we need to wait until it
        // processes the request.
        UI_HELPER_EXECUTOR.waitForIdleSync()

        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())
        verify(systemUiProxy)
            .moveToFullscreen(eq(task.key.id), eq(DesktopModeTransitionSource.TASKBAR), anyOrNull())
    }

    /**
     * Verifies that when two unpinned apps are in a split-pair, clicking either icon in the Recents
     * section correctly launches the combined split-screen session.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClickedOnDesktopModeTaskbar_forRunningSplitTask_startsSplitScreen() {
        val leftTask = createTask("splitTaskLeft", WINDOWING_MODE_FULLSCREEN)
        val rightTask = createTask("splitTaskRight", WINDOWING_MODE_FULLSCREEN)
        val splitTask = SplitTask(leftTask, rightTask, null)

        val leftIcon = View(context).apply { tag = SingleTask(leftTask) }
        val rightIcon = View(context).apply { tag = SingleTask(rightTask) }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(splitTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(leftIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(rightIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())

        val taskCaptor = argumentCaptor<SplitTask>()
        verify(uiController, times(2)).launchSplitTasks(taskCaptor.capture(), anyOrNull())
        assertThat(taskCaptor.firstValue).isEqualTo(splitTask)
        assertThat(taskCaptor.secondValue).isEqualTo(splitTask)
    }

    /**
     * Verifies that when a pinned app (Hotseat) and an unpinned app are in a split-pair, clicking
     * either the pinned or the unpinned icon correctly launches the combined split-screen session.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClickedOnDesktopModeTaskbar_pinnedItemWithSplitTask_startsSplitScreen() {
        val leftTask = createTask("splitTaskLeft", WINDOWING_MODE_FULLSCREEN)
        val rightTask = createTask("splitTaskRight", WINDOWING_MODE_FULLSCREEN)
        val splitTask = SplitTask(leftTask, rightTask, null)

        val unpinnedIcon = View(context).apply { tag = SingleTask(leftTask) }
        val workspaceItemInfo = WorkspaceItemInfo().apply { intent = rightTask.key.baseIntent }
        val taskItemInfo = TaskItemInfo(rightTask.key.id, workspaceItemInfo)
        val pinnedIcon = View(context).apply { tag = taskItemInfo }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(splitTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(unpinnedIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(pinnedIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(systemUiProxy, never()).showDesktopApp(any(), anyOrNull(), any())
        verify(systemUiProxy, never()).moveToFullscreen(any(), any(), anyOrNull())
        verify(activityManagerWrapper, never())
            .startActivityFromRecents(any<TaskKey>(), any<ActivityOptions>())

        val taskCaptor = argumentCaptor<SplitTask>()
        verify(uiController, times(2)).launchSplitTasks(taskCaptor.capture(), anyOrNull())
        assertThat(taskCaptor.firstValue).isEqualTo(splitTask)
        assertThat(taskCaptor.secondValue).isEqualTo(splitTask)
    }

    /**
     * Verifies that when both apps in a split-pair are pinned to the Hotseat, clicking either icon
     * correctly launches the combined split-screen session.
     */
    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun onTaskbarIconClicked_splitPinnedPinned_startsSplitScreen() {
        val leftTask = createTask("splitLeft", WINDOWING_MODE_FULLSCREEN)
        val rightTask = createTask("splitRight", WINDOWING_MODE_FULLSCREEN)
        val splitTask = SplitTask(leftTask, rightTask, null)

        val leftItem =
            TaskItemInfo(
                leftTask.key.id,
                WorkspaceItemInfo().apply { intent = leftTask.key.baseIntent },
            )
        val rightItem =
            TaskItemInfo(
                rightTask.key.id,
                WorkspaceItemInfo().apply { intent = rightTask.key.baseIntent },
            )
        val leftIcon = View(context).apply { tag = leftItem }
        val rightIcon = View(context).apply { tag = rightItem }

        runOnTaskbarUiThreadSync {
            activityContext.controllers.taskbarRecentAppsController.canShowRunningApps = true
            mockRecentsModelHelper.updateRecentTasks(listOf(splitTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(leftIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()

            activityContext.onTaskbarIconClicked(rightIcon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val taskCaptor = argumentCaptor<SplitTask>()
        verify(uiController, times(2)).launchSplitTasks(taskCaptor.capture(), anyOrNull())
        assertThat(taskCaptor.firstValue).isEqualTo(splitTask)
        assertThat(taskCaptor.secondValue).isEqualTo(splitTask)
    }

    @Test
    fun recentFullscreenAppTaskbarIconClicked_normalDisplay_startsActivity() {
        val singleFullscreenTask = SingleTask(createTask())
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val intentCaptor = argumentCaptor<Intent>()
        verify(spiedActivityContext).startActivity(intentCaptor.capture(), any<Bundle>())
        assertSame(workspaceItemInfo.intent.component, intentCaptor.lastValue.component)

        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
        verify(systemUiProxy, never()).showDesktopApp(any(), any(), any())
        verify(systemUiProxy, never()).startLaunchIntentTransition(any(), any(), any())
        verify(launcherAppsService, never())
            .startMainActivity(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun newTaskbarIconClicked_onFreeFormDisplay_startsDesktopLaunchIntentTransition() {
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = Intent().apply { `package` = "1" } }
        val icon = View(context).apply { tag = workspaceItemInfo }

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(systemUiProxy).startLaunchIntentTransition(any(), any(), any())

        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
        verify(systemUiProxy, never()).showDesktopApp(any(), any(), any())
        verify(spiedActivityContext, never()).startActivity(any<Intent>(), any<Bundle>())
        verify(launcherAppsService, never())
            .startMainActivity(anyOrNull(), anyOrNull(), anyOrNull(), anyOrNull())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun managedProfileTaskbarIconClicked_onFreeFormDisplay_startsActivity() {
        val workspaceItemInfo =
            WorkspaceItemInfo().apply {
                intent = Intent().apply { component = ComponentName("Package", "Class") }
                user = UserHandle(Process.myUserHandle().identifier + 1)
            }
        val icon = View(context).apply { tag = workspaceItemInfo }

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val componentNameCaptor = argumentCaptor<ComponentName>()
        verify(launcherAppsService)
            .startMainActivity(componentNameCaptor.capture(), anyOrNull(), anyOrNull(), anyOrNull())
        assertSame(workspaceItemInfo.intent.component, componentNameCaptor.lastValue)

        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
        verify(systemUiProxy, never()).showDesktopApp(any(), any(), any())
        verify(systemUiProxy, never()).startLaunchIntentTransition(any(), any(), any())
        verify(spiedActivityContext, never()).startActivity(any<Intent>(), any<Bundle>())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun recentFullscreenAppTaskbarIconClicked_onProjectedMode_resumesProjectedModeRecentTask() {
        fakeDesktopState.isProjected = true
        val singleFullscreenTask = SingleTask(createTask())
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(systemUiProxy).startLaunchIntentTransition(any(), any(), any())
        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(
        Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE,
        Flags.FLAG_PROJECTED_MODE_APP_DISPLAY_MOVE_BUGFIX,
    )
    fun runningTaskTaskbarIconClicked_onProjectedMode_startsLaunchIntentTransition() {
        fakeDesktopState.isProjected = true
        val externalDisplayId = context.virtualDisplayRule.add()
        val task = createTask().apply { isVisible = true }
        val singleFullscreenTask = SingleTask(task)
        val workspaceItemInfo =
            WorkspaceItemInfo().apply { intent = singleFullscreenTask.task.key.baseIntent }
        val icon = View(context).apply { tag = workspaceItemInfo }
        val taskbarManager = taskbarUnitTestRule.taskbarManager

        runOnTaskbarUiThreadSync {
            val externalTaskbarContext = taskbarManager.getTaskbarForDisplay(externalDisplayId)
            externalTaskbarContext?.controllers?.taskbarRecentAppsController?.canShowRunningApps =
                true
            mockRecentsModelHelper.updateRecentTasks(listOf(singleFullscreenTask))
            mockRecentsModelHelper.resolvePendingTaskRequests()

            externalTaskbarContext?.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        verify(systemUiProxy).startLaunchIntentTransition(any(), any(), any())
        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
    }

    @Test
    fun newTaskbarIconClicked_onExternalNormalDisplay_startsActivity() {
        val externalDisplayId = context.virtualDisplayRule.add()
        val workspaceItemInfo =
            WorkspaceItemInfo().apply {
                intent = Intent().apply { component = ComponentName("package", "class") }
            }
        val icon = View(context).apply { tag = workspaceItemInfo }
        val taskbarManager = taskbarUnitTestRule.taskbarManager

        runOnTaskbarUiThreadSync {
            taskbarManager.getTaskbarForDisplay(externalDisplayId)?.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val externalDisplayContext =
            checkNotNull(taskbarManager.getPerDisplayResourceForTest(externalDisplayId))
                .windowContext
        val intentCaptor = argumentCaptor<Intent>()
        verify(externalDisplayContext).startActivity(intentCaptor.capture(), any<Bundle>())
        assertSame(workspaceItemInfo.intent.component, intentCaptor.lastValue.component)

        verify(systemUiProxy, never()).startLaunchIntentTransition(any(), any(), any())
        verify(activityManagerWrapper, never()).startActivityFromRecents(any<TaskKey>(), any())
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun launchDesktopApp_deepShortcut_setsAllowIfVisible() {
        val appInfo =
            AppInfo().apply {
                intent = Intent().apply { `package` = "shortcutPackage" }
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
            }
        val icon = View(context).apply { tag = appInfo }

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val bundleCaptor = argumentCaptor<Bundle>()
        verify(systemUiProxy).startLaunchIntentTransition(any(), bundleCaptor.capture(), any())

        val options = ActivityOptions.fromBundle(bundleCaptor.lastValue)
        assertThat(options.pendingIntentBackgroundActivityStartMode)
            .isEqualTo(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun onTaskbarIconClicked_workspaceItemDeepShortcut_setsAllowIfVisible() {
        val workspaceItemInfo =
            WorkspaceItemInfo().apply {
                intent =
                    Intent().apply {
                        `package` = "shortcutPackage"
                        putExtra(ShortcutKey.EXTRA_SHORTCUT_ID, "fake_shortcut_id")
                    }
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
            }
        val icon = View(context).apply { tag = workspaceItemInfo }

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(icon)
            mockRecentsModelHelper.resolvePendingTaskRequests()
        }

        val bundleCaptor = argumentCaptor<Bundle>()
        verify(launcherAppsService)
            .startShortcut(any(), any(), anyOrNull(), bundleCaptor.capture(), any())

        val options = ActivityOptions.fromBundle(bundleCaptor.lastValue)
        assertThat(options.pendingIntentBackgroundActivityStartMode)
            .isEqualTo(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    fun onTaskbarIconClicked_deepShortcut_triggersBounceAnimationWithoutIndicator() {
        val workspaceItemInfo =
            WorkspaceItemInfo().apply {
                intent =
                    Intent().apply {
                        `package` = "shortcutPackage"
                        putExtra(ShortcutKey.EXTRA_SHORTCUT_ID, "fake_shortcut_id")
                    }
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
            }
        val bubbleTextView = getOnTaskbarUiThread {
            BubbleTextView(activityContext).apply { tag = workspaceItemInfo }
        }

        runOnTaskbarUiThreadSync {
            activityContext.onTaskbarIconClicked(bubbleTextView)
            animatorTestRule.advanceTimeBy(16L)
        }

        // Verify that deep shortcuts never transition to RUNNING state, keeping indicator hidden
        assertThat(bubbleTextView.runningAppState)
            .isEqualTo(BubbleTextView.RunningAppState.NOT_RUNNING)
        assertThat(bubbleTextView.lineIndicatorWidth).isEqualTo(0f)

        // Verify that the bounce animation was started (translationY is animated to a non-zero
        // value)
        val translateY =
            bubbleTextView.translateDelegate
                .getTranslationY(MultiTranslateDelegate.INDEX_TASKBAR_APP_RUNNING_STATE_ANIM)
                .value
        assertThat(translateY).isNotEqualTo(0f)
    }

    private fun createTask(
        packageName: String = "fakePackage",
        windowingMode: Int = WINDOWING_MODE_UNDEFINED,
    ) =
        Task(
            TaskKeyUtil.createTaskKey(
                taskId = 1,
                windowingMode = windowingMode,
                intent = Intent().apply { `package` = packageName },
                sourceComponent = ComponentName("", ""),
                userId = context.base.userId,
                lastActiveTime = 2000,
                displayId = context.base.displayId,
                baseActivity = ComponentName(packageName, ""),
                numActivities = 1,
            )
        )

    @Test
    @EnableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun createDefaultWindowLayoutParams_flagEnabled_windowIsFocusable() {
        val lp =
            activityContext.createDefaultWindowLayoutParams(
                android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                "Test",
            )
        assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            .isEqualTo(0)
    }

    @Test
    @EnableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun createDefaultWindowLayoutParams_hasNotTouchModalAndWatchOutside() {
        val wasRunningInTestHarness = com.android.launcher3.Utilities.isRunningInTestHarness()
        com.android.launcher3.Utilities.disableRunningInTestHarnessForTests()
        try {
            val lp =
                activityContext.createDefaultWindowLayoutParams(
                    android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                    "Test",
                )
            assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
                .isNotEqualTo(0)
            assertThat(
                    lp.flags and android.view.WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH
                )
                .isNotEqualTo(0)
        } finally {
            if (wasRunningInTestHarness) {
                com.android.launcher3.Utilities.enableRunningInTestHarnessForTests()
            }
        }
    }

    @Test
    @DisableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun createDefaultWindowLayoutParams_flagDisabled_windowIsNotFocusable() {
        val lp =
            activityContext.createDefaultWindowLayoutParams(
                android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                "Test",
            )
        assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
            .isNotEqualTo(0)
    }

    @Test
    @EnableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun createDefaultWindowLayoutParams_flagEnabled_hasSkipFocusInputFeatures() {
        val lp =
            activityContext.createDefaultWindowLayoutParams(
                android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                "Test",
            )
        assertThat(
                lp.inputFeatures and
                    android.view.WindowManager.LayoutParams.INPUT_FEATURE_SKIP_FOCUS_ON_TOUCH
            )
            .isNotEqualTo(0)
        assertThat(
                lp.inputFeatures and
                    android.view.WindowManager.LayoutParams.INPUT_FEATURE_SKIP_FOCUS_DURING_SEARCH
            )
            .isNotEqualTo(0)
        assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            .isNotEqualTo(0)
    }

    @Test
    @DisableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun createDefaultWindowLayoutParams_flagDisabled_doesNotHaveSkipFocusInputFeatures() {
        val lp =
            activityContext.createDefaultWindowLayoutParams(
                android.view.WindowManager.LayoutParams.TYPE_NAVIGATION_BAR,
                "Test",
            )
        assertThat(
                lp.inputFeatures and
                    android.view.WindowManager.LayoutParams.INPUT_FEATURE_SKIP_FOCUS_ON_TOUCH
            )
            .isEqualTo(0)
        assertThat(
                lp.inputFeatures and
                    android.view.WindowManager.LayoutParams.INPUT_FEATURE_SKIP_FOCUS_DURING_SEARCH
            )
            .isEqualTo(0)
        assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
            .isEqualTo(0)
    }

    @Test
    fun isBubbleScrimEnabled_flagEnabled() {
        val bubbleFeatureConfig = FakeBubbleFeatureConfig()
        bubbleFeatureConfig.isScrimEnabled = true
        activityContext.overrideBubbleFeatureConfigForTests(bubbleFeatureConfig)
        assertThat(activityContext.isBubbleScrimEnabled()).isTrue()
    }

    @Test
    fun isBubbleScrimEnabled_flagDisabled() {
        val bubbleFeatureConfig = FakeBubbleFeatureConfig()
        bubbleFeatureConfig.isScrimEnabled = false
        activityContext.overrideBubbleFeatureConfigForTests(bubbleFeatureConfig)
        assertThat(activityContext.isBubbleScrimEnabled()).isFalse()
    }

    @Test
    @EnableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun setTaskbarWindowFocusable_false_flagEnabled_windowIsFocusable() {
        runOnTaskbarUiThreadSync {
            activityContext.setTaskbarWindowFocusable(false, false)
            val lp = activityContext.windowLayoutParams
            assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                .isEqualTo(0)
            assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                .isNotEqualTo(0)
        }
    }

    @Test
    @DisableFlags(android.view.flags.Flags.FLAG_ENABLE_GLOBAL_KEYBOARD_WINDOW_NAVIGATION)
    fun setTaskbarWindowFocusable_false_flagDisabled_windowIsNotFocusable() {
        runOnTaskbarUiThreadSync {
            activityContext.setTaskbarWindowFocusable(false, false)
            val lp = activityContext.windowLayoutParams
            assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE)
                .isNotEqualTo(0)
            assertThat(lp.flags and android.view.WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM)
                .isEqualTo(0)
        }
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(com.android.launcher3.Flags.FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_FOR_QUICK_ACTIONS)
    fun updateSysuiStateFlags_withQuickActionsShowing_setsQuickActionsOverlayShowing() {
        runOnTaskbarUiThreadSync {
            activityContext.updateSysuiStateFlags(
                SYSUI_STATE_QUICK_ACTIONS_SHOWING,
                /* fromInit= */ false,
            )
        }

        assertThat(activityContext.isQuickActionsOverlayShowing).isTrue()
    }

    @Test
    @DisableFlags(FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK)
    fun collapseSysUiPanels_flagDisabled_doesNotCollapsePanels() {
        val mockStatusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { mockStatusBarManager }

        runOnTaskbarUiThreadSync {
            activityContext.updateSysuiStateFlags(SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE, false)
            activityContext.collapseSysUiPanels()
        }

        verify(mockStatusBarManager, never()).collapsePanels()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_COLLAPSE_SYSUI_PANELS_ON_TASKBAR_CLICK)
    fun collapseSysUiPanels_flagEnabled_collapsesPanels() {
        val mockStatusBarManager = mock<StatusBarManager>()
        context.base.spyServiceForChildren(StatusBarManager::class.java) { mockStatusBarManager }

        runOnTaskbarUiThreadSync {
            activityContext.updateSysuiStateFlags(SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE, false)
            activityContext.collapseSysUiPanels()
        }

        verify(mockStatusBarManager).collapsePanels()
    }

    @Test
    @DisableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun getNavigationMode_flagDisabled_onExternalDisplay_returnsThreeButtons() {
        val externalDisplayId = context.virtualDisplayRule.add()
        val navMode = getOnTaskbarUiThread {
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(externalDisplayId))
                .navigationMode
        }
        assertThat(navMode).isEqualTo(NavigationMode.THREE_BUTTONS)
    }

    @Test
    fun shouldStartAlignTaskbar_onExternalDisplay_returnsFalse() {
        val externalDisplayId = context.virtualDisplayRule.add()

        Assert.assertFalse(
            checkNotNull(taskbarUnitTestRule.taskbarManager.getTaskbarForDisplay(externalDisplayId))
                .shouldStartAlignTaskbar()
        )
    }

    @Test
    @TaskbarMode(DESKTOP_TASKBAR)
    @EnableFlags(Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun testSuspendAutohideOnDesktopTaskbarHover() {
        runOnTaskbarUiThreadSync {
            doReturn(false).whenever(desktopVisibilityController).isInDesktopMode(context.displayId)
        }

        var stashController = activityContext.controllers.taskbarStashController
        stashController.updateStateForFlag(FLAG_IN_APP.toLong(), true)
        stashController.applyState(0)

        runOnTaskbarUiThreadSync {
            activityContext.onUnstashTaskbar(true)
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }

        var autohideSuspendController = activityContext.controllers.taskbarAutohideSuspendController
        assertThat(autohideSuspendController.isSuspended).isTrue()
        assertThat(autohideSuspendController.isHoveredOnPinnedTaskbar).isTrue()
        assertThat(stashController.isStashed).isFalse()

        runOnTaskbarUiThreadSync { activityContext.onClearDesktopTaskbarPreHoverUnstashState() }

        assertThat(autohideSuspendController.isSuspended).isFalse()
        assertThat(autohideSuspendController.isHoveredOnPinnedTaskbar).isFalse()

        assertThat(stashController.timeoutAlarm.lastSetTimeout).isEqualTo(0)
        runOnTaskbarUiThreadSync {
            stashController.timeoutAlarm.finishAlarm()
            animatorTestRule.advanceTimeBy(stashController.stashDuration)
        }

        assertThat(stashController.isStashed).isTrue()
    }

    @Test
    fun onDragStart_shouldExcludeStatusBarFromFullscreenTouchableRegion_returnsFalse() {
        runOnTaskbarUiThreadSync {
            activityContext.onDragStart()
            assertThat(activityContext.shouldExcludeStatusBarFromFullscreenTouchableRegion())
                .isFalse()
        }
    }

    @Test
    fun onPopupVisibilityChanged_shouldExcludeStatusBarFromFullscreenTouchableRegion_returnsTrue() {
        runOnTaskbarUiThreadSync {
            activityContext.onPopupVisibilityChanged(/* isVisible= */ true)
            assertThat(activityContext.shouldExcludeStatusBarFromFullscreenTouchableRegion())
                .isTrue()
        }
    }

    @Test
    fun testLifecycle_addAndRemoveObserverOnTaskbarUiThread_doesNotCrash() {
        val observer = LifecycleEventObserver { _, _ -> }
        runOnTaskbarUiThreadSync {
            activityContext.lifecycle.addObserver(observer)
            activityContext.lifecycle.removeObserver(observer)
        }
    }
}
