/*
 * Copyright (C) 2024 The Android Open Source Project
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

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.platform.test.flag.junit.SetFlagsRule
import android.view.LayoutInflater
import android.view.View
import androidx.core.graphics.drawable.toBitmap
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.BubbleTextView
import com.android.launcher3.BubbleTextView.RunningAppState
import com.android.launcher3.BubbleTextView.RunningAppState.MINIMIZED
import com.android.launcher3.BubbleTextView.RunningAppState.NOT_RUNNING
import com.android.launcher3.BubbleTextView.RunningAppState.RUNNING
import com.android.launcher3.LauncherSettings
import com.android.launcher3.R
import com.android.launcher3.Reorderable
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.TaskbarViewController.DIVIDER_VIEW_POSITION_OFFSET
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createDesktopTask
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createHotseatWorkspaceItem
import com.android.launcher3.taskbar.TaskbarViewTestUtil.createSingleTask
import com.android.launcher3.taskbar.bubbles.BubbleBarBubble
import com.android.launcher3.taskbar.bubbles.BubbleView
import com.android.launcher3.taskbar.bubbles.model.BubbleIcon
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext.Companion.getDeviceParams
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.MultiTranslateDelegate
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.users.UserType
import com.android.wm.shell.shared.bubbles.BubbleBarLocation
import com.android.wm.shell.shared.bubbles.BubbleInfo
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters

private const val TEST_DESCRIPTION = "test description"

private val TEST_ITEM = createHotseatWorkspaceItem().apply { contentDescription = TEST_DESCRIPTION }

private val TEST_TASK =
    TaskbarViewTestUtil.createRecentTask().apply {
        tasks.first().titleDescription = TEST_DESCRIPTION
    }

/**
 * Legend for the comments below:
 * ```
 * A: All Apps Button
 * H: Hotseat item
 * |: Divider
 * R: Recent item
 * ```
 *
 * The comments are formatted in two lines:
 * ```
 * // Items in taskbar, e.g.               A  |  HHHHHH
 * // Index of items relative to Hotseat: -1 -.5 012345
 * ```
 */
@RunWith(ParameterizedAndroidJunit4::class)
class TaskbarViewControllerTest(deviceName: String) {

