/*
 * Copyright (C) 2023 The Android Open Source Project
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

import android.app.KeyguardManager
import android.content.Context
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.AbstractFloatingView.TYPE_ACTION_POPUP
import com.android.launcher3.taskbar.NavbarButtonsViewController.ALPHA_INDEX_KEYGUARD_OR_DISABLE
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.SandboxParams
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.THREE_BUTTONS
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyRule
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.android.launcher3.util.rule.MockUsersRule
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_BACK_DISABLED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_BOUNCER_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DEVICE_DOZING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever

private const val ANIMATION_DURATION = 300L

@RunWith(AndroidJUnit4::class)
class TaskbarKeyguardControllerTest {

    @get:Rule(order = 0) val animatorTestRule = TaskbarAnimatorTestRule(this)
    @get:Rule(order = 1)
    val context =
        TaskbarWindowSandboxContext.create(
            params =
                SandboxParams(
                    postSetupCallback = {
                        it.base.spyServiceForChildren(KeyguardManager::class.java)
                    }
                )
        )
    @get:Rule(order = 2) val mockUsers = lazyRule { MockUsersRule(context.base) }
    @get:Rule(order = 3) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 4) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private val taskbarKeyguardController by
        taskbarUnitTestRule.delegate { it.taskbarKeyguardController }

    private val navbarButtonsViewController by
        taskbarUnitTestRule.delegate { it.navbarButtonsViewController }

    private val taskbarDragLayerController by
        taskbarUnitTestRule.delegate { it.taskbarDragLayerController }

    private val keyguardManager: KeyguardManager by lazy {
        context.base.spyServiceForChildren(KeyguardManager::class.java)
    }

    private val homeButtonAlpha: Float
        get() {
            return navbarButtonsViewController.homeButtonAlpha
                .get(ALPHA_INDEX_KEYGUARD_OR_DISABLE)
                .value
        }

    private val backButtonAlpha: Float
        get() {
            return navbarButtonsViewController.backButtonAlpha
                .get(ALPHA_INDEX_KEYGUARD_OR_DISABLE)
                .value
        }

    private val navbarBgAlpha: Float
        get() {
            return taskbarDragLayerController.navbarBackgroundAlpha.value
        }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun uninterestingFlags_noActions() {
        setFlags(0)
        assertThat(homeButtonAlpha).isEqualTo(1f)
        assertThat(backButtonAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun keyguardShowing() {
        setFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING)
        assertThat(homeButtonAlpha).isZero()
        assertThat(backButtonAlpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun dozingShowing() {
        setFlags(SYSUI_STATE_DEVICE_DOZING)
        assertThat(homeButtonAlpha).isZero()
        assertThat(backButtonAlpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun keyguardOccluded() {
        setFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED)
        assertThat(homeButtonAlpha).isEqualTo(1f)
        assertThat(backButtonAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun keyguardOccludedAndDozing() {
        setFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING_OCCLUDED.or(SYSUI_STATE_DEVICE_DOZING))
        assertThat(homeButtonAlpha).isEqualTo(1f)
        assertThat(backButtonAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun deviceInsecure_hideBackForBouncer() {
        doReturn(false).whenever(keyguardManager).isDeviceSecure
        setFlags(SYSUI_STATE_BOUNCER_SHOWING)
        assertThat(navbarBgAlpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun deviceSecure_showBackForBouncer() {
        doReturn(true).whenever(keyguardManager).isDeviceSecure
        setFlags(SYSUI_STATE_BOUNCER_SHOWING)
        assertThat(navbarBgAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun backDisabled_hideBackForBouncer() {
        doReturn(true).whenever(keyguardManager).isDeviceSecure
        setFlags(SYSUI_STATE_BACK_DISABLED.or(SYSUI_STATE_BOUNCER_SHOWING))
        assertThat(navbarBgAlpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun keyguardShowing_closesFloatingViews() {
        val fakeView = getOnTaskbarUiThread {
            FakeFloatingView(taskbarUnitTestRule.activityContext).also {
                taskbarUnitTestRule.activityContext.dragLayer.addView(it)
            }
        }
        setFlags(SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING)
        assertThat(fakeView.isOpen).isFalse()
    }

    private fun setFlags(flags: Long) {
        runOnTaskbarUiThreadSync {
            taskbarUnitTestRule.activityContext.updateSysuiStateFlags(flags, false)
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
    }
}

private class FakeFloatingView(context: Context) : AbstractFloatingView(context, null) {

    init {
        mIsOpen = true
    }

    override fun isOfType(type: Int): Boolean = (type and TYPE_ACTION_POPUP) != 0

    override fun onControllerInterceptTouchEvent(ev: MotionEvent) = false

    override fun handleClose(animate: Boolean) {
        (parent as? ViewGroup)?.removeView(this)
    }
}
