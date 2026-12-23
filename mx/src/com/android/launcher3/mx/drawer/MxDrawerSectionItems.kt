package com.android.launcher3.mx.drawer

import android.content.Context
import android.text.Spannable
import android.text.SpannableString
import android.text.style.ImageSpan
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import com.android.launcher3.allapps.AlphabeticalAppsList.FastScrollSectionInfo
import com.android.launcher3.allapps.BaseAllAppsAdapter
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.util.Themes
import java.util.EnumMap
import java.util.TreeMap

/** Full-width header item starting an alphabetical or app-category section card in the drawer. */
class MxSectionHeaderItem(
    val sectionKey: String,
    val title: String,
    val appCount: Int,
    @DrawableRes val iconRes: Int,
    val isAlphabetical: Boolean,
    val category: MxAppCategory?,
) : AdapterItem(BaseAllAppsAdapter.VIEW_TYPE_MX_SECTION_HEADER) {

    override fun isSameAs(other: AdapterItem?): Boolean {
        if (other !is MxSectionHeaderItem) return false
        return sectionKey == other.sectionKey && isAlphabetical == other.isAlphabetical
    }

    override fun isContentSame(other: AdapterItem?): Boolean {
        if (other !is MxSectionHeaderItem) return false
        return sectionKey == other.sectionKey &&
            title == other.title &&
            appCount == other.appCount &&
            iconRes == other.iconRes &&
            isAlphabetical == other.isAlphabetical &&
            category == other.category
    }
}

/** Full-width horizontal category chip strip shown at the top of category-grouped app lists. */
class MxCategoryBarItem(
    val categories: List<MxAppCategory>,
    val selectedCategory: MxAppCategory?,
    val onCategorySelected: (MxAppCategory?) -> Unit,
) : AdapterItem(BaseAllAppsAdapter.VIEW_TYPE_MX_CATEGORY_BAR) {

    override fun isSameAs(other: AdapterItem?): Boolean = other is MxCategoryBarItem

    override fun isContentSame(other: AdapterItem?): Boolean {
        if (other !is MxCategoryBarItem) return false
        return categories == other.categories && selectedCategory == other.selectedCategory
    }
}

/** Position entry used by [MxAlphabetIndexBar] to jump to section headers. */
data class MxIndexEntry(
    val label: String,
    val position: Int,
)

/** Result of building grouped adapter items for a drawer list. */
data class MxBuildResult(
    val nextPosition: Int,
    val effectiveSelectedCategory: MxAppCategory?,
    val availableCategories: List<MxAppCategory> = emptyList(),
)

/** Builds grouped [AdapterItem] lists for alphabetical and app-category drawer modes. */
object MxDrawerSectionBuilder {

    @JvmStatic
    fun addGroupedApps(
        context: Context,
        mode: MxDrawerCategoryMode,
        appList: List<AppInfo>,
        startPosition: Int,
        selectedCategory: MxAppCategory?,
        onCategorySelected: (MxAppCategory?) -> Unit,
        adapterItems: MutableList<AdapterItem>,
        fastScrollerSections: MutableList<FastScrollSectionInfo>,
        indexEntriesOut: MutableList<MxIndexEntry>,
    ): MxBuildResult {
        indexEntriesOut.clear()
        return when (mode) {
            MxDrawerCategoryMode.ALPHABETICAL -> buildAlphabetical(
                appList = appList,
                startPosition = startPosition,
                adapterItems = adapterItems,
                fastScrollerSections = fastScrollerSections,
                indexEntriesOut = indexEntriesOut,
            )
            MxDrawerCategoryMode.APP_CATEGORY -> buildByCategory(
                context = context,
                appList = appList,
                startPosition = startPosition,
                selectedCategory = selectedCategory,
                onCategorySelected = onCategorySelected,
                adapterItems = adapterItems,
                fastScrollerSections = fastScrollerSections,
            )
            MxDrawerCategoryMode.NONE -> MxBuildResult(startPosition, null)
        }
    }

