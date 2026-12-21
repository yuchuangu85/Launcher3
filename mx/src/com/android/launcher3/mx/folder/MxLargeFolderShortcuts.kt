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

/** Long-press menu entries for the supported rectangular large-folder sizes. */
object MxLargeFolderShortcuts : PopupDataMapper {

    private val sizeOptions = mapOf(
        MxLargeFolder.SMALL to popup(
            MxLargeFolder.SMALL, R.string.mx_large_folder_size_small,
            R.drawable.ic_widget_width_decrease,
        ),
        MxLargeFolder.Size(3, 2) to popup(
            MxLargeFolder.Size(3, 2), R.string.mx_large_folder_size_3x2,
            R.drawable.ic_widget_width_increase,
        ),
        MxLargeFolder.Size(4, 2) to popup(
            MxLargeFolder.Size(4, 2), R.string.mx_large_folder_size_4x2,
            R.drawable.ic_widget_width_increase,
        ),
    )

    private fun popup(size: MxLargeFolder.Size, labelResId: Int, iconResId: Int) = PopupData(
        iconResId = iconResId,
        labelResId = labelResId,
        category = PopupCategory.SYSTEM_SHORTCUT,
        type = "mx_folder_size",
    ) { activityContext, _, view ->
        AbstractFloatingView.closeAllOpenViews(activityContext)
        val launcher = activityContext as? Launcher ?: return@PopupData
        val icon = view as? FolderIcon ?: return@PopupData
        MxLargeFolder.resize(launcher, icon, size)
    }

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? {
        if (itemInfo !is FolderInfo || itemInfo.container != CONTAINER_DESKTOP) return null
        val current = MxLargeFolder.sizeOf(itemInfo)
        return MxLargeFolder.SIZES.filter { it != current }.mapNotNull(sizeOptions::get)
    }
}
