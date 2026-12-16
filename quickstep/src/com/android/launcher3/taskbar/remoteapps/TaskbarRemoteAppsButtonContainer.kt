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

package com.android.launcher3.taskbar.remoteapps

import android.content.Context
import android.graphics.Insets
import android.graphics.Rect
import android.util.AttributeSet
import android.util.Size
import androidx.core.content.res.ResourcesCompat
import com.android.launcher3.R
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.taskbar.customization.TaskbarContainer
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.IconButtonView

/** Taskbar remote apps button container for customizable taskbar. */
class TaskbarRemoteAppsButtonContainer
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    IconButtonView(context, attrs, defStyleAttr), TaskbarContainer {

    var packageInfo: RemoteAppsPackageInfo? = null
        private set

    private val taskbarActivityContext: TaskbarActivityContext =
        ActivityContext.lookupContext(context)

    override val isGroupIconContainer = false

    override var itemCount = 1

    override val minimumIconsToShowWithOverflow = 1

    override var shownItemCount = 1

    override val taskbarIconViewSize =
        dpToPx(
                taskbarActivityContext.taskbarSpecsEvaluator.taskbarIconTouchSize,
                taskbarActivityContext,
            )
            .let { Size(it, it) }

    override val taskbarIconViewPadding: Insets =
        dpToPx(
                taskbarActivityContext.taskbarSpecsEvaluator.taskbarIconPadding,
                taskbarActivityContext,
            )
            .let { Insets.of(it, it, it, it) }

    override val spaceNeeded: Int
        get() = taskbarIconViewSize.width

    init {
        updatePadding()
        width = spaceNeeded
        height = spaceNeeded
    }

    fun setUpCallbacks(callbacks: TaskbarViewCallbacks) {
        setOnClickListener { callbacks.triggerRemoteAppsButtonClick(this) }
    }

    fun update(packageInfo: RemoteAppsPackageInfo) {
        this.packageInfo = packageInfo

        updateIcon()
        updateTheme()

        contentDescription = packageInfo.label
        icon?.isAnimationEnabled = false
        text = ""

        isActivated =
            display != null &&
                packageInfo.taskList
                    .map(RemoteAppsPackageTask::displayId)
                    .contains(display.displayId)
    }

    private fun updateIcon() {
        packageInfo?.run {
            setIconDrawable(icon.constantState.newDrawable(resources, context.theme))
        }
    }

    private fun updatePadding() {
        val backgroundPadding = Rect().also { background?.getPadding(it) }
        val paddingOffsetX = (backgroundPadding.left - backgroundPadding.right) / 2
        val paddingOffsetY = (backgroundPadding.top - backgroundPadding.bottom) / 2

        setPadding(
            (taskbarIconViewPadding.left + paddingOffsetX).coerceAtLeast(0),
            (taskbarIconViewPadding.top + paddingOffsetY).coerceAtLeast(0),
            (taskbarIconViewPadding.right - paddingOffsetX).coerceAtLeast(0),
            (taskbarIconViewPadding.bottom - paddingOffsetY).coerceAtLeast(0),
        )
    }

    private fun updateTheme() {
        val isMonochrome = packageInfo?.icon?.isMonochrome == true

        if (!isMonochrome) {
            background = null
            backgroundTintList = null
            foregroundTintList = null
            updatePadding()
            return
        }

        if (background == null) {
            val shouldUseTransientBackground =
                taskbarActivityContext.taskbarFeatureEvaluator.run {
                    isTransient || supportsTransitionToTransientTaskbar
                }

            background =
                ResourcesCompat.getDrawable(
                    resources,
                    when (shouldUseTransientBackground) {
                        true -> R.drawable.transient_taskbar_remote_apps_button_background
                        false -> R.drawable.taskbar_remote_apps_button_background
                    },
                    context.theme,
                )

            updatePadding()
        }

        if (backgroundTintList == null) {
            backgroundTintList =
                ResourcesCompat.getColorStateList(
                    resources,
                    R.color.taskbar_remote_apps_button_background_tint,
                    context.theme,
                )
        }

        if (foregroundTintList == null) {
            foregroundTintList =
                ResourcesCompat.getColorStateList(
                    resources,
                    R.color.taskbar_remote_apps_button_icon_tint,
                    context.theme,
                )
        }
    }
}
