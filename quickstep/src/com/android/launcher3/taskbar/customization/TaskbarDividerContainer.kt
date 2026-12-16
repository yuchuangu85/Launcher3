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

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color.TRANSPARENT
import android.graphics.Insets
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.util.Size
import com.android.launcher3.Flags.enableFocusRings
import com.android.launcher3.R
import com.android.launcher3.Utilities.dpToPx
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarViewCallbacks
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.IconButtonView
import com.android.wm.shell.Flags

/** Taskbar divider view container for customizable taskbar. */
class TaskbarDividerContainer
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    IconButtonView(context, attrs, defStyleAttr), TaskbarContainer {
    private val activityContext: TaskbarActivityContext = ActivityContext.lookupContext(context)

    override val isGroupIconContainer: Boolean = false

    override var itemCount = 1

    override var shownItemCount = 1

    override val minimumIconsToShowWithOverflow: Int = 1
    override val spaceNeeded: Int
        get() {
            return taskbarIconViewSize.width
        }

    override val taskbarIconViewSize: Size by lazy {
        val size =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconTouchSize, activityContext)
        Size(size, size)
    }

    override val taskbarIconViewPadding: Insets by lazy {
        val padding =
            dpToPx(activityContext.taskbarSpecsEvaluator.taskbarIconPadding, activityContext)
        Insets.of(padding, padding, padding, padding)
    }

    init {
        contentDescription = context.getString(R.string.taskbar_divider_a11y_title)
        setUpIcon()
    }

    fun setUpIcon() {
        backgroundTintList = ColorStateList.valueOf(TRANSPARENT)
        val drawable = getTaskbarDividerIcon()
        setPadding(
            taskbarIconViewPadding.left,
            taskbarIconViewPadding.top,
            taskbarIconViewPadding.right,
            taskbarIconViewPadding.bottom,
        )
        setIconDrawable(drawable)
        width = taskbarIconViewSize.width
        height = taskbarIconViewSize.height
    }

    @SuppressLint("UseCompatLoadingForDrawables")
    fun getTaskbarDividerIcon(): Drawable =
        resources.getDrawable(
            if (activityContext.isDesktopFormFactor) {
                R.drawable.taskbar_divider_button_desktop
            } else if (Flags.enableGsf()) {
                R.drawable.taskbar_divider_button_expressive_theme
            } else {
                R.drawable.taskbar_divider_button
            },
            context.theme,
        )

    @SuppressLint("ClickableViewAccessibility")
    fun setUpCallbacks(callbacks: TaskbarViewCallbacks?) {
        setOnClickListener(callbacks?.taskbarDividerOnClickListener)
        setOnLongClickListener(callbacks?.taskbarDividerLongClickListener)
        setOnTouchListener(callbacks?.taskbarDividerRightClickListener)
        if (enableFocusRings()) {
            setOnFocusChangeListener(activityContext.dragLayer.focusIndicatorHelper)
        }
    }
}
