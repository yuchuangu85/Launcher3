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

package com.android.quickstep.views

import android.annotation.UserIdInt
import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View.INVISIBLE
import android.view.View.VISIBLE
import android.widget.OverScroller
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.AbstractFloatingView.TYPE_TOUCH_CONTROLLER_NO_INTERCEPT
import com.android.launcher3.AbstractFloatingViewHelper
import com.android.launcher3.Flags.FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING
import com.android.launcher3.Flags.FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.automation.AutomationChange
import com.android.launcher3.automation.AutomationRepository
import com.android.launcher3.desktop.DesktopRecentsTransitionController
import com.android.launcher3.display.DisplayController
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.touch.TransformingTouchDelegate
import com.android.launcher3.util.ListenableDiffAwareRef
import com.android.launcher3.util.MutableListenableStream
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SplitConfigurationOptions
import com.android.launcher3.util.TaskKeyUtil
import com.android.quickstep.FullscreenDrawParams
import com.android.quickstep.RotationTouchHelper
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.TaskAnimationManager
import com.android.quickstep.TaskOverlayFactory
import com.android.quickstep.dragdrop.TaskViewDragController
import com.android.quickstep.fallback.RecentsState
import com.android.quickstep.fallback.RecentsState.Companion.BACKGROUND_APP
import com.android.quickstep.fallback.RecentsState.Companion.DEFAULT
import com.android.quickstep.fallback.RecentsState.Companion.HIDDEN
import com.android.quickstep.fallback.RecentsState.Companion.OVERVIEW_SPLIT_SELECT
import com.android.quickstep.orientation.RecentsPagedOrientationHandler
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable
import com.android.quickstep.split.SplitSelectStateController
import com.android.quickstep.task.thumbnail.TaskContentView
import com.android.quickstep.task.thumbnail.TaskThumbnailView
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.quickstep.window.RecentsSurfaceManager
import com.android.systemui.shared.recents.model.Task
import com.android.wm.shell.shared.desktopmode.FakeDesktopState
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.stub
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [RecentsViewUtils]. */
@RunWith(AndroidJUnit4::class)
class RecentsViewUtilsTest {
    @get:Rule val setFlagsRule = SetFlagsRule(SetFlagsRule.DefaultInitValueType.DEVICE_DEFAULT)

    private val recentsView = mock<RecentsView<*, *>>()
    private val displayController = mock<DisplayController>()
    private val taskAnimationManager = mock<TaskAnimationManager>()
    private val rotationTouchHelper = mock<RotationTouchHelper>()
    private val systemUiProxy = mock<SystemUiProxy>()
    private val automationRepository = mock<AutomationRepository>()
    private val uiExecutor = mock<Executor>()
    private val taskOverlayFactory: TaskOverlayFactory =
        mock(defaultAnswer = Mockito.RETURNS_DEEP_STUBS)
    private val abstractFloatingViewHelper = mock<AbstractFloatingViewHelper>()
    private val recentsViewContainer = mock<RecentsViewContainer>()
    private val desktopState = FakeDesktopState()
    private val scrollEffects = mock<RecentsViewScrollEffects>()

    private lateinit var utils: RecentsViewUtils

    @Before
    fun setUp() {
        val automatedPackagesMock =
            mock<ListenableDiffAwareRef<Set<PackageUserKey>, AutomationChange>>()
        whenever(automatedPackagesMock.changes).thenReturn(MutableListenableStream())
        doReturn(automatedPackagesMock).whenever(automationRepository).automatedPackages
        doReturn(recentsViewContainer).whenever(recentsView).container
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val dp = InvariantDeviceProfile.INSTANCE.get(context).getDeviceProfile(context)
        doReturn(dp).whenever(recentsViewContainer).deviceProfile
        doReturn(context.resources).whenever(recentsView).resources
        val pagedOrientationHandler = mock<RecentsPagedOrientationHandler>()
        doReturn(pagedOrientationHandler).whenever(recentsView).pagedOrientationHandler
        val scroller = mock<OverScroller>()
        doReturn(scroller).whenever(recentsView).scroller
        doReturn(scrollEffects).whenever(recentsView).scrollEffects
        utils =
            RecentsViewUtils(
                recentsView,
                displayController,
                DISPLAY_ID,
                taskAnimationManager,
                rotationTouchHelper,
                systemUiProxy,
                automationRepository,
                uiExecutor,
                abstractFloatingViewHelper,
                desktopState,
            )
    }

