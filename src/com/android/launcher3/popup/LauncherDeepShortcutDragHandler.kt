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

import android.view.View
import com.android.launcher3.AbstractFloatingView.TYPE_FOLDER
import com.android.launcher3.AbstractFloatingView.closeOpenContainer
import com.android.launcher3.Launcher
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DraggableView
import com.android.launcher3.graphics.DragPreviewProvider
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.touch.ItemLongClickListener

/** Handles dragging deep shortcuts from the launcher. */
class LauncherDeepShortcutDragHandler(
    private val launcher: Launcher,
    private val container: PopupContainer<*>,
) : DeepShortcutDragHandler(launcher) {

    override fun canStartDrag(): Boolean = ItemLongClickListener.canStartDrag(launcher)

    override fun getIconSize(): Int = activity.deviceProfile.workspaceProfile.iconSizePx

    override fun startDrag(
        view: View,
        itemInfo: ItemInfoWithIcon,
        previewProvider: DragPreviewProvider,
        options: DragOptions,
    ) {
        launcher.workspace.beginDragShared(
            view,
            DraggableView.ofType(DraggableView.DRAGGABLE_ICON),
            container,
            itemInfo,
            previewProvider,
            options,
        )

        // TODO: support dragging from within folder without having to close it
        closeOpenContainer(activity, TYPE_FOLDER)
    }
}
