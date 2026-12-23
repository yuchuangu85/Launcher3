package com.android.launcher3.mx.drawer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.R
import com.android.launcher3.allapps.AlphabeticalAppsList
import com.android.launcher3.allapps.BaseAllAppsAdapter
import com.android.launcher3.util.Themes
import kotlin.math.max
import kotlin.math.min

/**
 * Draws Material 3 rounded surface containers behind each MX drawer section (header + icon rows),
 * kept strictly separate from Private Space's [com.android.launcher3.allapps.PrivateAppsSectionDecorator].
 */
class MxDrawerSectionDecorator(
    context: Context,
    private val appsList: AlphabeticalAppsList,
) : RecyclerView.ItemDecoration() {

    private val cornerRadius =
        context.resources.getDimension(R.dimen.mx_drawer_section_card_radius)
    private val cardTopGapPx =
        context.resources.getDimension(R.dimen.mx_drawer_section_card_top_gap)
    private val cardBottomExtraPx =
        context.resources.getDimension(R.dimen.mx_drawer_section_card_bottom_extra)

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val cardRect = RectF()
    private val visibleSections = LinkedHashMap<Int, SectionBounds>()

    private class SectionBounds(
        var hasHeaderVisible: Boolean = false,
        var minTop: Float = Float.POSITIVE_INFINITY,
        var maxBottom: Float = Float.NEGATIVE_INFINITY,
        var lastVisiblePos: Int = -1,
    )

    override fun onDraw(c: Canvas, parent: RecyclerView, state: RecyclerView.State) {
        if (appsList.mxGroupingMode == MxDrawerCategoryMode.NONE || appsList.hasSearchResults()) {
            return
        }
        val items = appsList.adapterItems
        if (items.isEmpty() || parent.childCount == 0) {
            return
        }

        visibleSections.clear()
        for (i in 0 until parent.childCount) {
            val child = parent.getChildAt(i) ?: continue
            val pos = parent.getChildAdapterPosition(child)
            if (pos < 0 || pos >= items.size) continue

            val headerIndex = findOwningSectionHeader(items, pos)
            if (headerIndex < 0) continue

            val bounds = visibleSections.getOrPut(headerIndex) { SectionBounds() }
            val top = if (pos == headerIndex) {
                bounds.hasHeaderVisible = true
                child.y + cardTopGapPx
            } else {
                child.y
            }
            val bottom = child.y + child.height * child.scaleY
            bounds.minTop = min(bounds.minTop, top)
            bounds.maxBottom = max(bounds.maxBottom, bottom)
            bounds.lastVisiblePos = max(bounds.lastVisiblePos, pos)
        }

        if (visibleSections.isEmpty()) return

        paint.color = Themes.getAttrColor(parent.context, R.attr.groupHighlight)
        val left = parent.paddingLeft.toFloat()
        val right = (parent.width - parent.paddingRight).toFloat()
        if (right <= left) return

        for (bounds in visibleSections.values) {
            val continuesAbove = !bounds.hasHeaderVisible
            val nextPos = bounds.lastVisiblePos + 1
            val continuesBelow = nextPos < items.size && isMxSectionIcon(items[nextPos])

            val top = if (continuesAbove) -cornerRadius else bounds.minTop
            val bottom = if (continuesBelow) {
                parent.height + cornerRadius
            } else {
                bounds.maxBottom + cardBottomExtraPx
            }
            if (bottom <= top) continue

            cardRect.set(left, top, right, bottom)
            c.drawRoundRect(cardRect, cornerRadius, cornerRadius, paint)
        }
    }

    private fun findOwningSectionHeader(
        items: List<BaseAllAppsAdapter.AdapterItem>,
        pos: Int,
    ): Int {
        val current = items[pos]
        if (current.viewType == BaseAllAppsAdapter.VIEW_TYPE_MX_SECTION_HEADER) {
            return pos
        }
        if (!isMxSectionIcon(current)) {
            return -1
        }
        for (i in pos - 1 downTo 0) {
            val prev = items[i]
            if (prev.viewType == BaseAllAppsAdapter.VIEW_TYPE_MX_SECTION_HEADER) {
                return i
            }
            if (!isMxSectionIcon(prev)) {
                return -1
            }
        }
        return -1
    }

    private fun isMxSectionIcon(item: BaseAllAppsAdapter.AdapterItem): Boolean =
        BaseAllAppsAdapter.isIconViewType(item.viewType) && item.decorationInfo == null
}
