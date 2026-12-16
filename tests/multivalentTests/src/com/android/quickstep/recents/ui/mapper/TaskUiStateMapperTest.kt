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

package com.android.quickstep.recents.ui.mapper

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ShapeDrawable
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.Surface
import android.view.WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_BOTTOM_OR_RIGHT
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_TOP_OR_LEFT
import com.android.quickstep.recents.ui.viewmodel.TaskData
import com.android.quickstep.task.TaskDismissButtonState
import com.android.quickstep.task.apptimer.TaskAppTimerUiState
import com.android.quickstep.task.thumbnail.TaskHeaderUiState
import com.android.quickstep.task.thumbnail.TaskThumbnailUiState
import com.android.quickstep.task.thumbnail.TaskThumbnailUiState.LiveTile
import com.android.quickstep.task.thumbnail.TaskThumbnailUiState.Snapshot
import com.android.systemui.shared.recents.model.ThumbnailData
import com.google.common.truth.Truth.assertThat
import java.time.Duration
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TaskUiStateMapperTest {

    @get:Rule val mSetFlagsRule = SetFlagsRule()

    /** TaskHeaderUiState */
    @Test
    fun taskData_isNull_returns_HideHeader() {
        val result =
            TaskUiStateMapper.toTaskHeaderState(
                taskData = null,
                hasHeader = false,
                onClickClose = null,
            )
        assertThat(result).isEqualTo(TaskHeaderUiState.HideHeader)
    }

    @Test
    fun taskData_hasHeader_and_taskData_returnsShowHeader() {
        val inputs =
            listOf(
                TASK_DATA.copy(isLiveTile = true),
                TASK_DATA.copy(isLiveTile = true, thumbnailData = null),
                TASK_DATA.copy(isLiveTile = true, isLocked = true),
                TASK_DATA.copy(isLiveTile = true, title = TASK_TITLE),
                TASK_DATA.copy(isLiveTile = true, isAppLocked = true),
            )
        val closeCallback: () -> Unit = {}
        val expected =
            TaskHeaderUiState.ThumbnailHeader(
                TASK_ICON,
                TASK_TITLE,
                TASK_TITLE_DESCRIPTION,
                closeCallback,
            )
        inputs.forEach { taskData ->
            val result =
                TaskUiStateMapper.toTaskHeaderState(
                    taskData = taskData,
                    hasHeader = true,
                    onClickClose = closeCallback,
                )
            assertThat(result).isEqualTo(expected)
        }
    }

    @Test
    fun taskData_hasHeader_noIcon_returns_ShowHeader() {
        val closeCallback: () -> Unit = {}
        val result =
            TaskUiStateMapper.toTaskHeaderState(
                taskData = TASK_DATA.copy(isLiveTile = true, icon = null),
                hasHeader = true,
                onClickClose = closeCallback,
            )
        val expected =
            TaskHeaderUiState.ThumbnailHeader(
                icon = null,
                title = TASK_TITLE,
                contentDescription = TASK_TITLE_DESCRIPTION,
                onClickClose = closeCallback,
            )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun taskData_hasHeader_noTitle_returns_ShowHeader() {
        val closeCallback: () -> Unit = {}
        val result =
            TaskUiStateMapper.toTaskHeaderState(
                taskData = TASK_DATA.copy(isLiveTile = true, title = null, titleDescription = null),
                hasHeader = true,
                onClickClose = closeCallback,
            )
        val expected =
            TaskHeaderUiState.ThumbnailHeader(
                icon = TASK_ICON,
                title = null,
                contentDescription = null,
                onClickClose = closeCallback,
            )
        assertThat(result).isEqualTo(expected)
    }

    /** TaskThumbnailUiState */
    @Test
    fun taskData_isNull_returns_Uninitialized() {
        val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = null)
        assertThat(result).isEqualTo(TaskThumbnailUiState.Uninitialized)
    }

    @Test
    fun taskData_isLiveTile_returns_LiveTile() {
        val inputs =
            listOf(
                TASK_DATA.copy(isLiveTile = true),
                TASK_DATA.copy(isLiveTile = true, thumbnailData = null),
                TASK_DATA.copy(isLiveTile = true, isLocked = true),
                TASK_DATA.copy(isLiveTile = true, isAppLocked = true),
            )
        inputs.forEach { input ->
            val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = input)
            assertThat(result).isEqualTo(LiveTile)
        }
    }

    @Test
    fun taskData_isStaticTile_returns_SnapshotSplash() {
        val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = TASK_DATA)

        val expected =
            TaskThumbnailUiState.SnapshotSplash(
                snapshot =
                    Snapshot(
                        backgroundColor = TASK_BACKGROUND_COLOR,
                        bitmap = TASK_THUMBNAIL,
                        thumbnailRotation = Surface.ROTATION_0,
                    ),
                splash = TASK_ICON,
            )

        assertThat(result).isEqualTo(expected)
    }

    @EnableFlags(android.security.Flags.FLAG_APP_LOCK_CORE)
    @Test
    fun taskData_isLocked_appLockCoreFlagEnabled_returns_AppLocked() {
        val inputs =
            listOf(
                TASK_DATA.copy(isLocked = true),
                TASK_DATA.copy(isLocked = true, isAppLocked = true),
                TASK_DATA.copy(isLocked = true, thumbnailData = null),
                TASK_DATA.copy(
                    isLocked = true,
                    thumbnailData = TASK_THUMBNAIL_DATA.copy(thumbnail = null),
                ),
                TASK_DATA.copy(isLocked = true, systemBarsAppearance = APPEARANCE_LIGHT_STATUS_BARS),
            )
        inputs.forEach { input ->
            val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = input)

            val expected =
                TaskThumbnailUiState.AppLocked(TASK_BACKGROUND_COLOR, input.systemBarsAppearance)
            assertThat(result).isEqualTo(expected)
        }
    }

    @DisableFlags(android.security.Flags.FLAG_APP_LOCK_CORE)
    @Test
    fun taskData_isLocked_appLockCoreFlagDisabled_returns_BackgroundOnly() {
        val inputs =
            listOf(
                TASK_DATA.copy(isLocked = true),
                TASK_DATA.copy(isLocked = true, isAppLocked = true),
                TASK_DATA.copy(isLocked = true, thumbnailData = null),
                TASK_DATA.copy(
                    isLocked = true,
                    thumbnailData = TASK_THUMBNAIL_DATA.copy(thumbnail = null),
                ),
            )
        inputs.forEach { input ->
            val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = input)

            val expected = TaskThumbnailUiState.BackgroundOnly(TASK_BACKGROUND_COLOR)
            assertThat(result).isEqualTo(expected)
        }
    }

    @Test
    fun taskData_isAppLocked_returns_AppLocked() {
        val inputs =
            listOf(
                TASK_DATA.copy(isAppLocked = true),
                TASK_DATA.copy(isAppLocked = true, thumbnailData = null),
                TASK_DATA.copy(
                    isAppLocked = true,
                    thumbnailData = TASK_THUMBNAIL_DATA.copy(thumbnail = null),
                ),
                TASK_DATA.copy(
                    isAppLocked = true,
                    systemBarsAppearance = APPEARANCE_LIGHT_STATUS_BARS,
                ),
            )
        inputs.forEach { input ->
            val result = TaskUiStateMapper.toTaskThumbnailUiState(taskData = input)

            val expected =
                TaskThumbnailUiState.AppLocked(TASK_BACKGROUND_COLOR, input.systemBarsAppearance)
            assertThat(result).isEqualTo(expected)
        }
    }

    @Test
    fun taskData_thumbnailDataIsNull_returns_BackgroundOnly() {
        val result =
            TaskUiStateMapper.toTaskThumbnailUiState(
                taskData = TASK_DATA.copy(thumbnailData = null)
            )

        val expected = TaskThumbnailUiState.BackgroundOnly(TASK_BACKGROUND_COLOR)
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun taskData_thumbnailIsNull_returns_BackgroundOnly() {
        val result =
            TaskUiStateMapper.toTaskThumbnailUiState(
                taskData =
                    TASK_DATA.copy(thumbnailData = TASK_THUMBNAIL_DATA.copy(thumbnail = null))
            )

        val expected = TaskThumbnailUiState.BackgroundOnly(TASK_BACKGROUND_COLOR)
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_nullTaskData_returnsUninitialized() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = true,
                stagePosition = STAGE_POSITION_DEFAULT,
                taskData = null,
            )

        val expected = TaskAppTimerUiState.Uninitialized
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_noTaskData_returnsUninitialized() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = true,
                stagePosition = STAGE_POSITION_DEFAULT,
                taskData = TaskData.NoData(TASK_ID),
            )

        val expected = TaskAppTimerUiState.Uninitialized
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_canShowAppTimerFalse_returnsNoTimer() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = false,
                stagePosition = STAGE_POSITION_DEFAULT,
                taskData = TASK_DATA,
            )

        val expected = TaskAppTimerUiState.NoTimer(taskDescription = TASK_TITLE_DESCRIPTION)
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_timerNullAndCanShow_returnsNoTimer() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = false,
                stagePosition = STAGE_POSITION_DEFAULT,
                taskData = TASK_DATA.copy(remainingAppTimerDuration = null),
            )

        val expected = TaskAppTimerUiState.NoTimer(taskDescription = TASK_TITLE_DESCRIPTION)
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_timerPresentAndCanShow_returnsTimer() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = true,
                stagePosition = STAGE_POSITION_DEFAULT,
                taskData = TASK_DATA.copy(remainingAppTimerDuration = TASK_APP_TIMER_DURATION),
            )

        val expected =
            TaskAppTimerUiState.Timer(
                timeRemaining = TASK_APP_TIMER_DURATION,
                taskDescription = TASK_DATA.titleDescription,
                taskPackageName = TASK_DATA.packageName,
                accessibilityActionId = R.id.action_digital_wellbeing_top_left,
            )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskAppTimer_stagePositionBottomOrRight_returnsTimerWithCorrectActionId() {
        val result =
            TaskUiStateMapper.toTaskAppTimerUiState(
                canShowAppTimer = true,
                stagePosition = STAGE_POSITION_BOTTOM_OR_RIGHT,
                taskData = TASK_DATA.copy(remainingAppTimerDuration = TASK_APP_TIMER_DURATION),
            )

        val expected =
            TaskAppTimerUiState.Timer(
                timeRemaining = TASK_APP_TIMER_DURATION,
                taskDescription = TASK_DATA.titleDescription,
                taskPackageName = TASK_DATA.packageName,
                accessibilityActionId = R.id.action_digital_wellbeing_bottom_right,
            )
        assertThat(result).isEqualTo(expected)
    }

    @Test
    fun toTaskDismissButtonState_canDismissTask_showDismissButton() {
        val result =
            TaskUiStateMapper.toTaskDismissButtonState(
                canDimissTask = true,
                onClickClose = CLOSE_CALLBACK,
            )

        assertThat(result).isEqualTo(TaskDismissButtonState.Enabled(CLOSE_CALLBACK))
    }

    @Test
    fun toTaskDismissButtonState_cannotDismissTask_hideDismissButton() {
        val result =
            TaskUiStateMapper.toTaskDismissButtonState(
                canDimissTask = false,
                onClickClose = CLOSE_CALLBACK,
            )
        assertThat(result).isEqualTo(TaskDismissButtonState.Disabled)
    }

    private companion object {
        const val TASK_TITLE = "Task 1"
        const val TASK_TITLE_DESCRIPTION = "Title Description 1"
        var TASK_ID = 1
        var PACKAGE_NAME = "com.test"
        val TASK_ICON = ShapeDrawable()
        val TASK_THUMBNAIL = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val TASK_THUMBNAIL_DATA =
            ThumbnailData(thumbnail = TASK_THUMBNAIL, rotation = Surface.ROTATION_0)
        val TASK_BACKGROUND_COLOR = Color.rgb(1, 2, 3)
        val TASK_APP_TIMER_DURATION: Duration = Duration.ofMillis(30)
        val STAGE_POSITION_DEFAULT = STAGE_POSITION_TOP_OR_LEFT
        val TASK_DATA =
            TaskData.Data(
                TASK_ID,
                packageName = PACKAGE_NAME,
                title = TASK_TITLE,
                titleDescription = TASK_TITLE_DESCRIPTION,
                icon = TASK_ICON,
                thumbnailData = TASK_THUMBNAIL_DATA,
                backgroundColor = TASK_BACKGROUND_COLOR,
                isLocked = false,
                isLiveTile = false,
                remainingAppTimerDuration = TASK_APP_TIMER_DURATION,
                isAppLocked = false,
            )
        val CLOSE_CALLBACK: () -> Unit = {}
    }
}
