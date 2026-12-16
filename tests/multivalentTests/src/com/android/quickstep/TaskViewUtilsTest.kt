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

package com.android.quickstep

import android.app.ActivityManager.RunningTaskInfo
import android.app.WindowConfiguration
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.UserHandle
import android.view.Display.DEFAULT_DISPLAY
import android.view.RemoteAnimationTarget
import android.view.SurfaceControl
import android.view.View
import android.view.WindowManager
import android.window.TransitionInfo
import androidx.test.annotation.UiThreadTest
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.DeviceProfile
import com.android.launcher3.anim.PendingAnimation
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.display.DisplayController
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.TaskKeyUtil
import com.android.quickstep.util.RecentsOrientedState
import com.android.quickstep.util.SurfaceTransaction
import com.android.quickstep.util.TaskViewSimulator
import com.android.quickstep.util.TransformParams
import com.android.quickstep.views.DesktopTaskView
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.RecentsViewUtils
import com.android.quickstep.views.TaskView
import com.android.quickstep.window.RecentsSurfaceManager
import com.android.systemui.shared.recents.model.Task
import com.android.wm.shell.shared.compat.AnimatedSurface
import com.android.wm.shell.shared.desktopmode.FakeDesktopState
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
class TaskViewUtilsTest {

    private val visibleTaskView =
        mock<TaskView> {
            on { firstTask } doReturn
                Task(
                    TaskKeyUtil.createTaskKey(
                        taskId = VISIBLE_TASK_ID,
                        intent = Intent().setComponent(VISIBLE_TASK_COMPONENT),
                    )
                )
        }

    private val invisibleTaskView =
        mock<TaskView> {
            on { firstTask } doReturn
                Task(
                    TaskKeyUtil.createTaskKey(
                        taskId = INVISIBLE_TASK_ID,
                        intent = Intent().setComponent(INVISIBLE_TASK_COMPONENT),
                    )
                )
        }

    private val mockTaskViews =
        mock<RecentsViewUtils.TaskViewsIterable> {
            on { iterator() } doReturn listOf(visibleTaskView, invisibleTaskView).iterator()
        }

    // Reused mocks for createRecentsWindowAnimator tests
    private val mockOrientationState: RecentsOrientedState = mock {
        on { recentsActivityRotation } doReturn 0
    }
    private val mockTaskViewSimulator: TaskViewSimulator = mock {
        on { orientationState } doReturn mockOrientationState
    }
    private val mockTransformParams: TransformParams = mock(defaultAnswer = Answers.RETURNS_SELF)
    private val mockRemoteTargetHandle =
        RemoteTargetGluer.RemoteTargetHandle(mockTaskViewSimulator, mockTransformParams)

    private val mockBuilder =
        mock<SurfaceTransaction.SurfaceProperties>(defaultAnswer = Answers.RETURNS_SELF)

    private val recentsView =
        mock<RecentsView<*, *>> {
            on { isTaskViewVisible(visibleTaskView) } doReturn true
            on { isTaskViewVisible(invisibleTaskView) } doReturn false
            on { taskViews } doReturn mockTaskViews
            on { getTaskViewByTaskId(VISIBLE_TASK_ID) } doReturn visibleTaskView
            on { getTaskViewByTaskId(INVISIBLE_TASK_ID) } doReturn invisibleTaskView
            on { remoteTargetHandles } doReturn arrayOf(mockRemoteTargetHandle)
            on { pagedViewOrientedState } doReturn mockOrientationState
        }

    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val mockDisplayController: DisplayController = mock()
    private val fakeDesktopState = FakeDesktopState()
    private val taskViewUtils = TaskViewUtils(mockDisplayController, fakeDesktopState)

    @Test
    fun findTaskViewToLaunch_viewIsVisibleTaskView_returnsTaskView() {
        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                visibleTaskView,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(visibleTaskView).isEqualTo(result)
    }

