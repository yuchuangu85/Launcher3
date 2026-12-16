/*
 * Copyright (C) 2025 The Android Open Source Project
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

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.Flags.FLAG_IME_SWITCHER_MENU_POSITION
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Flags.FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE
import com.android.launcher3.R
import com.android.launcher3.taskbar.NavbarButtonsViewController.ALPHA_INDEX_KEYGUARD_OR_DISABLE
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.waitForIdleSync
import com.android.launcher3.taskbar.rules.TaskbarAnimatorTestRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.PINNED
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.THREE_BUTTONS
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode.TRANSIENT
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyRule
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.rule.MockUsersRule
import com.android.launcher3.util.rule.MockUsersRule.MockUser
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_IME_SWITCHER_BUTTON_VISIBLE
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_IME_VISIBLE
import com.android.users.UserType
import com.android.wm.shell.shared.bubbles.BubbleBarLocation
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.atLeastOnce
import org.mockito.kotlin.verify

private const val ANIMATION_DURATION = 300L // Default from ValueAnimator.
private const val NAV_BUTTON_LEFT = 100
private const val NAV_BUTTON_WIDTH = 200
private const val NAV_BUTTON_RIGHT = NAV_BUTTON_LEFT + NAV_BUTTON_WIDTH
private const val CONTEXTUAL_LEFT = 10
private const val CONTEXTUAL_WIDTH = 50
private const val CONTEXTUAL_RIGHT = CONTEXTUAL_LEFT + CONTEXTUAL_WIDTH
private const val CONTAINER_HEIGHT = 50
private const val EXPECTED_TRANSLATION_X =
    (NAV_BUTTON_LEFT + NAV_BUTTON_WIDTH - CONTEXTUAL_WIDTH - CONTEXTUAL_LEFT).toFloat()

@RunWith(AndroidJUnit4::class)
class NavbarButtonsViewControllerTest {

    @get:Rule(order = 0) val animatorTestRule = TaskbarAnimatorTestRule(this)
    @get:Rule(order = 1) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 2) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 3) val mockUsers = lazyRule { MockUsersRule(context.base) }
    @get:Rule(order = 4) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 5) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    @After
    fun tearDown() {
        // Idle the main looper to execute any queued runnables (e.g. state listeners
        // registered by FallbackTaskbarUIController) to prevent UnExecutedRunnablesException.
        MAIN_EXECUTOR.waitForIdleSync()
    }

    private val navbarButtonsViewController by taskbarUnitTestRule.delegate {
        it.navbarButtonsViewController
    }
    private val dragLayer by taskbarUnitTestRule.delegate { it.taskbarActivityContext.dragLayer }

    private val taskbarActivityContext by taskbarUnitTestRule.delegate { it.taskbarActivityContext }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun userLocked_keyguardOccluded_homeButtonHidden() {
        runOnTaskbarUiThreadSync {
            navbarButtonsViewController.setKeyguardVisible(
                /* isKeyguardVisible = */ true,
                /* isKeyguardOccluded = */ true,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val alpha =
            navbarButtonsViewController.homeButtonAlpha[ALPHA_INDEX_KEYGUARD_OR_DISABLE].value
        assertThat(alpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun userUnlocked_keyguardOccluded_homeButtonShown() {
        runOnTaskbarUiThreadSync {
            navbarButtonsViewController.setKeyguardVisible(
                /* isKeyguardVisible = */ true,
                /* isKeyguardOccluded = */ true,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val alpha =
            navbarButtonsViewController.homeButtonAlpha[ALPHA_INDEX_KEYGUARD_OR_DISABLE].value
        assertThat(alpha).isEqualTo(1)
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun userLocked_keyguardVisible_backButtonHidden() {
        runOnTaskbarUiThreadSync {
            navbarButtonsViewController.setKeyguardVisible(
                /* isKeyguardVisible = */ true,
                /* isKeyguardOccluded = */ false,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val alpha =
            navbarButtonsViewController.backButtonAlpha[ALPHA_INDEX_KEYGUARD_OR_DISABLE].value
        assertThat(alpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun userLocked_keyguardBouncerVisible_backButtonShown() {
        runOnTaskbarUiThreadSync {
            navbarButtonsViewController.setKeyguardVisible(
                /* isKeyguardVisible = */ true,
                /* isKeyguardOccluded = */ false,
            )
            navbarButtonsViewController.setBackForBouncer(true)
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val alpha =
            navbarButtonsViewController.backButtonAlpha[ALPHA_INDEX_KEYGUARD_OR_DISABLE].value
        assertThat(alpha).isEqualTo(1)
    }

    private fun setupContainerBoundsAndGetStartContextualContainer(): ViewGroup {
        val navButtonContainer =
            requireNotNull(
                taskbarActivityContext.dragLayer.findViewById<ViewGroup>(R.id.end_nav_buttons)
            )
        val startContextualContainer =
            requireNotNull(
                taskbarActivityContext.dragLayer.findViewById<ViewGroup>(
                    R.id.start_contextual_buttons
                )
            )

        navButtonContainer.layout(NAV_BUTTON_LEFT, 0, NAV_BUTTON_RIGHT, CONTAINER_HEIGHT)
        startContextualContainer.layout(CONTEXTUAL_LEFT, 0, CONTEXTUAL_RIGHT, CONTAINER_HEIGHT)

        return startContextualContainer
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @EnableFlags(FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE)
    fun bubbleBarLocationUpdated_bubbleOnRight_translatesImeSwitcherToRight() {
        runOnTaskbarUiThreadSync {
            val startContextualContainer = setupContainerBoundsAndGetStartContextualContainer()
            navbarButtonsViewController.onBubbleBarLocationUpdated(BubbleBarLocation.RIGHT)
            assertThat(startContextualContainer.translationX).isEqualTo(EXPECTED_TRANSLATION_X)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @EnableFlags(FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE)
    fun bubbleBarLocationUpdated_bubbleOnLeft_doesNotTranslateImeSwitcher() {
        runOnTaskbarUiThreadSync {
            val startContextualContainer = setupContainerBoundsAndGetStartContextualContainer()
            navbarButtonsViewController.onBubbleBarLocationUpdated(BubbleBarLocation.LEFT)
            assertThat(startContextualContainer.translationX).isEqualTo(0f)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @EnableFlags(FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE)
    fun bubbleBarLocationUpdated_bubbleOnLeft_rtl_translatesImeSwitcherToEnd() {
        runOnTaskbarUiThreadSync {
            val startContextualContainer = setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_RTL
            navbarButtonsViewController.onBubbleBarLocationUpdated(BubbleBarLocation.LEFT)
            assertThat(startContextualContainer.translationX).isEqualTo(EXPECTED_TRANSLATION_X)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @EnableFlags(FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE)
    fun bubbleBarLocationUpdated_bubbleOnRight_rtl_doesNotTranslateImeSwitcher() {
        runOnTaskbarUiThreadSync {
            val startContextualContainer = setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_RTL
            navbarButtonsViewController.onBubbleBarLocationUpdated(BubbleBarLocation.RIGHT)
            assertThat(startContextualContainer.translationX).isEqualTo(0f)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    @DisableFlags(FLAG_TRANSLATE_IMESWITCHER_3BUTTONS_WITH_BUBBLE)
    fun bubbleBarLocationUpdated_flagDisabled_doesNotTranslateImeSwitcher() {
        runOnTaskbarUiThreadSync {
            val startContextualContainer = setupContainerBoundsAndGetStartContextualContainer()
            navbarButtonsViewController.onBubbleBarLocationUpdated(BubbleBarLocation.RIGHT)
            assertThat(startContextualContainer.translationX).isEqualTo(0f)
        }
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun setCueBarVisible_hidesRecentsButton() {
        setCueBarVisibleAndWait(true)

        val recentsButton = dragLayer.findViewById<View>(R.id.recent_apps)
        assertThat(recentsButton.alpha).isZero()
    }

    @Test
    @TaskbarMode(THREE_BUTTONS)
    fun setCueBarHidden_showsRecentsButton() {
        setCueBarVisibleAndWait(true)
        setCueBarVisibleAndWait(false)

        val recentsButton = dragLayer.findViewById<View>(R.id.recent_apps)
        assertThat(recentsButton.alpha).isEqualTo(1f)
    }

    private fun setCueBarVisibleAndWait(isVisible: Boolean) {
        runOnTaskbarUiThreadSync {
            navbarButtonsViewController.setCueBarVisible(isVisible)
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
    }

    @Test
    @TaskbarMode(TRANSIENT)
    fun transientTaskbar_imeVisibleAndDocked_imeBgTaskbarNotHidden() {
        runOnTaskbarUiThreadSync {
            taskbarActivityContext.setImeDockedOverrideForTest(true)
            navbarButtonsViewController.onImeInsetChanged(null)
            navbarButtonsViewController.updateStateForSysuiFlags(
                SYSUI_STATE_IME_VISIBLE.toLong(),
                false,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val imeBgAlpha =
            taskbarActivityContext.controllers.taskbarDragLayerController.imeBgTaskbar.value
        assertThat(imeBgAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(PINNED)
    fun persistentTaskbar_imeVisibleAndDocked_imeBgTaskbarHidden() {
        runOnTaskbarUiThreadSync {
            taskbarActivityContext.setImeDockedOverrideForTest(true)
            navbarButtonsViewController.onImeInsetChanged(null)
            navbarButtonsViewController.updateStateForSysuiFlags(
                SYSUI_STATE_IME_VISIBLE.toLong(),
                false,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val imeBgAlpha =
            taskbarActivityContext.controllers.taskbarDragLayerController.imeBgTaskbar.value
        // Hide Taskbar background only if Taskbar is persistent, IME is docked, and IME draws
        // its own navigation bar (config_imeDrawsImeNavBar is true). In environments where
        // config_imeDrawsImeNavBar is false (like default Robolectric), the taskbar remains
        // visible to draw the nav buttons, so alpha should be 1f.
        val expectedAlpha = if (taskbarActivityContext.imeDrawsImeNavBar()) 0f else 1f
        assertThat(imeBgAlpha).isEqualTo(expectedAlpha)
    }

    @Test
    @TaskbarMode(PINNED)
    fun persistentTaskbar_imeNotVisible_imeBgTaskbarNotHidden() {
        runOnTaskbarUiThreadSync {
            taskbarActivityContext.setImeDockedOverrideForTest(true)
            navbarButtonsViewController.onImeInsetChanged(null)
            navbarButtonsViewController.updateStateForSysuiFlags(0L, false)
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val imeBgAlpha =
            taskbarActivityContext.controllers.taskbarDragLayerController.imeBgTaskbar.value
        assertThat(imeBgAlpha).isEqualTo(1f)
    }

    @Test
    @TaskbarMode(PINNED)
    fun persistentTaskbar_imeVisibleAndNotDocked_imeBgTaskbarNotHidden() {
        runOnTaskbarUiThreadSync {
            taskbarActivityContext.setImeDockedOverrideForTest(false)
            navbarButtonsViewController.onImeInsetChanged(null)
            navbarButtonsViewController.updateStateForSysuiFlags(
                SYSUI_STATE_IME_VISIBLE.toLong(),
                false,
            )
            animatorTestRule.advanceTimeBy(ANIMATION_DURATION)
        }
        val imeBgAlpha =
            taskbarActivityContext.controllers.taskbarDragLayerController.imeBgTaskbar.value
        assertThat(imeBgAlpha).isEqualTo(1f)
    }

    @Test
    fun getImeSwitcherTranslationX_ltr_bubbleOnRight_returnsOffset() {
        runOnTaskbarUiThreadSync {
            setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_LTR

            val translationX =
                navbarButtonsViewController.getImeSwitcherTranslationX(BubbleBarLocation.RIGHT)
            assertThat(translationX).isEqualTo(EXPECTED_TRANSLATION_X)
        }
    }

    @Test
    fun getImeSwitcherTranslationX_ltr_bubbleOnLeft_returnsZero() {
        runOnTaskbarUiThreadSync {
            setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_LTR

            val translationX =
                navbarButtonsViewController.getImeSwitcherTranslationX(BubbleBarLocation.LEFT)
            assertThat(translationX).isEqualTo(0f)
        }
    }

    @Test
    fun getImeSwitcherTranslationX_rtl_bubbleOnLeft_returnsOffset() {
        runOnTaskbarUiThreadSync {
            setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_RTL

            val translationX =
                navbarButtonsViewController.getImeSwitcherTranslationX(BubbleBarLocation.LEFT)
            assertThat(translationX).isEqualTo(EXPECTED_TRANSLATION_X)
        }
    }

    @Test
    fun getImeSwitcherTranslationX_rtl_bubbleOnRight_returnsZero() {
        runOnTaskbarUiThreadSync {
            setupContainerBoundsAndGetStartContextualContainer()
            taskbarActivityContext.dragLayer.layoutDirection = View.LAYOUT_DIRECTION_RTL

            val translationX =
                navbarButtonsViewController.getImeSwitcherTranslationX(BubbleBarLocation.RIGHT)
            assertThat(translationX).isEqualTo(0f)
        }
    }

    @Test
    @EnableFlags(FLAG_IME_SWITCHER_MENU_POSITION)
    @TaskbarMode(THREE_BUTTONS)
    fun imeSwitcherButtonLayout_notifiesSystemUiProxy() {
        runOnTaskbarUiThreadSync {
            taskbarActivityContext.updateSysuiStateFlags(
                SYSUI_STATE_IME_SWITCHER_BUTTON_VISIBLE.toLong(),
                true,
            )
            val imeSwitcherButton =
                requireNotNull(
                    taskbarActivityContext.dragLayer.findViewById<View>(R.id.ime_switcher)
                )
            imeSwitcherButton!!.layout(1, 2, 100, 100)
            imeSwitcherButton.layout(0, 0, 100, 100)
        }
        verify(context.systemUiProxy, atLeastOnce()).notifyImeSwitcherButtonPositionChanged(any())
    }
}
