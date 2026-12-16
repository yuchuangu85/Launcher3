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

package com.android.launcher3.organizer.ui.viewmodel

import androidx.test.ext.junit.runners.AndroidJUnit4

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspacePageTest {

    @Test
    fun reorderedWithSlots_moveFromIndexZero_returnsOriginalList() {
        val originalList =
            listOf(
                WorkspacePage(screenId = 0, pageId = 0),
                WorkspacePage(screenId = 1, pageId = 1),
                WorkspacePage(screenId = 2, pageId = 2),
            )
        val slotIds = listOf(0, 1, 2)

        val result = originalList.reorderedWithSlots(fromIndex = 0, toIndex = 2, slotIds = slotIds)

        assertThat(result).isSameInstanceAs(originalList)
    }

    @Test
    fun reorderedWithSlots_moveToIndexZero_returnsOriginalList() {
        val originalList =
            listOf(
                WorkspacePage(screenId = 0, pageId = 0),
                WorkspacePage(screenId = 1, pageId = 1),
                WorkspacePage(screenId = 2, pageId = 2),
            )
        val slotIds = listOf(0, 1, 2)

        val result = originalList.reorderedWithSlots(fromIndex = 2, toIndex = 0, slotIds = slotIds)

        assertThat(result).isSameInstanceAs(originalList)
    }

    @Test
    fun reorderedWithSlots_moveMovableForwardToEnd_updatesPageIdsAndKeepsSlots() {
        val originalList =
            listOf(
                WorkspacePage(screenId = 0, pageId = 0),
                WorkspacePage(screenId = 1, pageId = 1),
                WorkspacePage(screenId = 2, pageId = 2),
                WorkspacePage(screenId = 3, pageId = 3),
            )
        val slotIds = listOf(0, 1, 2, 3)

        val result = originalList.reorderedWithSlots(fromIndex = 1, toIndex = 3, slotIds = slotIds)

        assertThat(result.map { it.pageId }).containsExactly(0, 2, 3, 1).inOrder()
        assertThat(result.map { it.screenId }).containsExactly(0, 1, 2, 3).inOrder()
    }

    @Test
    fun reorderedWithSlots_moveMovableBackwardToMiddle_updatesPageIdsAndKeepsSlots() {
        val originalList =
            listOf(
                WorkspacePage(screenId = 0, pageId = 0),
                WorkspacePage(screenId = 1, pageId = 1),
                WorkspacePage(screenId = 2, pageId = 2),
                WorkspacePage(screenId = 3, pageId = 3),
            )
        val slotIds = listOf(0, 1, 2, 3)

        val result = originalList.reorderedWithSlots(fromIndex = 3, toIndex = 1, slotIds = slotIds)

        assertThat(result.map { it.pageId }).containsExactly(0, 3, 1, 2).inOrder()
        assertThat(result.map { it.screenId }).containsExactly(0, 1, 2, 3).inOrder()
    }

    @Test
    fun reorderedWithSlots_invalidIndices_returnsOriginalList() {
        val originalList =
            listOf(WorkspacePage(screenId = 0, pageId = 0), WorkspacePage(screenId = 1, pageId = 1))
        val slotIds = listOf(0, 1)

        assertThat(originalList.reorderedWithSlots(-1, 1, slotIds)).isSameInstanceAs(originalList)
        assertThat(originalList.reorderedWithSlots(0, 5, slotIds)).isSameInstanceAs(originalList)
    }

    @Test
    fun reorderedWithSlots_identityMove_returnsOriginalList() {
        val originalList =
            listOf(WorkspacePage(screenId = 0, pageId = 0), WorkspacePage(screenId = 1, pageId = 1))
        val slotIds = listOf(0, 1)

        assertThat(originalList.reorderedWithSlots(1, 1, slotIds)).isSameInstanceAs(originalList)
    }
}
