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

package com.android.launcher3.taskbar.customization

import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Rect
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.R
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.rules.TaskbarModeRule
import com.android.launcher3.taskbar.rules.TaskbarModeRule.Mode
import com.android.launcher3.taskbar.rules.TaskbarModeRule.TaskbarMode
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule
import com.android.launcher3.taskbar.rules.TaskbarUnitTestRule.ForceRtl
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext
import com.android.launcher3.util.TestUtil.getOnTaskbarUiThread
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskbarAllAppsButtonContainerTest {

    @get:Rule(order = 0) val context = TaskbarWindowSandboxContext.create()
    @get:Rule(order = 1) val taskbarModeRule = TaskbarModeRule(context)
    @get:Rule(order = 2) val taskbarUnitTestRule = TaskbarUnitTestRule(context)

    private lateinit var testContext: Context
    private lateinit var spiedResources: Resources
    private lateinit var bgStateList: ColorStateList
    private lateinit var fgStateList: ColorStateList

    @Before
    fun setUp() {
        val baseContext = taskbarUnitTestRule.activityContext
        spiedResources = spy(baseContext.resources)

        testContext =
            object : ContextWrapper(baseContext) {
                override fun getResources(): Resources = spiedResources
            }

        bgStateList =
            ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_activated), intArrayOf()),
                intArrayOf(Color.RED, Color.BLUE),
            )
        fgStateList =
            ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_activated), intArrayOf()),
                intArrayOf(Color.GREEN, Color.YELLOW),
            )
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testPadding_defaultNoPadding_centered() {
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        val realPadding = Rect()
        testContext.resources
            .getDrawable(R.drawable.transient_taskbar_all_apps_button_background, testContext.theme)
            ?.getPadding(realPadding)
        assertCenteringApplied(container, realPadding)
    }

    @Test
    @TaskbarMode(Mode.THREE_BUTTONS)
    fun testPadding_threeButtonsMode_symmetricPadding_centered() {
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.taskbar_all_apps_button_background,
                SYMMETRIC_TEST_BG,
            )

        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.PINNED)
    fun testPadding_pinnedMode_loadsTransientBackground_centered() {
        // In Mode.PINNED, the taskbar supports transitioning to transient mode, so it loads the
        // transient background drawable to match the visual search icon style.
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.transient_taskbar_all_apps_button_background,
                ASYMMETRIC_TEST_BG,
            )

        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.DESKTOP_TASKBAR)
    fun testPadding_desktopMode_loadsPersistentBackground_centered() {
        // Mode.DESKTOP_TASKBAR does not support transitioning to transient mode, so it loads the
        // persistent background drawable.
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.taskbar_all_apps_button_background,
                SYMMETRIC_TEST_BG,
            )

        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testPadding_transientMode_asymmetricPadding_offsetCorrectly() {
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.transient_taskbar_all_apps_button_background,
                ASYMMETRIC_TEST_BG,
            )

        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testPadding_extremeAsymmetricPadding_clampsToZero() {
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.transient_taskbar_all_apps_button_background,
                EXTREME_TEST_BG,
            )

        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    @ForceRtl
    fun testPadding_transientMode_asymmetricPadding_rtl_offsetCorrectly() {
        val actualPadding =
            loadAndStubCustomDrawable(
                R.drawable.transient_taskbar_all_apps_button_background,
                ASYMMETRIC_TEST_BG,
            )

        val container = getOnTaskbarUiThread {
            TaskbarAllAppsButtonContainer(testContext).apply {
                layoutDirection = View.LAYOUT_DIRECTION_RTL
            }
        }
        assertCenteringApplied(container, actualPadding)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testColors_initiallyInactive() {
        stubColors()
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }

        assertThat(container.isActivated).isFalse()
        assertThat(container.backgroundTintList).isEqualTo(bgStateList)
        assertThat(container.foregroundTintList).isEqualTo(fgStateList)

        val resolvedBgColor =
            container.backgroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(resolvedBgColor).isEqualTo(Color.BLUE)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testColors_activatedState_updatesColors() {
        stubColors()
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }

        // Set active
        getOnTaskbarUiThread { container.isActivated = true }
        assertThat(container.isActivated).isTrue()
        val activeBgColor =
            container.backgroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(activeBgColor).isEqualTo(Color.RED)
        val activeFgColor =
            container.foregroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(activeFgColor).isEqualTo(Color.GREEN)

        // Set inactive
        getOnTaskbarUiThread { container.isActivated = false }
        assertThat(container.isActivated).isFalse()
        val inactiveBgColor =
            container.backgroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(inactiveBgColor).isEqualTo(Color.BLUE)
        val inactiveFgColor =
            container.foregroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(inactiveFgColor).isEqualTo(Color.YELLOW)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testInit_allAppsClosed_initializesInactive() {
        stubColors()
        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController
        runOnTaskbarUiThreadSync {
            if (allAppsController.isOpen) {
                allAppsController.toggle()
            }
        }
        assertThat(allAppsController.isOpen).isFalse()

        // Initialization happens during construction
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }

        assertThat(container.isActivated).isFalse()
        val resolvedBgColor =
            container.backgroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(resolvedBgColor).isEqualTo(Color.BLUE)
    }

    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testInit_allAppsOpen_initializesActive() {
        stubColors()
        val allAppsController =
            taskbarUnitTestRule.activityContext.controllers.taskbarAllAppsController
        runOnTaskbarUiThreadSync {
            if (!allAppsController.isOpen) {
                allAppsController.toggle()
            }
        }
        assertThat(allAppsController.isOpen).isTrue()

        // Initialization happens during construction
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }

        assertThat(container.isActivated).isTrue()
        val resolvedBgColor =
            container.backgroundTintList?.getColorForState(container.drawableState, Color.BLACK)
        assertThat(resolvedBgColor).isEqualTo(Color.RED)
    }

    private fun stubColors() {
        doReturn(bgStateList)
            .whenever(spiedResources)
            .getColorStateList(eq(R.color.taskbar_all_apps_button_background_tint), any())
        doReturn(fgStateList)
            .whenever(spiedResources)
            .getColorStateList(eq(R.color.taskbar_all_apps_button_icon_tint), any())
    }

    private fun loadAndStubCustomDrawable(targetResId: Int, customTestResId: Int): Rect {
        val testApkContext = InstrumentationRegistry.getInstrumentation().context
        val customDrawable =
            checkNotNull(
                testApkContext.resources.getDrawable(customTestResId, testApkContext.theme)
            )
        doReturn(customDrawable).whenever(spiedResources).getDrawable(eq(targetResId), any())
        val actualPadding = Rect()
        customDrawable.getPadding(actualPadding)
        return actualPadding
    }

    private fun assertCenteringApplied(container: TaskbarAllAppsButtonContainer, bgPadding: Rect) {
        val expected = container.taskbarIconViewPadding
        val paddingOffsetX = (bgPadding.left - bgPadding.right) / 2
        val paddingOffsetY = (bgPadding.top - bgPadding.bottom) / 2

        assertThat(container.paddingLeft)
            .isEqualTo((expected.left + paddingOffsetX).coerceAtLeast(0))
        assertThat(container.paddingTop).isEqualTo((expected.top + paddingOffsetY).coerceAtLeast(0))
        assertThat(container.paddingRight)
            .isEqualTo((expected.right - paddingOffsetX).coerceAtLeast(0))
        assertThat(container.paddingBottom)
            .isEqualTo((expected.bottom - paddingOffsetY).coerceAtLeast(0))
    }

    /**
     * Asserts that the [TaskbarAllAppsButtonContainer]'s padding and icon bounds match the expected
     * values derived from [TaskbarSpecsEvaluator] and scaled to pixels.
     */
    private fun assertContainerSpecsMatchEvaluator(
        container: TaskbarAllAppsButtonContainer,
        evaluator: TaskbarSpecsEvaluator,
    ) {
        val buttonWidth = evaluator.taskbarAllAppsButtonWidth
        val buttonHeight = evaluator.taskbarAllAppsButtonHeight
        val iconWidth = evaluator.taskbarAllAppsButtonIconViewWidth
        val iconHeight = evaluator.taskbarAllAppsButtonIconViewHeight

        // Verify Padding (centering formula: (buttonSize - iconSize) / 2)
        val expectedLeftRight = dpToPx(((buttonWidth - iconWidth) / 2f), testContext)
        val expectedTopDown = dpToPx(((buttonHeight - iconHeight) / 2f), testContext)
        val padding = container.taskbarIconViewPadding
        assertThat(padding.left).isEqualTo(expectedLeftRight)
        assertThat(padding.right).isEqualTo(expectedLeftRight)
        assertThat(padding.top).isEqualTo(expectedTopDown)
        assertThat(padding.bottom).isEqualTo(expectedTopDown)

        // Verify Icon Bounds (scaled icon dimensions)
        val expectedIconWidth = dpToPx(iconWidth, testContext)
        val expectedIconHeight = dpToPx(iconHeight, testContext)
        val icon = container.icon
        assertThat(icon.bounds.width()).isEqualTo(expectedIconWidth)
        assertThat(icon.bounds.height()).isEqualTo(expectedIconHeight)
    }

    /** Verifies padding and icon bounds in Transient navigation mode. */
    @Test
    @TaskbarMode(Mode.TRANSIENT)
    fun testContainerSpecs_transientMode() {
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertContainerSpecsMatchEvaluator(
            container,
            taskbarUnitTestRule.activityContext.taskbarSpecsEvaluator,
        )
    }

    /** Verifies padding and icon bounds in 3-Button navigation mode. */
    @Test
    @TaskbarMode(Mode.THREE_BUTTONS)
    fun testContainerSpecs_threeButtonsMode() {
        val container = getOnTaskbarUiThread { TaskbarAllAppsButtonContainer(testContext) }
        assertContainerSpecsMatchEvaluator(
            container,
            taskbarUnitTestRule.activityContext.taskbarSpecsEvaluator,
        )
    }

    private companion object {
        val SYMMETRIC_TEST_BG =
            com.android.launcher3.tests.R.drawable.test_taskbar_all_apps_button_bg_symmetric
        val ASYMMETRIC_TEST_BG =
            com.android.launcher3.tests.R.drawable
                .test_transient_taskbar_all_apps_button_bg_asymmetric
        val EXTREME_TEST_BG =
            com.android.launcher3.tests.R.drawable.test_transient_taskbar_all_apps_button_bg_extreme
    }
}
