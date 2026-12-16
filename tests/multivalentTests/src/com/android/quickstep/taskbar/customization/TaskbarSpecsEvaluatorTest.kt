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

package com.android.quickstep.taskbar.customization

import android.util.TypedValue
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.DeviceProfile
import com.android.launcher3.R
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.customization.TaskbarFeatureEvaluator
import com.android.launcher3.taskbar.customization.TaskbarIconSpecs
import com.android.launcher3.taskbar.customization.TaskbarSpecsEvaluator
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@RunWith(LauncherMultivalentJUnit::class)
class TaskbarSpecsEvaluatorTest {

    private val taskbarFeatureEvaluator: TaskbarFeatureEvaluator = mock()
    private val deviceProperties: DeviceProperties = mock()
    private val deviceProfile: DeviceProfile = mock {
        on { deviceProperties } doReturn deviceProperties
    }
    private val realResources by lazy {
        InstrumentationRegistry.getInstrumentation().targetContext.resources
    }
    private val taskbarActivityContext: TaskbarActivityContext = mock {
        on { deviceProfile } doReturn deviceProfile
    }
    private val taskbarSpecsEvaluator =
        spy(TaskbarSpecsEvaluator(taskbarActivityContext, taskbarFeatureEvaluator, 0, 0))

    @Before
    fun setUp() {
        whenever(taskbarActivityContext.resources).doReturn(realResources)
    }

    @Test
    fun testGetIconSizeByGrid_whenTaskbarIsTransient_withValidRowAndColumnInLandscape() {
        doReturn(true).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        doReturn(true).whenever(deviceProperties).isLandscape
        assertThat(taskbarSpecsEvaluator.getIconSizeByGrid(4, 4))
            .isEqualTo(TaskbarIconSpecs.iconSize52dp)
    }

    @Test
    fun testGetIconSizeByGrid_whenTaskbarIsTransient_withValidRowAndColumnInPortrait() {
        doReturn(true).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        doReturn(false).whenever(deviceProperties).isLandscape
        assertThat(taskbarSpecsEvaluator.getIconSizeByGrid(4, 4))
            .isEqualTo(TaskbarIconSpecs.iconSize48dp)
    }

    @Test
    fun testGetIconSizeByGrid_whenTaskbarIsTransient_withInvalidRowAndColumn() {
        doReturn(true).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        doReturn(true).whenever(deviceProperties).isLandscape
        assertThat(taskbarSpecsEvaluator.getIconSizeByGrid(1, 2))
            .isEqualTo(TaskbarIconSpecs.defaultTransientIconSize)
    }

    @Test
    fun testGetIconSizeByGrid_whenTaskbarIsPersistent() {
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        assertThat(taskbarSpecsEvaluator.getIconSizeByGrid(6, 5))
            .isEqualTo(TaskbarIconSpecs.defaultPersistentIconSize)
    }

    @Test
    fun testGetIconSizeStepDown_whenTaskbarIsPersistent() {
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        assertThat(taskbarSpecsEvaluator.getIconSizeStepDown(TaskbarIconSpecs.iconSize44dp))
            .isEqualTo(TaskbarIconSpecs.defaultPersistentIconSize)
    }

    @Test
    fun testGetIconSizeStepDown_whenTaskbarIsTransientAndIconSizeAreInBound() {
        doReturn(true).whenever(taskbarFeatureEvaluator).isTransient
        assertThat(taskbarSpecsEvaluator.getIconSizeStepDown(TaskbarIconSpecs.iconSize52dp))
            .isEqualTo(TaskbarIconSpecs.iconSize48dp)
    }

    @Test
    fun testGetIconSizeStepDown_whenTaskbarIsTransientAndIconSizeAreOutOfBound() {
        doReturn(true).whenever(taskbarFeatureEvaluator).isTransient
        assertThat(taskbarSpecsEvaluator.getIconSizeStepDown(TaskbarIconSpecs.iconSize44dp))
            .isEqualTo(TaskbarIconSpecs.iconSize44dp)
    }