    @Test
    fun onStateTransitionComplete_stateChange_notifiesSystemUiProxy() {
        utils.onStateTransitionComplete(DEFAULT) // Default is considered in Overview.
        verify(systemUiProxy).onOverviewShown(DISPLAY_ID)
        clearInvocations(systemUiProxy)

        utils.onStateTransitionComplete(BACKGROUND_APP) // Not considered in Overview.
        verify(systemUiProxy).onOverviewHidden(DISPLAY_ID)

        utils.onStateTransitionComplete(DEFAULT) // Default is considered in Overview.
        verify(systemUiProxy).onOverviewShown(DISPLAY_ID)
    }

    @Test
    fun onStateTransitionComplete_noOverviewChange_doesNotNotifySystemUiProxy() {
        utils.onStateTransitionComplete(DEFAULT) // Default is considered in Overview.
        clearInvocations(systemUiProxy)

        utils.onStateTransitionComplete(DEFAULT)

        verify(systemUiProxy, never()).onOverviewShown(DISPLAY_ID)
        verify(systemUiProxy, never()).onOverviewHidden(DISPLAY_ID)
    }

    @Test
    fun onStateTransitionStart_cancelsTaskViewDrag() {
        val dragControllerMock = mock<TaskViewDragController>()
        doReturn(dragControllerMock).whenever(recentsView).taskViewDragController

        utils.onStateTransitionStart(DEFAULT)

        verify(dragControllerMock).cancelDrag()
    }

    @Test
    fun getTaskIdsByPackageNames_returnIdsWithMatchingUserAndPackage() {
        val myUserId = Process.myUserHandle().identifier
        val otherUserId = Process.myUserHandle().identifier + 1

        // Matching user id and package name
        val taskView1 = createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, myUserId)
        val taskView2 = createTaskView(TASK_ID_2, MY_PACKAGE_NAME_2, myUserId)

        // Matching user id but wrong package names
        val taskView3 = createTaskView(TASK_ID_3, OTHER_PACKAGE_NAME, myUserId)

        // Matching package names but wrong user id
        val taskView4 = createTaskView(TASK_ID_4, MY_PACKAGE_NAME_1, otherUserId)
        val taskView5 = createTaskView(TASK_ID_5, MY_PACKAGE_NAME_2, otherUserId)

        // Both package names and user id are unmatched
        val taskView6 = createTaskView(TASK_ID_6, OTHER_PACKAGE_NAME, otherUserId)
        val taskViews = listOf(taskView1, taskView2, taskView3, taskView4, taskView5, taskView6)

        val ids =
            utils.getTaskIdsByPackageNamesAndUserHandle(
                taskViews,
                setOf(MY_PACKAGE_NAME_1, MY_PACKAGE_NAME_2),
                Process.myUserHandle(),
            )

