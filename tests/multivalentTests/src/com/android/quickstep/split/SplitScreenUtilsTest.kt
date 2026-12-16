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

package com.android.quickstep.split

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.DaggerSingletonObject
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.util.GroupTask
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SplitScreenUtilsTest {

    private val mockContext = mock<Context>()
    private val mockTopTaskTracker = mock<TopTaskTracker>()
    private val mockGroupTask = mock<GroupTask>()

    private var originalTopTaskTrackerInstance: DaggerSingletonObject<TopTaskTracker>? = null

    @Before
    fun setup() {
        originalTopTaskTrackerInstance = TopTaskTracker.INSTANCE
        TopTaskTracker.INSTANCE = mock { on { get(mockContext) } doReturn mockTopTaskTracker }
        whenever(mockGroupTask.displayId).thenReturn(0)
    }

    @After
    fun tearDown() {
        originalTopTaskTrackerInstance?.let { TopTaskTracker.INSTANCE = it }
    }

    @Test
    fun isTaskPartOfRunningSplitTask_splitTasksCount2_containsFirst_returnsTrue() {
        whenever(mockTopTaskTracker.getRunningSplitTaskIds(0)).thenReturn(intArrayOf(10, 20))
        whenever(mockGroupTask.containsTask(10)).thenReturn(true)
        whenever(mockGroupTask.containsTask(20)).thenReturn(false)

        val result = SplitScreenUtils.isTaskPartOfRunningSplitTask(mockContext, mockGroupTask)

        assertThat(result).isTrue()
    }

    @Test
    fun isTaskPartOfRunningSplitTask_splitTasksCount2_containsSecond_returnsTrue() {
        whenever(mockTopTaskTracker.getRunningSplitTaskIds(0)).thenReturn(intArrayOf(10, 20))
        whenever(mockGroupTask.containsTask(10)).thenReturn(false)
        whenever(mockGroupTask.containsTask(20)).thenReturn(true)

        val result = SplitScreenUtils.isTaskPartOfRunningSplitTask(mockContext, mockGroupTask)

        assertThat(result).isTrue()
    }

    @Test
    fun isTaskPartOfRunningSplitTask_splitTasksCount2_containsNeither_returnsFalse() {
        whenever(mockTopTaskTracker.getRunningSplitTaskIds(0)).thenReturn(intArrayOf(10, 20))
        whenever(mockGroupTask.containsTask(10)).thenReturn(false)
        whenever(mockGroupTask.containsTask(20)).thenReturn(false)

        val result = SplitScreenUtils.isTaskPartOfRunningSplitTask(mockContext, mockGroupTask)

        assertThat(result).isFalse()
    }
}
