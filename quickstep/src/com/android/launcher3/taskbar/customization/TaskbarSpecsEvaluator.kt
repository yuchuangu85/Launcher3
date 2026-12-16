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

package com.android.launcher3.taskbar.customization

import android.util.TypedValue
import com.android.launcher3.R
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarPopupController

/** Evaluates the taskbar specs based on the taskbar grid size and the taskbar icon size. */
class TaskbarSpecsEvaluator(
    private val taskbarActivityContext: TaskbarActivityContext,
    private val taskbarFeatureEvaluator: TaskbarFeatureEvaluator,
    numRows: Int = taskbarActivityContext.deviceProfile.inv.numRows,
    numColumns: Int = taskbarActivityContext.deviceProfile.inv.numColumns,
) {
    val taskbarIconSize: TaskbarIconSize
        get() =
            if (taskbarFeatureEvaluator.supportsTransitionToTransientTaskbar)
                TaskbarIconSpecs.defaultTransientIconSize
            else TaskbarIconSpecs.defaultPersistentIconSize

    /**
     * The taskbar icon size used to size the icon view so it satisfies min touch size requirements.
     * The icon should use `taskbarIconPadding` to ensure that the actual icon size within the view
     * matches the intended icon size.
     */
    val taskbarIconTouchSize: Float
        get() =
            Math.max(
                TaskbarIconSpecs.minimumTaskbarIconTouchSize.size.toFloat(),
                taskbarIconSize.size.toFloat(),
            )

    /**
     * The width of the taskbar All Apps button, including touch targets. The values match
     * [taskbarIconTouchSize].
     */
    val taskbarAllAppsButtonWidth: Float
        get() {
            val resId =
                if (taskbarFeatureEvaluator.supportsTransitionToTransientTaskbar) {
                    R.dimen.taskbar_all_apps_button_width_transient
                } else {
                    R.dimen.taskbar_all_apps_button_width_persistent
                }
            return TypedValue()
                .apply { taskbarActivityContext.resources.getValue(resId, this, true) }
                .let { TypedValue.complexToFloat(it.data) }
        }

    /**
     * The width of the taskbar All Apps button, including touch targets. The values match
     * [taskbarIconTouchSize].
     */
    val taskbarAllAppsButtonHeight: Float
        get() {
            val resId =
                if (taskbarFeatureEvaluator.supportsTransitionToTransientTaskbar) {
                    R.dimen.taskbar_all_apps_button_height_transient
                } else {
                    R.dimen.taskbar_all_apps_button_height_persistent
                }
            return TypedValue()
                .apply { taskbarActivityContext.resources.getValue(resId, this, true) }
                .let { TypedValue.complexToFloat(it.data) }
        }

    /**
     * The width of the icon within the taskbar All Apps button. The values and decision to use
     * transient or persistent dimensions matches [defaultIconSize].
     */
    val taskbarAllAppsButtonIconViewWidth: Float
        get() {
            val resId =
                if (
                    taskbarActivityContext.isPinnedTaskbar ||
                        taskbarActivityContext.isThreeButtonNav
                ) {
                    R.dimen.taskbar_all_apps_button_icon_view_width_persistent
                } else {
                    R.dimen.taskbar_all_apps_button_icon_view_width_transient
                }
            return TypedValue()
                .apply { taskbarActivityContext.resources.getValue(resId, this, true) }
                .let { TypedValue.complexToFloat(it.data) }
        }

    /**
     * The height of the icon within the taskbar All Apps button. The values and decision to use
     * transient or persistent dimensions matches [defaultIconSize].
     */
    val taskbarAllAppsButtonIconViewHeight: Float
        get() {
            val resId =
                if (
                    taskbarActivityContext.isPinnedTaskbar ||
                        taskbarActivityContext.isThreeButtonNav
                ) {
                    R.dimen.taskbar_all_apps_button_icon_view_height_persistent
                } else {
                    R.dimen.taskbar_all_apps_button_icon_view_height_transient
                }
            return TypedValue()
                .apply { taskbarActivityContext.resources.getValue(resId, this, true) }
                .let { TypedValue.complexToFloat(it.data) }
        }

    val numShownHotseatIcons
        get() =
            if (TaskbarPopupController.canPinAppsOverflow())
                taskbarActivityContext.deviceProfile.inv.numShownHotseatIcons
            else taskbarActivityContext.deviceProfile.hotseatProfile.numShownIcons

    val maxPinnableCount
        get() =
            if (TaskbarPopupController.canPinAppsOverflow()) {
                taskbarActivityContext.deviceProfile.inv.numDatabaseHotseatIcons
            } else {
                numShownHotseatIcons
            }

    // TODO(b/341146605) : initialize it to taskbar container in later cl.
    private var taskbarContainer: List<TaskbarContainer> = emptyList()

    // Pinned taskbar and 3-button navigation both use the persistent taskbar visual style,
    // whereas gesture navigation with an unpinned taskbar uses the transient style.
    private val defaultIconSize: TaskbarIconSize =
        if (taskbarActivityContext.isPinnedTaskbar || taskbarActivityContext.isThreeButtonNav) {
            TaskbarIconSpecs.defaultPersistentIconSize
        } else {
            TaskbarIconSpecs.defaultTransientIconSize
        }

    val taskbarIconPadding: Float = (taskbarIconTouchSize - defaultIconSize.size.toFloat()) / 2.0f

    val taskbarIconMargin: TaskbarIconMarginSize =
        if (taskbarFeatureEvaluator.isTransient) {
            TaskbarIconSpecs.defaultTransientIconMargin
        } else {
            TaskbarIconSpecs.defaultPersistentIconMargin
        }

    fun getIconSizeByGrid(columns: Int, rows: Int): TaskbarIconSize {
        return if (taskbarFeatureEvaluator.supportsTransitionToTransientTaskbar) {
            TaskbarIconSpecs.transientTaskbarIconSizeByGridSize.getOrDefault(
                TransientTaskbarIconSizeKey(
                    columns,
                    rows,
                    taskbarActivityContext.deviceProfile.deviceProperties.isLandscape,
                ),
                TaskbarIconSpecs.defaultTransientIconSize,
            )
        } else {
            TaskbarIconSpecs.defaultPersistentIconSize
        }
    }

    fun getIconSizeStepDown(iconSize: TaskbarIconSize): TaskbarIconSize {
        if (!taskbarFeatureEvaluator.isTransient) return TaskbarIconSpecs.defaultPersistentIconSize

        val currentIconSizeIndex = TaskbarIconSpecs.transientTaskbarIconSizes.indexOf(iconSize)
        // return the current icon size if supplied icon size is unknown or we have reached the
        // min icon size.
        return if (currentIconSizeIndex == -1 || currentIconSizeIndex == 0) {
            iconSize
        } else {
            TaskbarIconSpecs.transientTaskbarIconSizes[currentIconSizeIndex - 1]
        }
    }

    fun getIconSizeStepUp(iconSize: TaskbarIconSize): TaskbarIconSize {
        if (!taskbarFeatureEvaluator.isTransient) return TaskbarIconSpecs.defaultPersistentIconSize

        val currentIconSizeIndex = TaskbarIconSpecs.transientTaskbarIconSizes.indexOf(iconSize)
        // return the current icon size if supplied icon size is unknown or we have reached the
        // max icon size.
        return if (
            currentIconSizeIndex == -1 ||
                currentIconSizeIndex == TaskbarIconSpecs.transientTaskbarIconSizes.size - 1
        ) {
            iconSize
        } else {
            TaskbarIconSpecs.transientTaskbarIconSizes[currentIconSizeIndex + 1]
        }
    }

    // TODO(jagrutdesai) : Call this in init once the containers are ready.
    private fun calculateTaskbarIconSize(): TaskbarIconSize {
        var currentIconSize = taskbarIconSize
        while (
            currentIconSize != TaskbarIconSpecs.minimumIconSize &&
                taskbarActivityContext.transientTaskbarBounds.width() <
                    calculateSpaceNeeded(taskbarContainer)
        ) {
            currentIconSize = getIconSizeStepDown(taskbarIconSize)
        }
        return currentIconSize
    }

    private fun calculateSpaceNeeded(containers: List<TaskbarContainer>): Int {
        return containers.sumOf { it.spaceNeeded }
    }
}

data class TaskbarIconSize(val size: Int)

data class TransientTaskbarIconSizeKey(val columns: Int, val rows: Int, val isLandscape: Boolean)

data class TaskbarIconMarginSize(val size: Int)
