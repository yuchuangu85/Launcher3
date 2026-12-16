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

import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.taskbar.ManageWindowsTaskbarShortcut.TaskbarShortcutManageWindowsView
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule.ForceRtl
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.wm.shell.shared.multiinstance.ManageWindowsViewContainer.ManageWindowsInstanceData
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class ManageWindowsTaskbarShortcutTest {

    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val activityContext: TaskbarActivityContext
        get() = taskbarUnitTestRule.activityContext

    private lateinit var originalView: View
    private lateinit var controllers: TaskbarControllers

    @Before
    fun setUp() {
        runOnTaskbarUiThreadSync {
            originalView = spy(View(activityContext))
            originalView.layout(0, 0, 100, 100)
        }
        controllers = activityContext.controllers
    }

    private fun setupAndPositionCarouselMenu(
        originalViewX: Int,
        originalViewY: Int,
    ): TaskbarShortcutManageWindowsView {
        // Mock the location of the original view on screen
        doAnswer { invocation ->
                val array = invocation.arguments[0] as IntArray
                array[0] = originalViewX
                array[1] = originalViewY
                null
            }
            .whenever(originalView)
            .getLocationOnScreen(any())

        val snapshotList = ArrayList<ManageWindowsInstanceData>()
        var shortcutView: TaskbarShortcutManageWindowsView? = null

        runOnTaskbarUiThreadSync {
            shortcutView =
                TaskbarShortcutManageWindowsView(
                    originalView,
                    controllers.taskbarOverlayController.requestWindow(),
                    snapshotList,
                    {},
                    {},
                    {},
                    controllers,
                )
        }

        runOnTaskbarUiThreadSync {
            shortcutView!!.menuView.scrollableMenuHeight = 200
            shortcutView!!.menuView.menuWidth = 300

            shortcutView!!.positionCarouselMenu()
        }

        return shortcutView!!
    }

    @Test
    fun testPositionCarouselMenu() {
        val shortcutView = setupAndPositionCarouselMenu(400, 1800)

        runOnTaskbarUiThreadSync {
            val deviceProfile = activityContext.deviceProfile
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            val expectedY =
                deviceProfile.deviceProperties.availableHeightPx -
                    200 -
                    controllers.taskbarStashController.touchableHeight -
                    margin

            val originalViewCenterX = 400 + 100 / 2 // 450
            val maxMenuX = deviceProfile.deviceProperties.availableWidthPx - 300 - margin
            val expectedX = (originalViewCenterX - 300 / 2).toFloat().coerceIn(margin, maxMenuX)

            assertThat(shortcutView.menuView.scrollableMenuView.translationY).isEqualTo(expectedY)
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(expectedX)
        }
    }

    @Test
    @ForceRtl
    fun testPositionCarouselMenu_Rtl() {
        val shortcutView = setupAndPositionCarouselMenu(400, 1800)

        runOnTaskbarUiThreadSync {
            val deviceProfile = activityContext.deviceProfile
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            val expectedY =
                deviceProfile.deviceProperties.availableHeightPx -
                    200 -
                    controllers.taskbarStashController.touchableHeight -
                    margin

            val maxMenuX = deviceProfile.deviceProperties.availableWidthPx - 300 - margin

            val originalViewCenterX = 400 + 100 / 2 // 450
            val expectedX =
                (originalViewCenterX + 300 / 2 - deviceProfile.deviceProperties.availableWidthPx)
                    .toFloat()
                    .coerceIn(-maxMenuX, -margin)

            assertThat(shortcutView.menuView.scrollableMenuView.translationY).isEqualTo(expectedY)
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(expectedX)
        }
    }

    @Test
    fun testPositionCarouselMenu_EdgeCaseLeft() {
        val shortcutView = setupAndPositionCarouselMenu(0, 1800)

        runOnTaskbarUiThreadSync {
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            // Should be coerced to margin
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(margin)
        }
    }

    @Test
    fun testPositionCarouselMenu_EdgeCaseRight() {
        val originalViewX = activityContext.deviceProfile.deviceProperties.availableWidthPx
        val shortcutView = setupAndPositionCarouselMenu(originalViewX, 1800)

        runOnTaskbarUiThreadSync {
            val deviceProfile = activityContext.deviceProfile
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            val maxMenuX = deviceProfile.deviceProperties.availableWidthPx - 300 - margin

            // Should be coerced to maxMenuX
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(maxMenuX)
        }
    }

    @Test
    @ForceRtl
    fun testPositionCarouselMenu_Rtl_EdgeCaseLeft() {
        val shortcutView = setupAndPositionCarouselMenu(0, 1800)

        runOnTaskbarUiThreadSync {
            val deviceProfile = activityContext.deviceProfile
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            val maxMenuX = deviceProfile.deviceProperties.availableWidthPx - 300 - margin

            // Should be coerced to -maxMenuX
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(-maxMenuX)
        }
    }

    @Test
    @ForceRtl
    fun testPositionCarouselMenu_Rtl_EdgeCaseRight() {
        val originalViewX = activityContext.deviceProfile.deviceProperties.availableWidthPx
        val shortcutView = setupAndPositionCarouselMenu(originalViewX, 1800)

        runOnTaskbarUiThreadSync {
            val margin =
                context.resources.getDimension(
                    R.dimen.taskbar_multi_instance_menu_min_padding_from_screen_edge
                )

            // Should be coerced to -margin
            assertThat(shortcutView.menuView.scrollableMenuView.translationX).isEqualTo(-margin)
        }
    }

    @Test
    fun testActivate_emptyTasksList_doesNotOpenMenu() {
        val itemInfo = ItemInfo()

        val shortcut =
            ManageWindowsTaskbarShortcut(activityContext, itemInfo, originalView, controllers)

        runOnTaskbarUiThreadSync { shortcut.activate() }

        // Verify that multi-instance menu is not open since there are no tasks to show
        assertThat(shortcut.isMultiInstanceMenuOpen()).isFalse()
    }
}
