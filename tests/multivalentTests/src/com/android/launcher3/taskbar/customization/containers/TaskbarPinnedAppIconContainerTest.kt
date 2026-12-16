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

package com.android.launcher3.taskbar.customization.containers

import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.BubbleTextView
import com.android.launcher3.taskbar.TaskbarOverflowView
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatItems
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.window.flags.Flags.FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS
import com.android.window.flags.Flags.FLAG_ENABLE_TASKBAR_OVERFLOW
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskbarPinnedAppIconContainerTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private lateinit var container: TaskbarPinnedAppIconContainer
    private var overflowAddCount = 0
    private var overflowRemoveCount = 0

    @Before
    fun setUp() {
        val baseContext = taskbarUnitTestRule.activityContext
        val spiedContext = spy(baseContext)
        whenever(spiedContext.numbersOfTaskbarIconsOverflowing).thenReturn(3)

        val mockCallbacks: TaskbarViewCallbacks = mock {
            on { pinnedOverflowOnClickListener } doReturn View.OnClickListener {}
            on { pinnedOverflowOnLongClickListener } doReturn View.OnLongClickListener { false }
            on { getIconOnHoverListener(any()) } doReturn View.OnHoverListener { _, _ -> false }
        }
        container = getOnTaskbarUiThread {
            TaskbarPinnedAppIconContainer(spiedContext).apply { setUpCallbacks(mockCallbacks) }
        }
        container.setOnHierarchyChangeListener(
            object : ViewGroup.OnHierarchyChangeListener {
                override fun onChildViewAdded(parent: View?, child: View?) {
                    if (child == container.overflowView) {
                        overflowAddCount++
                    }
                }

                override fun onChildViewRemoved(parent: View?, child: View?) {
                    if (child == container.overflowView) {
                        overflowRemoveCount++
                    }
                }
            }
        )
    }

    private fun assertChildren(numIcons: Int, hasOverflow: Boolean) {
        // The Pinned apps container expects app icons (BubbleTextView).
        val expectedClasses = mutableListOf<Class<out View>>()
        repeat(numIcons) { expectedClasses.add(BubbleTextView::class.java) }
        // The overflow view is always added as the last child in the container, regardless of
        // layout direction.
        if (hasOverflow) expectedClasses.add(TaskbarOverflowView::class.java)

        assertThat(container.childCount).isEqualTo(expectedClasses.size)
        expectedClasses.forEachIndexed { i, expectedClass ->
            assertThat(container.getChildAt(i)).isInstanceOf(expectedClasses[i])
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS, FLAG_ENABLE_TASKBAR_OVERFLOW)
    fun testUpdateIcons_overflowViewNotBlinking() {
        val maxIcons = container.minimumIconsToShowWithOverflow
        val overflowSize = maxIcons + 3

        // 1. Initial update with overflow
        val items1 = createHotseatItems(overflowSize).toList()
        container.assignedOverflowingItems = 3
        getOnTaskbarUiThread { container.updateIcons(items1, false) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = true)

        // 2. Update with same items, should not remove/add overflow
        getOnTaskbarUiThread { container.updateIcons(items1, false) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = true)

        // 3. Update with different items but still overflowing
        val items2 = createHotseatItems(overflowSize + 1).toList()
        container.assignedOverflowingItems = 3
        getOnTaskbarUiThread { container.updateIcons(items2, false) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons, hasOverflow = true)

        // 4. Update with fewer items, no overflow
        val items3 = createHotseatItems(maxIcons - 1).toList()
        container.assignedOverflowingItems = 0
        getOnTaskbarUiThread { container.updateIcons(items3, false) }

        assertThat(container.isOverflowViewShowing).isFalse()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(1)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = false)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS, FLAG_ENABLE_TASKBAR_OVERFLOW)
    @TaskbarUnitTestRule.ForceRtl
    fun testUpdateIcons_RTL() {
        val maxIcons = container.minimumIconsToShowWithOverflow
        val overflowSize = maxIcons + 3
        val items = createHotseatItems(overflowSize).toList()
        container.assignedOverflowingItems = 3

        getOnTaskbarUiThread { container.updateIcons(items, false) }

        assertThat(container.isOverflowViewShowing).isTrue()

        // Assert children tags are reversed (I5, I4, I3... instead of I0, I1, I2...)
        // Visually in RTL: [Overflow, I4, I5] (left to right)
        // Child index order in RTL: [I5, I4, Overflow] (since index 0 is rightmost in RTL)
        // We assert tags of BubbleTextViews (index 0 to maxIcons-2)
        val expectedTags = mutableListOf<Any?>()
        for (i in 0 until maxIcons - 1) {
            expectedTags.add(items[items.size - 1 - i])
        }

        assertThat(container.childCount).isEqualTo(maxIcons)
        for (i in 0 until maxIcons - 1) {
            assertThat(container.getChildAt(i).tag).isEqualTo(expectedTags[i])
        }
        assertThat(container.getChildAt(maxIcons - 1)).isEqualTo(container.overflowView)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS, FLAG_ENABLE_TASKBAR_OVERFLOW)
    fun testRearrangeItemsForDrag_visibleCountEqualsNumMaxIcons_noChange() {
        val maxIcons = 6
        val items = createHotseatItems(maxIcons).toList()

        getOnTaskbarUiThread { container.updateIcons(items, false) }

        val initialChildCount = container.childCount
        getOnTaskbarUiThread { container.rearrangeItemsForDrag() }

        assertThat(container.childCount).isEqualTo(initialChildCount)
        assertThat(overflowRemoveCount).isEqualTo(0)
    }
}
