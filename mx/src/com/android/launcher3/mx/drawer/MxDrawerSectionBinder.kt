package com.android.launcher3.mx.drawer

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.allapps.BaseAllAppsAdapter
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.allapps.BaseAllAppsAdapter.ViewHolder
import com.android.launcher3.views.ActivityContext
import kotlin.math.min

/** Creates and binds view holders for MX drawer section headers and category filter pills. */
object MxDrawerSectionBinder {

    @JvmStatic
    fun getIconCellHeightPx(activityContext: ActivityContext, isGroupedIcon: Boolean): Int {
        val dp = activityContext.deviceProfile
        val defaultHeight = dp.allAppsProfile.cellHeightPx
        if (!isGroupedIcon) {
            return defaultHeight
        }
        val allApps = dp.allAppsProfile
        val textLines = if (dp.inv.enableTwoLinesInAllApps) {
            maxOf(2, allApps.maxAllAppsTextLineCount)
        } else {
            maxOf(1, allApps.maxAllAppsTextLineCount)
        }
        val textHeight = Utilities.calculateTextHeight(allApps.iconTextSizePx) * textLines
        val contentHeight = allApps.iconSizePx + allApps.iconDrawablePaddingPx + textHeight
        val verticalPadding = activityContext.asContext().resources
            .getDimensionPixelSize(R.dimen.mx_drawer_icon_vertical_padding)
        return min(defaultHeight, contentHeight + verticalPadding)
    }

    @JvmStatic
    fun onCreateViewHolder(
        inflater: LayoutInflater,
        parent: ViewGroup,
        viewType: Int,
    ): ViewHolder = when (viewType) {
        BaseAllAppsAdapter.VIEW_TYPE_MX_SECTION_HEADER ->
            ViewHolder(inflater.inflate(R.layout.mx_drawer_section_header, parent, false))
        BaseAllAppsAdapter.VIEW_TYPE_MX_CATEGORY_BAR ->
            ViewHolder(inflater.inflate(R.layout.mx_drawer_category_bar, parent, false))
        else -> throw IllegalArgumentException("Unsupported MX drawer view type: $viewType")
    }

    @JvmStatic
    fun onBindViewHolder(holder: ViewHolder, item: AdapterItem) {
        when (item) {
            is MxSectionHeaderItem -> bindSectionHeader(holder.itemView, item)
            is MxCategoryBarItem -> (holder.itemView as? MxCategoryChipStripView)?.bind(item)
        }
    }

    private fun bindSectionHeader(root: View, item: MxSectionHeaderItem) {
        val context = root.context
        val badge = root.findViewById<View>(R.id.mx_section_badge)
        val iconView = root.findViewById<ImageView>(R.id.mx_section_icon)
        val letterView = root.findViewById<TextView>(R.id.mx_section_letter)
        val titleView = root.findViewById<TextView>(R.id.mx_section_title)
        val countView = root.findViewById<TextView>(R.id.mx_section_count)

        val badgeBg = (badge.background as? GradientDrawable) ?: GradientDrawable().also {
            it.shape = GradientDrawable.OVAL
            badge.background = it
        }
        badgeBg.setColor(ContextCompat.getColor(context, R.color.materialColorPrimaryContainer))

        if (item.isAlphabetical) {
            iconView.visibility = View.GONE
            letterView.visibility = View.VISIBLE
            letterView.text = item.title
            letterView.setTextColor(
                ContextCompat.getColor(context, R.color.materialColorOnPrimaryContainer)
            )
            titleView.visibility = View.INVISIBLE
            titleView.text = ""
        } else {
            letterView.visibility = View.GONE
            iconView.visibility = View.VISIBLE
            iconView.setImageResource(item.iconRes)
            iconView.imageTintList = ColorStateList.valueOf(
                ContextCompat.getColor(context, R.color.materialColorOnPrimaryContainer)
            )
            titleView.visibility = View.VISIBLE
            titleView.text = item.title
        }

        countView.text = item.appCount.toString()
        root.contentDescription = "${item.title}, ${item.appCount}"
    }
}

/**
 * Floating search-box-styled bottom bar displaying evenly distributed category icons only.
 */
class MxCategoryChipStripView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    private var lastCategories: List<MxAppCategory>? = null
    private var lastSelected: MxAppCategory? = null
    private var onCategorySelected: ((MxAppCategory?) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }

    fun bind(item: MxCategoryBarItem) {
        onCategorySelected = item.onCategorySelected
        if (lastCategories == item.categories && lastSelected == item.selectedCategory) {
            return
        }
        val categoriesChanged = lastCategories != item.categories
        lastCategories = item.categories
        lastSelected = item.selectedCategory

        if (categoriesChanged || childCount != item.categories.size + 1) {
            removeAllViews()
            addView(
                createIconTab(
                    label = context.getString(R.string.mx_drawer_cat_all),
                    iconRes = R.drawable.ic_mx_cat_all,
                    category = null,
                )
            )
            for (category in item.categories) {
                addView(
                    createIconTab(
                        label = context.getString(category.labelRes),
                        iconRes = category.iconRes,
                        category = category,
                    )
                )
            }
        }

        for (i in 0 until childCount) {
            val tab = getChildAt(i)
            val tabCategory = tab.tag as? MxAppCategory
            styleTab(tab, selected = tabCategory == item.selectedCategory)
        }
    }

    private fun createIconTab(
        label: String,
        @DrawableRes iconRes: Int,
        category: MxAppCategory?,
    ): View {
        val density = resources.displayMetrics.density
        val iconSizePx = (20f * density).toInt()
        val tabHeightPx = resources.getDimensionPixelSize(R.dimen.mx_drawer_chip_height)

        val tab = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            tag = category
            contentDescription = label
            tooltipText = label
            layoutParams = LayoutParams(0, tabHeightPx, 1f)
            setOnClickListener {
                val next = if (category != null && category == lastSelected) null else category
                onCategorySelected?.invoke(next)
            }
        }

        val iconView = ImageView(context).apply {
            setImageResource(iconRes)
            scaleType = ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER)
        }
        tab.addView(iconView)
        return tab
    }

    private fun styleTab(tab: View, selected: Boolean) {
        val radius = resources.getDimension(R.dimen.mx_drawer_chip_corner_radius)
        val rippleColor = ColorStateList.valueOf(
            ContextCompat.getColor(context, R.color.materialColorPrimary)
        ).withAlpha(36)

        val bgShape = GradientDrawable().apply {
            cornerRadius = radius
            setColor(
                if (selected) {
                    ContextCompat.getColor(context, R.color.materialColorPrimaryContainer)
                } else {
                    0
                }
            )
        }
        val maskShape = GradientDrawable().apply {
            cornerRadius = radius
            setColor(0xFFFFFFFF.toInt())
        }
        tab.background = RippleDrawable(rippleColor, bgShape, maskShape)
        tab.isSelected = selected

        val fgColor = ContextCompat.getColor(
            context,
            if (selected) R.color.materialColorOnPrimaryContainer
            else R.color.materialColorOnSurfaceVariant,
        )
        if (tab is ViewGroup && tab.childCount > 0) {
            (tab.getChildAt(0) as? ImageView)?.imageTintList = ColorStateList.valueOf(fgColor)
        }
    }
}
