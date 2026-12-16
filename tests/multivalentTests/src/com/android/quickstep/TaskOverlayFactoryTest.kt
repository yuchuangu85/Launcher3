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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.quickstep.views.OverviewActionsView
import com.android.quickstep.views.TaskContainer
import com.android.quickstep.views.TaskView
import com.android.systemui.shared.recents.model.Task
import com.android.systemui.shared.recents.model.ThumbnailData
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskOverlayFactoryTest {

    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val taskView: TaskView = mock()
    private val taskContainer: TaskContainer = mock()
    private val actionsView: OverviewActionsView<TaskOverlayFactory.OverlayUICallbacks> = mock()
    private val task: Task = Task()
    private val bitmap: Bitmap = mock()
    private val matrix: Matrix = Matrix()

    private lateinit var overlay: TestTaskOverlay

    @Before
    fun setUp() {
        whenever(taskContainer.taskView).thenReturn(taskView)
        whenever(taskView.context).thenReturn(context)
        whenever(taskContainer.task).thenReturn(task)
        overlay = TestTaskOverlay(taskContainer, actionsView)
    }

    @Test
    fun isRealSnapshot_returnsFalse_whenThumbnailDataIsNull() {
        overlay.setThumbnailState(null)

        assertThat(overlay.testIsRealSnapshot()).isFalse()
    }

    @Test
    fun isRealSnapshot_returnsTrue_whenTaskIsUnlocked() {
        val thumbnailData = ThumbnailData().apply { isRealSnapshot = true }
        overlay.setThumbnailState(thumbnailData)
        task.isLocked = false
        task.isAppLockEnabled = false

        assertThat(overlay.testIsRealSnapshot()).isTrue()
    }

    @Test
    fun isRealSnapshot_returnsFalse_whenAppLockIsEnabled() {
        val thumbnailData = ThumbnailData().apply { isRealSnapshot = true }
        overlay.setThumbnailState(thumbnailData)
        task.isLocked = false
        task.isAppLockEnabled = true

        assertThat(overlay.testIsRealSnapshot()).isFalse()
    }

    @Test
    fun isRealSnapshot_returnsFalse_whenTaskIsLocked() {
        val thumbnailData = ThumbnailData().apply { isRealSnapshot = true }
        overlay.setThumbnailState(thumbnailData)
        task.isLocked = true
        task.isAppLockEnabled = false

        assertThat(overlay.testIsRealSnapshot()).isFalse()
    }

    @Test
    fun initOverlay_whenThumbnailIsNotNull_setsCallbacksOnActionsView() {
        overlay.initOverlay(task, bitmap, matrix, /* rotated= */ false)

        verify(actionsView).setCallbacks(any())
    }

    @Test
    fun initOverlay_whenThumbnailIsNull_doesNotSetCallbacksOnActionsView() {
        task.isAppLockEnabled = true

        overlay.initOverlay(task, /* thumbnail= */ null, matrix, /* rotated= */ false)

        verify(actionsView, never()).setCallbacks(any())
    }

    private class TestTaskOverlay(
        taskContainer: TaskContainer,
        private val mockActionsView: OverviewActionsView<TaskOverlayFactory.OverlayUICallbacks>,
    ) :
        TaskOverlayFactory.TaskOverlay<OverviewActionsView<TaskOverlayFactory.OverlayUICallbacks>>(
            taskContainer
        ) {

        override fun getActionsView(): OverviewActionsView<TaskOverlayFactory.OverlayUICallbacks> =
            mockActionsView

        fun testIsRealSnapshot(): Boolean = isRealSnapshot()
    }
}
