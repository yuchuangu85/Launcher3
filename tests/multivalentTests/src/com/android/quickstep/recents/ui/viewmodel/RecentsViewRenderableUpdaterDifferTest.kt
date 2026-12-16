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

package com.android.quickstep.recents.ui.viewmodel

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Desktop
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Single
import com.android.quickstep.recents.ui.viewmodel.RecentsViewRenderable.Split
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

/** Tests for [RecentsViewRenderableUpdaterDiffer]. */
@RunWith(AndroidJUnit4::class)
class RecentsViewRenderableUpdaterDifferTest {
    @Test
    fun areItemsTheSame_singleWithSameTaskId_returnsTrue() {
        assertThat(areItemsTheSame(Single(TASK_ID_1), Single(TASK_ID_1))).isTrue()
    }

    @Test
    fun areItemsTheSame_singleWithDifferentTaskId_returnsFalse() {
        assertThat(areItemsTheSame(Single(TASK_ID_1), Single(TASK_ID_2))).isFalse()
    }

    @Test
    fun areItemsTheSame_splitWithSameTaskIds_returnsTrue() {
        assertThat(areItemsTheSame(Split(TASK_ID_1, TASK_ID_2), Split(TASK_ID_1, TASK_ID_2)))
            .isTrue()
    }

    @Test
    fun areItemsTheSame_splitWithSwappedTaskIds_returnsFalse() {
        assertThat(areItemsTheSame(Split(TASK_ID_1, TASK_ID_2), Split(TASK_ID_2, TASK_ID_1)))
            .isFalse()
    }

    @Test
    fun areItemsTheSame_splitWithDifferentTaskIds_returnsFalse() {
        assertThat(areItemsTheSame(Split(TASK_ID_1, TASK_ID_2), Split(TASK_ID_3, TASK_ID_4)))
            .isFalse()
    }

    @Test
    fun areItemsTheSame_desktopWithSameDeskId_returnsTrue() {
        assertThat(
                areItemsTheSame(
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1)),
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_2)),
                )
            )
            .isTrue()
    }

    @Test
    fun areItemsTheSame_desktopWithDifferentDeskId_returnsFalse() {
        assertThat(
                areItemsTheSame(
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1)),
                    Desktop(deskId = 2, taskIds = listOf(TASK_ID_1)),
                )
            )
            .isFalse()
    }

    @Test
    fun areItemsTheSame_addDesktopButtonVsAddDesktopButton_returnsTrue() {
        assertThat(
                areItemsTheSame(
                    RecentsViewRenderable.AddDesktopButton,
                    RecentsViewRenderable.AddDesktopButton,
                )
            )
            .isTrue()
    }

    @Test
    fun areItemsTheSame_clearAllButtonVsClearAllButton_returnsTrue() {
        assertThat(
                areItemsTheSame(
                    RecentsViewRenderable.ClearAllButton,
                    RecentsViewRenderable.ClearAllButton,
                )
            )
            .isTrue()
    }

    @Test
    fun areItemsTheSame_differentTypes_returnsFalse() {
        assertThat(areItemsTheSame(Single(TASK_ID_1), Split(TASK_ID_1, TASK_ID_2))).isFalse()
    }

    @Test
    fun areContentsTheSame_sameSingle_returnsTrue() {
        assertThat(areContentsTheSame(Single(TASK_ID_1), Single(TASK_ID_1))).isTrue()
    }

    @Test
    fun areContentsTheSame_differentSingle_returnsFalse() {
        assertThat(areContentsTheSame(Single(TASK_ID_1), Single(TASK_ID_2))).isFalse()
    }

    @Test
    fun areContentsTheSame_sameSplit_returnsTrue() {
        assertThat(areContentsTheSame(Split(TASK_ID_1, TASK_ID_2), Split(TASK_ID_1, TASK_ID_2)))
            .isTrue()
    }

    @Test
    fun areContentsTheSame_differentSplit_returnsFalse() {
        assertThat(areContentsTheSame(Split(TASK_ID_1, TASK_ID_2), Split(TASK_ID_2, TASK_ID_1)))
            .isFalse()
    }

    @Test
    fun areContentsTheSame_sameDesktop_returnsTrue() {
        assertThat(
                areContentsTheSame(
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1, TASK_ID_2)),
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1, TASK_ID_2)),
                )
            )
            .isTrue()
    }

    @Test
    fun areContentsTheSame_differentDesktop_returnsFalse() {
        assertThat(
                areContentsTheSame(
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1, TASK_ID_2)),
                    Desktop(deskId = 1, taskIds = listOf(TASK_ID_1, TASK_ID_3)),
                )
            )
            .isFalse()
    }

    private fun createDiffer(
        oldList: List<RecentsViewRenderable>,
        newList: List<RecentsViewRenderable>,
    ) = RecentsViewRenderableUpdaterDiffer(oldList, newList)

    private fun areItemsTheSame(
        renderable1: RecentsViewRenderable,
        renderable2: RecentsViewRenderable,
    ) =
        createDiffer(oldList = listOf(renderable1), newList = listOf(renderable2))
            .areItemsTheSame(0, 0)

    private fun areContentsTheSame(
        renderable1: RecentsViewRenderable,
        renderable2: RecentsViewRenderable,
    ) =
        createDiffer(oldList = listOf(renderable1), newList = listOf(renderable2))
            .areContentsTheSame(0, 0)

    private companion object {
        private const val TASK_ID_1 = 1
        private const val TASK_ID_2 = 2
        private const val TASK_ID_3 = 3
        private const val TASK_ID_4 = 4
    }
}
