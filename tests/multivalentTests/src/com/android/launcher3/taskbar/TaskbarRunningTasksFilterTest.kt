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

import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.annotation.UiThreadTest
import com.android.internal.policy.DesktopModeCompatPolicy
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createDesktopTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createSingleTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createSplitTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createTask
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.quickstep.util.SingleTask
import com.android.window.flags.Flags.FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/**
 * Tests for [TaskbarRunningTasksFilter]
 *
 * This test verifies the logic of how [GroupTask]s are transformed and filtered by talking to the
 * [TaskbarRunningTasksFilter] interface and using flags to control the underlying implementation.
 */
@UiThreadTest
@RunWith(LauncherMultivalentJUnit::class)
class TaskbarRunningTasksFilterTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private val desktopModeCompatPolicy: DesktopModeCompatPolicy = mock()

    private lateinit var factory: TaskbarRunningTasksFilterFactory

    @Before
    fun setUp() {
        factory = TaskbarRunningTasksFilterFactory(desktopModeCompatPolicy)
    }

    /**
     * Case: DesktopTask in AllRunningTasksFilter. Verifies that tasks inside a DesktopTask are
     * flattened into individual SingleTasks and transparent overlays are removed.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun allRunningFilter_process_desktopTask_flattensAndFilters() {
        val filter = factory.getFilter()
        val task1 =
            createTask(id = 1, packageName = "pkg1", windowingMode = WINDOWING_MODE_FREEFORM)
        val task2 =
            createTask(id = 2, packageName = "pkg2", windowingMode = WINDOWING_MODE_FREEFORM)
        val desktopTask = createDesktopTask(tasks = listOf(task1, task2))

        whenever(desktopModeCompatPolicy.isTransparentOverlay(any(), any(), any()))
            .thenReturn(false) // task 1
            .thenReturn(true) // task 2

        val result = filter.process(listOf(desktopTask))

        // Should only contain task 1 as a SingleTask
        assertThat(result).hasSize(1)
        assertThat(result[0]).isInstanceOf(SingleTask::class.java)
        assertThat(result[0].tasks[0].key.id).isEqualTo(1)
    }

    /**
     * Case: SingleTask in AllRunningTasksFilter. Verifies that SingleTasks in Fullscreen mode are
     * included in the result.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun allRunningFilter_process_singleTask_fullscreen_isIncluded() {
        val filter = factory.getFilter()
        val singleTask =
            createSingleTask(
                id = 1,
                packageName = "pkg1",
                windowingMode = WINDOWING_MODE_FULLSCREEN,
            )

        val result = filter.process(listOf(singleTask))

        assertThat(result).containsExactly(singleTask)
    }

    /**
     * Case: SingleTask in AllRunningTasksFilter. Verifies that transparent overlays running in
     * fullscreen mode are filtered out, while non-transparent fullscreen tasks are kept.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun allRunningFilter_process_singleTask_fullscreen_filtersTransparentOverlays() {
        val filter = factory.getFilter()
        val transparentTask =
            createSingleTask(
                id = 1,
                packageName = "transparentPkg",
                windowingMode = WINDOWING_MODE_FULLSCREEN,
            )
        val normalTask =
            createSingleTask(
                id = 2,
                packageName = "normalPkg",
                windowingMode = WINDOWING_MODE_FULLSCREEN,
            )

        whenever(desktopModeCompatPolicy.isTransparentOverlay(any(), any(), any()))
            .thenReturn(true) //  transparent overlay
            .thenReturn(false) //  normal task

        val result = filter.process(listOf(transparentTask, normalTask))

        assertThat(result).containsExactly(normalTask)
    }

    /**
     * Case: SingleTask in AllRunningTasksFilter. Verifies that SingleTasks NOT in fullscreen mode
     * (i.e. they are in windowing mode) are IGNORED.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun allRunningFilter_process_singleTask_notFullscreen_isIgnored() {
        val filter = factory.getFilter()
        val singleTask =
            createSingleTask(id = 1, packageName = "pkg1", windowingMode = WINDOWING_MODE_FREEFORM)

        val result = filter.process(listOf(singleTask))

        assertThat(result).isEmpty()
    }

    /**
     * Case: SplitTask in AllRunningTasksFilter. Verifies that Split tasks are flattened into
     * individual SingleTasks.
     */
    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun allRunningFilter_process_splitTask_flattens() {
        val filter = factory.getFilter()
        val splitTask = createSplitTask(id1 = 1, pkg1 = "pkg1", id2 = 2, pkg2 = "pkg2")

        val result = filter.process(listOf(splitTask))

        // Should contain both tasks as individual SingleTasks
        assertThat(result).hasSize(2)
        assertThat(result[0]).isInstanceOf(SingleTask::class.java)
        assertThat(result[1]).isInstanceOf(SingleTask::class.java)
        assertThat(result[0].tasks[0].key.id).isEqualTo(1)
        assertThat(result[1].tasks[0].key.id).isEqualTo(2)
    }

    /**
     * Case: SingleTask in DesktopTasksFilter. Verifies that fullscreen tasks are IGNORED in the
     * touch first behavior.
     */
    @Test
    @DisableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun desktopFilter_process_singleTask_returnsEmpty() {
        val filter = factory.getFilter()
        val singleTask = createSingleTask(id = 1)

        val result = filter.process(listOf(singleTask))

        assertThat(result).isEmpty()
    }

    /**
     * Case: DesktopTask in DesktopTasksFilter. Verifies that it still flattens desktop tasks
     * (standard behavior).
     */
    @Test
    @DisableFlags(FLAG_ENABLE_DESKTOP_TASKBAR_IN_FULLSCREEN_MODE)
    fun desktopFilter_process_desktopTask_flattens() {
        val filter = factory.getFilter()
        val task1 = createTask(id = 1)
        val desktopTask = createDesktopTask(tasks = listOf(task1))

        val result = filter.process(listOf(desktopTask))

        assertThat(result).hasSize(1)
        assertThat(result[0].tasks[0].key.id).isEqualTo(1)
    }
}
