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

package com.android.quickstep.taskbar.customization

import android.graphics.Insets
import android.util.Size
import com.android.launcher3.taskbar.TaskbarView
import com.android.launcher3.taskbar.customization.TaskbarContainer
import com.android.launcher3.taskbar.customization.TaskbarIconContainersCoordinator
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.google.common.truth.Truth.assertThat
import kotlin.to
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(LauncherMultivalentJUnit::class)
class TaskbarIconContainersCoordinatorTest {

    private var mockTaskbarView: TaskbarView = mock()

    private var coordinator =
        TaskbarIconContainersCoordinator(mockTaskbarView).apply {
            overflowPriorityMap =
                hashMapOf("FakeTaskbarRecentsContainer" to 0, "FakeTaskbarPinnedContainer" to 10)
        }

    private class FakeTaskbarRecentsContainer(
        override var itemCount: Int = 0,
        override val minimumIconsToShowWithOverflow: Int = 0,
        override val supportsOverflow: Boolean = true,
        override val isOverflowEnabled: Boolean = true,
    ) : TaskbarContainer {
        override val spaceNeeded: Int = 0
        override val taskbarIconViewSize: Size = Size(100, 100)
        override val taskbarIconViewPadding: Insets = Insets.NONE
        override val isGroupIconContainer: Boolean = true
        override var shownItemCount: Int = 0
        override var assignedOverflowingItems: Int = 0
    }

    private class FakeTaskbarPinnedContainer(
        override var itemCount: Int = 0,
        override val minimumIconsToShowWithOverflow: Int = 0,
        override val supportsOverflow: Boolean = true,
        override val isOverflowEnabled: Boolean = true,
    ) : TaskbarContainer {
        override val spaceNeeded: Int = 0
        override val taskbarIconViewSize: Size = Size(100, 100)
        override val taskbarIconViewPadding: Insets = Insets.NONE
        override val isGroupIconContainer: Boolean = true
        override var shownItemCount: Int = 0
        override var assignedOverflowingItems: Int = 0
    }

    @Test
    fun testCoordinateOverflow_distributesToLowerPriorityContainerFirst() {
        val recentsContainer =
            FakeTaskbarRecentsContainer(itemCount = 6, minimumIconsToShowWithOverflow = 3)
        val pinnedContainer =
            FakeTaskbarPinnedContainer(itemCount = 7, minimumIconsToShowWithOverflow = 4)
        whenever(mockTaskbarView.groupIconContainers)
            .thenReturn(listOf(recentsContainer, pinnedContainer))

        coordinator.coordinateOverflow(totalOverflowingItems = 3)

        assertThat(recentsContainer.assignedOverflowingItems).isEqualTo(3)
        assertThat(pinnedContainer.assignedOverflowingItems).isEqualTo(0)
    }

    @Test
    fun testCoordinateOverflow_spillsOverToHigherPriorityContainerWhenLowerReachesLimit() {
        val recentsContainer =
            FakeTaskbarRecentsContainer(itemCount = 5, minimumIconsToShowWithOverflow = 3)
        val pinnedContainer =
            FakeTaskbarPinnedContainer(itemCount = 7, minimumIconsToShowWithOverflow = 4)
        whenever(mockTaskbarView.groupIconContainers)
            .thenReturn(listOf(recentsContainer, pinnedContainer))

        coordinator.coordinateOverflow(totalOverflowingItems = 3)

        // Recents can take at most 5 - 3 = 2 items into overflow.
        assertThat(recentsContainer.assignedOverflowingItems).isEqualTo(2)
        // Pinned takes the remaining 1 item.
        assertThat(pinnedContainer.assignedOverflowingItems).isEqualTo(1)
    }

    @Test
    fun testCoordinateOverflow_whenOverflowDisabled_doesNotAssignOverflow() {
        val recentsContainer =
            FakeTaskbarRecentsContainer(
                itemCount = 6,
                minimumIconsToShowWithOverflow = 3,
                isOverflowEnabled = false,
            )
        whenever(mockTaskbarView.groupIconContainers).thenReturn(listOf(recentsContainer))

        coordinator.coordinateOverflow(totalOverflowingItems = 3)

        assertThat(recentsContainer.assignedOverflowingItems).isEqualTo(0)
    }
}
