package com.android.launcher3.mx.folder

import android.graphics.Rect
import android.view.MotionEvent
import android.view.View
import android.view.View.MeasureSpec
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.Toast
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.celllayout.CellLayoutLayoutParams
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.touch.ItemClickHandler
import com.android.launcher3.views.ActivityContext
import java.util.WeakHashMap
import kotlin.math.ceil

/**
 * Large folders: desktop folders resized to 3x2 or 4x2 cells whose preview icons launch their
 * apps directly. The size is stored in the folder's own spanX/spanY, so no extra data is kept.
 *
 * Upstream code reaches this class through small hooks only; everything else stays in MX.
 */
object MxLargeFolder {

    data class Size(val width: Int, val height: Int)

    val SMALL = Size(1, 1)
    val SIZES = listOf(SMALL, Size(3, 2), Size(4, 2))

    private val layouts = WeakHashMap<View, MxLargeFolderLayout>()

    /** Size to keep when loading a desktop folder from the database. */
    @JvmStatic
    fun loadedSize(item: ItemInfo, spanX: Int, spanY: Int): Size =
        if (item is FolderInfo && item.container == CONTAINER_DESKTOP) {
            SIZES.firstOrNull { it.width == spanX && it.height == spanY } ?: SMALL
        } else SMALL

    @JvmStatic
    fun sizeOf(item: ItemInfo): Size = loadedSize(item, item.spanX, item.spanY)

    /** Attaches or detaches the large layout to match the folder's span. */
    @JvmStatic
    fun bind(icon: FolderIcon) {
        val info = icon.tag as? FolderInfo ?: return
        val size = sizeOf(info)
        val current = layouts[icon]
        if (size == SMALL) {
            if (current != null) {
                layouts.remove(icon)
                icon.layoutRule.setMxLargeLayout(null)
                restoreLabel(icon)
            }
            return
        }
        if (current?.widthCells == size.width && current.heightCells == size.height) return
        val layout = MxLargeFolderLayout(size.width, size.height)
        layouts[icon] = layout
        icon.layoutRule.setMxLargeLayout(layout)
    }

    /** Layout of a large folder icon, or null for a regular folder. */
    @JvmStatic
    fun layoutOf(view: View?): MxLargeFolderLayout? = if (view == null) null else layouts[view]

    /**
     * Lays out the panel and the folder name of a large folder.
     *
     * @return false for regular folders, which keep the upstream measure logic.
     */
    @JvmStatic
    fun onMeasure(icon: FolderIcon, widthMeasureSpec: Int, heightMeasureSpec: Int): Boolean {
        val layout = layouts[icon] ?: return false
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val height = MeasureSpec.getSize(heightMeasureSpec)
        val profile = workspaceProfile(icon)
        val iconSize = profile.iconSizePx
        val drawablePadding = profile.iconDrawablePaddingPx
        val label = icon.folderName
        val fm = label.paint.fontMetrics
        val textHeight = ceil(fm.bottom - fm.top).toInt()

        val cellLayout = icon.parent?.parent as? CellLayout
        val cellWidth = cellLayout?.cellWidth?.takeIf { it > 0 } ?: (width / layout.widthCells)
        val cellHeight = cellLayout?.cellHeight?.takeIf { it > 0 } ?: (height / layout.heightCells)

        // Align the panel with the icons of the outer cells it covers.
        val iconTop = if (profile.iconCenterVertically) {
            (cellHeight - (iconSize + drawablePadding + textHeight)) / 2
        } else {
            icon.paddingTop
        }.coerceAtLeast(0)
        val horizontalInset = ((cellWidth - iconSize) / 2).coerceAtLeast(0)
        val availableWidth = width - 2 * horizontalInset
        val availableHeight = height - cellHeight + iconSize
        val panelWidth = availableWidth.coerceAtLeast(iconSize)
        val panelHeight = availableHeight.coerceAtLeast(iconSize)
        val left = (width - panelWidth) / 2
        layout.setPanel(left, iconTop, panelWidth, panelHeight, iconSize * CORNER_FRACTION)

        val lp = label.layoutParams as FrameLayout.LayoutParams
        val topMargin = iconTop + panelHeight + drawablePadding - icon.paddingTop
        if (lp.height != WRAP_CONTENT || lp.topMargin != topMargin) {
            lp.height = WRAP_CONTENT
            lp.topMargin = topMargin
            label.layoutParams = lp
        }
        return true
    }

