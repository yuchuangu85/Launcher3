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

import android.annotation.ColorInt
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.ColorUtils
import com.android.launcher3.concurrent.annotations.LightweightBackground
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority
import com.android.quickstep.recents.domain.model.TaskId
import com.android.quickstep.recents.domain.model.TaskLayoutConfig
import com.android.quickstep.recents.domain.model.TaskLayoutState
import com.android.quickstep.recents.domain.model.TaskLayoutState.DesktopTaskLayoutState
import com.android.quickstep.recents.domain.model.TaskModel
import com.android.quickstep.recents.domain.usecase.GetDesktopTaskLayoutStateUseCase
import com.android.quickstep.recents.domain.usecase.GetSysUiStatusNavFlagsUseCase
import com.android.quickstep.recents.domain.usecase.GetTaskByIdUseCase
import com.android.quickstep.recents.domain.usecase.GetTaskUseCase
import com.android.quickstep.recents.domain.usecase.GetThumbnailPositionUseCase
import com.android.quickstep.recents.domain.usecase.IsThumbnailValidUseCase
import com.android.quickstep.recents.domain.usecase.ThumbnailPosition
import com.android.quickstep.recents.viewmodel.RecentsViewData
import com.android.quickstep.views.TaskViewType
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.recents.model.ThumbnailData
import com.android.wm.shell.shared.split.SplitBounds
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/**
 * ViewModel used for [com.android.quickstep.views.TaskView],
 * [com.android.quickstep.views.DesktopTaskView] and [com.android.quickstep.views.GroupedTaskView].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TaskViewModel
@Inject
constructor(
    recentsViewData: RecentsViewData,
    private val getTaskUseCase: GetTaskUseCase,
    private val getTaskByIdUseCase: GetTaskByIdUseCase,
    private val getSysUiStatusNavFlagsUseCase: GetSysUiStatusNavFlagsUseCase,
    private val isThumbnailValidUseCase: IsThumbnailValidUseCase,
    private val getThumbnailPositionUseCase: GetThumbnailPositionUseCase,
    private val getDesktopTaskLayoutStateUseCase: GetDesktopTaskLayoutStateUseCase,
    @LightweightBackground(LightweightBackgroundPriority.UI)
    private val lightweightBackgroundDispatcher: CoroutineDispatcher,
) {
    private lateinit var taskViewType: TaskViewType
    private val taskIds = MutableStateFlow(emptySet<Int>())

    private val taskModels =
        taskIds.flatMapLatest { ids ->
            if (ids.isEmpty()) {
                flowOf(emptyArray<Pair<Int, TaskModel?>>())
            } else {
                // Combine Tasks requests
                val taskFlows =
                    ids.map { id ->
                        getTaskUseCase(id).distinctUntilChanged().map { taskModel ->
                            id to taskModel
                        }
                    }
                combine(taskFlows) { taskArray -> taskArray }
            }
        }

    val state: Flow<TaskTileUiState> =
        com.android.launcher3.util.coroutines
            .combine(
                taskModels,
                recentsViewData.runningTaskIds,
                recentsViewData.runningTaskShowScreenshot,
                recentsViewData.overlayEnabled,
                recentsViewData.settledFullyVisibleTaskIds,
                recentsViewData.centralTaskIds,
                recentsViewData.canDismissDesktopTask,
            ) {
                taskModels: Array<Pair<Int, TaskModel?>>,
                runningTaskIds: Set<Int>,
                runningTaskShowScreenshot: Boolean,
                isOverlayEnabled: Boolean,
                settledFullyVisibleTaskIds: Set<Int>,
                centralTaskIds: Set<Int>,
                canDismissDesktopTask: Boolean ->
                val taskIds = taskModels.map { it.first }.toSet()
                val isCentralTask = taskIds == centralTaskIds
                val overlayEnabled =
                    when (taskViewType) {
                        TaskViewType.SINGLE -> {
                            isOverlayEnabled && settledFullyVisibleTaskIds.any { it in taskIds }
                        }
                        else -> false
                    }
                val isLiveTile = runningTaskIds == taskIds && !runningTaskShowScreenshot
                val taskData = mapToTaskData(taskModels.toList(), isLiveTile)
                val canDismissTask = taskViewType != TaskViewType.DESKTOP || canDismissDesktopTask

                mapToTaskTile(taskData, overlayEnabled, isCentralTask, canDismissTask)
            }
            .distinctUntilChanged()
            .debounce { state ->
                // Debouncing only when thumbnails are not present gives the best results.
                // This is because thumbnail loading is a decent predictor of there being no more
                // emissions to come as they are typically the last emission for a TaskView.
                if (state.tasks.any { (it as? TaskData.Data)?.thumbnailData?.thumbnail == null }) {
                    DEBOUNCE_DELAY_MS
                } else {
                    0
                }
            }
            .flowOn(lightweightBackgroundDispatcher)

    var taskLayoutStateMap = emptyMap<TaskId, TaskLayoutState>()
        @VisibleForTesting set

    fun onBind(taskViewType: TaskViewType, vararg taskId: TaskId) {
        this.taskViewType = taskViewType
        taskIds.value =
            taskId.toSet().also { Log.d(TAG, "bind $this as $taskViewType to taskIds: $it") }
    }

    fun onUnbind() {
        taskIds.value = emptySet()
        Log.d(TAG, "unbind $this")
    }

    fun isThumbnailValid(
        thumbnail: ThumbnailData?,
        width: Int,
        height: Int,
        splitBounds: SplitBounds?,
        stagePosition: Int,
    ): Boolean = isThumbnailValidUseCase(thumbnail, width, height, splitBounds, stagePosition)

    fun getThumbnailPosition(
        thumbnail: ThumbnailData?,
        width: Int,
        height: Int,
        isRtl: Boolean,
        splitBounds: SplitBounds?,
        splitPosition: Int,
        densityDpi: Int,
    ): ThumbnailPosition =
        getThumbnailPositionUseCase(
            thumbnailData = thumbnail,
            width = width,
            height = height,
            isRtl = isRtl,
            splitBounds,
            splitPosition,
            densityDpi,
        )

    inline fun <reified T : TaskLayoutState> getTaskLayoutState(taskId: TaskId): T? {
        val state = taskLayoutStateMap[taskId]
        return if (state is T) {
            state
        } else {
            null
        }
    }

    fun updateTasksLayouts(
        tasks: List<Task>,
        layoutConfig: TaskLayoutConfig,
        dismissedTaskId: TaskId? = null,
    ) {
        // For standard task views, we might not need complex organization in the VM yet.
        when (layoutConfig) {
            is TaskLayoutConfig.DesktopLayoutConfig -> {
                val oldTaskLayoutStateMap =
                    taskLayoutStateMap
                        .mapNotNull { (taskId, layoutState) ->
                            (layoutState as? DesktopTaskLayoutState)?.let {
                                taskId to it.overviewPosition
                            }
                        }
                        .toMap()

                taskLayoutStateMap =
                    getDesktopTaskLayoutStateUseCase(
                        tasks = tasks,
                        layoutConfig = layoutConfig,
                        oldTaskOverviewPositionsMap = oldTaskLayoutStateMap,
                        dismissedTaskId = dismissedTaskId,
                    )
            }
        }
    }

    /** Asynchronously queries the [Task] associated with [taskId] from [RecentTasksRepository]. */
    suspend fun getTaskById(taskId: Int): Task? = withContext(lightweightBackgroundDispatcher){
         getTaskByIdUseCase(taskId)
    }

    private fun mapToTaskTile(
        tasks: List<TaskData>,
        overlayEnabled: Boolean,
        isCentralTask: Boolean,
        canDismissTask: Boolean,
    ): TaskTileUiState {
        val firstThumbnailData = (tasks.firstOrNull() as? TaskData.Data)?.thumbnailData
        return TaskTileUiState(
            tasks = tasks,
            hasHeader = taskViewType == TaskViewType.DESKTOP,
            sysUiStatusNavFlags = getSysUiStatusNavFlagsUseCase(firstThumbnailData),
            taskOverlayEnabled = overlayEnabled,
            isCentralTask = isCentralTask,
            canDismissTask = canDismissTask,
        )
    }

    private fun mapToTaskData(
        result: List<Pair<TaskId, TaskModel?>>,
        isLiveTile: Boolean,
    ): List<TaskData> = result.map { mapToTaskData(it.first, it.second, isLiveTile) }

    private fun mapToTaskData(taskId: TaskId, result: TaskModel?, isLiveTile: Boolean): TaskData =
        result?.let {
            val shouldDisableActionsForNoThumbnail =
                !result.isLocked && !result.isAppLocked && result.thumbnail?.thumbnail == null
            TaskData.Data(
                taskId = taskId,
                packageName = result.packageName,
                title = result.title,
                titleDescription = result.titleDescription,
                icon = result.icon,
                thumbnailData = result.thumbnail,
                backgroundColor = result.backgroundColor.removeAlpha(),
                isLocked = result.isLocked,
                isLiveTile = isLiveTile && !result.isMinimized,
                remainingAppTimerDuration = result.remainingAppDuration,
                isAppLocked = result.isAppLocked,
                shouldDisableActionsForNoThumbnail = shouldDisableActionsForNoThumbnail,
                systemBarsAppearance = result.systemBarsAppearance,
            )
        } ?: TaskData.NoData(taskId)

    @ColorInt private fun Int.removeAlpha(): Int = ColorUtils.setAlphaComponent(this, 0xff)

    private companion object {
        const val TAG = "TaskViewModel"
        const val DEBOUNCE_DELAY_MS = 16L
    }
}
