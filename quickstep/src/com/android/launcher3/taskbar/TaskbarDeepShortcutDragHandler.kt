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
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.popup.DeepShortcutDragHandler
import com.android.launcher3.views.BaseDragLayer

/** Handles dragging deep shortcuts from the taskbar. */
class TaskbarDeepShortcutDragHandler(activity: BaseTaskbarContext) :
    DeepShortcutDragHandler(activity) {

    override fun canStartDrag(): Boolean = !activity.dragController.isDragging

    override fun getIconSize(): Int = activity.deviceProfile.taskbarProfile.iconSize

    override fun startDrag(
        view: View,
        itemInfo: ItemInfoWithIcon,
        previewProvider: DragPreviewProvider,
        options: DragOptions,
    ) {
        val iconSize = getIconSize()
        val pos = intArrayOf(0, 0)
        previewProvider.getScaleAndPosition(view, pos)
        val lp =
            BaseDragLayer.LayoutParams(iconSize, iconSize).apply {
                x = pos[0] - iconSize / 2
                y = pos[1] - iconSize
                customPosition = true
            }
        activity.dragLayer.addView(view, lp)

        (activity.dragController as TaskbarDragController).startDragOnLongClick(
            view,
            previewProvider,
            options,
        )
    }
}
