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
package com.android.launcher3.allapps.search

import android.content.Context
import android.content.res.Resources
import android.graphics.Rect
import android.text.BoringLayout
import android.text.TextPaint
import android.util.AttributeSet
import android.view.WindowInsets
import android.widget.LinearLayout
import androidx.annotation.VisibleForTesting
import com.android.launcher3.ExtendedEditText
import com.android.launcher3.Insettable
import com.android.launcher3.R
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.allapps.SearchUiManager
import com.android.launcher3.anim.KeyboardInsetAnimationCallback
import com.android.launcher3.search.SearchCallback
import com.android.launcher3.util.DefaultsValueProvider
import com.android.launcher3.views.ActivityContext
import java.util.ArrayList
import kotlin.math.max

/** View container for the floating search bar in All Apps. */
open class FloatingSearchInputView
@JvmOverloads
constructor(context: Context, attrs: AttributeSet? = null, defStyleAttr: Int = 0) :
    LinearLayout(context, attrs, defStyleAttr),
    SearchUiManager,
    SearchCallback<AdapterItem>,
    Insettable,
    KeyboardInsetAnimationCallback.KeyboardInsetListener {

    protected open var inputView: ExtendedEditText? = null
    protected var appsView: ActivityAllAppsContainerView<*>? = null
    protected val searchBarController: AllAppsSearchBarController = AllAppsSearchBarController()
    protected var isInitialized = false
    private val restingBottomMargin: Int =
        resources.getDimensionPixelSize(R.dimen.floating_search_bar_bottom_margin)
    private val imeBottomMargin: Int =
        resources.getDimensionPixelSize(R.dimen.floating_search_bar_bottom_margin_ime)
    private val insets = Rect()

    init {
        setWindowInsetsAnimationCallback(KeyboardInsetAnimationCallback(this))
    }

    open override fun setInsets(insets: Rect) {
        this.insets.set(insets)
        updateTranslationY()
    }

    open override fun onFinishInflate() {
        super.onFinishInflate()
        inputView = findViewById(R.id.input)
    }

    open override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val result = super.onApplyWindowInsets(insets)
        updateTranslationY(insets)
        return result
    }

    open override fun onKeyboardTranslationProgress(windowInsets: WindowInsets): Boolean {
        updateTranslationY(windowInsets)
        return true
    }

    open override fun onTranslationStart() {}

    open override fun onTranslationEnd() {
        updateTranslationY()
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    fun updateTranslationY(windowInsets: WindowInsets? = rootWindowInsets) {
        val tappableBottom =
            windowInsets?.getInsets(WindowInsets.Type.tappableElement())?.bottom ?: 0
        val navBarHeight = max(insets.bottom, tappableBottom)
        val imeHeight = windowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        val targetMarginFromBottom =
            max(navBarHeight + restingBottomMargin, imeHeight + imeBottomMargin)
        val offset = targetMarginFromBottom - restingBottomMargin
        translationY = if (offset <= 0) 0f else -offset.toFloat()
    }

    open override fun hasOverlappingRendering(): Boolean = false

    open override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean {
        return getEditText()?.requestFocus(direction, previouslyFocusedRect)
            ?: super.requestFocus(direction, previouslyFocusedRect)
    }

    open override fun isSearchQueryEmpty(): Boolean = getEditText()?.text.isNullOrEmpty()

    open override fun initializeSearch(containerView: ActivityAllAppsContainerView<*>) {
        appsView = containerView
        searchBarController.initialize(
            containerView.searchUiDelegate.createSearchAlgorithm(),
            getEditText(),
            ActivityContext.lookupContext(context),
            this,
        )
        containerView.searchUiDelegate.onInitializeSearchBar()
        isInitialized = true
    }

    open override fun onSearchResult(query: String, items: ArrayList<AdapterItem>?) {
        if (items != null) {
            appsView?.setSearchResults(items, true)
        }
    }

    open override fun onSearchResult(
        query: String,
        items: ArrayList<AdapterItem>?,
        searchResultCode: Int,
    ) {
        if (items != null) {
            appsView?.setSearchResults(items, searchResultCode, true)
        }
    }

    open override fun clearSearchResult() {
        appsView?.onClearSearchResult()
    }

    open override fun getEditText(): ExtendedEditText? {
        if (inputView == null) {
            inputView = findViewById(R.id.input)
        }
        return inputView
    }

    open override fun resetSearch() {
        if (!isInitialized) return
        searchBarController.reset()
        if (DefaultsValueProvider.get(context).isOnDesktop) {
            getEditText()?.requestFocus()
        }
    }

    open override fun setFocusedResultTitle(
        title: CharSequence?,
        subtitle: CharSequence?,
        showArrow: Boolean,
    ) {}

    open override fun refreshResults() {
        searchBarController.refreshSearchResult()
    }

    open override fun showSuggestions() {}

    open override fun inZeroState(): Boolean = isSearchQueryEmpty()

    companion object {
        /**
         * Calculates the total expected height of the bottom floating search bar based on current
         * font metrics and layout dimensions.
         */
        @JvmStatic
        fun calculateTotalHeight(res: Resources): Int {
            val iconHeight = res.getDimensionPixelSize(R.dimen.floating_search_bar_icon_size)
            val textPaint =
                TextPaint().apply {
                    density = res.displayMetrics.density
                    textSize = res.getDimension(R.dimen.floating_search_bar_text_size)
                }
            val metrics = BoringLayout.isBoring("", textPaint)
            val textHeight = if (metrics != null) metrics.bottom - metrics.top else 0
            val paddingVertical =
                res.getDimensionPixelSize(R.dimen.floating_search_bar_padding_vertical)
            val contentHeight = maxOf(iconHeight, textHeight) + (2 * paddingVertical)
            val minHeight = res.getDimensionPixelSize(R.dimen.floating_search_bar_height)
            return maxOf(minHeight, contentHeight)
        }
    }
}
