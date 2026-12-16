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

package com.android.launcher3.taskbar.bubbles

import android.app.Notification
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.graphics.Rect
import android.os.Bundle
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.ViewGroup
import androidx.core.view.children
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.R
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.TaskbarSharedState
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.PINNED
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.TRANSIENT
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.DummyAppManager
import com.android.launcher3.util.Executors
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_BOUNCER_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DIALOG_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_IME_VISIBLE
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_QUICK_SETTINGS_EXPANDED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING
import com.android.users.UserType
import com.android.wm.shell.Flags
import com.android.wm.shell.Flags.FLAG_FIX_BUBBLE_BAR_STASHING_WITH_HARDWARE_KEYBOARD
import com.android.wm.shell.bubbles.IBubblesListener
import com.android.wm.shell.shared.animation.PhysicsAnimatorTestUtils
import com.android.wm.shell.shared.bubbles.BubbleBarLocation
import com.android.wm.shell.shared.bubbles.BubbleBarUpdate
import com.android.wm.shell.shared.bubbles.BubbleInfo
import com.android.wm.shell.shared.bubbles.ParcelableFlyoutMessage
import com.android.wm.shell.shared.bubbles.RemovedBubble
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Ignore
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.reset
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class BubbleBarControllerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 2) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 3) val taskbarUnitTestRule = TaskbarUnitTestRule(context)
    @get:Rule(order = 4) val animatorTestRule = TaskbarAnimatorTestRule(this)

    private val bubbleBarController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleBarController
    }
    private val bubbleBarViewController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleBarViewController
    }
    private val bubbleStashController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleStashController
    }
    private val bubbleStashedHandleViewController by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow().bubbleStashedHandleViewController
    }
    private val bubbleControllers by taskbarUnitTestRule.delegate {
        it.bubbleControllers.orElseThrow()
    }

    private val activityContext by taskbarUnitTestRule::activityContext

    private val userId = DummyAppManager.getCurrentUserId()

    private val sharedState = TaskbarSharedState()

    @Before
    fun setUp() {
        PhysicsAnimatorTestUtils.prepareForTest()
        PhysicsAnimatorTestUtils.setLooper(getTaskbarUiThread().looper)
        setupMockLauncherApps()
    }

    @After
    fun tearDown() {
        runOnTaskbarUiThreadSync { bubbleBarController.onDestroy() }
        PhysicsAnimatorTestUtils.tearDown()
        Executors.MAIN_EXECUTOR.waitForIdleSync()
    }

    @Test
    fun testUpdateStateForSysuiFlags_imeVisibleAndDocked_doesStash() {
        activityContext.setImeDockedOverrideForTest(true)

        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE)
        }

        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
    }

    @Test
    @EnableFlags(FLAG_FIX_BUBBLE_BAR_STASHING_WITH_HARDWARE_KEYBOARD)
    fun testUpdateStateForSysuiFlags_imeVisibleAndNotDocked_withFlagEnabled_doesNotStash() {
        activityContext.setImeDockedOverrideForTest(false)

        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_IME_VISIBLE)
        }

        assertThat(bubbleBarViewController.isHiddenForSysui).isFalse()
    }

    @Test
    fun testUpdateStateForSysuiFlags_imeHidden_doesNotStash() {
        activityContext.setImeDockedOverrideForTest(false)

        runOnTaskbarUiThreadSync { bubbleBarController.updateStateForSysuiFlags(0) }

        assertThat(bubbleBarViewController.isHiddenForSysui).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FIX_BUBBLE_BAR_STASHING_WITH_HARDWARE_KEYBOARD)
    fun testOnImeInsetChanged_imeDocked_doesStash() {
        activityContext.setImeDockedOverrideForTest(true)

        runOnTaskbarUiThreadSync { bubbleBarController.onImeInsetChanged() }

        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
    }

    @Test
    @EnableFlags(FLAG_FIX_BUBBLE_BAR_STASHING_WITH_HARDWARE_KEYBOARD)
    fun testOnImeInsetChanged_imeNotDocked_doesNotStash() {
        activityContext.setImeDockedOverrideForTest(false)

        runOnTaskbarUiThreadSync { bubbleBarController.onImeInsetChanged() }

        assertThat(bubbleBarViewController.isHiddenForSysui).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FIX_BUBBLE_BAR_STASHING_WITH_HARDWARE_KEYBOARD)
    fun testOnImeInsetChanged_imeDockedThenUndocked_restoresVisibility() {
        activityContext.setImeDockedOverrideForTest(true)
        runOnTaskbarUiThreadSync { bubbleBarController.onImeInsetChanged() }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()

        activityContext.setImeDockedOverrideForTest(false)
        runOnTaskbarUiThreadSync { bubbleBarController.onImeInsetChanged() }
        assertThat(bubbleBarViewController.isHiddenForSysui).isFalse()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testUpdateStateForSysuiFlags_bouncerShowing() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_BOUNCER_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isTrue()
        assertThat(bubbleStashController.isSysuiLocked).isTrue()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testUpdateStateForSysuiFlags_bouncerShowing_pinned() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_BOUNCER_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isTrue()
        assertThat(bubbleStashController.isSysuiLocked).isTrue()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testUpdateStateForSysuiFlags_keyguardShowing() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isTrue()
        assertThat(bubbleStashController.isSysuiLocked).isTrue()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testUpdateStateForSysuiFlags_keyguardShowing_pinned() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isTrue()
        assertThat(bubbleStashController.isSysuiLocked).isTrue()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testUpdateStateForSysuiFlags_notificationPanelExpanded() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForSysui).isFalse()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testUpdateStateForSysuiFlags_notificationPanelExpanded_pinned() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testUpdateStateForSysuiFlags_quickSettingsExpanded() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_QUICK_SETTINGS_EXPANDED)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForSysui).isFalse()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testUpdateStateForSysuiFlags_quickSettingsExpanded_pinned() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_QUICK_SETTINGS_EXPANDED)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testUpdateStateForSysuiFlags_dialogShowing() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_DIALOG_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForSysui).isFalse()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testUpdateStateForSysuiFlags_dialogShowing_pinned() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateStateForSysuiFlags(SYSUI_STATE_DIALOG_SHOWING)
        }
        assertThat(bubbleBarViewController.isHiddenForSysui).isTrue()
        assertThat(bubbleBarViewController.isSysuiLocked).isFalse()
        assertThat(bubbleStashController.isSysuiLocked).isFalse()
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testInit_withSavedState_transient() {
        val sharedState = TaskbarSharedState()
        val bubbleInfo = createBubbleInfo("key")
        sharedState.bubbleInfoItems = listOf(bubbleInfo)
        sharedState.selectedBubbleKey = "key"
        sharedState.bubbleBarLocation = BubbleBarLocation.RIGHT
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        assertThat(bubbleBarViewController.isHiddenForNoBubbles).isFalse()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForNoBubbles).isFalse()
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key")
        // Happens twice because sharedState is populated
        verify(mockLocationListener, times(2))
            .onBubbleBarLocationUpdated(eq(BubbleBarLocation.RIGHT))
    }

    @TaskbarMode(PINNED)
    @Test
    fun testInit_withSavedState_pinned() {
        val sharedState = TaskbarSharedState()
        val bubbleInfo = createBubbleInfo("key")
        sharedState.bubbleInfoItems = listOf(bubbleInfo)
        sharedState.selectedBubbleKey = "key"
        sharedState.bubbleBarLocation = BubbleBarLocation.RIGHT
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        assertThat(bubbleBarViewController.isHiddenForNoBubbles).isFalse()
        assertThat(bubbleStashedHandleViewController.isPresent).isFalse() // todo remove?
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key")
        // Happens twice because sharedState is populated
        verify(mockLocationListener, times(2))
            .onBubbleBarLocationUpdated(eq(BubbleBarLocation.RIGHT))
    }

    @TaskbarMode(TRANSIENT)
    @Test
    fun testInit_withoutSavedState_transient() {
        val sharedState = TaskbarSharedState()
        sharedState.bubbleInfoItems = emptyList()
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        assertThat(bubbleBarViewController.isHiddenForNoBubbles).isTrue()
        assertThat(bubbleStashedHandleViewController.get().isHiddenForNoBubbles).isTrue()
    }

    @TaskbarMode(PINNED)
    @Test
    fun testInit_withoutSavedState_pinned() {
        val sharedState = TaskbarSharedState()
        sharedState.bubbleInfoItems = emptyList()
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        assertThat(bubbleBarViewController.isHiddenForNoBubbles).isTrue()
        assertThat(bubbleStashedHandleViewController.isPresent).isFalse() // todo remove?
    }

    @Test
    fun testOnDestroy_savesState() {
        val listener = getBubblesListener()

        // Add a bubble and expand
        val bubbleInfo1 = createBubbleInfo("key1")
        val update1 = BubbleBarUpdate.createInitialState()
        update1.addedBubble = bubbleInfo1
        update1.selectedBubbleKey = "key1"
        update1.expanded = true
        update1.expandedChanged = true
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        // Wait for expand
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(1000) }
        PhysicsAnimatorTestUtils.blockUntilAnimationsEnd(DynamicAnimation.TRANSLATION_Y)
        getTaskbarUiThread().waitForIdleSync()
        assertThat(bubbleBarViewController.isExpanded).isTrue()

        // Add a bubble that will be suppressed
        val bubbleInfo2 = createBubbleInfo("key2")
        val update2 = BubbleBarUpdate()
        update2.addedBubble = bubbleInfo2
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Suppress it
        val update3 = BubbleBarUpdate()
        update3.suppressedBubbleKey = "key2"
        val bundle3 = Bundle()
        bundle3.putParcelable("update", update3)
        listener.onBubbleStateChange(bundle3)
        getTaskbarUiThread().waitForIdleSync()

        runOnTaskbarUiThreadSync { bubbleBarController.onDestroy() }

        // Verify shared state saved
        assertThat(sharedState.bubbleBarExpanded).isTrue()
        assertThat(sharedState.selectedBubbleKey).isEqualTo("key1")
        assertThat(sharedState.bubbleInfoItems).hasSize(1)
        assertThat(sharedState.bubbleInfoItems[0].key).isEqualTo("key1")
        assertThat(sharedState.suppressedBubbleInfoItems).hasSize(1)
        assertThat(sharedState.suppressedBubbleInfoItems[0].key).isEqualTo("key2")
    }

    @Test
    fun testOnBubbleStateChange_suppressUnsuppressBubble() {
        val listener = getBubblesListener()

        // Suppress a bubble
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1")
        update1.suppressedBubbleKey = "key1"
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        // Suppressed means it's not active
        assertThat(bubbleBarViewController.hasBubbles()).isFalse()

        // Unsuppress the bubble
        val update2 = BubbleBarUpdate()
        update2.unsupressedBubbleKey = "key1"
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Unsuppressing makes it active
        assertThat(bubbleBarViewController.hasBubbles()).isTrue()
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key1")
    }

    @EnableFlags(Flags.FLAG_ENABLE_OPTIONAL_BUBBLE_OVERFLOW)
    @Test
    fun testOnBubbleStateChange_showOverflow() {
        val listener = getBubblesListener()

        // Add a bubble first (overflow is not shown by default)
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        assertThat(bubbleBarViewController.isOverflowAdded).isFalse()

        // Show overflow
        val update2 = BubbleBarUpdate()
        update2.showOverflow = true
        update2.showOverflowChanged = true
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify the overflow is added
        assertThat(bubbleBarViewController.isOverflowAdded).isTrue()
    }

    @EnableFlags(Flags.FLAG_ENABLE_OPTIONAL_BUBBLE_OVERFLOW)
    @Test
    fun testOnBubbleStateChange_hideOverflow() {
        val listener = getBubblesListener()

        // Add a bubble with the overflow
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key")
        update1.showOverflow = true
        update1.showOverflowChanged = true
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        assertThat(bubbleBarViewController.isOverflowAdded).isTrue()

        // Hide overflow
        val update2 = BubbleBarUpdate()
        update2.showOverflow = false
        update2.showOverflowChanged = true
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify overflow is removed
        assertThat(bubbleBarViewController.isOverflowAdded).isFalse()
    }

    @Test
    fun testOnBubbleStateChange_reorderBubbles() {
        val listener = getBubblesListener()

        // Add two bubbles
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        val update2 = BubbleBarUpdate()
        update2.addedBubble = createBubbleInfo("key2")
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify initial order in the view -- most recent bubble is first, overflow is at the end
        val initialBubbleViews = getBubbleBarViews()
        assertThat(initialBubbleViews.keys).containsExactly("key2", "key1", "Overflow").inOrder()

        // Reorder the bubbles
        val update3 = BubbleBarUpdate()
        update3.bubbleKeysInOrder = listOf("key1", "key2")
        val bundle3 = Bundle()
        bundle3.putParcelable("update", update3)
        listener.onBubbleStateChange(bundle3)
        getTaskbarUiThread().waitForIdleSync()

        // Verify new order in the view
        val reorderedBubbleViews = getBubbleBarViews()
        assertThat(reorderedBubbleViews).hasSize(3)
        assertThat(reorderedBubbleViews.keys).containsExactly("key1", "key2", "Overflow").inOrder()

        // Verify the same order is saved in shared state on destroy
        runOnTaskbarUiThreadSync { bubbleBarController.onDestroy() }

        assertThat(sharedState.bubbleInfoItems).hasSize(2)
        assertThat(sharedState.bubbleInfoItems[0].key).isEqualTo("key1")
        assertThat(sharedState.bubbleInfoItems[1].key).isEqualTo("key2")
    }

    @Test
    fun testOnBubbleStateChange_updateBubble() {
        val listener = getBubblesListener()

        // Add a bubble
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1", "Title 1")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        // Update the bubble
        val updatedInfo = createBubbleInfo("key1", "Title 2")
        val update2 = BubbleBarUpdate()
        update2.updatedBubble = updatedInfo
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify the instance in the view is the updated one
        val bubbleViews = getBubbleBarViews()
        val bubbleView = bubbleViews.find { it.bubble?.key == "key1" }
        assertThat(bubbleView).isNotNull()
        val bubble = bubbleView!!.bubble as BubbleBarBubble
        assertThat(bubble.info === updatedInfo).isTrue()

        // Verify the update is saved in shared state on destroy
        runOnTaskbarUiThreadSync { bubbleBarController.onDestroy() }
        assertThat(sharedState.bubbleInfoItems).hasSize(1)
        assertThat(sharedState.bubbleInfoItems[0].title).isEqualTo("Title 2")
    }

    @Test
    fun testOnBubbleStateChange_updateBubble_suppressAnimation() {
        val listener = getBubblesListener()

        // Add a bubble with dot visible
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1", "Title 1", flags = 0)
        assertThat(update1.addedBubble!!.isNotificationSuppressed).isFalse()
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(1000) }
        getTaskbarUiThread().waitForIdleSync()

        val bubbleViews = getBubbleBarViews()
        val bubbleView = bubbleViews.find { it.bubble?.key == "key1" }
        assertThat(bubbleView).isNotNull()
        assertThat(bubbleView!!.isDotAnimating).isFalse()
        assertThat(bubbleView!!.dotScale).isEqualTo(1f)

        // Update the bubble to hide the dot
        val updatedInfo =
            createBubbleInfo(
                "key1",
                "Title 2",
                flags = Notification.BubbleMetadata.FLAG_SUPPRESS_NOTIFICATION,
            )
        assertThat(updatedInfo.isNotificationSuppressed).isTrue()

        // Send the update suppressing the animation
        val update2 = BubbleBarUpdate()
        update2.updatedBubble = updatedInfo
        update2.suppressAnimation = true
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify that the dot scale isn't visible (scale = 0) and not animating.
        assertThat(bubbleView.dotScale).isEqualTo(0f)
        assertThat(bubbleView.isDotAnimating).isFalse()
    }

    @Test
    fun testOnBubbleStateChange_updateBubble_animateDotOnly() {
        val listener = getBubblesListener()

        // Add a bubble with dot visible
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1", "Title 1", flags = 0)
        assertThat(update1.addedBubble!!.isNotificationSuppressed).isFalse()
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(1000) }
        getTaskbarUiThread().waitForIdleSync()

        val bubbleViews = getBubbleBarViews()
        val bubbleView = bubbleViews.find { it.bubble?.key == "key1" }
        assertThat(bubbleView).isNotNull()
        assertThat(bubbleView!!.isDotAnimating).isFalse()
        assertThat(bubbleView!!.dotScale).isEqualTo(1f)

        // Update the bubble to hide the dot
        val updatedInfo =
            createBubbleInfo(
                "key1",
                "Title 2",
                flags = Notification.BubbleMetadata.FLAG_SUPPRESS_NOTIFICATION,
            )
        assertThat(updatedInfo.isNotificationSuppressed).isTrue()

        // Send the update
        val update2 = BubbleBarUpdate()
        update2.updatedBubble = updatedInfo
        update2.suppressAnimation = false
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify that the dot is animating to hidden state (scale = 0)
        assertThat(bubbleView.isDotAnimating).isTrue()
        assertThat(bubbleView.animatingToDotScale).isEqualTo(0f)

        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(1000) }
        getTaskbarUiThread().waitForIdleSync()
        assertThat(bubbleView.dotScale).isEqualTo(0f)
        assertThat(bubbleView.isDotAnimating).isFalse()
    }

    @Test
    fun testOnBubbleStateChange_removeBubble() {
        val listener = getBubblesListener()

        // Add a bubble
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        assertThat(bubbleBarViewController.hasBubbles()).isTrue()

        // Remove the bubble
        val update2 = BubbleBarUpdate()
        update2.removedBubbles = listOf(RemovedBubble("key", 0))
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Verify the bubble is removed
        assertThat(bubbleBarViewController.hasBubbles()).isFalse()
    }

    @Test
    fun testOnBubbleStateChange_addBubble() {
        val listener = getBubblesListener()

        // Add a bubble
        val update = BubbleBarUpdate()
        update.addedBubble = createBubbleInfo("key")
        val bundle = Bundle()
        bundle.putParcelable("update", update)
        listener.onBubbleStateChange(bundle)
        getTaskbarUiThread().waitForIdleSync()

        // Verify the bubble is added and selected
        assertThat(bubbleBarViewController.hasBubbles()).isTrue()
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key")
    }

    @Test
    fun testOnBubbleStateChange_addBubble_setSelectBubble_collapsed() {
        val listener = getBubblesListener()

        // Add two bubbles
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        val update2 = BubbleBarUpdate()
        update2.addedBubble = createBubbleInfo("key2")
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Most recent bubble is selected because we're collapsed
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key2")

        // Select the first bubble
        val update3 = BubbleBarUpdate()
        update3.selectedBubbleKey = "key1"
        val bundle3 = Bundle()
        bundle3.putParcelable("update", update3)
        listener.onBubbleStateChange(bundle3)
        getTaskbarUiThread().waitForIdleSync()

        // Verify the first bubble is now selected
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key1")
    }

    @Ignore("b/503594061")
    fun testOnBubbleStateChange_addBubble_setSelectBubble_expanded() {
        val listener = getBubblesListener()

        // Add and expand a bubble
        val update = BubbleBarUpdate()
        update.addedBubble = createBubbleInfo("key1")
        update.selectedBubbleKey = "key1"
        update.expandedChanged = true
        update.expanded = true
        val bundle = Bundle()
        bundle.putParcelable("update", update)

        listener.onBubbleStateChange(bundle)
        getTaskbarUiThread().waitForIdleSync()

        // Wait for expand
        runOnTaskbarUiThreadSync { animatorTestRule.advanceTimeBy(1000) }
        PhysicsAnimatorTestUtils.blockUntilAnimationsEnd(DynamicAnimation.TRANSLATION_Y)
        getTaskbarUiThread().waitForIdleSync()
        assertThat(bubbleBarViewController.isExpanded).isTrue()

        // Add second bubble
        val update2 = BubbleBarUpdate()
        update2.addedBubble = createBubbleInfo("key2")
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // First bubble is remains selected because we're expanded
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key1")
    }

    @Test
    fun testOnBubbleDismissed() {
        val listener = getBubblesListener()
        // Add a bubble
        val update = BubbleBarUpdate()
        update.addedBubble = createBubbleInfo("key")
        val bundle = Bundle()
        bundle.putParcelable("update", update)
        listener.onBubbleStateChange(bundle)
        getTaskbarUiThread().waitForIdleSync()

        assertThat(bubbleBarController.containsBubble("key")).isTrue()

        // Grab the so we can dismiss it
        val bubbleViews = getBubbleBarViews()
        val bubbleView = bubbleViews.find { it.bubble?.key == "key" }
        assertThat(bubbleView).isNotNull()

        runOnTaskbarUiThreadSync { bubbleBarController.onBubbleDismissed(bubbleView!!) }

        // Verify it's removed from the controller
        assertThat(bubbleBarController.containsBubble("key")).isFalse()
    }

    @Test
    fun testShowAndSelectBubble() {
        val listener = getBubblesListener()

        // Add two bubbles
        val update1 = BubbleBarUpdate()
        update1.addedBubble = createBubbleInfo("key1")
        val bundle1 = Bundle()
        bundle1.putParcelable("update", update1)
        listener.onBubbleStateChange(bundle1)
        getTaskbarUiThread().waitForIdleSync()

        val update2 = BubbleBarUpdate()
        update2.addedBubble = createBubbleInfo("key2")
        val bundle2 = Bundle()
        bundle2.putParcelable("update", update2)
        listener.onBubbleStateChange(bundle2)
        getTaskbarUiThread().waitForIdleSync()

        // Most recent bubble is selected by default when collapsed
        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key2")

        // Select the first bubble explicitly
        val bubble1 = bubbleBarController.getBubble("key1")
        assertThat(bubble1).isNotNull()
        runOnTaskbarUiThreadSync { bubbleBarController.showAndSelectBubble(bubble1!!) }

        assertThat(bubbleBarController.selectedBubbleKey).isEqualTo("key1")
        verify(context.systemUiProxy).showBubble(eq("key1"), any())
    }

    @Test
    fun testUpdateBubbleBarLocation() {
        runOnTaskbarUiThreadSync {
            bubbleBarController.updateBubbleBarLocation(
                BubbleBarLocation.LEFT,
                BubbleBarLocation.UpdateSource.DRAG_BAR,
            )
        }
        assertThat(bubbleBarViewController.getBubbleBarLocation()).isEqualTo(BubbleBarLocation.LEFT)
        verify(context.systemUiProxy)
            .setBubbleBarLocation(
                eq(BubbleBarLocation.LEFT),
                eq(BubbleBarLocation.UpdateSource.DRAG_BAR),
            )

        runOnTaskbarUiThreadSync {
            bubbleBarController.updateBubbleBarLocation(
                BubbleBarLocation.RIGHT,
                BubbleBarLocation.UpdateSource.DRAG_BUBBLE,
            )
        }

        assertThat(bubbleBarViewController.getBubbleBarLocation())
            .isEqualTo(BubbleBarLocation.RIGHT)
        verify(context.systemUiProxy)
            .setBubbleBarLocation(
                eq(BubbleBarLocation.RIGHT),
                eq(BubbleBarLocation.UpdateSource.DRAG_BUBBLE),
            )
    }

    @Test
    fun testAnimateBubbleBarLocation() {
        val sharedState = TaskbarSharedState()
        sharedState.bubbleBarLocation = BubbleBarLocation.RIGHT
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        reset(mockLocationListener)

        runOnTaskbarUiThreadSync {
            bubbleBarController.animateBubbleBarLocation(BubbleBarLocation.LEFT)
        }
        getTaskbarUiThread().waitForIdleSync()
        verify(mockLocationListener).onBubbleBarLocationAnimated(eq(BubbleBarLocation.LEFT))
    }

    @Test
    fun testOnBubbleBarBoundsChanged() {
        // Mock the view so that we can return fake bounds
        val mockBarView = mock<BubbleBarView>()
        whenever(mockBarView.getBubbleBarBounds()).thenReturn(Rect(0, 0, 100, 100))
        whenever(mockBarView.getTopToScreenBottom()).thenReturn(100)
        // Create a unique controller for this test
        val testController = BubbleBarController(context, mockBarView)

        runOnTaskbarUiThreadSync { testController.onBubbleBarBoundsChanged() }
        verify(context.systemUiProxy).updateBubbleBarTopToScreenBottom(eq(100))
    }

    private val List<BubbleView>.keys
        get() = map { it.bubble!!.key }

    private fun getBubbleBarViews(): List<BubbleView> {
        val view = activityContext.dragLayer.findViewById(R.id.taskbar_bubbles) as ViewGroup
        return view.children.filterIsInstance<BubbleView>().toList()
    }

    private fun createBubbleInfo(
        key: String,
        title: String = "App Title",
        flags: Int = 0,
        flyoutMessage: ParcelableFlyoutMessage? = null,
    ): BubbleInfo {
        return BubbleInfo(
            key, /* key */
            flags,
            null,
            null,
            userId,
            context.packageName,
            title,
            "App Name",
            false,
            flyoutMessage,
            true,
            false,
            UserType.MAIN,
        )
    }

    private fun getBubblesListener(): IBubblesListener {
        val mockLocationListener = mock<BubbleBarController.BubbleBarLocationListener>()
        whenever(context.systemUiProxy.isActive()).thenReturn(true)
        runOnTaskbarUiThreadSync {
            bubbleBarController.onDestroy()
            bubbleBarController.init(bubbleControllers, mockLocationListener, sharedState)
        }
        Executors.MAIN_EXECUTOR.waitForIdleSync()

        val binder = context.systemUiProxy.bubblesListeners.listeners.first()
        return IBubblesListener.Stub.asInterface(binder)
    }

    private fun setupMockLauncherApps() {
        val mockLauncherApps = mock<LauncherApps>()
        context.base.mockService(
            Context.LAUNCHER_APPS_SERVICE,
            LauncherApps::class.java,
            mockLauncherApps,
        )
        whenever(mockLauncherApps.getApplicationInfo(any(), any(), any()))
            .thenReturn(ApplicationInfo().apply { packageName = context.packageName })
        whenever(mockLauncherApps.getShortcuts(any(), any())).thenReturn(null)
        bubbleBarController.setBubbleStateExecutor(Runnable::run)
    }
}