    @Test
    fun testGetIconSizeStepUp_whenTaskbarIsPersistent() {
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        assertThat(taskbarSpecsEvaluator.getIconSizeStepUp(TaskbarIconSpecs.iconSize40dp))
            .isEqualTo(TaskbarIconSpecs.iconSize40dp)
    }

    @Test
    fun testGetIconSizeStepUp_whenTaskbarIsTransientAndIconSizeAreInBound() {
        doReturn(true).whenever(taskbarFeatureEvaluator).isTransient
        assertThat(taskbarSpecsEvaluator.getIconSizeStepUp(TaskbarIconSpecs.iconSize44dp))
            .isEqualTo(TaskbarIconSpecs.iconSize48dp)
    }

    @Test
    fun testGetIconSizeStepUp_whenTaskbarIsTransientAndIconSizeAreOutOfBound() {
        doReturn(true).whenever(taskbarFeatureEvaluator).isTransient
        assertThat(taskbarSpecsEvaluator.getIconSizeStepUp(TaskbarIconSpecs.iconSize52dp))
            .isEqualTo(TaskbarIconSpecs.iconSize52dp)
    }

    @Test
    fun taskbarIconPadding_whenPinnedTaskbar_usesPersistentIconSize() {
        // GIVEN the taskbar is pinned but not in three-button navigation
        doReturn(true).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(false).whenever(taskbarActivityContext).isThreeButtonNav
        // AND the taskbar does not support transition to transient, so taskbarIconSize will be
        // persistent size
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar

        // WHEN TaskbarSpecsEvaluator is created
        val evaluator = TaskbarSpecsEvaluator(taskbarActivityContext, taskbarFeatureEvaluator, 0, 0)

        // THEN the taskbar icon size is the default persistent size
        assertThat(evaluator.taskbarIconSize).isEqualTo(TaskbarIconSpecs.defaultPersistentIconSize)
    }

    @Test
    fun taskbarIconPadding_whenThreeButtonNav_usesPersistentIconSize() {
        // GIVEN the device is in three-button navigation but the taskbar is not pinned
        doReturn(false).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(true).whenever(taskbarActivityContext).isThreeButtonNav
        // AND the taskbar does not support transition to transient, so taskbarIconSize will be
        // persistent size
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar

        // WHEN TaskbarSpecsEvaluator is created
        val evaluator = TaskbarSpecsEvaluator(taskbarActivityContext, taskbarFeatureEvaluator, 0, 0)

        // THEN the taskbar icon size is the default persistent size
        assertThat(evaluator.taskbarIconSize).isEqualTo(TaskbarIconSpecs.defaultPersistentIconSize)
    }

    @Test
    fun taskbarIconPadding_whenPinnedAndThreeButtonNav_usesPersistentIconSize() {
        // GIVEN the taskbar is pinned and the device is in three-button navigation
        doReturn(true).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(true).whenever(taskbarActivityContext).isThreeButtonNav
        // AND the taskbar does not support transition to transient, so taskbarIconSize will be
        // persistent size
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar

        // WHEN TaskbarSpecsEvaluator is created
        val evaluator = TaskbarSpecsEvaluator(taskbarActivityContext, taskbarFeatureEvaluator, 0, 0)

        // THEN the taskbar icon size is the default persistent size
        assertThat(evaluator.taskbarIconSize).isEqualTo(TaskbarIconSpecs.defaultPersistentIconSize)
    }

    @Test
    fun taskbarIconPadding_whenNotPinnedOrThreeButtonNav_usesTransientIconSize() {
        // GIVEN the taskbar is not pinned and not in three-button navigation
        doReturn(false).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(false).whenever(taskbarActivityContext).isThreeButtonNav
        // AND the taskbar supports transition to transient, so taskbarIconSize will be transient
        // size
        doReturn(true).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar

        // WHEN TaskbarSpecsEvaluator is created
        val evaluator = TaskbarSpecsEvaluator(taskbarActivityContext, taskbarFeatureEvaluator, 0, 0)

        // THEN the taskbar icon size is the default transient size
        assertThat(evaluator.taskbarIconSize).isEqualTo(TaskbarIconSpecs.defaultTransientIconSize)
    }

