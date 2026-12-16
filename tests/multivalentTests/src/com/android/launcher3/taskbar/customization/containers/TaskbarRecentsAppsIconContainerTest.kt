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
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createRecents
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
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
class TaskbarRecentsAppsIconContainerTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 2) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private lateinit var container: TaskbarRecentsAppsIconContainer
    private var overflowAddCount = 0
    private var overflowRemoveCount = 0

    @Before
    fun setUp() {
        val baseContext = taskbarUnitTestRule.activityContext
        val spiedContext = spy(baseContext)
        whenever(spiedContext.numbersOfTaskbarIconsOverflowing).thenReturn(3)

        val mockCallbacks: TaskbarViewCallbacks = mock {
            on { recentsOverflowOnClickListener } doReturn View.OnClickListener {}
            on { recentsOverflowOnLongClickListener } doReturn View.OnLongClickListener { false }
            on { getIconOnHoverListener(any()) } doReturn View.OnHoverListener { _, _ -> false }
        }
        container = getOnTaskbarUiThread {
            TaskbarRecentsAppsIconContainer(spiedContext).apply { setUpCallbacks(mockCallbacks) }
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
        // The Recents container expects app icons (BubbleTextView).
        val expectedClasses = mutableListOf<Class<out View>>()
        // The overflow view is always added as the first child in the container.
        if (hasOverflow) expectedClasses.add(0, TaskbarOverflowView::class.java)
        repeat(numIcons) { expectedClasses.add(BubbleTextView::class.java) }

        assertThat(container.childCount).isEqualTo(expectedClasses.size)
        expectedClasses.forEachIndexed { i, expectedClass ->
            assertThat(container.getChildAt(i)).isInstanceOf(expectedClasses[i])
        }
    }

    @Test
    @TaskbarMode(Mode.DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_TASKBAR_OVERFLOW)
    fun testUpdateIcons_overflowViewNotBlinking() {
        val maxIcons = container.minimumIconsToShowWithOverflow
        val overflowSize = maxIcons + 3

        // 1. Initial update with overflow
        val items1 = createRecents(overflowSize)
        container.assignedOverflowingItems = 3
        getOnTaskbarUiThread { container.updateIcons(items1) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = true)

        // 2. Update with same items, should not remove/add overflow
        getOnTaskbarUiThread { container.updateIcons(items1) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = true)

        // 3. Update with different items but still overflowing
        val items2 = createRecents(overflowSize + 1)
        container.assignedOverflowingItems = 3
        getOnTaskbarUiThread { container.updateIcons(items2) }

        assertThat(container.isOverflowViewShowing).isTrue()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(0)
        assertChildren(numIcons = maxIcons, hasOverflow = true)

        // 4. Update with fewer items, no overflow
        val items3 = createRecents(maxIcons - 1)
        container.assignedOverflowingItems = 0
        getOnTaskbarUiThread { container.updateIcons(items3) }

        assertThat(container.isOverflowViewShowing).isFalse()
        assertThat(overflowAddCount).isEqualTo(1)
        assertThat(overflowRemoveCount).isEqualTo(1)
        assertChildren(numIcons = maxIcons - 1, hasOverflow = false)
    }

    @Test
    @TaskbarMode(Mode.DESKTOP_TASKBAR)
    @EnableFlags(FLAG_ENABLE_TASKBAR_OVERFLOW)
    @TaskbarUnitTestRule.ForceRtl
    fun testUpdateIcons_RTL() {
        val maxIcons = container.minimumIconsToShowWithOverflow
        val overflowSize = maxIcons + 3
        val items = createRecents(overflowSize)
        container.assignedOverflowingItems = 3

        getOnTaskbarUiThread { container.updateIcons(items) }

        assertThat(container.isOverflowViewShowing).isTrue()

        // For Recents, overflow is at START (index 0)
        assertThat(container.getChildAt(0)).isEqualTo(container.overflowView)

        // Expected tags for the rest of the views
        // items size 6.
        // reversed: [I5, I4, I3, I2, I1, I0]
        // nonOverflown (size 2): [I1, I0]
        // Children: [Overflow, I1, I0] (T1 is items[1], T0 is items[0])
        // So for i in 1 until maxIcons:
        // child at i should have tag items[maxIcons - 1 - i]
        assertThat(container.childCount).isEqualTo(maxIcons)
        for (i in 1 until maxIcons) {
            val expectedTag = items[maxIcons - 1 - i]
            assertThat(container.getChildAt(i).tag).isEqualTo(expectedTag)
        }
    }
}
