package com.android.launcher3.mx.folder

import android.graphics.Rect
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.ENTER_INDEX
import com.android.launcher3.folder.ClippedFolderIconLayoutRule.EXIT_INDEX
import com.android.launcher3.folder.PreviewItemDrawingParams
import com.android.launcher3.graphics.ShapeDelegate
import kotlin.math.min

/** Geometry for a rectangular large-folder preview spanning [widthCells] x [heightCells]. */
class MxLargeFolderLayout(val widthCells: Int, val heightCells: Int) {

    val columns = widthCells + 1
    val rows = heightCells + 1
    val slots = columns * rows
    /** Apps shown in the preview: every slot but the last, plus the overflow group. */
    val capacity = slots - 1 + MINI_COUNT

    var panelLeft = 0
        private set
    var panelTop = 0
        private set
    var panelWidth = 0
        private set
    var panelHeight = 0
        private set
    var shape: ShapeDelegate = ShapeDelegate.RoundedSquare(DEFAULT_RADIUS_RATIO)
        private set

    internal var downX = -1f
    internal var downY = -1f

    private val padding get() = min(panelWidth, panelHeight) * PANEL_PADDING
    private val slotWidth get() = (panelWidth - 2 * padding) / columns
    private val slotHeight get() = (panelHeight - 2 * padding) / rows
    private val slotSize get() = min(slotWidth, slotHeight)

    internal fun setPanel(left: Int, top: Int, width: Int, height: Int, cornerPx: Float) {
        panelLeft = left
        panelTop = top
        panelWidth = width
        panelHeight = height
        val radius = width / 2f
        shape = ShapeDelegate.RoundedRectangle(
            heightRatio = if (width > 0) height / width.toFloat() else 1f,
            radiusRatio = if (radius > 0) (cornerPx / radius).coerceIn(0.05f, 1f)
            else DEFAULT_RADIUS_RATIO,
        )
    }

    fun getPanelBounds(out: Rect) {
        out.set(panelLeft, panelTop, panelLeft + panelWidth, panelTop + panelHeight)
    }

    fun isOverflow(previewCount: Int) = previewCount > slots

    fun itemScale(intrinsicSize: Float): Float =
        if (intrinsicSize > 0) slotSize * ICON_FRACTION / intrinsicSize else 0f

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

    fun slotAt(x: Float, y: Float, rtl: Boolean): Int {
        val localX = x - panelLeft - padding
        val localY = y - panelTop - padding
        if (slotWidth <= 0 || slotHeight <= 0 || localX < 0 || localY < 0) return -1
        var column = (localX / slotWidth).toInt()
        val row = (localY / slotHeight).toInt()
        if (column >= columns || row >= rows) return -1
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
        val column = slot % columns
        val row = slot / columns
        val centerX = padding + (column + 0.5f) * slotWidth
        val centerY = padding + (row + 0.5f) * slotHeight
        params.update(
            mirror(centerX, rtl) - intrinsicSize * scale / 2,
            centerY - intrinsicSize * scale / 2,
            scale,
        )
    }

    private fun placeMini(
        mini: Int,
        intrinsicSize: Float,
        rtl: Boolean,
        params: PreviewItemDrawingParams,
    ) {
        val last = slots - 1
        val slotLeft = padding + (last % columns) * slotWidth
        val slotTop = padding + (last / columns) * slotHeight
        val cell = slotSize * MINI_GROUP_FRACTION / 2
        val groupLeft = slotLeft + (slotWidth - 2 * cell) / 2
        val groupTop = slotTop + (slotHeight - 2 * cell) / 2
        val centerX = groupLeft + (mini % 2 + 0.5f) * cell
        val centerY = groupTop + (mini / 2 + 0.5f) * cell
        val scale = if (intrinsicSize > 0) cell * MINI_ICON_FRACTION / intrinsicSize else 0f
        params.update(
            mirror(centerX, rtl) - intrinsicSize * scale / 2,
            centerY - intrinsicSize * scale / 2,
            scale,
        )
    }

    private fun mirror(x: Float, rtl: Boolean) = if (rtl) panelWidth - x else x

    companion object {
        const val MINI_COUNT = 4
        private const val PANEL_PADDING = 0.05f
        private const val ICON_FRACTION = 0.74f
        private const val MINI_GROUP_FRACTION = 0.78f
        private const val MINI_ICON_FRACTION = 0.84f
        private const val DEFAULT_RADIUS_RATIO = 0.25f
    }
}
