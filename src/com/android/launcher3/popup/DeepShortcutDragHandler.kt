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
package com.android.launcher3.popup

import android.graphics.PointF
import android.view.View
import com.android.launcher3.BubbleTextView
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.ui.DeepShortcutPressEvent
import com.android.launcher3.util.DefaultsValueProvider
import com.android.launcher3.views.ActivityContext

/** Interface for handling drag operations on deep shortcuts. */
abstract class DeepShortcutDragHandler(val activity: ActivityContext) {

    protected abstract fun canStartDrag(): Boolean

    protected abstract fun getIconSize(): Int

    protected abstract fun startDrag(
        view: View,
        itemInfo: ItemInfoWithIcon,
        previewProvider: DragPreviewProvider,
        options: DragOptions,
    )

    fun onDeepShortcutLongPress(itemInfo: ItemInfoWithIcon, event: DeepShortcutPressEvent) {
        if (DefaultsValueProvider.get(activity.asContext()).isOnDesktop) return
        if (!canStartDrag()) return

        if ((itemInfo.runtimeStatusFlags and (ItemInfoWithIcon.FLAG_NOT_PINNABLE)) != 0) {
            return
        }

        PopupContainer.getOpen(activity) ?: return

        val dragLayerPositionInWindow = IntArray(2)
        activity.dragLayer.getLocationInWindow(dragLayerPositionInWindow)

        val iconSize = getIconSize()

        // Create a dummy BubbleTextView to use the existing drag logic in TaskbarDragController.
        val shortcutView = BubbleTextView(activity.asContext())
        shortcutView.applyFromWorkspaceItem(itemInfo as WorkspaceItemInfo)
        shortcutView.visibility = View.INVISIBLE

        startDrag(
            shortcutView,
            itemInfo,
            FixedPositionDragPreviewProvider(
                shortcutView,
                iconSize,
                intArrayOf(
                    event.iconPosition.x.toInt() - dragLayerPositionInWindow[0],
                    event.iconPosition.y.toInt() - dragLayerPositionInWindow[1],
                ),
            ),
            DragOptions().apply {
                isMouseDrag = event.isMouseDrag
                startDragOffset =
                    PointF(
                        event.touchPosition.x - dragLayerPositionInWindow[0] - iconSize / 2,
                        event.touchPosition.y - dragLayerPositionInWindow[1] - iconSize,
                    )
            },
        )
    }
}
