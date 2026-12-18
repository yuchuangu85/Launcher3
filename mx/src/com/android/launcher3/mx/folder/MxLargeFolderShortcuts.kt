package com.android.launcher3.mx.folder

import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.R
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.popup.PopupCategory
import com.android.launcher3.popup.PopupData
import com.android.launcher3.popup.PopupDataMapper

/** Long-press menu entries that switch a desktop folder between regular and large sizes. */
object MxLargeFolderShortcuts : PopupDataMapper {

    private val sizeOptions = MxLargeFolder.SPANS.associateWith { span ->
        PopupData(
            iconResId = if (span == 1) R.drawable.ic_widget_width_decrease
            else R.drawable.ic_widget_width_increase,
            labelResId = when (span) {
                1 -> R.string.mx_large_folder_size_small
                2 -> R.string.mx_large_folder_size_2x2
                else -> R.string.mx_large_folder_size_3x3
            },
            category = PopupCategory.SYSTEM_SHORTCUT,
            type = "mx_folder_size",
        ) { activityContext, _, view ->
            AbstractFloatingView.closeAllOpenViews(activityContext)
            val launcher = activityContext as? Launcher ?: return@PopupData
            val icon = view as? FolderIcon ?: return@PopupData
            MxLargeFolder.resize(launcher, icon, span)
        }
    }

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {
        if (itemInfo !is FolderInfo || itemInfo.container != CONTAINER_DESKTOP) return null
        val current = MxLargeFolder.spanOf(itemInfo)
        return MxLargeFolder.SPANS.filter { it != current }.mapNotNull { sizeOptions[it] }
    }
}