    /** Puts the notification dot on the panel corner of a large folder. */
    @JvmStatic
    fun getDotBounds(icon: FolderIcon, out: Rect): Boolean {
        val layout = layouts[icon] ?: return false
        layout.getPanelBounds(out)
        return true
    }

    /** Records where a touch started so a click can be mapped to a preview slot. */
    @JvmStatic
    fun onTouch(icon: FolderIcon, event: MotionEvent) {
        val layout = layouts[icon] ?: return
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            layout.downX = event.x
            layout.downY = event.y
        }
    }

    /**
     * Launches the app under the tap of a large folder.
     *
     * @return false when the folder should open instead (title, empty area, overflow group).
     */
    @JvmStatic
    fun onClick(view: View, launcher: Launcher): Boolean {
        val icon = view as? FolderIcon ?: return false
        val layout = layouts[icon] ?: return false
        val slot = layout.slotAt(layout.downX, layout.downY, Utilities.isRtl(icon.resources))
        if (slot < 0) return false
        val items = icon.getPreviewItemsOnPage(0)
        if (layout.isOverflow(items.size) && slot >= layout.slots - 1) return false
        val item = items.getOrNull(slot) as? WorkspaceItemInfo ?: return false
        ItemClickHandler.onClickAppShortcut(icon, item, launcher)
        return true
    }

    /** Resizes a desktop folder to [size], if the space around it is free. */
    @JvmStatic
    fun resize(launcher: Launcher, icon: FolderIcon, size: Size) {
        val info = icon.tag as? FolderInfo ?: return
        if (info.container != CONTAINER_DESKTOP || size !in SIZES || sizeOf(info) == size) return
        val lp = icon.layoutParams as? CellLayoutLayoutParams ?: return
        val cellLayout = icon.parent?.parent as? CellLayout ?: return

        cellLayout.markCellsAsUnoccupiedForView(icon)
        val origin = findOrigin(cellLayout, lp.cellX, lp.cellY, size.width, size.height)
        if (origin == null) {
            cellLayout.markCellsAsOccupiedForView(icon)
            Toast.makeText(launcher, R.string.mx_large_folder_no_space, Toast.LENGTH_SHORT).show()
            return
        }
        icon.animateResize {
            lp.cellX = origin[0]
            lp.cellY = origin[1]
            lp.tmpCellX = origin[0]
            lp.tmpCellY = origin[1]
            lp.cellHSpan = size.width
            lp.cellVSpan = size.height
            cellLayout.markCellsAsOccupiedForView(icon)

            launcher.modelWriter.modifyItemInDatabase(
                info, CONTAINER_DESKTOP, launcher.workspace.getCellLayoutId(cellLayout),
                origin[0], origin[1], size.width, size.height,
            )
            bind(icon)
            icon.onItemsChanged(false)
        }
    }

    /** Finds a free rectangle that still covers the folder's current cell. */
    private fun findOrigin(
        cellLayout: CellLayout, cellX: Int, cellY: Int, width: Int, height: Int,
    ): IntArray? {
        for (dy in 0 until height) {
            for (dx in 0 until width) {
                val x = cellX - dx
                val y = cellY - dy
                if (x < 0 || y < 0 || x + width > cellLayout.countX ||
                    y + height > cellLayout.countY) continue
                if (cellLayout.isRegionVacant(x, y, width, height)) return intArrayOf(x, y)
            }
        }
        return null
    }

    private fun restoreLabel(icon: FolderIcon) {
        val profile = workspaceProfile(icon)
        val label = icon.folderName
        val lp = label.layoutParams as FrameLayout.LayoutParams
        lp.height = MATCH_PARENT
        lp.topMargin = profile.iconSizePx + profile.iconDrawablePaddingPx
        label.layoutParams = lp
    }

    private fun workspaceProfile(view: View) = activityOf(view).deviceProfile.workspaceProfile

    private fun activityOf(view: View): ActivityContext = ActivityContext.lookupContext(view.context)

    private const val CORNER_FRACTION = 0.3f
}
