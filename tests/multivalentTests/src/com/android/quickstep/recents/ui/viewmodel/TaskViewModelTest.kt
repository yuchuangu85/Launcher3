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

package com.android.quickstep.recents.ui.viewmodel

import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.ShapeDrawable
import android.view.WindowInsetsController.APPEARANCE_LIGHT_CAPTION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_BOTTOM_OR_RIGHT
import com.android.launcher3.util.SystemUiController.FLAG_LIGHT_NAV
import com.android.launcher3.util.SystemUiController.FLAG_LIGHT_STATUS
import com.android.launcher3.util.TaskKeyUtil
import com.android.quickstep.recents.data.FakeRecentsRotationStateRepository
import com.android.quickstep.recents.domain.model.TaskLayoutConfig
import com.android.quickstep.recents.domain.model.TaskLayoutState.DesktopTaskLayoutState
import com.android.quickstep.recents.domain.model.TaskModel
import com.android.quickstep.recents.domain.model.TaskPosition
import com.android.quickstep.recents.domain.usecase.GetDesktopTaskLayoutStateUseCase
import com.android.quickstep.recents.domain.usecase.GetSysUiStatusNavFlagsUseCase
import com.android.quickstep.recents.domain.usecase.GetTaskByIdUseCase
import com.android.quickstep.recents.domain.usecase.GetTaskUseCase
import com.android.quickstep.recents.domain.usecase.GetThumbnailPositionUseCase
import com.android.quickstep.recents.domain.usecase.IsThumbnailValidUseCase
import com.android.quickstep.recents.viewmodel.RecentsViewData
import com.android.quickstep.views.TaskViewType
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.recents.model.ThumbnailData
import com.android.wm.shell.shared.split.SplitBounds
import com.android.wm.shell.shared.split.SplitScreenConstants
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.anyInt
import org.mockito.Mockito.spy
import org.mockito.Mockito.verify
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class TaskViewModelTest {
    private val unconfinedTestDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(unconfinedTestDispatcher)

    private val recentsViewData = RecentsViewData()
    private val getTaskUseCase = mock<GetTaskUseCase>()
    private val getTaskByIdUseCase = mock<GetTaskByIdUseCase>()
    private val getThumbnailPositionUseCase = mock<GetThumbnailPositionUseCase>()
    private val isThumbnailValidUseCase =
        spy(IsThumbnailValidUseCase(FakeRecentsRotationStateRepository()))
    private val getDesktopTaskLayoutStateUseCase = mock<GetDesktopTaskLayoutStateUseCase>()
    private lateinit var sut: TaskViewModel

    @Before
    fun setUp() {
        sut = createTaskViewModel()
        whenever(getTaskUseCase.invoke(TASK_MODEL_1.id)).thenReturn(flow { emit(TASK_MODEL_1) })
        whenever(getTaskUseCase.invoke(TASK_MODEL_2.id)).thenReturn(flow { emit(TASK_MODEL_2) })
        whenever(getTaskUseCase.invoke(TASK_MODEL_3.id)).thenReturn(flow { emit(TASK_MODEL_3) })
        whenever(getTaskUseCase.invoke(TASK_MODEL_MINIMIZED.id))
            .thenReturn(flow { emit(TASK_MODEL_MINIMIZED) })
        whenever(getTaskUseCase.invoke(TASK_MODEL_APP_LOCKED.id))
            .thenReturn(flow { emit(TASK_MODEL_APP_LOCKED) })
        whenever(getTaskUseCase.invoke(INVALID_TASK_ID)).thenReturn(flow { emit(null) })
        recentsViewData.runningTaskIds.value = emptySet()
    }

    @Test
    fun singleTaskRetrieved_when_validTaskId() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)
            val expectedResult =
                TaskTileUiState(
                    tasks = listOf(TASK_MODEL_1.toUiState()),
                    hasHeader = false,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun hasHeader_when_taskViewTypeIsDesktop() =
        testScope.runTest {
            val expectedResults =
                mapOf(
                    TaskViewType.SINGLE to false,
                    TaskViewType.GROUPED to false,
                    TaskViewType.DESKTOP to true,
                )

            expectedResults.forEach { (type, expectedResult) ->
                sut =
                    TaskViewModel(
                        recentsViewData = recentsViewData,
                        getTaskUseCase = getTaskUseCase,
                        getTaskByIdUseCase = getTaskByIdUseCase,
                        getSysUiStatusNavFlagsUseCase = GetSysUiStatusNavFlagsUseCase(),
                        isThumbnailValidUseCase = isThumbnailValidUseCase,
                        getThumbnailPositionUseCase = getThumbnailPositionUseCase,
                        getDesktopTaskLayoutStateUseCase = getDesktopTaskLayoutStateUseCase,
                        lightweightBackgroundDispatcher = unconfinedTestDispatcher,
                    )
                sut.onBind(type, TASK_MODEL_1.id)
                assertThat(sut.state.first().hasHeader).isEqualTo(expectedResult)
            }
        }

    @Test
    fun multipleTasksRetrieved_when_validTaskIds() =
        testScope.runTest {
            sut.onBind(
                TaskViewType.DESKTOP,
                TASK_MODEL_1.id,
                TASK_MODEL_2.id,
                TASK_MODEL_3.id,
                INVALID_TASK_ID,
            )
            val expectedResult =
                TaskTileUiState(
                    tasks =
                        listOf(
                            TASK_MODEL_1.toUiState(),
                            TASK_MODEL_2.toUiState(),
                            TASK_MODEL_3.toUiState(),
                            TaskData.NoData(INVALID_TASK_ID),
                        ),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun isLiveTile_when_runningTasksMatchTasks() =
        testScope.runTest {
            recentsViewData.runningTaskShowScreenshot.value = false
            recentsViewData.runningTaskIds.value =
                setOf(TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            sut.onBind(TaskViewType.DESKTOP, TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            val expectedResult =
                TaskTileUiState(
                    tasks =
                        listOf(
                            TASK_MODEL_1.toUiState(isLiveTile = true),
                            TASK_MODEL_2.toUiState(isLiveTile = true),
                            TASK_MODEL_3.toUiState(isLiveTile = true),
                        ),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun isMixedLiveTile_when_oneTaskIsMinimized() =
        testScope.runTest {
            recentsViewData.runningTaskShowScreenshot.value = false
            recentsViewData.runningTaskIds.value =
                setOf(TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id, TASK_MODEL_MINIMIZED.id)
            sut.onBind(
                TaskViewType.DESKTOP,
                TASK_MODEL_1.id,
                TASK_MODEL_2.id,
                TASK_MODEL_3.id,
                TASK_MODEL_MINIMIZED.id,
            )
            val expectedResult =
                TaskTileUiState(
                    tasks =
                        listOf(
                            TASK_MODEL_1.toUiState(isLiveTile = true),
                            TASK_MODEL_2.toUiState(isLiveTile = true),
                            TASK_MODEL_3.toUiState(isLiveTile = true),
                            TASK_MODEL_MINIMIZED.toUiState(isLiveTile = false),
                        ),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun isNotLiveTile_when_runningTaskShowScreenshotIsTrue() =
        testScope.runTest {
            recentsViewData.runningTaskShowScreenshot.value = true
            recentsViewData.runningTaskIds.value =
                setOf(TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            sut.onBind(TaskViewType.DESKTOP, TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            val expectedResult =
                TaskTileUiState(
                    tasks =
                        listOf(
                            TASK_MODEL_1.toUiState(),
                            TASK_MODEL_2.toUiState(),
                            TASK_MODEL_3.toUiState(),
                        ),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun isNotLiveTile_when_runningTasksMatchPartialTasks_lessRunningTasks() =
        testScope.runTest {
            recentsViewData.runningTaskShowScreenshot.value = false
            recentsViewData.runningTaskIds.value = setOf(TASK_MODEL_1.id, TASK_MODEL_2.id)
            sut.onBind(TaskViewType.DESKTOP, TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            val expectedResult =
                TaskTileUiState(
                    tasks =
                        listOf(
                            TASK_MODEL_1.toUiState(),
                            TASK_MODEL_2.toUiState(),
                            TASK_MODEL_3.toUiState(),
                        ),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun isNotLiveTile_when_runningTasksMatchPartialTasks_moreRunningTasks() =
        testScope.runTest {
            recentsViewData.runningTaskShowScreenshot.value = false
            recentsViewData.runningTaskIds.value =
                setOf(TASK_MODEL_1.id, TASK_MODEL_2.id, TASK_MODEL_3.id)
            sut.onBind(TaskViewType.DESKTOP, TASK_MODEL_1.id, TASK_MODEL_2.id)
            val expectedResult =
                TaskTileUiState(
                    tasks = listOf(TASK_MODEL_1.toUiState(), TASK_MODEL_2.toUiState()),
                    hasHeader = true,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_LIGHT_THEME,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                    canDismissTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun noDataAvailable_when_InvalidTaskId() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, INVALID_TASK_ID)
            val expectedResult =
                TaskTileUiState(
                    listOf(TaskData.NoData(INVALID_TASK_ID)),
                    hasHeader = false,
                    sysUiStatusNavFlags = FLAGS_APPEARANCE_DEFAULT,
                    taskOverlayEnabled = false,
                    isCentralTask = false,
                )
            assertThat(sut.state.first()).isEqualTo(expectedResult)
        }

    @Test
    fun taskOverlayEnabled_when_OverlayIsEnabledForVisibleSingleTask() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)
            recentsViewData.overlayEnabled.value = true
            recentsViewData.settledFullyVisibleTaskIds.value = setOf(1)

            assertThat(sut.state.first().taskOverlayEnabled).isTrue()
        }

    @Test
    fun taskOverlayDisabled_when_OverlayIsEnabledForInvisibleTask() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)
            recentsViewData.overlayEnabled.value = true
            recentsViewData.settledFullyVisibleTaskIds.value = setOf(2)

            assertThat(sut.state.first().taskOverlayEnabled).isFalse()
        }

    @Test
    fun taskOverlayDisabled_when_OverlayIsDisabledForVisibleTask() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)
            recentsViewData.overlayEnabled.value = false
            recentsViewData.settledFullyVisibleTaskIds.value = setOf(1)

            assertThat(sut.state.first().taskOverlayEnabled).isFalse()
        }

    @Test
    fun taskOverlayDisabled_when_OverlayIsEnabledForVisibleDesktopTask() =
        testScope.runTest {
            sut = createTaskViewModel()
            sut.onBind(TaskViewType.DESKTOP, TASK_MODEL_1.id)
            recentsViewData.overlayEnabled.value = true
            recentsViewData.settledFullyVisibleTaskIds.value = setOf(1)

            assertThat(sut.state.first().taskOverlayEnabled).isFalse()
        }

    @Test
    fun taskOverlayDisabled_when_OverlayIsEnabledForVisibleGroupedTask() =
        testScope.runTest {
            sut = createTaskViewModel()
            sut.onBind(TaskViewType.GROUPED, TASK_MODEL_1.id)
            recentsViewData.overlayEnabled.value = true
            recentsViewData.settledFullyVisibleTaskIds.value = setOf(1)

            assertThat(sut.state.first().taskOverlayEnabled).isFalse()
        }

    @Test
    fun isCentralTask_when_CentralTaskIdsMatchTaskIds() =
        testScope.runTest {
            sut.onBind(TaskViewType.GROUPED, TASK_MODEL_1.id, TASK_MODEL_2.id)
            recentsViewData.centralTaskIds.value = setOf(TASK_MODEL_1.id, TASK_MODEL_2.id)

            assertThat(sut.state.first().isCentralTask).isTrue()
        }

    @Test
    fun isNotCentralTask_when_CentralTaskIdsDoMatchTaskIds() =
        testScope.runTest {
            sut.onBind(TaskViewType.GROUPED, TASK_MODEL_1.id, TASK_MODEL_2.id)
            recentsViewData.centralTaskIds.value = setOf(TASK_MODEL_3.id)

            assertThat(sut.state.first().isCentralTask).isFalse()
        }

    @Test
    fun state_emitsEmptyTasks_when_boundAsDesktopWithNoTasks() =
        testScope.runTest {
            sut.onBind(TaskViewType.DESKTOP)

            val state = sut.state.first()
            assertThat(state.tasks).isEmpty()
        }

    @Test
    fun canDismissTask_isPropagated_when_boundAsDesktopWithNoTasks() =
        testScope.runTest {
            sut.onBind(TaskViewType.DESKTOP)

            recentsViewData.canDismissDesktopTask.value = true
            assertThat(sut.state.first().canDismissTask).isTrue()

            recentsViewData.canDismissDesktopTask.value = false
            assertThat(sut.state.first().canDismissTask).isFalse()
        }

    @Test
    fun canDismissTask_isAlwaysTrue_when_boundAsNonDesktopTask() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)
            recentsViewData.canDismissDesktopTask.value = false

            val state = sut.state.first()
            assertThat(state.canDismissTask).isTrue()
        }

    @Test
    fun isAppLocked_when_TaskIsAppLocked() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_APP_LOCKED.id)

            val state = sut.state.first()
            val taskData = state.tasks.first() as TaskData.Data

            assertThat(taskData.isAppLocked).isTrue()
        }

    @Test
    fun isNotAppLocked_when_TaskIsNotAppLocked() =
        testScope.runTest {
            sut.onBind(TaskViewType.SINGLE, TASK_MODEL_1.id)

            val state = sut.state.first()
            val taskData = state.tasks.first() as TaskData.Data

            assertThat(taskData.isAppLocked).isFalse()
        }

    @Test
    fun shouldDisableActionsForNoThumbnail_nullThumbnailAndUnlocked_returnsTrue() =
        testScope.runTest {
            val taskModelNoThumbnail = TASK_MODEL_1.copy(thumbnail = ThumbnailData())
            whenever(getTaskUseCase.invoke(taskModelNoThumbnail.id))
                .thenReturn(flow { emit(taskModelNoThumbnail) })

            assertShouldDisableActionsForNoThumbnail(taskModelNoThumbnail.id, expectedValue = true)
        }

    @Test
    fun shouldDisableActionsForNoThumbnail_validThumbnail_returnsFalse() = testScope.runTest {
        val taskModelWithThumbnail =
            TASK_MODEL_1.copy(
                thumbnail =
                    ThumbnailData(
                        thumbnail = mock<android.graphics.Bitmap>(),
                        appearance = APPEARANCE_LIGHT_THEME,
                    )
            )
        whenever(getTaskUseCase.invoke(taskModelWithThumbnail.id))
            .thenReturn(flow { emit(taskModelWithThumbnail) })

        assertShouldDisableActionsForNoThumbnail(taskModelWithThumbnail.id, expectedValue = false)
    }

    @Test
    fun shouldDisableActionsForNoThumbnail_appLocked_returnsFalse() = testScope.runTest {
        assertShouldDisableActionsForNoThumbnail(TASK_MODEL_APP_LOCKED.id, expectedValue = false)
    }

    @Test
    fun shouldDisableActionsForNoThumbnail_workProfileLocked_returnsFalse() = testScope.runTest {
        assertShouldDisableActionsForNoThumbnail(TASK_MODEL_2.id, expectedValue = false)
    }

    @Test
    fun shouldShowSplash_calls_useCase() {
        val splitBounds =
            SplitBounds(
                /* leftTopBounds = */ Rect(),
                /* rightBottomBounds = */ Rect(),
                /* leftTopTaskId = */ 1,
                /* rightBottomTaskId = */ 2,
                /* leftTopTaskIds = */ listOf(1),
                /* rightBottomTaskIds = */ listOf(2),
                /* snapPosition = */ SplitScreenConstants.SNAP_TO_2_90_10,
            )
        sut.isThumbnailValid(
            thumbnail = null,
            width = 0,
            height = 0,
            splitBounds = splitBounds,
            stagePosition = STAGE_POSITION_BOTTOM_OR_RIGHT,
        )
        verify(isThumbnailValidUseCase)
            .invoke(
                anyOrNull(),
                anyInt(),
                anyInt(),
                eq(splitBounds),
                eq(STAGE_POSITION_BOTTOM_OR_RIGHT),
            )
    }

    @Test
    fun updateTasksLayouts_desktopConfig_delegatesToUseCase() {
        val tasks = emptyList<Task>()
        val layoutConfig = TEST_LAYOUT_CONFIG
        val expectedResult = emptyMap<Int, DesktopTaskLayoutState>()
        whenever(getDesktopTaskLayoutStateUseCase(eq(tasks), eq(layoutConfig), any(), isNull()))
            .thenReturn(expectedResult)

        sut.updateTasksLayouts(tasks, layoutConfig)

        verify(getDesktopTaskLayoutStateUseCase)
            .invoke(eq(tasks), eq(layoutConfig), any(), isNull())
        assertThat(sut.taskLayoutStateMap).isEqualTo(expectedResult)
    }

    @Test
    fun updateTasksLayouts_dismissedTaskId_delegatesToUseCase() {
        val tasks = emptyList<Task>()
        val layoutConfig = TEST_LAYOUT_CONFIG
        val expectedResult = emptyMap<Int, DesktopTaskLayoutState>()
        whenever(getDesktopTaskLayoutStateUseCase(eq(tasks), eq(layoutConfig), any(), isNull()))
            .thenReturn(expectedResult)
        val dismissedTaskId = -1

        sut.updateTasksLayouts(tasks, layoutConfig, dismissedTaskId)

        verify(getDesktopTaskLayoutStateUseCase)
            .invoke(eq(tasks), eq(layoutConfig), any(), eq(dismissedTaskId))
        assertThat(sut.taskLayoutStateMap).isEqualTo(expectedResult)
    }

    @Test
    fun updateTasksLayouts_withOldTaskLayoutStateMap_delegatesToUseCase() {
        val tasks = listOf(createTask(NEW_TASK_ID_1, NEW_TASK_BOUNDS_1))
        val layoutConfig = TEST_LAYOUT_CONFIG
        val expectedResult =
            mapOf(
                NEW_TASK_ID_1 to
                    DesktopTaskLayoutState(
                        fullscreenPosition = TaskPosition.Hidden(NEW_TASK_ID_1),
                        overviewPosition = TaskPosition.Hidden(NEW_TASK_ID_1),
                    )
            )
        whenever(getDesktopTaskLayoutStateUseCase(eq(tasks), eq(layoutConfig), any(), isNull()))
            .thenReturn(expectedResult)

        val oldTaskLayoutState =
            mapOf(
                NEW_TASK_ID_1 to
                    DesktopTaskLayoutState(
                        fullscreenPosition = TaskPosition.Hidden(NEW_TASK_ID_1),
                        overviewPosition = TaskPosition.Rendered(NEW_TASK_ID_1, NEW_TASK_BOUNDS_1),
                    )
            )
        sut.taskLayoutStateMap = oldTaskLayoutState

        sut.updateTasksLayouts(tasks, layoutConfig)

        val expectedOldOverviewPositions =
            mapOf(NEW_TASK_ID_1 to TaskPosition.Rendered(NEW_TASK_ID_1, NEW_TASK_BOUNDS_1))
        verify(getDesktopTaskLayoutStateUseCase)
            .invoke(eq(tasks), eq(layoutConfig), eq(expectedOldOverviewPositions), isNull())
        assertThat(sut.taskLayoutStateMap).isEqualTo(expectedResult)
    }

    @Test
    fun getTaskById_returnsTaskFromUseCase() =
        testScope.runTest {
            val task = createTask(TASK_MODEL_1.id, appBounds = null)
            whenever(getTaskByIdUseCase.invoke(TASK_MODEL_1.id)).thenReturn(task)

            val result = sut.getTaskById(TASK_MODEL_1.id)

            assertThat(result).isEqualTo(task)
        }

    private fun createTask(
        id: Int,
        appBounds: Rect?,
        isMinimized: Boolean = false,
        isActivityStackTransparent: Boolean = false,
        windowingMode: Int = 0,
    ) =
        Task().apply {
            key = TaskKeyUtil.createTaskKey(id, windowingMode)
            this.appBounds = appBounds
            this.key.numActivities = 1
            this.key.isActivityStackTransparent = isActivityStackTransparent
            this.isMinimized = isMinimized
        }

    private fun TaskModel.toUiState(isLiveTile: Boolean = false) =
        TaskData.Data(
            taskId = id,
            packageName = packageName,
            title = title,
            titleDescription = titleDescription,
            icon = icon!!,
            thumbnailData = thumbnail,
            backgroundColor = backgroundColor,
            isLocked = isLocked,
            isLiveTile = isLiveTile,
            remainingAppTimerDuration = remainingAppDuration,
            isAppLocked = isAppLocked,
            shouldDisableActionsForNoThumbnail =
                !isLocked && !isAppLocked && thumbnail?.thumbnail == null,
        )

    private fun createTaskViewModel() =
        TaskViewModel(
            recentsViewData = recentsViewData,
            getTaskUseCase = getTaskUseCase,
            getTaskByIdUseCase = getTaskByIdUseCase,
            getSysUiStatusNavFlagsUseCase = GetSysUiStatusNavFlagsUseCase(),
            isThumbnailValidUseCase = isThumbnailValidUseCase,
            getThumbnailPositionUseCase = getThumbnailPositionUseCase,
            getDesktopTaskLayoutStateUseCase = getDesktopTaskLayoutStateUseCase,
            lightweightBackgroundDispatcher = unconfinedTestDispatcher,
        )

    private suspend fun assertShouldDisableActionsForNoThumbnail(
        taskId: Int,
        expectedValue: Boolean,
    ) {
        sut.onBind(TaskViewType.SINGLE, taskId)
        val taskData = sut.state.first().tasks.first() as TaskData.Data
        assertThat(taskData.shouldDisableActionsForNoThumbnail).isEqualTo(expectedValue)
    }

    private companion object {
        private val TEST_LAYOUT_CONFIG =
            TaskLayoutConfig.DesktopLayoutConfig(
                desktopBounds = Rect(0, 0, 1000, 2000),
                topBottomMarginOneRow = 20,
                topMarginMultiRows = 20,
                bottomMarginMultiRows = 20,
                leftRightMarginOneRow = 20,
                leftRightMarginMultiRows = 20,
                horizontalPaddingBetweenTasks = 10,
                verticalPaddingBetweenTasks = 10,
                minTaskWidth = 100,
                maxRows = 4,
            )

        const val PACKAGE_NAME = "com.test"
        const val INVALID_TASK_ID = -1
        const val FLAGS_APPEARANCE_LIGHT_THEME = FLAG_LIGHT_STATUS or FLAG_LIGHT_NAV
        const val FLAGS_APPEARANCE_DEFAULT = 0
        const val APPEARANCE_LIGHT_THEME =
            APPEARANCE_LIGHT_CAPTION_BARS or
                APPEARANCE_LIGHT_STATUS_BARS or
                APPEARANCE_LIGHT_NAVIGATION_BARS

        val TASK_MODEL_1 =
            TaskModel(
                1,
                PACKAGE_NAME,
                "Title 1",
                "Content Description 1",
                ShapeDrawable(),
                ThumbnailData(appearance = APPEARANCE_LIGHT_THEME),
                Color.BLACK,
                isLocked = false,
                isMinimized = false,
                remainingAppDuration = Duration.ofMillis(30),
                isAppLocked = false,
            )
        val TASK_MODEL_2 =
            TaskModel(
                2,
                PACKAGE_NAME,
                "Title 2",
                "Content Description 2",
                ShapeDrawable(),
                ThumbnailData(appearance = APPEARANCE_LIGHT_THEME),
                Color.RED,
                isLocked = true,
                isMinimized = false,
                remainingAppDuration = Duration.ofHours(5).plusMinutes(2),
                isAppLocked = false,
            )
        val TASK_MODEL_3 =
            TaskModel(
                3,
                PACKAGE_NAME,
                "Title 3",
                "Content Description 3",
                ShapeDrawable(),
                ThumbnailData(appearance = APPEARANCE_LIGHT_THEME),
                Color.BLUE,
                isLocked = false,
                isMinimized = false,
                remainingAppDuration = null,
                isAppLocked = false,
            )
        val TASK_MODEL_MINIMIZED =
            TaskModel(
                4,
                PACKAGE_NAME,
                "Title 4",
                "Content Description 4",
                ShapeDrawable(),
                ThumbnailData(appearance = APPEARANCE_LIGHT_THEME),
                Color.BLUE,
                isLocked = false,
                isMinimized = true,
                remainingAppDuration = null,
                isAppLocked = false,
            )
        val TASK_MODEL_APP_LOCKED =
            TaskModel(
                5,
                PACKAGE_NAME,
                "Title 5",
                "Content Description 5",
                ShapeDrawable(),
                ThumbnailData(appearance = APPEARANCE_LIGHT_THEME),
                Color.GREEN,
                isLocked = false,
                isMinimized = false,
                remainingAppDuration = null,
                isAppLocked = true,
            )

        const val NEW_TASK_ID_1 = 1
        val NEW_TASK_BOUNDS_1 = Rect(0, 0, 1, 1)
    }
}