    private fun buildAlphabetical(
        appList: List<AppInfo>,
        startPosition: Int,
        adapterItems: MutableList<AdapterItem>,
        fastScrollerSections: MutableList<FastScrollSectionInfo>,
        indexEntriesOut: MutableList<MxIndexEntry>,
    ): MxBuildResult {
        val grouped = TreeMap<String, MutableList<AppInfo>>(MxLetterSectionResolver::compareSections)
        for (info in appList) {
            val section = MxLetterSectionResolver.resolveSection(info)
            grouped.getOrPut(section) { ArrayList() }.add(info)
        }

        var position = startPosition
        for ((letter, apps) in grouped) {
            val headerPos = position
            adapterItems.add(
                MxSectionHeaderItem(
                    sectionKey = "alpha:$letter",
                    title = letter,
                    appCount = apps.size,
                    iconRes = 0,
                    isAlphabetical = true,
                    category = null,
                )
            )
            fastScrollerSections.add(FastScrollSectionInfo(letter, headerPos))
            indexEntriesOut.add(MxIndexEntry(letter, headerPos))
            position++

            for (info in apps) {
                adapterItems.add(AdapterItem.asApp(info))
                position++
            }
        }
        return MxBuildResult(position, null)
    }

    private fun buildByCategory(
        context: Context,
        appList: List<AppInfo>,
        startPosition: Int,
        selectedCategory: MxAppCategory?,
        onCategorySelected: (MxAppCategory?) -> Unit,
        adapterItems: MutableList<AdapterItem>,
        fastScrollerSections: MutableList<FastScrollSectionInfo>,
    ): MxBuildResult {
        val grouped = EnumMap<MxAppCategory, MutableList<AppInfo>>(MxAppCategory::class.java)
        for (info in appList) {
            val category = MxAppCategoryClassifier.classify(info)
            grouped.getOrPut(category) { ArrayList() }.add(info)
        }
        val availableCategories = grouped.keys.toList()
        val effectiveSelected =
            if (selectedCategory != null && grouped.containsKey(selectedCategory)) {
                selectedCategory
            } else {
                null
            }

        var position = startPosition
        val displayCategories =
            if (effectiveSelected != null) listOf(effectiveSelected) else availableCategories
        for (category in displayCategories) {
            val apps = grouped[category] ?: continue
            val headerPos = position
            val title = context.getString(category.labelRes)
            adapterItems.add(
                MxSectionHeaderItem(
                    sectionKey = "cat:${category.name}",
                    title = title,
                    appCount = apps.size,
                    iconRes = category.iconRes,
                    isAlphabetical = false,
                    category = category,
                )
            )
            fastScrollerSections.add(
                FastScrollSectionInfo(
                    createCategoryScrollerBadge(context, category.iconRes, title),
                    headerPos,
                )
            )
            position++

            for (info in apps) {
                adapterItems.add(AdapterItem.asApp(info))
                position++
            }
        }
        return MxBuildResult(
            nextPosition = position,
            effectiveSelectedCategory = effectiveSelected,
            availableCategories = availableCategories,
        )
    }

    private fun createCategoryScrollerBadge(
        context: Context,
        @DrawableRes iconRes: Int,
        fallbackLabel: String,
    ): CharSequence {
        val drawable = ContextCompat.getDrawable(context, iconRes)?.mutate()
            ?: return fallbackLabel.take(1)
        val tintColor = Themes.getAttrColor(context, android.R.attr.textColorPrimaryInverse)
        drawable.setTint(tintColor)
        val sizePx = (28f * context.resources.displayMetrics.density).toInt().coerceAtLeast(1)
        drawable.setBounds(0, 0, sizePx, sizePx)
        return SpannableString(" ").apply {
            setSpan(ImageSpan(drawable, ImageSpan.ALIGN_CENTER), 0, 1, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }
}
