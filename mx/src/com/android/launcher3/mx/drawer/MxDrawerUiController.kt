package com.android.launcher3.mx.drawer

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.RelativeLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.allapps.AllAppsRecyclerView
import com.android.launcher3.allapps.AlphabeticalAppsList
import com.android.launcher3.views.BaseDragLayer
import java.util.WeakHashMap

/**
 * Coordinates MX app drawer grouping chrome (section card decorators, right-edge A–Z index rail,
 * floating letter bubble, and live preference updates) for [ActivityAllAppsContainerView].
 */
class MxDrawerUiController(
    private val container: ActivityAllAppsContainerView<*>,
    private val mainAppsList: AlphabeticalAppsList,
    private val workAppsList: AlphabeticalAppsList,
    private val fastScroller: View?,
    private val onModeChanged: () -> Unit,
) {

    private val context: Context = container.context
    private val prefs = LauncherPrefs.get(context)
    private val decoratedViews = WeakHashMap<AllAppsRecyclerView, MxDrawerSectionDecorator>()
    private val cardBottomExtraPx =
        context.resources.getDimensionPixelSize(R.dimen.mx_drawer_section_card_bottom_extra)
    private val categoryBarHeightPx =
        context.resources.getDimensionPixelSize(R.dimen.mx_drawer_category_bar_height)
    private val categoryBarBottomGapPx =
        context.resources.getDimensionPixelSize(R.dimen.mx_drawer_category_bar_bottom_gap)
    private val categoryBarExtraScrollPadPx =
        context.resources.getDimensionPixelSize(R.dimen.mx_drawer_category_bar_extra_scroll_pad)

    private val indexBar: MxAlphabetIndexBar
    private val indexBubble: TextView
    private val bottomCategoryBar: MxCategoryChipStripView
    private var categoryBarBottomInsetPx: Int = 0
    private var categoryBarBottomMarginPx: Int = 0
    private var fastScrollerBaseBottomMarginPx: Int = 0
    private val appliedCategoryBottomPadding = WeakHashMap<AllAppsRecyclerView, Int>()
    private var currentMode: MxDrawerCategoryMode = MxDrawerCategoryMode.get(context)
    private var activeRecyclerView: AllAppsRecyclerView? = null
    private var activeAppsList: AlphabeticalAppsList? = null
    private var bubbleVisible = false
    private var isPrefListenerRegistered = false
    private var suppressScrollSyncUntilUserScroll = false
    private var topLayoutListenerTarget: View? = null

    private val topLayoutListener =
        View.OnLayoutChangeListener { view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (left != oldLeft || right != oldRight || bottom != oldBottom || top != oldTop) {
                syncCategoryBarWidthWithSearchBar(view)
            }
            if ((top != oldTop || bottom != oldBottom) && currentMode != MxDrawerCategoryMode.NONE) {
                val rv = activeRecyclerView ?: return@OnLayoutChangeListener
                val minTop = getMinTopPaddingPx(rv, container.isPrivateSpaceOnlyMode)
                if (minTop > rv.paddingTop) {
                    container.post {
                        val currentRv = activeRecyclerView ?: return@post
                        val updatedMinTop =
                            getMinTopPaddingPx(currentRv, container.isPrivateSpaceOnlyMode)
                        if (updatedMinTop > currentRv.paddingTop) {
                            currentRv.setPadding(
                                currentRv.paddingLeft,
                                updatedMinTop,
                                currentRv.paddingRight,
                                currentRv.paddingBottom,
                            )
                        }
                    }
                }
            }
        }

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == MxDrawerCategoryMode.PREF.sharedPrefKey) {
            applyMode(MxDrawerCategoryMode.get(context), notifyContainer = true)
        }
    }

    private val scrollSyncListener = object : RecyclerView.OnScrollListener() {
        override fun onScrollStateChanged(recyclerView: RecyclerView, newState: Int) {
            if (newState == RecyclerView.SCROLL_STATE_DRAGGING) {
                suppressScrollSyncUntilUserScroll = false
            }
        }

        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (!indexBar.isScrubbing() && !suppressScrollSyncUntilUserScroll) {
                syncActiveIndexFromScroll()
            }
        }
    }

    init {
        val barWidth = context.resources.getDimensionPixelSize(R.dimen.mx_drawer_index_bar_width)
        val topMargin =
            context.resources.getDimensionPixelSize(R.dimen.all_apps_header_bottom_padding)
        indexBar = MxAlphabetIndexBar(context).apply {
            visibility = View.GONE
            setListener(
                object : MxAlphabetIndexBar.Listener {
                    override fun onSectionSelected(
                        entry: MxIndexEntry,
                        index: Int,
                        centerYInBar: Float,
                    ) {
                        suppressScrollSyncUntilUserScroll = true
                        scrollToSection(entry.position)
                        showBubble(entry.label, centerYInBar)
                    }

                    override fun onScrubFinished() {
                        hideBubble()
                    }
                }
            )
        }
        val barLp = RelativeLayout.LayoutParams(barWidth, RelativeLayout.LayoutParams.WRAP_CONTENT)
            .apply {
                addRule(RelativeLayout.ALIGN_PARENT_END)
                addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
                addRule(RelativeLayout.ALIGN_TOP, R.id.all_apps_header)
                this.topMargin = topMargin
            }
        container.addView(indexBar, barLp)

        val bubbleSize =
            context.resources.getDimensionPixelSize(R.dimen.mx_drawer_index_bubble_size)
        val bubbleEndMargin =
            context.resources.getDimensionPixelSize(R.dimen.mx_drawer_index_bubble_end_margin)
        indexBubble = TextView(context).apply {
            gravity = Gravity.CENTER
            textSize = 24f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            includeFontPadding = false
            setTextColor(ContextCompat.getColor(context, R.color.materialColorOnPrimary))
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(ContextCompat.getColor(context, R.color.materialColorPrimary))
            }
            elevation = 6f * context.resources.displayMetrics.density
            alpha = 0f
            visibility = View.INVISIBLE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val bubbleLp = RelativeLayout.LayoutParams(bubbleSize, bubbleSize).apply {
            addRule(RelativeLayout.ALIGN_PARENT_END)
            addRule(RelativeLayout.ALIGN_TOP, R.id.all_apps_header)
            this.topMargin = topMargin
            marginEnd = bubbleEndMargin
        }
        container.addView(indexBubble, bubbleLp)

        bottomCategoryBar = LayoutInflater.from(context).inflate(
            R.layout.mx_drawer_category_bar,
            container,
            false,
        ) as MxCategoryChipStripView
        bottomCategoryBar.visibility = View.GONE
        val categoryBarLp = RelativeLayout.LayoutParams(
            RelativeLayout.LayoutParams.MATCH_PARENT,
            categoryBarHeightPx,
        ).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.CENTER_HORIZONTAL)
            marginStart = context.resources.getDimensionPixelSize(R.dimen.all_apps_header_top_padding) / 2
            marginEnd = context.resources.getDimensionPixelSize(R.dimen.all_apps_header_top_padding) / 2
        }
        container.addView(bottomCategoryBar, categoryBarLp)

        mainAppsList.setOnMxSectionsUpdated { onAppsListSectionsUpdated(mainAppsList) }
        workAppsList.setOnMxSectionsUpdated { onAppsListSectionsUpdated(workAppsList) }
        applyMode(currentMode, notifyContainer = false)
    }

    fun getMode(): MxDrawerCategoryMode = currentMode

    fun onAttachedToWindow() {
        if (!isPrefListenerRegistered) {
            prefs.addListener(prefListener, MxDrawerCategoryMode.PREF)
            isPrefListenerRegistered = true
        }
        val searchView = container.searchView
        if (searchView != null && topLayoutListenerTarget !== searchView) {
            topLayoutListenerTarget?.removeOnLayoutChangeListener(topLayoutListener)
            searchView.addOnLayoutChangeListener(topLayoutListener)
            topLayoutListenerTarget = searchView
        }
        val latest = MxDrawerCategoryMode.get(context)
        if (latest != currentMode) {
            applyMode(latest, notifyContainer = true)
        }
    }

    fun onDetachedFromWindow() {
        if (isPrefListenerRegistered) {
            prefs.removeListener(prefListener, MxDrawerCategoryMode.PREF)
            isPrefListenerRegistered = false
        }
        topLayoutListenerTarget?.removeOnLayoutChangeListener(topLayoutListener)
        topLayoutListenerTarget = null
        hideBubble(immediate = true)
    }

    /** Attaches the section card decorator to a personal or work [AllAppsRecyclerView]. */
    fun onRecyclerViewSetup(rv: AllAppsRecyclerView, appsList: AlphabeticalAppsList) {
        if (appsList !== mainAppsList && appsList !== workAppsList) return
        if (!decoratedViews.containsKey(rv)) {
            val decorator = MxDrawerSectionDecorator(context, appsList)
            rv.addItemDecoration(decorator)
            decoratedViews[rv] = decorator
        }
    }

    /** Updates active RecyclerView binding and chrome visibility after page/tab/search changes. */
    fun syncActivePage(rv: AllAppsRecyclerView?, appsList: AlphabeticalAppsList?) {
        if (activeRecyclerView !== rv) {
            activeRecyclerView?.removeOnScrollListener(scrollSyncListener)
            activeRecyclerView = rv
            activeRecyclerView?.addOnScrollListener(scrollSyncListener)
        }
        activeAppsList = appsList
        refreshIndexBar()
    }

    /** Resets transient filter and scrub state when closing the drawer or switching tabs. */
    fun resetTransientState() {
        suppressScrollSyncUntilUserScroll = false
        hideBubble(immediate = true)
        mainAppsList.clearSelectedCategory()
        workAppsList.clearSelectedCategory()
        syncActiveIndexFromScroll()
    }

    fun onSearchStateChanged(goingToSearch: Boolean) {
        if (goingToSearch) {
            hideBubble(immediate = true)
            indexBar.visibility = View.GONE
            bottomCategoryBar.visibility = View.GONE
        } else {
            refreshIndexBar()
        }
    }

    fun updateIndexBarInsets(topPaddingPx: Int, bottomMarginPx: Int) {
        fastScrollerBaseBottomMarginPx = bottomMarginPx
        indexBar.setPadding(0, topPaddingPx, 0, 0)
        val lp = indexBar.layoutParams as? RelativeLayout.LayoutParams ?: return
        if (lp.bottomMargin != bottomMarginPx) {
            lp.bottomMargin = bottomMarginPx
            indexBar.layoutParams = lp
        }
    }

    /** Updates padding and margin of the floating bottom category icon bar. */
    fun updateCategoryBarInsets(
        leftPaddingPx: Int,
        rightPaddingPx: Int,
        bottomInsetPx: Int,
        bottomMarginPx: Int,
    ) {
        categoryBarBottomInsetPx = bottomInsetPx
        categoryBarBottomMarginPx = bottomMarginPx
        val effectiveBottomMargin = if (bottomMarginPx > 0) {
            bottomMarginPx + categoryBarBottomGapPx
        } else {
            bottomInsetPx + categoryBarBottomGapPx
        }
        val lp = bottomCategoryBar.layoutParams as? RelativeLayout.LayoutParams ?: return
        var changed = false
        if (lp.bottomMargin != effectiveBottomMargin) {
            lp.bottomMargin = effectiveBottomMargin
            changed = true
        }
        val searchView = container.searchView
        if (searchView != null && searchView.parent === container && searchView.width > 0) {
            if (lp.width != searchView.width || lp.marginStart != 0 || lp.marginEnd != 0) {
                lp.width = searchView.width
                lp.marginStart = 0
                lp.marginEnd = 0
                changed = true
            }
        } else if (lp.width == RelativeLayout.LayoutParams.MATCH_PARENT) {
            val sideInset = maxOf(leftPaddingPx, rightPaddingPx)
            if (lp.marginStart != sideInset || lp.marginEnd != sideInset) {
                lp.marginStart = sideInset
                lp.marginEnd = sideInset
                changed = true
            }
        }
        if (changed) {
            bottomCategoryBar.layoutParams = lp
        }
        syncActiveRvBottomPadding()
    }

    private fun syncCategoryBarWidthWithSearchBar(searchView: View) {
        if (searchView.parent !== container || searchView.width <= 0) return
        val lp = bottomCategoryBar.layoutParams as? RelativeLayout.LayoutParams ?: return
        if (lp.width != searchView.width || lp.marginStart != 0 || lp.marginEnd != 0) {
            lp.width = searchView.width
            lp.marginStart = 0
            lp.marginEnd = 0
            bottomCategoryBar.layoutParams = lp
        }
    }

    /** Extra bottom padding so the last row scrolls cleanly above the floating bottom category bar. */
    fun getExtraBottomPaddingPx(rv: AllAppsRecyclerView, isPrivateSpaceOnly: Boolean): Int {
        val extra = if (shouldShowBottomCategoryBarFor(rv, isPrivateSpaceOnly)) {
            categoryBarHeightPx + categoryBarBottomGapPx + categoryBarExtraScrollPadPx
        } else {
            0
        }
        appliedCategoryBottomPadding[rv] = extra
        return extra
    }

    private fun shouldShowBottomCategoryBarFor(
        rv: AllAppsRecyclerView,
        isPrivateSpaceOnly: Boolean,
    ): Boolean {
        if (currentMode != MxDrawerCategoryMode.APP_CATEGORY) return false
        if (container.isSearching || isPrivateSpaceOnly) return false
        val list = rv.apps ?: return false
        if (list !== mainAppsList && list !== workAppsList) return false
        return list.mxAvailableCategories.size > 1 || list.mxSelectedCategory != null
    }

    private fun syncActiveRvBottomPadding() {
        val rv = activeRecyclerView ?: return
        val desiredExtra = if (shouldShowBottomCategoryBar(container.isPrivateSpaceOnlyMode)) {
            categoryBarHeightPx + categoryBarBottomGapPx + categoryBarExtraScrollPadPx
        } else {
            0
        }
        val previousExtra = appliedCategoryBottomPadding[rv] ?: 0
        val delta = desiredExtra - previousExtra
        if (delta != 0) {
            appliedCategoryBottomPadding[rv] = desiredExtra
            rv.setPadding(
                rv.paddingLeft,
                rv.paddingTop,
                rv.paddingRight,
                (rv.paddingBottom + delta).coerceAtLeast(0),
            )
        }
    }

    /** Minimum top padding so grouped headers clear the top search bar. */
    fun getMinTopPaddingPx(rv: AllAppsRecyclerView, isPrivateSpaceOnly: Boolean): Int {
        if (currentMode == MxDrawerCategoryMode.NONE || isPrivateSpaceOnly) {
            return 0
        }
        val visibleTop = getVisibleContentTopInRv(rv)
        return (visibleTop - cardBottomExtraPx).coerceAtLeast(0)
    }

    /** Minimum end padding to keep cards and icons clear of the A–Z index rail. */
    fun getMinEndPaddingPx(isPrivateSpaceOnly: Boolean): Int {
        if (currentMode != MxDrawerCategoryMode.ALPHABETICAL || isPrivateSpaceOnly) {
            return 0
        }
        return context.resources.getDimensionPixelSize(R.dimen.mx_drawer_index_bar_end_reserve)
    }

    /** Returns true when touch should stay on MX drawer chrome instead of collapsing the drawer. */
    fun shouldBlockContainerScroll(dragLayer: BaseDragLayer<*>, ev: MotionEvent): Boolean {
        if (indexBar.visibility == View.VISIBLE &&
            (indexBar.isScrubbing() || dragLayer.isEventOverView(indexBar, ev))
        ) {
            return true
        }
        if (bottomCategoryBar.visibility == View.VISIBLE &&
            dragLayer.isEventOverView(bottomCategoryBar, ev)
        ) {
            return true
        }
        return false
    }

    /** Returns true when the A–Z index bar replaces the default scrollbar thumb. */
    fun isIndexBarActive(): Boolean {
        if (currentMode != MxDrawerCategoryMode.ALPHABETICAL) return false
        if (container.isSearching || container.isPrivateSpaceOnlyMode) return false
        val list = activeAppsList ?: return false
        if (list !== mainAppsList && list !== workAppsList) return false
        return list.mxIndexEntries.size > 1
    }

    private fun shouldShowBottomCategoryBar(isPrivateSpaceOnly: Boolean): Boolean {
        if (currentMode != MxDrawerCategoryMode.APP_CATEGORY) return false
        if (container.isSearching || isPrivateSpaceOnly) return false
        val list = activeAppsList ?: return false
        if (list !== mainAppsList && list !== workAppsList) return false
        return list.mxAvailableCategories.size > 1 || list.mxSelectedCategory != null
    }

    fun refreshIndexBar() {
        val active = isIndexBarActive()
        if (active) {
            val entries = activeAppsList?.mxIndexEntries.orEmpty()
            indexBar.setSections(entries)
            indexBar.visibility = View.VISIBLE
            fastScroller?.visibility = View.GONE
            syncActiveIndexFromScroll()
        } else {
            hideBubble(immediate = true)
            indexBar.visibility = View.GONE
            if (!container.isPrivateSpaceOnlyMode && !container.isSearching) {
                fastScroller?.visibility = View.VISIBLE
            }
        }
        refreshBottomCategoryBar()
        activeRecyclerView?.invalidateItemDecorations()
    }

    private fun refreshBottomCategoryBar() {
        val show = shouldShowBottomCategoryBar(container.isPrivateSpaceOnlyMode)
        if (show) {
            val list = activeAppsList ?: return
            bottomCategoryBar.setBackgroundResource(R.drawable.bg_all_apps_searchbox)
            container.searchView?.let { syncCategoryBarWidthWithSearchBar(it) }
            bottomCategoryBar.bind(
                MxCategoryBarItem(
                    categories = list.mxAvailableCategories,
                    selectedCategory = list.mxSelectedCategory,
                    onCategorySelected = { category ->
                        if (list.mxSelectedCategory != category) {
                            list.mxSelectedCategory = category
                            activeRecyclerView?.scrollToTop()
                        }
                    },
                )
            )
            bottomCategoryBar.visibility = View.VISIBLE
            fastScroller?.let { scroller ->
                val lp = scroller.layoutParams as? RelativeLayout.LayoutParams ?: return@let
                val minBottomMargin = categoryBarHeightPx + categoryBarBottomGapPx +
                    maxOf(fastScrollerBaseBottomMarginPx, categoryBarBottomInsetPx)
                if (lp.bottomMargin != minBottomMargin) {
                    lp.bottomMargin = minBottomMargin
                    scroller.layoutParams = lp
                }
            }
        } else {
            bottomCategoryBar.visibility = View.GONE
            fastScroller?.let { scroller ->
                val lp = scroller.layoutParams as? RelativeLayout.LayoutParams ?: return@let
                if (lp.bottomMargin != fastScrollerBaseBottomMarginPx) {
                    lp.bottomMargin = fastScrollerBaseBottomMarginPx
                    scroller.layoutParams = lp
                }
            }
        }
        syncActiveRvBottomPadding()
    }

    private fun applyMode(mode: MxDrawerCategoryMode, notifyContainer: Boolean) {
        currentMode = mode
        mainAppsList.setMxGroupingMode(mode)
        workAppsList.setMxGroupingMode(mode)
        if (notifyContainer) {
            onModeChanged()
            refreshIndexBar()
        }
    }

    private fun onAppsListSectionsUpdated(list: AlphabeticalAppsList) {
        if (list === activeAppsList) {
            refreshIndexBar()
        }
        for (rv in decoratedViews.keys) {
            rv.invalidateItemDecorations()
        }
    }

    private fun scrollToSection(adapterPosition: Int) {
        val rv = activeRecyclerView ?: return
        rv.stopScroll()
        val lm = rv.layoutManager
        if (lm is GridLayoutManager) {
            val targetHeaderTop =
                (getVisibleContentTopInRv(rv) - cardBottomExtraPx).coerceAtLeast(0)
            if (targetHeaderTop > rv.paddingTop) {
                rv.setPadding(
                    rv.paddingLeft,
                    targetHeaderTop,
                    rv.paddingRight,
                    rv.paddingBottom,
                )
            }
            val offset = if (adapterPosition == 0) {
                0
            } else {
                // Align the header so the previous section's card bottom is hidden right behind
                // the top search bar/tabs while this section's card starts cleanly below it.
                targetHeaderTop - rv.paddingTop
            }
            lm.scrollToPositionWithOffset(adapterPosition, offset)
        } else {
            rv.scrollToPosition(adapterPosition)
        }
    }

    /**
     * Returns the Y coordinate inside [rv] below which content is unobstructed by the search bar,
     * [FloatingHeaderView] clip bounds, and Work/Personal tabs.
     */
    private fun getVisibleContentTopInRv(rv: AllAppsRecyclerView): Int {
        var topInRv = 0
        val rvTopInContainer = getTopInContainer(rv)

        val header = container.floatingHeaderView
        if (header != null) {
            val clipTop = header.clipTop
            if (clipTop in 0..Int.MAX_VALUE / 2) {
                topInRv = maxOf(topInRv, clipTop)
            }
            if (header.usingTabs()) {
                val tabsView = container.findViewById<View>(R.id.tabs)
                if (tabsView != null && tabsView.visibility == View.VISIBLE && tabsView.height > 0) {
                    val tabsBottomInRv =
                        getTopInContainer(tabsView) + tabsView.height - rvTopInContainer
                    topInRv = maxOf(topInRv, tabsBottomInRv)
                }
            }
        }

        val searchView = container.searchView
        if (searchView != null &&
            searchView.visibility == View.VISIBLE &&
            searchView.parent === container
        ) {
            val lp = searchView.layoutParams as? RelativeLayout.LayoutParams
            val isBottomSearchBar =
                lp != null && lp.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) != 0
            if (!isBottomSearchBar) {
                if (searchView.height > 0 && rv.height > 0) {
                    val searchBottomInRv =
                        (searchView.bottom + searchView.translationY).toInt() - rvTopInContainer
                    topInRv = maxOf(topInRv, searchBottomInRv)
                } else {
                    val res = context.resources
                    val fallbackSearchBottom =
                        res.getDimensionPixelSize(R.dimen.all_apps_search_bar_field_height) +
                            res.getDimensionPixelSize(R.dimen.all_apps_search_bar_content_overlap) -
                            res.getDimensionPixelSize(R.dimen.all_apps_header_top_margin)
                    topInRv = maxOf(topInRv, fallbackSearchBottom)
                }
            }
        }

        return topInRv
    }

    private fun getTopInContainer(view: View): Int {
        var top = 0
        var current: View? = view
        while (current != null && current !== container) {
            top += current.top + current.translationY.toInt()
            current = current.parent as? View
        }
        return top
    }

    private fun syncActiveIndexFromScroll() {
        if (indexBar.visibility != View.VISIBLE) return
        val rv = activeRecyclerView ?: return
        val entries = activeAppsList?.mxIndexEntries.orEmpty()
        if (entries.isEmpty()) return
        val firstPos = findFirstVisibleAdapterPositionBelowHeader(rv)
        if (firstPos == RecyclerView.NO_POSITION) return

        var activeIdx = 0
        for (i in entries.indices) {
            if (entries[i].position <= firstPos) {
                activeIdx = i
            } else {
                break
            }
        }
        indexBar.setActiveIndex(activeIdx)
    }

    private fun findFirstVisibleAdapterPositionBelowHeader(rv: AllAppsRecyclerView): Int {
        val visibleTop = getVisibleContentTopInRv(rv)
        var bestPos = RecyclerView.NO_POSITION
        for (i in 0 until rv.childCount) {
            val child = rv.getChildAt(i) ?: continue
            if (child.bottom <= visibleTop + 1) continue
            val pos = rv.getChildAdapterPosition(child)
            if (pos != RecyclerView.NO_POSITION && (bestPos == RecyclerView.NO_POSITION || pos < bestPos)) {
                bestPos = pos
            }
        }
        if (bestPos != RecyclerView.NO_POSITION) return bestPos
        return (rv.layoutManager as? GridLayoutManager)?.findFirstVisibleItemPosition()
            ?: RecyclerView.NO_POSITION
    }

    private fun showBubble(label: String, centerYInBar: Float) {
        indexBubble.text = label
        val bubbleHeight = indexBubble.height.takeIf { it > 0 }
            ?: context.resources.getDimensionPixelSize(R.dimen.mx_drawer_index_bubble_size)
        val maxTranslation = (indexBar.height - bubbleHeight).coerceAtLeast(0).toFloat()
        indexBubble.translationY = (centerYInBar - bubbleHeight / 2f).coerceIn(0f, maxTranslation)
        if (!bubbleVisible) {
            bubbleVisible = true
            indexBubble.animate().cancel()
            indexBubble.visibility = View.VISIBLE
            indexBubble.animate().alpha(1f).setDuration(120).start()
        }
    }

    private fun hideBubble(immediate: Boolean = false) {
        if (!bubbleVisible && indexBubble.visibility == View.INVISIBLE) return
        bubbleVisible = false
        indexBubble.animate().cancel()
        if (immediate) {
            indexBubble.alpha = 0f
            indexBubble.visibility = View.INVISIBLE
        } else {
            indexBubble.animate()
                .alpha(0f)
                .setDuration(150)
                .withEndAction {
                    if (!bubbleVisible) {
                        indexBubble.visibility = View.INVISIBLE
                    }
                }
                .start()
        }
    }
}
