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

import android.os.Trace
import android.view.View
import androidx.annotation.VisibleForTesting
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.R
import com.android.launcher3.dagger.ActivityContextSingleton
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.popup.PopupController.PopupControllerFactory.getItemInfoForDragFromViewTag
import com.android.launcher3.popup.PopupDataRepository.Companion.ICON_POPUP_DATA_MAPPER
import com.android.launcher3.popup.PopupDataRepository.Companion.POPUP_DATA_MAPPER
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.widget.resize.AppWidgetResizeFrameCompose
import javax.inject.Inject
import javax.inject.Named

@ActivityContextSingleton
class PopupControllerImpl
@Inject
constructor(
    private val activityContext: ActivityContext,
    @Named(ICON_POPUP_DATA_MAPPER)
    @get:VisibleForTesting
    val iconMappers: Set<@JvmSuppressWildcards PopupDataMapper>,
    @Named(POPUP_DATA_MAPPER)
    private val extraItemMappers: Set<@JvmSuppressWildcards PopupDataMapper>,
    private val popupDataProvider: PopupDataProvider,
) : PopupController {

    override fun show(view: View): Popup? {
        try {
            Trace.beginSection("showPopupMenu")
            return if (view is BubbleTextView) {
                showForIcon(view)
            } else {
                showForExtraItem(view)
            }
        } finally {
            Trace.endSection()
        }
    }

    private fun showForIcon(icon: BubbleTextView): Popup? {
        if (PopupContainer.getOpen(activityContext) != null) {
            // There is already an items container open, so don't open this one.
            icon.clearFocus()
            return null
        }

        val itemInfo: ItemInfo =
            activityContext.getItemInfoForDragFromViewTag(icon.tag) ?: return null

        val deepShortcutCount = popupDataProvider.getShortcutCountForItem(itemInfo)
        val systemShortcuts =
            if (icon.showingMinimalPopup) emptyList()
            else iconMappers.getAllSupportedPopupActions(itemInfo)

        if (deepShortcutCount == 0 && systemShortcuts.isEmpty()) return null

        val resizeFrame =
            AbstractFloatingView.getOpenView<AppWidgetResizeFrameCompose>(
                activityContext,
                AbstractFloatingView.TYPE_WIDGET_RESIZE_FRAME,
            )
        val isResizeFrameActive = resizeFrame?.getViewForAccessibility() == icon

        // If the widget resize frame for this icon is open, do not steal focus from it when showing
        // the options menu.
        val container: PopupContainerWithArrow<ActivityContext> =
            PopupContainerWithArrow.create(
                context = activityContext.asContext(),
                originalView = icon,
                itemInfo = itemInfo,
                updateIconUi = activityContext is Launcher, // Fix needed
                requestFocusOnOpened = !isResizeFrameActive,
            )
        container.configureAndShow(itemInfo, systemShortcuts, deepShortcutCount)
        return container
    }

    private fun showForExtraItem(view: View): Popup? {
        val itemInfo = view.tag as? ItemInfo ?: return null
        val systemShortcuts = extraItemMappers.getAllSupportedPopupActions(itemInfo)
        if (systemShortcuts.isEmpty()) return null

        val container: PopupContainer<ActivityContext> =
            PopupContainer.create(
                context = view.context,
                originalView = view,
                itemInfo = itemInfo,
                updateIconUi = activityContext is Launcher, // Fix needed
            )
        container.configureAndShow(itemInfo, systemShortcuts)
        return container
    }

    private fun PopupContainer<ActivityContext>.configureAndShow(
        itemInfo: ItemInfo,
        systemShortcuts: List<PopupData>,
        deepShortcutCount: Int = 0,
    ) {
        activityContext.dragController.addDragSessionListener(this)
        activityContext.configurePopupContainer(this, itemInfo)
        showPopupData(systemShortcuts, deepShortcutCount)
        requestFocus()
        logEvent(activityContext.statsLogManager, itemInfo.itemType, PopupEvent.OPEN)
    }

    private fun Set<PopupDataMapper>.getAllSupportedPopupActions(
        itemInfo: ItemInfo
    ): List<PopupData> {
        val order = activityContext.asContext().resources.getStringArray(R.array.sorted_popup_types)
        return mapNotNull { it.getPopupDataByItemInfo(itemInfo) }
            .flatten()
            .sortedBy { if (it.type.isEmpty()) null else order.indexOf(it.type) }
    }
}