    @Test
    fun findTaskViewToLaunch_viewIsInvisibleTaskView_returnsNull() {
        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                invisibleTaskView,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_viewHasMatchingItemInfo_returnsTaskView() {
        val itemInfo =
            WorkspaceItemInfo().apply {
                intent = Intent().setComponent(VISIBLE_TASK_COMPONENT)
                user = TEST_USER
            }
        val view = View(context).apply { tag = itemInfo }

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                view,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(visibleTaskView).isEqualTo(result)
    }

    @Test
    fun findTaskViewToLaunch_viewHasMatchingItemInfoButTaskInvisible_returnsNull() {
        val itemInfo =
            WorkspaceItemInfo().apply {
                intent = Intent().setComponent(INVISIBLE_TASK_COMPONENT)
                user = TEST_USER
            }
        val view = View(context).apply { tag = itemInfo }

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                view,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_viewHasMatchingItemInfoButNoTaskMatch_returnsNull() {
        val differentComponent = ComponentName("com.different", "Activity")
        val itemInfo =
            WorkspaceItemInfo().apply {
                intent = Intent().setComponent(differentComponent)
                user = TEST_USER
            }
        val view = View(context).apply { tag = itemInfo }

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                view,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_matchingOpeningSurface_returnsTaskView() {
        val surface =
            AnimatedSurface().apply {
                taskId = VISIBLE_TASK_ID
                mode = AnimatedSurface.Mode.OPENING
            }
        val surfaces = arrayOf(surface)

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                surfaces,
                /* info= */ null,
            )
        assertThat(visibleTaskView).isEqualTo(result)
    }

    @Test
    fun findTaskViewToLaunch_matchingOpeningSurfaceButInvisible_returnsNull() {
        val surface =
            AnimatedSurface().apply {
                taskId = INVISIBLE_TASK_ID
                mode = AnimatedSurface.Mode.OPENING
            }
        val surfaces = arrayOf(surface)

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                surfaces,
                /* info= */ null,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_transitionInfoHasTransitOpen_returnsTaskView() {
        val taskInfo = createRunningTaskInfo(VISIBLE_TASK_ID)
        val change = createChange(WindowManager.TRANSIT_OPEN, taskInfo)
        val transitionInfo = createTransitionInfo(listOf(change))

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                /* surfaces= */ null,
                transitionInfo,
            )
        assertThat(visibleTaskView).isEqualTo(result)
    }

    @Test
    fun findTaskViewToLaunch_transitionInfoHasTransitToFront_returnsTaskView() {
        val taskInfo = createRunningTaskInfo(VISIBLE_TASK_ID)
        val change = createChange(WindowManager.TRANSIT_TO_FRONT, taskInfo)
        val transitionInfo = createTransitionInfo(listOf(change))

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                /* surfaces= */ null,
                transitionInfo,
            )
        assertThat(visibleTaskView).isEqualTo(result)
    }

    @Test
    fun findTaskViewToLaunch_transitionInfoHasOtherTransitMode_returnsNull() {
        val taskInfo = createRunningTaskInfo(VISIBLE_TASK_ID)
        val change = createChange(WindowManager.TRANSIT_CLOSE, taskInfo)
        val transitionInfo = createTransitionInfo(listOf(change))

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                /* surfaces= */ null,
                transitionInfo,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_transitionInfoHasTransitOpenButInvisible_returnsNull() {
        val taskInfo = createRunningTaskInfo(INVISIBLE_TASK_ID)
        val change = createChange(WindowManager.TRANSIT_OPEN, taskInfo)
        val transitionInfo = createTransitionInfo(listOf(change))

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                View(context),
                /* surfaces= */ null,
                transitionInfo,
            )
        assertThat(result).isNull()
    }

    @Test
    fun findTaskViewToLaunch_noMatchingTaskView_returnsNull() {
        val view = View(context)

        val result =
            taskViewUtils.findTaskViewToLaunch(
                recentsView,
                view,
                /* surfaces= */ null,
                /* info= */ null,
            )
        assertThat(result).isNull()
    }

    @Test
    fun isLaunchingHome_notDesktopTaskView_returnsFalse() {
        val taskView = mock<TaskView>()

        assertThat(taskViewUtils.isLaunchingHome(taskView)).isFalse()
    }

    @Test
    fun isLaunchingHome_desktopTaskViewNotAllTasksMinimized_returnsFalse() {
        val desktopTaskView = mock<DesktopTaskView> { on { areAllTasksMinimized() } doReturn false }

        assertThat(taskViewUtils.isLaunchingHome(desktopTaskView)).isFalse()
    }

    @Test
    fun isLaunchingHome_desktopTaskViewMinimizedButNotShowHomeBehind_returnsFalse() {
        val desktopTaskView =
            mock<DesktopTaskView> {
                on { areAllTasksMinimized() } doReturn true
                on { displayId } doReturn DEFAULT_DISPLAY
            }
        fakeDesktopState.shouldShowHomeBehindDesktop = false

        assertThat(taskViewUtils.isLaunchingHome(desktopTaskView)).isFalse()
    }

    @Test
    fun isLaunchingHome_desktopTaskViewMinimizedAndShowHomeBehind_returnsTrue() {
        val desktopTaskView =
            mock<DesktopTaskView> {
                on { areAllTasksMinimized() } doReturn true
                on { displayId } doReturn DEFAULT_DISPLAY
            }
        fakeDesktopState.shouldShowHomeBehindDesktop = true

        assertThat(taskViewUtils.isLaunchingHome(desktopTaskView)).isTrue()
    }

    @Test
    @UiThreadTest
    fun createRecentsWindowAnimator_recentsSurfaceManagerContainer_mutesHomeAlphaToZero() {
        val mockDeviceProfile = setupDeviceProfile(/* isLargeScreen= */ false)
        val mockContainer: RecentsSurfaceManager = mock {
            on { deviceProfile } doReturn mockDeviceProfile
        }
        // Configure TaskView to return the RecentsSurfaceManager context and run as an active task.
        val mockTaskView: TaskView =
            setupAnimatorTaskViewMock(
                mockContainer,
                /* isTaskRunning= */ true,
                /* displayId= */ DEFAULT_DISPLAY,
            )
        val fakeRemoteTargetApp = createRemoteAnimationTarget(Rect(0, 0, 100, 100))

        taskViewUtils.createRecentsWindowAnimator(
            recentsView,
            mockTaskView,
            /* skipViewChanges= */ true,
            /* appTargets= */ emptyArray(),
            /* wallpaperTargets= */ emptyArray(),
            /* nonAppTargets= */ emptyArray(),
            /* depthController= */ null,
            /* transitionInfo= */ null,
            /* appearedTaskId= */ -1,
            /* out= */ mock<PendingAnimation>(),
        )

        // Capture HomeBuilderProxy registered on TransformParams.
        val homeBuilderProxyCaptor = argumentCaptor<TransformParams.BuilderProxy>()
        verify(mockTransformParams, atLeastOnce())
            .setHomeBuilderProxy(homeBuilderProxyCaptor.capture())
        // Simulate invoking onBuildTargetParams on the captured HomeBuilderProxy.
        homeBuilderProxyCaptor.firstValue.onBuildTargetParams(
            mockBuilder,
            fakeRemoteTargetApp,
            mockTransformParams,
        )
        // Verify Home alpha is muted to 0f and surface is shown when Recents runs within its own
        // window (container is of type RecentsSurfaceManager)
        verify(mockBuilder).setAlpha(0f)
        verify(mockBuilder).setShow()
    }

    @Test
    @UiThreadTest
    fun createRecentsWindowAnimator_launchDeskWithHomeBehindInWindowedRecents_keepsHomeVisible() {
        // Configure DesktopState so shouldShowHomeBehindDesktop(DEFAULT_DISPLAY) returns false.
        fakeDesktopState.shouldShowHomeBehindDesktop = true
        val mockDeviceProfile = setupDeviceProfile(/* isLargeScreen= */ false)
        val mockContainer: RecentsSurfaceManager = mock {
            on { deviceProfile } doReturn mockDeviceProfile
        }
        // Configure DesktopTaskView to return the RecentsSurfaceManager context and run as an
        // active task.
        val mockDesktopTaskView: DesktopTaskView = mock {
            on { context } doReturn mockContainer
            on { isRunningTask } doReturn true
            on { displayId } doReturn DEFAULT_DISPLAY
        }
        val fakeRemoteTargetApp = createRemoteAnimationTarget(Rect(0, 0, 100, 100))

        taskViewUtils.createRecentsWindowAnimator(
            recentsView,
            mockDesktopTaskView,
            /* skipViewChanges= */ true,
            /* appTargets= */ emptyArray(),
            /* wallpaperTargets= */ emptyArray(),
            /* nonAppTargets= */ emptyArray(),
            /* depthController= */ null,
            /* transitionInfo= */ null,
            /* appearedTaskId= */ -1,
            /* out= */ mock<PendingAnimation>(),
        )

        // Capture HomeBuilderProxy registered on TransformParams.
        val homeBuilderProxyCaptor = argumentCaptor<TransformParams.BuilderProxy>()
        verify(mockTransformParams, atLeastOnce())
            .setHomeBuilderProxy(homeBuilderProxyCaptor.capture())
        // Simulate invoking onBuildTargetParams on the captured HomeBuilderProxy.
        homeBuilderProxyCaptor.firstValue.onBuildTargetParams(
            mockBuilder,
            fakeRemoteTargetApp,
            mockTransformParams,
        )
        // Verify Home is visible (alpha is 1f) and surface is shown when Recents runs within its
        // own window (container is of type RecentsSurfaceManager)
        verify(mockBuilder).setAlpha(1f)
        verify(mockBuilder).setShow()
    }

    @Test
    @UiThreadTest
    fun createRecentsWindowAnimator_notRecentsSurfaceManagerContainer_doesNotSetHomeBuilderProxy() {
        // Mock RecentsActivity container (a standard RecentsViewContainer that is NOT a
        // RecentsSurfaceManager).
        val mockDeviceProfile = setupDeviceProfile(/* isLargeScreen= */ false)
        val mockContainer: RecentsActivity = mock {
            on { deviceProfile } doReturn mockDeviceProfile
        }
        // Configure TaskView to return the RecentsActivity context and run as an active task.
        val mockTaskView: TaskView =
            setupAnimatorTaskViewMock(
                mockContainer,
                /* isTaskRunning= */ true,
                /* displayId= */ DEFAULT_DISPLAY,
            )

        taskViewUtils.createRecentsWindowAnimator(
            recentsView,
            mockTaskView,
            /* skipViewChanges= */ true,
            /* appTargets= */ emptyArray(),
            /* wallpaperTargets= */ emptyArray(),
            /* nonAppTargets= */ emptyArray(),
            /* depthController= */ null,
            /* transitionInfo= */ null,
            /* appearedTaskId= */ -1,
            /* out= */ mock<PendingAnimation>(),
        )

        // Verify that HomeBuilderProxy is never registered on the remote target handle.
        verify(mockTransformParams, never()).setHomeBuilderProxy(any())
    }

    private fun createRunningTaskInfo(taskId: Int): RunningTaskInfo {
        return RunningTaskInfo().apply { this.taskId = taskId }
    }

    private fun createChange(mode: Int, taskInfo: RunningTaskInfo?): TransitionInfo.Change =
        TransitionInfo.Change(null, SurfaceControl()).apply {
            setMode(mode)
            setTaskInfo(taskInfo)
        }

    private fun createTransitionInfo(changes: List<TransitionInfo.Change>): TransitionInfo {
        val info = TransitionInfo(WindowManager.TRANSIT_OPEN, 0)
        changes.forEach { change -> info.addChange(change) }
        return info
    }

    private fun createRemoteAnimationTarget(localBounds: Rect): RemoteAnimationTarget {
        return RemoteAnimationTarget(
            /* taskId= */ 0,
            /* mode= */ 0,
            /* leash= */ null,
            /* isTranslucent= */ false,
            /* clipRect= */ null,
            /* contentInsets= */ null,
            /* prefixOrderIndex= */ 0,
            /* position= */ null,
            /* localBounds= */ localBounds,
            /* screenSpaceBounds= */ null,
            /* windowConfiguration= */ mock<WindowConfiguration>(),
            /* isNotInRecents= */ false,
            /* startLeash= */ null,
            /* startBounds= */ null,
            /* taskInfo= */ null,
            /* allowEnterPip= */ false,
        )
    }

    private fun setupAnimatorTaskViewMock(
        containerContext: Context,
        isTaskRunning: Boolean,
        display: Int,
    ): TaskView = mock {
        on { context } doReturn containerContext
        on { isRunningTask } doReturn isTaskRunning
        on { displayId } doReturn display
    }

    private fun setupDeviceProfile(largeScreenProp: Boolean): DeviceProfile {
        val mockDeviceProperties =
            mock<DeviceProperties> { on { isLargeScreen } doReturn largeScreenProp }
        return mock<DeviceProfile> { on { deviceProperties } doReturn mockDeviceProperties }
    }

    private companion object {
        const val VISIBLE_TASK_ID = 123
        const val INVISIBLE_TASK_ID = 456
        val VISIBLE_TASK_COMPONENT = ComponentName("com.android.launcher3", "VisibleActivity")
        val INVISIBLE_TASK_COMPONENT = ComponentName("com.android.launcher3", "InvisibleActivity")
        val TEST_USER: UserHandle = UserHandle.of(0)
    }
}
