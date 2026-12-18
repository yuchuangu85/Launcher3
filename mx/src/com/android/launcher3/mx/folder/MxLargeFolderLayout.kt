package com.android.launcher3.mx.folder

import android.graphics.Rect
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.ENTER_INDEX
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.EXIT_INDEX
import com.android.launcher3.folder.PreviewItemDrawingParams
import com.android.launcher3.graphics.ShapeDelegate

/**
 * Geometry of a large folder: a square panel spanning [span] x [span] cells that shows a
 * [columns] x [columns] grid of tappable icons. When the folder holds more apps than that, the
 * last slot shows a 2x2 group of the next apps and opens the folder.
 *
 * Preview coordinates are relative to the panel's top-left corner, matching how
 * PreviewItemManager offsets preview items by the background origin.
 */
class MxLargeFolderLayout(val span: Int) {

    val columns = span + 1
    val slots = columns * columns
    /** Apps shown in the preview: every slot but the last, plus the overflow group. */
    val capacity = slots - 1 + MINI_COUNT

    /** Panel bounds in FolderIcon coordinates; set on measure. */
    var panelLeft = 0
        private set
    var panelTop = 0
        private set
    var panelSize = 0
        private set
    var shape: ShapeDelegate = ShapeDelegate.RoundedSquare(DEFAULT_RADIUS_RATIO)
        private set

    internal var downX = -1f
    internal var downY = -1f

    private val padding get() = panelSize * PANEL_PADDING
    private val slotSize get() = (panelSize - 2 * padding) / columns

    internal fun setPanel(left: Int, top: Int, size: Int, cornerPx: Float) {
        panelLeft = left
        panelTop = top
        panelSize = size
        val radius = size / 2f
        shape = ShapeDelegate.RoundedSquare(
            if (radius > 0) (cornerPx / radius).coerceIn(0.05f, 1f) else DEFAULT_RADIUS_RATIO
        )
    }

    fun getPanelBounds(out: Rect) {
        out.set(panelLeft, panelTop, panelLeft + panelSize, panelTop + panelSize)
    }

    fun isOverflow(previewCount: Int) = previewCount > slots

    /** Scale of a regular slot icon for a drawable of [intrinsicSize] px. */
    fun itemScale(intrinsicSize: Float): Float =
        if (intrinsicSize > 0) slotSize * ICON_FRACTION / intrinsicSize else 0f

    /** Places preview item [index] out of [count] preview items into [params]. */
    fun place(
        index: Int,
        count: Int,
        intrinsicSize: Float,
        rtl: Boolean,
        params: PreviewItemDrawingParams,
    ) {
        val overflow = isOverflow(count)
        val last = slots - 1
        when {
            index == EXIT_INDEX || index == ENTER_INDEX || index < 0 ->
                placeInSlot(last, itemScale(intrinsicSize), intrinsicSize, rtl, params)
            overflow && index >= last -> {
                val mini = (index - last).coerceAtMost(MINI_COUNT - 1)
                placeMini(mini, intrinsicSize, rtl, params)
            }
            index < slots -> placeInSlot(index, itemScale(intrinsicSize), intrinsicSize, rtl, params)
            else -> placeMini(MINI_COUNT - 1, intrinsicSize, rtl, params)
        }
    }

    /** Returns the slot under the FolderIcon-local point, or -1. */
    fun slotAt(x: Float, y: Float, rtl: Boolean): Int {
        val localX = x - panelLeft - padding
        val localY = y - panelTop - padding
        val size = slotSize
        if (size <= 0 || localX < 0 || localY < 0) return -1
        var column = (localX / size).toInt()
        val row = (localY / size).toInt()
        if (column >= columns || row >= columns) return -1
        if (rtl) column = columns - 1 - column
        return row * columns + column
    }

    private fun placeInSlot(
        slot: Int,
        scale: Float,
        intrinsicSize: Float,
        rtl: Boolean,
        params: PreviewItemDrawingParams,
    ) {
        val size = slotSize
        val column = slot % columns
        val row = slot / columns
        val centerX = padding + (column + 0.5f) * size
        val centerY = padding + (row + 0.5f) * size
        params.update(mirror(centerX, rtl) - intrinsicSize * scale / 2,
            centerY - intrinsicSize * scale / 2, scale)
    }

    private fun placeMini(
        mini: Int,
        intrinsicSize: Float,
        rtl: Boolean,
        params: PreviewItemDrawingParams,
    ) {
        val size = slotSize
        val last = slots - 1
        val slotLeft = padding + (last % columns) * size
        val slotTop = padding + (last / columns) * size
        val cell = size * MINI_GROUP_FRACTION / 2
        val groupLeft = slotLeft + (size - 2 * cell) / 2
        val groupTop = slotTop + (size - 2 * cell) / 2
        val centerX = groupLeft + (mini % 2 + 0.5f) * cell
        val centerY = groupTop + (mini / 2 + 0.5f) * cell
        val scale = if (intrinsicSize > 0) cell * MINI_ICON_FRACTION / intrinsicSize else 0f
        params.update(mirror(centerX, rtl) - intrinsicSize * scale / 2,
            centerY - intrinsicSize * scale / 2, scale)
    }

    private fun mirror(x: Float, rtl: Boolean) = if (rtl) panelSize - x else x

    companion object {
        const val MINI_COUNT = 4
        private const val PANEL_PADDING = 0.05f
        private const val ICON_FRACTION = 0.74f
        private const val MINI_GROUP_FRACTION = 0.78f
        private const val MINI_ICON_FRACTION = 0.84f
        private const val DEFAULT_RADIUS_RATIO = 0.25f
    }
}