    /**
     * Resolves the float value of a dimension resource. Since some dimensions are defined in dp, we
     * use [Resources.getValue] to retrieve the raw resource value instead of
     * [Resources.getDimension] which returns pixels.
     */
    private fun getDimensionFromResources(resId: Int): Float {
        return TypedValue()
            .apply { realResources.getValue(resId, this, true) }
            .let { TypedValue.complexToFloat(it.data) }
    }

    /**
     * Verifies that the All Apps button width and height match the transient resource values when
     * the taskbar supports transition to transient.
     */
    @Test
    fun testAllAppsButtonDimensions_whenTransient() {
        doReturn(true).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonWidth)
            .isEqualTo(getDimensionFromResources(R.dimen.taskbar_all_apps_button_width_transient))
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonHeight)
            .isEqualTo(getDimensionFromResources(R.dimen.taskbar_all_apps_button_height_transient))
    }

    /**
     * Verifies that the All Apps button width and height match the persistent resource values when
     * the taskbar does not support transition to transient.
     */
    @Test
    fun testAllAppsButtonDimensions_whenPersistent() {
        doReturn(false).whenever(taskbarFeatureEvaluator).supportsTransitionToTransientTaskbar
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonWidth)
            .isEqualTo(getDimensionFromResources(R.dimen.taskbar_all_apps_button_width_persistent))
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonHeight)
            .isEqualTo(getDimensionFromResources(R.dimen.taskbar_all_apps_button_height_persistent))
    }

    /**
     * Verifies that the All Apps button icon view dimensions use persistent resource values when
     * the taskbar is pinned.
     */
    @Test
    fun testAllAppsButtonIconViewDimensions_whenPinned_usesPersistent() {
        doReturn(true).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(false).whenever(taskbarActivityContext).isThreeButtonNav
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewWidth)
            .isEqualTo(
                getDimensionFromResources(
                    R.dimen.taskbar_all_apps_button_icon_view_width_persistent
                )
            )
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewHeight)
            .isEqualTo(
                getDimensionFromResources(
                    R.dimen.taskbar_all_apps_button_icon_view_height_persistent
                )
            )
    }

    /**
     * Verifies that the All Apps button icon view dimensions use persistent resource values when
     * the navigation mode is 3-button.
     */
    @Test
    fun testAllAppsButtonIconViewDimensions_whenThreeButtonNav_usesPersistent() {
        doReturn(false).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(true).whenever(taskbarActivityContext).isThreeButtonNav
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewWidth)
            .isEqualTo(
                getDimensionFromResources(
                    R.dimen.taskbar_all_apps_button_icon_view_width_persistent
                )
            )
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewHeight)
            .isEqualTo(
                getDimensionFromResources(
                    R.dimen.taskbar_all_apps_button_icon_view_height_persistent
                )
            )
    }

    /**
     * Verifies that the All Apps button icon view dimensions use transient resource values when the
     * taskbar is not pinned and navigation mode is not 3-button (i.e., gesture nav).
     */
    @Test
    fun testAllAppsButtonIconViewDimensions_whenTransient() {
        doReturn(false).whenever(taskbarActivityContext).isPinnedTaskbar
        doReturn(false).whenever(taskbarActivityContext).isThreeButtonNav
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewWidth)
            .isEqualTo(
                getDimensionFromResources(R.dimen.taskbar_all_apps_button_icon_view_width_transient)
            )
        assertThat(taskbarSpecsEvaluator.taskbarAllAppsButtonIconViewHeight)
            .isEqualTo(
                getDimensionFromResources(
                    R.dimen.taskbar_all_apps_button_icon_view_height_transient
                )
            )
    }
}