        assertThat(ids).containsExactly(TASK_ID_1, TASK_ID_2)
    }

    @Test
    fun swipeDownDisallowedWhenFloatingViewIsOpened() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        doReturn(mock<AbstractFloatingView>())
            .whenever(abstractFloatingViewHelper)
            .getTopOpenViewWithType(any(), eq(TYPE_TOUCH_CONTROLLER_NO_INTERCEPT))

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownDisallowedWhenScrolling() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(false) }
        doReturn(scroller).whenever(recentsView).scroller

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownDisallowedWhenTaskViewNotInteractive() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(HIDDEN)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownDisallowedWhenTaskViewIsNull() {
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView = null)).isFalse()
    }

    @Test
    fun swipeDownDisallowedWhenTaskViewNotCurrentPage() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        val currentPageTaskView =
            createTaskView(TASK_ID_2, MY_PACKAGE_NAME_2, Process.myUserHandle().identifier)
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(currentPageTaskView).whenever(recentsView).currentPageTaskView

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownDisallowedForGridTask() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier).apply {
                whenever(isGridTask).thenReturn(true)
            }
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(taskView).whenever(recentsView).currentPageTaskView

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownDisallowedWhenNotInExpectedScrollPosition() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(taskView).whenever(recentsView).currentPageTaskView
        doReturn(false).whenever(recentsView).isTaskInExpectedScrollPosition(taskView)

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isFalse()
    }

    @Test
    fun swipeDownAllowed() {
        val taskView =
            createTaskView(TASK_ID_1, MY_PACKAGE_NAME_1, Process.myUserHandle().identifier)
        val scroller = mock<OverScroller>().apply { whenever(isFinished).thenReturn(true) }
        doReturn(scroller).whenever(recentsView).scroller
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(taskView).whenever(recentsView).currentPageTaskView
        doReturn(true).whenever(recentsView).isTaskInExpectedScrollPosition(taskView)
        doReturn(true).whenever(recentsView).isInteractive

        assertThat(utils.shouldSwipeDownLaunchTaskView(taskView)).isTrue()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withNoTrackedLaunches_returnFalse() {
        assertThat(utils.hasOngoingTaskViewLaunch()).isFalse()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withLaunchingTaskView_returnTrue() {
        utils.launchingTaskView = mock()

        assertThat(utils.hasOngoingTaskViewLaunch()).isTrue()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withNoOngoingDesktopTaskLaunch_returnFalse() {
        val desktopRecentsController = mock<DesktopRecentsTransitionController>()
        doReturn(desktopRecentsController).whenever(recentsView).desktopRecentsController

        assertThat(utils.hasOngoingTaskViewLaunch()).isFalse()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withOngoingDesktopTaskLaunch_returnTrue() {
        val desktopRecentsController = mock<DesktopRecentsTransitionController>()
        doReturn(desktopRecentsController).whenever(recentsView).desktopRecentsController

        doReturn(true).whenever(desktopRecentsController).isDesktopLaunchOngoing()

        assertThat(utils.hasOngoingTaskViewLaunch()).isTrue()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withNoOngoingSplitPairLaunch_returnFalse() {
        val splitSelectStateController = mock<SplitSelectStateController>()
        doReturn(splitSelectStateController).whenever(recentsView).splitSelectStateController

        assertThat(utils.hasOngoingTaskViewLaunch()).isFalse()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withOngoingSplitPairLaunch_returnTrue() {
        val splitSelectStateController = mock<SplitSelectStateController>()
        doReturn(splitSelectStateController).whenever(recentsView).splitSelectStateController

        doReturn(true).whenever(splitSelectStateController).isSplitLaunchOngoing

        assertThat(utils.hasOngoingTaskViewLaunch()).isTrue()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withPendingSideTaskLaunchCallback_returnTrue() {
        val sideTaskLaunchCallback = mock<RunnableList>()
        doReturn(sideTaskLaunchCallback).whenever(recentsView).sideTaskLaunchCallback

        assertThat(utils.hasOngoingTaskViewLaunch()).isTrue()
    }

    @Test
    fun hasOngoingTaskViewLaunch_withNoPendingSideTaskLaunchCallback_returnFalse() {
        val sideTaskLaunchCallback = mock<RunnableList>()
        doReturn(sideTaskLaunchCallback).whenever(recentsView).sideTaskLaunchCallback

        doReturn(true).whenever(sideTaskLaunchCallback).isDestroyed

        assertThat(utils.hasOngoingTaskViewLaunch()).isFalse()
    }

    @Test
    fun isExpectingTaskAppear_withNoTrackedLaunches_returnFalse() {
        assertThat(utils.isExpectingTaskAppear(123)).isFalse()
    }

    @Test
    fun isExpectingTaskViewLaunch_withLaunchingTaskView_returnTrue() {
        val taskView = mock<TaskView>()
        doReturn(intArrayOf(123)).whenever(taskView).taskIds
        utils.launchingTaskView = taskView

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
        assertThat(utils.isExpectingTaskAppear(456)).isFalse()
    }

    @Test
    fun isExpectingDesktopTaskLaunch_returnFalse() {
        val desktopRecentsController = mock<DesktopRecentsTransitionController>()
        doReturn(desktopRecentsController).whenever(recentsView).desktopRecentsController

        assertThat(utils.isExpectingTaskAppear(123)).isFalse()
    }

    @Test
    fun isExpectingDesktopTaskLaunch_returnTrue() {
        val desktopRecentsController = mock<DesktopRecentsTransitionController>()
        doReturn(desktopRecentsController).whenever(recentsView).desktopRecentsController

        doReturn(true).whenever(desktopRecentsController).isDesktopLaunchOngoing(123)

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
    }

    @Test
    fun isExpectingTaskDrag_returnTrue() {
        val taskViewDragController = mock<TaskViewDragController>()
        doReturn(taskViewDragController).whenever(recentsView).taskViewDragController
        doReturn(true).whenever(taskViewDragController).isDropOngoing(123)

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
    }

    @Test
    fun isExpectingTaskDrag_withTaskId_returnsExpectedResult() {
        val taskViewDragController = mock<TaskViewDragController>()
        doReturn(taskViewDragController).whenever(recentsView).taskViewDragController
        doReturn(true).whenever(taskViewDragController).isDropOngoing(123)
        doReturn(false).whenever(taskViewDragController).isDropOngoing(456)

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
        assertThat(utils.isExpectingTaskAppear(456)).isFalse()
    }

    @Test
    fun isExpectingSplitPairLaunch_returnFalse() {
        val splitSelectStateController = mock<SplitSelectStateController>()
        doReturn(splitSelectStateController).whenever(recentsView).splitSelectStateController

        assertThat(utils.isExpectingTaskAppear(123)).isFalse()
    }

    @Test
    fun isExpectingSplitPairLaunch_returnTrue() {
        val splitSelectStateController = mock<SplitSelectStateController>()
        doReturn(splitSelectStateController).whenever(recentsView).splitSelectStateController

        doReturn(true).whenever(splitSelectStateController).isSplitLaunchOngoing(123)

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
    }

    @Test
    fun isExpectingTaskViewLaunch_withPendingSideTaskLaunchCallback_returnTrue() {
        val sideTaskLaunchCallback = mock<RunnableList>()
        doReturn(sideTaskLaunchCallback).whenever(recentsView).sideTaskLaunchCallback

        assertThat(utils.isExpectingTaskAppear(123)).isTrue()
    }

    @Test
    fun isExpectingTaskViewLaunch_withNoPendingSideTaskLaunchCallback_returnFalse() {
        val sideTaskLaunchCallback = mock<RunnableList>()
        doReturn(sideTaskLaunchCallback).whenever(recentsView).sideTaskLaunchCallback

        doReturn(true).whenever(sideTaskLaunchCallback).isDestroyed

        assertThat(utils.isExpectingTaskAppear(123)).isFalse()
    }

    @Test
    fun isRecentsViewInteractive_returnsFalseWhenGestureIsActive() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(true).whenever(recentsView).isGestureAnimationOngoing

        assertThat(utils.isInteractive()).isFalse()
    }

    @Test
    fun isInteractive_returnsTrueWhenInteractiveAndNoGesture() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(DEFAULT)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(false).whenever(recentsView).isGestureAnimationOngoing

        assertThat(utils.isInteractive()).isTrue()
    }

    @Test
    fun isInteractive_returnsFalseWhenStateNotInteractive() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>>().apply {
                whenever(state).thenReturn(HIDDEN)
            }
        doReturn(stateManager).whenever(recentsView).getStateManager()
        doReturn(false).whenever(recentsView).isGestureAnimationOngoing

        assertThat(utils.isInteractive()).isFalse()
    }

    @Test
    fun isInteractive_returnsTrueWhenNoTaskLaunching() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>> {
                on { state } doReturn DEFAULT
            }
        recentsView.stub {
            on { getStateManager() } doReturn stateManager
            on { isGestureAnimationOngoing } doReturn false
        }

        assertThat(utils.isInteractive()).isTrue()
    }

    @Test
    fun isInteractive_returnsFalseWhenTaskLaunching() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>> {
                on { state } doReturn DEFAULT
            }
        recentsView.stub {
            on { getStateManager() } doReturn stateManager
            on { isGestureAnimationOngoing } doReturn false
        }

        utils.launchingTaskView = mock<TaskView>()
        assertThat(utils.isInteractive()).isFalse()
    }

    @Test
    fun isInteractive_returnsTrueWhenTaskLaunchFinished() {
        val stateManager =
            mock<StateManager<RecentsState, RecentsSurfaceManager>> {
                on { state } doReturn DEFAULT
            }
        recentsView.stub {
            on { getStateManager() } doReturn stateManager
            on { isGestureAnimationOngoing } doReturn false
        }

        utils.launchingTaskView = mock<TaskView>()
        assertThat(utils.isInteractive()).isFalse()

        utils.launchingTaskView = null
        assertThat(utils.isInteractive()).isTrue()
    }

    @Test
    fun canCreateDesksChanged_toFalse_addDesktopButton_isInvisible() {
        val addDesktopButton = mock<AddDesktopButton>()
        doReturn(addDesktopButton).whenever(recentsView).addDeskButton

        utils.onCanCreateDesksChanged(false)
        verify(addDesktopButton).setVisibility(INVISIBLE)
    }

    @Test
    fun canCreateDesksChanged_toTrue_addDesktopButton_isVisible() {
        val addDesktopButton = mock<AddDesktopButton>()
        doReturn(addDesktopButton).whenever(recentsView).addDeskButton

        utils.onCanCreateDesksChanged(true)
        verify(addDesktopButton).setVisibility(VISIBLE)
    }

    private fun createTaskView(id: Int, packageName: String, @UserIdInt userId: Int): TaskView {
        val mockTaskView = mock<TaskView>()
        val task = createTask(id, packageName, userId)
        val containers = listOf(createTaskContainer(mockTaskView, task))
        doReturn(containers).whenever(mockTaskView).taskContainers
        return mockTaskView
    }

    private fun createTask(id: Int, packageName: String, @UserIdInt userId: Int): Task {
        val intent = Intent()
        intent.setComponent(ComponentName(packageName, CLASS_NAME))
        return Task(
            TaskKeyUtil.createTaskKey(
                taskId = id,
                windowingMode = 0,
                intent = intent,
                sourceComponent = ComponentName(packageName, CLASS_NAME),
                userId = userId,
                lastActiveTime = 2000,
            )
        )
    }

    @Test
    fun singleTask_toRenderable_mapsToSingleRenderable() {
        val task = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val renderable = SingleTask(task).toRenderable()
        assertThat((renderable as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_1)
    }

    @Test
    fun splitTask_toRenderable_mapsToSplitRenderable() {
        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val task2 = createTask(TASK_ID_2, MY_PACKAGE_NAME_2, 0)
        val renderable = SplitTask(task1, task2, null).toRenderable()

        assertThat((renderable as RecentsViewRenderable.Split).leftTopTask).isEqualTo(TASK_ID_1)
        assertThat(renderable.bottomRightTask).isEqualTo(TASK_ID_2)
    }

    @Test
    fun desktopTask_toRenderable_mapsToDesktopRenderable() {
        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val task2 = createTask(TASK_ID_2, MY_PACKAGE_NAME_2, 0)
        val renderable =
            DesktopTask(deskId = 1, desktopDisplayId = 0, listOf(task1, task2)).toRenderable()

        assertThat((renderable as RecentsViewRenderable.Desktop).deskId).isEqualTo(1)
        assertThat(renderable.taskIds).containsExactly(TASK_ID_1, TASK_ID_2).inOrder()
    }

    @Test
    fun singleTaskSplitSelected_toRenderable_mapsToNull() {
        val task = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val renderable = SingleTask(task).toRenderable(splitSelectedTaskId = TASK_ID_1)

        assertThat(renderable).isNull()
    }

    @Test
    fun splitTaskWithOneTaskSplitSelected_toRenderable_mapsToSingleRenderable() {
        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val task2 = createTask(TASK_ID_2, MY_PACKAGE_NAME_2, 0)
        val renderable = SplitTask(task1, task2, null).toRenderable(splitSelectedTaskId = TASK_ID_1)
        assertThat((renderable as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_2)
    }

    @Test
    fun processTasksForRendering_reversesOrder_withClearAllButton() {
        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val task2 = createTask(TASK_ID_2, MY_PACKAGE_NAME_2, 0)
        val tasks = listOf(SingleTask(task1), SingleTask(task2))

        desktopState.overrideDesktopModeSupportPerDisplay[DISPLAY_ID] = false

        val renderables = utils.processTasksForRendering(tasks, splitSelectedTaskId = -1)

        assertThat(renderables).hasSize(3)
        assertThat((renderables[0] as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_2)
        assertThat((renderables[1] as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_1)
        assertThat(renderables[2]).isEqualTo(RecentsViewRenderable.ClearAllButton)
    }

    @Test
    fun processTasksForRendering_withDesktopSupport_addsAddDesktopButton() {
        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val tasks = listOf(SingleTask(task1))

        desktopState.overrideDesktopModeSupportPerDisplay[DISPLAY_ID] = true
        val utilsWithDesktop =
            RecentsViewUtils(
                recentsView,
                displayController,
                DISPLAY_ID,
                taskAnimationManager,
                rotationTouchHelper,
                systemUiProxy,
                automationRepository,
                uiExecutor,
                abstractFloatingViewHelper,
                desktopState,
            )

        val renderables = utilsWithDesktop.processTasksForRendering(tasks, splitSelectedTaskId = -1)

        assertThat(renderables).hasSize(3)
        assertThat(renderables[0]).isEqualTo(RecentsViewRenderable.AddDesktopButton)
        assertThat((renderables[1] as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_1)
        assertThat(renderables[2]).isEqualTo(RecentsViewRenderable.ClearAllButton)
    }

    @Test
    fun getCurrentRenderables_mapsChildrenCorrectly() {
        val addDeskButton = mock<AddDesktopButton>()
        val clearAllButton = mock<ClearAllButton>()

        val task1 = createTask(TASK_ID_1, MY_PACKAGE_NAME_1, 0)
        val singleTaskView =
            mock<TaskView>().apply { whenever(groupTask).thenReturn(SingleTask(task1)) }

        val childrenList = listOf(addDeskButton, singleTaskView, clearAllButton)
        doReturn(addDeskButton).whenever(recentsView).addDeskButton
        doReturn(clearAllButton).whenever(recentsView).clearAllButton
        doReturn(childrenList.size).whenever(recentsView).childCount
        whenever(recentsView.getChildAt(any())).thenAnswer { invocation ->
            val index = invocation.arguments[0] as Int
            childrenList[index]
        }

        val renderables = utils.getCurrentRenderables()

        assertThat(renderables).hasSize(3)
        assertThat(renderables[0]).isEqualTo(RecentsViewRenderable.AddDesktopButton)
        assertThat((renderables[1] as RecentsViewRenderable.Single).taskId).isEqualTo(TASK_ID_1)
        assertThat(renderables[2]).isEqualTo(RecentsViewRenderable.ClearAllButton)
    }

    @Test
    fun getCurrentRenderables_mapsChildrenCorrectly_whenEmpty() {
        doReturn(0).whenever(recentsView).childCount

        assertThat(utils.getCurrentRenderables()).isEmpty()
    }

    @Test
    @DisableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun updateCurvedProperties_flagDisabled_doesNotScaleTaskViews() {
        utils.updateCurvedPropertiesForHandheld()

        verify(scrollEffects, never()).applyCurveScaleToTaskViews(any())
    }

    @Test
    @EnableFlags(FLAG_ENHANCE_OVERVIEW_SCROLL_ANIMATION_FOR_HANDHELD)
    fun updateCurvedProperties_flagEnabled_ScaleTaskViews() {
        val isLargeScreen = recentsViewContainer.deviceProfile.deviceProperties.isLargeScreen
        assumeFalse(isLargeScreen)
        doReturn(emptySequence<Pair<Int, TaskView>>())
            .whenever(recentsView)
            .visibleTaskViewsWithIndex
        utils.updateCurvedPropertiesForHandheld()

        verify(scrollEffects).applyCurveScaleToTaskViews(any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING)
    fun isInVisibleState_flagEnabled_invisibleToVisibleState_doesNotResetRecentsView() {
        assertThat(utils.isInVisibleState).isFalse()

        utils.onStateTransitionComplete(DEFAULT)

        assertThat(utils.isInVisibleState).isTrue()

        verify(recentsView, never()).reset()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING)
    fun isInVisibleState_flagEnabled_invisibleToInvisibleState_doesNotResetRecentsView() {
        assertThat(utils.isInVisibleState).isFalse()

        utils.onStateTransitionComplete(HIDDEN)

        assertThat(utils.isInVisibleState).isFalse()

        verify(recentsView, never()).reset()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING)
    fun isInVisibleState_flagEnabled_visibleToVisibleState_doesNotResetRecentsView() {
        utils.onStateTransitionComplete(DEFAULT)

        assertThat(utils.isInVisibleState).isTrue()

        utils.onStateTransitionComplete(OVERVIEW_SPLIT_SELECT)

        assertThat(utils.isInVisibleState).isTrue()

        verify(recentsView, never()).reset()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING)
    fun isInVisibleState_flagEnabled_visibleToInvisibleState_resetsRecentsView() {
        utils.onStateTransitionComplete(DEFAULT)

        assertThat(utils.isInVisibleState).isTrue()

        utils.onStateTransitionComplete(HIDDEN)

        assertThat(utils.isInVisibleState).isFalse()

        verify(recentsView).reset()
    }

    @Test
    @DisableFlags(FLAG_ENABLE_RECENTS_VIEW_RESET_STATE_HANDLING)
    fun isInVisibleState_flagDisabled_doesNotResetRecentsView() {
        utils.onStateTransitionComplete(DEFAULT)

        assertThat(utils.isInVisibleState).isTrue()

        utils.onStateTransitionComplete(HIDDEN)

        assertThat(utils.isInVisibleState).isFalse()

        verify(recentsView, never()).reset()
    }

    private fun createTaskContainer(taskView: TaskView, task: Task): TaskContainer =
        TaskContainer(
            taskView,
            task,
            mock<TaskContentView>(),
            mock<TaskThumbnailView>(),
            mock<IconAppChipView>(),
            mock<TransformingTouchDelegate>(),
            SplitConfigurationOptions.STAGE_POSITION_UNDEFINED,
            taskOverlayFactory,
            mock<FullscreenDrawParams>(),
        )

    private companion object {
        private const val DISPLAY_ID = 100
        private const val TASK_ID_1 = 55
        private const val TASK_ID_2 = 66
        private const val TASK_ID_3 = 77
        private const val TASK_ID_4 = 22
        private const val TASK_ID_5 = 33
        private const val TASK_ID_6 = 44
        private const val MY_PACKAGE_NAME_1 = "foo"
        private const val MY_PACKAGE_NAME_2 = "bar"
        private const val OTHER_PACKAGE_NAME = "other"
        private const val CLASS_NAME = "class"
    }
}