    companion object {
        @JvmStatic
        @Parameters(name = "{0}")
        fun getParams(): List<String> = getDeviceParams("pixelFoldable2023", "pixelTablet2023")
    }

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create(deviceName)
    @get:Rule(order = 1) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 3) val setFlagsRule = SetFlagsRule()

    private val taskbarViewController by taskbarUnitTestRule.delegate { it.taskbarViewController }

    private val desktopVisibilityController: DesktopVisibilityController
        get() = DesktopVisibilityController.INSTANCE[context]

    @Test
    fun testGetPositionInHotseat_allAppsButton_nonRtl() {
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ 6,
                /* child = */ View(context),
                /* isRtl = */ false,
                /* isAllAppsButton = */ true,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ -1,
            )
        // [>A<] | [HHHHHH]
        //  -1 -.5  012345
        assertThat(position).isEqualTo(-1)
    }

    @Test
    fun testGetPositionInHotseat_allAppsButton_rtl() {
        val numShownHotseatIcons = 6
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ true,
                /* isAllAppsButton = */ true,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ -1,
            )
        // [HHHHHH] | [>A<]
        //  012345 5.5  6
        assertThat(position).isEqualTo(numShownHotseatIcons)
    }

    @Test
    fun testGetPositionInHotseat_dividerView_notForRecents_nonRtl() {
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ 6,
                /* child = */ View(context),
                /* isRtl = */ false,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ true,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ -1,
            )
        // [A] >|< [HHHHHH]
        // -1  -.5  012345
        assertThat(position).isEqualTo(-DIVIDER_VIEW_POSITION_OFFSET)
    }

    @Test
    fun testGetPositionInHotseat_dividerView_forRecents_nonRtl() {
        val numShownHotseatIcons = 6
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ false,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ true,
                /* isDividerForRecents = */ true,
                /* recentTaskIndex = */ -1,
            )
        // [A] [HHHHHH] >|< [RR]
        // -1   012345  5.5  67
        assertThat(position).isEqualTo(numShownHotseatIcons - DIVIDER_VIEW_POSITION_OFFSET)
    }

    @Test
    fun testGetPositionInHotseat_dividerView_notForRecents_rtl() {
        val numShownHotseatIcons = 6
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ true,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ true,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ -1,
            )
        // [HHHHHH] >|< [A]
        //  012345  5.5  6
        assertThat(position).isEqualTo(numShownHotseatIcons - DIVIDER_VIEW_POSITION_OFFSET)
    }

    @Test
    fun testGetPositionInHotseat_dividerView_forRecents_rtl() {
        val numShownHotseatIcons = 6
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ true,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ true,
                /* isDividerForRecents = */ true,
                /* recentTaskIndex = */ -1,
            )
        // [HHHHHH][A] >|< [RR]
        //  012345  6  6.5  78
        assertThat(position).isEqualTo(numShownHotseatIcons + DIVIDER_VIEW_POSITION_OFFSET)
    }

    @Test
    fun testGetPositionInHotseat_recentTasks_firstRecentIndex_nonRtl() {
        val numShownHotseatIcons = 6
        val recentTaskIndex = 0
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ false,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ recentTaskIndex,
            )
        // [A][HHHHHH] | [>R<R]
        // -1  012345 5.5  6 7
        assertThat(position).isEqualTo(numShownHotseatIcons + recentTaskIndex)
    }

    @Test
    fun testGetPositionInHotseat_recentTasks_secondRecentIndex_nonRtl() {
        val numShownHotseatIcons = 6
        val recentTaskIndex = 1
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ false,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ recentTaskIndex,
            )
        // [A][HHHHHH] | [R>R<]
        // -1  012345 5.5 6 7
        assertThat(position).isEqualTo(numShownHotseatIcons + recentTaskIndex)
    }

    @Test
    fun testGetPositionInHotseat_recentTasks_firstRecentIndex_rtl() {
        val numShownHotseatIcons = 6
        val recentTaskIndex = 0
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ true,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ recentTaskIndex,
            )
        // [HHHHHH][A] | [>R<R]
        //  012345  6 6.5  7 8
        assertThat(position).isEqualTo(numShownHotseatIcons + 1 + recentTaskIndex)
    }

    @Test
    fun testGetPositionInHotseat_recentTasks_secondRecentIndex_rtl() {
        val numShownHotseatIcons = 6
        val recentTaskIndex = 1
        val position =
            taskbarViewController.getPositionInHotseat(
                /* numShownHotseatIcons = */ numShownHotseatIcons,
                /* child = */ View(context),
                /* isRtl = */ true,
                /* isAllAppsButton = */ false,
                /* isTaskbarDividerView = */ false,
                /* isDividerForRecents = */ false,
                /* recentTaskIndex = */ recentTaskIndex,
            )
        // [HHHHHH][A] | [R>R<]
        //  012345  6 6.5 7 8
        assertThat(position).isEqualTo(numShownHotseatIcons + 1 + recentTaskIndex)
    }

    @Test
    fun testUpdateDescriptionWithRunningState_notRunningItem_noStateInDescription() {
        setPrimaryDisplayInDesktopMode(true)
        val btv = createTestBtv(TEST_ITEM, NOT_RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription).isEqualTo(TEST_DESCRIPTION)
    }

    @Test
    fun testUpdateDescriptionWithRunningState_runningItem_stateInDescription() {
        setPrimaryDisplayInDesktopMode(true)
        val btv = createTestBtv(TEST_ITEM, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription.toString())
            .contains(context.getString(R.string.app_running_state_description))
    }

    @Test
    fun testUpdateDescriptionWithRunningState_closeItem_removesStateFromDescription() {
        setPrimaryDisplayInDesktopMode(true)
        val btv = createTestBtv(TEST_ITEM, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)

        btv.runningAppState = NOT_RUNNING
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription).isEqualTo(TEST_DESCRIPTION)
    }

    @Test
    fun testUpdateDescriptionWithRunningState_runningTask_stateInDescription() {
        setPrimaryDisplayInDesktopMode(true)
        val btv = createTestBtv(TEST_TASK, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription.toString())
            .contains(context.getString(R.string.app_running_state_description))
    }

    @Test
    fun testUpdateDescriptionWithRunningState_minimizeTask_updatesStateInDescription() {
        setPrimaryDisplayInDesktopMode(true)
        val btv = createTestBtv(TEST_TASK, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)

        btv.runningAppState = MINIMIZED
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription.toString())
            .contains(context.getString(R.string.app_minimized_state_description))
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT) // Set taskbar mode explicitly so it's not decided by DUT
    fun updateDescriptionWithRunningState_outsideDesktop_noStateInDescription() {
        setPrimaryDisplayInDesktopMode(false)
        val btv = createTestBtv(TEST_TASK, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)
        assertThat(btv.contentDescription).isEqualTo(TEST_DESCRIPTION)
    }

    @Test
    @TaskbarMode(Mode.DESKTOP_TASKBAR)
    fun updateDescriptionWithRunningState_outsideDesktop_desktopTaskbar_stateInDescription() {
        setPrimaryDisplayInDesktopMode(false)
        val btv = createTestBtv(TEST_TASK, RUNNING)
        taskbarViewController.updateDescriptionWithRunningState(btv)

        assertThat(btv.contentDescription.toString())
            .contains(context.getString(R.string.app_running_state_description))
    }

    @Test
    fun getAppIconBounds_invalidTask_returnsNull() {
        assertThat(taskbarViewController.getAppIconBounds(-1)).isNull()
    }

    @Test
    fun testOnDesktopTaskUpdated_updatesView() {
        val taskbarView = getOnTaskbarUiThread {
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<TaskbarView>(
                R.id.taskbar_view
            )
        }
        val desktopTask = createDesktopTask()
        runOnTaskbarUiThreadSync {
            taskbarView.updateItems(emptyArray(), listOf(desktopTask), emptyList())
        }
        val btv = getOnTaskbarUiThread { taskbarViewController.iconViews.last() as BubbleTextView }

        assertThat(btv.compoundDrawables[1]).isNull()

        desktopTask.icon = BitmapInfo.fromBitmap(Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888))
        runOnTaskbarUiThreadSync { taskbarViewController.onDesktopTaskUpdated(desktopTask) }
        assertThat(btv.compoundDrawables[1]).isNotNull()
    }

    @Test
    fun testOnTaskUpdated_runningTask_updatesDescriptionWithRunningState() {
        setPrimaryDisplayInDesktopMode(true)
        val taskbarView = getOnTaskbarUiThread {
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<TaskbarView>(
                R.id.taskbar_view
            )
        }
        val singleTask =
            createSingleTask(id = 1).apply { task.titleDescription = "initial description" }
        runOnTaskbarUiThreadSync {
            taskbarView.updateItems(emptyArray(), listOf(singleTask), emptyList())
        }
        val btv = getOnTaskbarUiThread { taskbarViewController.iconViews.last() as BubbleTextView }

        singleTask.task.titleDescription = TEST_DESCRIPTION
        runOnTaskbarUiThreadSync {
            btv.runningAppState = RUNNING
            taskbarViewController.onTaskUpdated(singleTask.task, singleTask)
        }

        val expectedDescription =
            context.getString(
                R.string.running_app_description,
                TEST_DESCRIPTION,
                context.getString(R.string.app_running_state_description),
            )
        val actualDescription = getOnTaskbarUiThread { btv.contentDescription?.toString() }
        assertThat(actualDescription).isEqualTo(expectedDescription)
    }

    @Test
    fun getRunningAppState_shortcutItem_returnsNotRunning() {
        val shortcutItem =
            createHotseatWorkspaceItem().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
            }
        val taskbarView = getOnTaskbarUiThread {
            taskbarUnitTestRule.activityContext.dragLayer.findViewById<TaskbarView>(
                R.id.taskbar_view
            )
        }
        runOnTaskbarUiThreadSync {
            taskbarView.updateItems(arrayOf(shortcutItem), emptyList(), emptyList())
        }

        val btv = taskbarViewController.iconViews.last() as BubbleTextView
        // Force it to RUNNING first to verify it changes to NOT_RUNNING
        runOnTaskbarUiThreadSync {
            btv.runningAppState = RUNNING
            taskbarViewController.updateIconViewsRunningStates()
        }

        assertThat(btv.runningAppState).isEqualTo(NOT_RUNNING)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testPostLayoutUpdatesTranslationXForBubbleBar() {
        val activityContext = taskbarUnitTestRule.activityContext
        val bubbleControllers = activityContext.bubbleControllers!!

        // 1. Setup the bubble view and add it to BubbleBarViewController so hasBubbles() is true
        setupBubble(activityContext)

        runOnTaskbarUiThreadSync {
            // 2. Position the bubble bar on the left on both controllers
            bubbleControllers.bubbleBarViewController.setBubbleBarLocation(BubbleBarLocation.LEFT)
            taskbarViewController.onBubbleBarLocationUpdated(BubbleBarLocation.LEFT)
            bubbleControllers.bubbleBarViewController.setHiddenForSysui(false)

            // 3. Trigger a manual layout of TaskbarView to simulate the layout pass completing
            val taskbarView = activityContext.dragLayer.findViewById<TaskbarView>(R.id.taskbar_view)

            taskbarView.measure(
                View.MeasureSpec.makeMeasureSpec(2046, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            )
            taskbarView.layout(0, 0, 2046, 100)
        }

        getTaskbarUiThread().waitForIdleSync()
        MAIN_EXECUTOR.waitForIdleSync()

        runOnTaskbarUiThreadSync {
            // 4. Verify the translation X channel for the bubble bar animation has been resolved to
            // exactly 0f (no incorrect shift)
            val translationX =
                (taskbarViewController.iconViews.first() as Reorderable)
                    .translateDelegate
                    .getTranslationX(MultiTranslateDelegate.INDEX_BUBBLE_BAR_ANIM)
                    .value

            assertThat(translationX).isEqualTo(0f)
        }
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testPostLayoutUpdatesTranslationXForBubbleBar_visibleBubbleBar_shiftsTransientTaskbar() {
        val activityContext = taskbarUnitTestRule.activityContext
        val bubbleControllers = activityContext.bubbleControllers!!

        // 1. Setup the bubble view and add it to BubbleBarViewController so hasBubbles() is true
        setupBubble(activityContext)

        runOnTaskbarUiThreadSync {
            // 2. Position the bubble bar on the left on both controllers
            bubbleControllers.bubbleBarViewController.setBubbleBarLocation(BubbleBarLocation.LEFT)
            taskbarViewController.onBubbleBarLocationUpdated(BubbleBarLocation.LEFT)
            bubbleControllers.bubbleBarViewController.setHiddenForSysui(false)

            // 3. Make the bubble bar visible/unstashed
            bubbleControllers.bubbleBarViewController.setHiddenForBubbles(false)
            bubbleControllers.bubbleStashController.showBubbleBarImmediate()
        }

        getTaskbarUiThread().waitForIdleSync()
        MAIN_EXECUTOR.waitForIdleSync()

        runOnTaskbarUiThreadSync {
            // 4. Trigger a manual layout of TaskbarView with a small width (100px) to force a
            // natural overlap with the bubble bar
            val taskbarView = activityContext.dragLayer.findViewById<TaskbarView>(R.id.taskbar_view)
            taskbarView.measure(
                View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY),
            )
            taskbarView.layout(0, 0, 100, 100)

            // 5. Verify that the translation X channel for the bubble bar animation is shifted
            // (non-zero) to the right
            val translationX =
                (taskbarViewController.iconViews.first() as Reorderable)
                    .translateDelegate
                    .getTranslationX(MultiTranslateDelegate.INDEX_BUBBLE_BAR_ANIM)
                    .value

            assertThat(translationX).isGreaterThan(0f)
        }
    }

    private fun createTestBtv(tag: Any, runningAppState: RunningAppState): BubbleTextView {
        return BubbleTextView(taskbarUnitTestRule.activityContext).apply {
            this.tag = tag
            this.runningAppState = runningAppState
        }
    }

    private fun setPrimaryDisplayInDesktopMode(isInDesktopMode: Boolean) {
        whenever(
            desktopVisibilityController.isInDesktopMode(
                taskbarUnitTestRule.activityContext.primaryDisplayId
            )
        ) doReturn isInDesktopMode
    }

    private fun setupBubble(activityContext: TaskbarActivityContext) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        var bubble: BubbleBarBubble? = null
        instrumentation.runOnMainSync {
            val inflater = LayoutInflater.from(activityContext)
            val bitmap = ColorDrawable(Color.WHITE).toBitmap(width = 20, height = 20)
            val bubbleInfo =
                BubbleInfo(
                    "key",
                    0,
                    null,
                    null,
                    0,
                    activityContext.packageName,
                    null,
                    null,
                    false,
                    null,
                    false,
                    false,
                    UserType.MAIN,
                )
            val bubbleView =
                inflater.inflate(R.layout.bubblebar_item_view, null, false) as BubbleView
            bubble =
                BubbleBarBubble(
                    bubbleInfo,
                    bubbleView,
                    BitmapInfo.of(bitmap, Color.WHITE),
                    BubbleIcon.Custom(bitmap),
                    Color.WHITE,
                    "",
                    null,
                )
            bubbleView.setBubble(bubble!!)
        }
        instrumentation.waitForIdleSync()

        runOnTaskbarUiThreadSync {
            val bubbleControllers = activityContext.bubbleControllers!!
            bubbleControllers.bubbleBarViewController.addBubble(bubble!!, false, true, null)
        }
    }
}
