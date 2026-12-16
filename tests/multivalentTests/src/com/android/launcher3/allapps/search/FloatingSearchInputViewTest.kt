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
import android.graphics.Insets
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.view.WindowInsets
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.ExtendedEditText
import com.android.launcher3.R
import com.android.launcher3.allapps.ActivityAllAppsContainerView
import com.android.launcher3.allapps.BaseAllAppsAdapter.AdapterItem
import com.android.launcher3.search.SearchAlgorithm
import com.android.launcher3.search.SearchCallback
import com.android.launcher3.util.TestActivityContext
import com.google.common.truth.Truth.assertThat
import java.util.ArrayList
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class FloatingSearchInputViewTest {

    @get:Rule val context = TestActivityContext()

    private lateinit var vut: FloatingSearchInputView
    private lateinit var fakeAppsView: FakeAppsView

    private val restingBottomMargin: Int
        get() = context.resources.getDimensionPixelSize(R.dimen.floating_search_bar_bottom_margin)

    private val imeBottomMargin: Int
        get() =
            context.resources.getDimensionPixelSize(R.dimen.floating_search_bar_bottom_margin_ime)

    private class FakeAppsView(context: TestActivityContext) :
        ActivityAllAppsContainerView<TestActivityContext>(context) {
        var lastReceivedItems: ArrayList<AdapterItem>? = null
        var lastSearchResultCode: Int? = null
        var searchResultCleared = false

        override fun onAppsUpdated() {}

        override fun createSearchUiDelegate(): AllAppsSearchUiDelegate {
            return object : AllAppsSearchUiDelegate(this) {
                override fun createSearchAlgorithm(): SearchAlgorithm<AdapterItem> {
                    return object : SearchAlgorithm<AdapterItem> {
                        override fun doSearch(
                            query: String,
                            callback: SearchCallback<AdapterItem>,
                        ) {}

                        override fun cancel(interruptActiveRequests: Boolean) {}

                        override fun destroy() {}
                    }
                }
            }
        }

        override fun rebindAdapters(force: Boolean) {}

        override fun onClearSearchResult() {
            searchResultCleared = true
        }

        override fun setSearchResults(items: ArrayList<AdapterItem>?, notify: Boolean) {
            lastReceivedItems = items
        }

        override fun setSearchResults(
            items: ArrayList<AdapterItem>?,
            searchResultCode: Int,
            notify: Boolean,
        ) {
            lastReceivedItems = items
            lastSearchResultCode = searchResultCode
        }
    }

    private class FakeEditText(context: Context) : ExtendedEditText(context) {
        var requestedDirection: Int? = null
        var requestedRect: Rect? = null

        override fun requestFocus(direction: Int, previouslyFocusedRect: Rect?): Boolean {
            requestedDirection = direction
            requestedRect = previouslyFocusedRect
            return true
        }
    }

    @Before
    fun setUp() {
        val inflater = LayoutInflater.from(context)
        vut = inflater.inflate(R.layout.floating_search_bar, null) as FloatingSearchInputView
        fakeAppsView = FakeAppsView(context)
    }

    @Test
    fun isSearchQueryEmpty_whenNoText_returnsTrue() {
        assertThat(vut.isSearchQueryEmpty()).isTrue()
    }

    @Test
    fun isSearchQueryEmpty_whenTextPresent_returnsFalse() {
        val editText = vut.getEditText()!!
        editText.setText("test")

        assertThat(vut.isSearchQueryEmpty()).isFalse()
    }

    @Test
    fun isSearchQueryEmpty_whenTextCleared_returnsTrue() {
        val editText = vut.getEditText()!!
        editText.setText("test")
        editText.setText("")

        assertThat(vut.isSearchQueryEmpty()).isTrue()
    }

    @Test
    fun inZeroState_whenEmpty_returnsTrue() {
        assertThat(vut.inZeroState()).isTrue()

        val editText = vut.getEditText()!!
        editText.setText("query")
        assertThat(vut.inZeroState()).isFalse()
    }

    @Test
    fun requestFocus_delegatesToEditText() {
        val fakeEditText = FakeEditText(context)

        class TestFloatingSearchInputView(context: Context) : FloatingSearchInputView(context) {
            override fun getEditText(): ExtendedEditText = fakeEditText
        }

        val testView = TestFloatingSearchInputView(context)
        val rect = Rect(0, 0, 10, 10)
        testView.requestFocus(1, rect)

        assertThat(fakeEditText.requestedDirection).isEqualTo(1)
        assertThat(fakeEditText.requestedRect).isEqualTo(rect)
    }

    @Test
    fun onSearchResult_forwardsResultsToAppsView() {
        vut.initializeSearch(fakeAppsView)
        val items = ArrayList<AdapterItem>()

        vut.onSearchResult("test", items)
        assertThat(fakeAppsView.lastReceivedItems).isSameInstanceAs(items)

        vut.onSearchResult("test", items, 42)
        assertThat(fakeAppsView.lastReceivedItems).isSameInstanceAs(items)
        assertThat(fakeAppsView.lastSearchResultCode).isEqualTo(42)
    }

    @Test
    fun clearSearchResult_forwardsToAppsView() {
        vut.initializeSearch(fakeAppsView)

        vut.clearSearchResult()
        assertThat(fakeAppsView.searchResultCleared).isTrue()
    }

    @Test
    fun resetSearch_resetsQuery() {
        vut.initializeSearch(fakeAppsView)
        val editText = vut.getEditText()!!
        editText.setText("test")

        vut.resetSearch()

        assertThat(vut.isSearchQueryEmpty()).isTrue()
    }

    /**
     * In gesture navigation mode, WindowInsets.Type.systemBars() reports gesture bar insets at the
     * window level. These are intentionally ignored for dynamic translation because gesture nav
     * spacing is handled via layout positioning / [com.android.launcher3.Insettable.setInsets].
     */
    @Test
    fun updateTranslationY_withSystemBarsInsets_remainsZero() {
        val gestureBarHeight = 24
        val insets =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.systemBars(), Insets.of(0, 0, 0, gestureBarHeight))
                .build()

        vut.updateTranslationY(insets)

        assertThat(vut.translationY).isZero()
    }

    @Test
    fun setInsets_withPositiveBottomInset_translatesUpward() {
        val navBarHeight = 48
        val insets = Rect(0, 0, 0, navBarHeight)

        vut.setInsets(insets)

        assertThat(vut.translationY).isEqualTo(-navBarHeight.toFloat())
    }

    @Test
    fun updateTranslationY_withTappableElementInsets_translatesUpward() {
        val threeButtonNavHeight = 48
        val insets =
            WindowInsets.Builder()
                .setInsets(
                    WindowInsets.Type.tappableElement(),
                    Insets.of(0, 0, 0, threeButtonNavHeight),
                )
                .build()

        vut.updateTranslationY(insets)

        assertThat(vut.translationY).isEqualTo(-threeButtonNavHeight.toFloat())
    }

    @Test
    fun updateTranslationY_whenImeTallerThanTappableElement_translatesWithImeMargin() {
        val threeButtonNavHeight = 48
        val imeHeight = 300
        val insets =
            WindowInsets.Builder()
                .setInsets(
                    WindowInsets.Type.tappableElement(),
                    Insets.of(0, 0, 0, threeButtonNavHeight),
                )
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        vut.updateTranslationY(insets)

        val expectedOffset = -(imeHeight + imeBottomMargin - restingBottomMargin).toFloat()
        assertThat(vut.translationY).isEqualTo(expectedOffset)
    }

    @Test
    fun updateTranslationY_whenImeShorterThanTappableElement_translatesByTappableElement() {
        val threeButtonNavHeight = 48
        val imeHeight = 30
        val insets =
            WindowInsets.Builder()
                .setInsets(
                    WindowInsets.Type.tappableElement(),
                    Insets.of(0, 0, 0, threeButtonNavHeight),
                )
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        vut.updateTranslationY(insets)

        assertThat(vut.translationY).isEqualTo(-threeButtonNavHeight.toFloat())
    }

    @Test
    fun updateTranslationY_whenImeTallerThanSetInsets_translatesWithImeMargin() {
        val navBarHeight = 48
        val imeHeight = 300
        vut.setInsets(Rect(0, 0, 0, navBarHeight))

        val insets =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        vut.updateTranslationY(insets)

        val expectedOffset = -(imeHeight + imeBottomMargin - restingBottomMargin).toFloat()
        assertThat(vut.translationY).isEqualTo(expectedOffset)
    }

    @Test
    fun updateTranslationY_whenImeShorterThanSetInsets_translatesBySetInsets() {
        val navBarHeight = 48
        val imeHeight = 30
        vut.setInsets(Rect(0, 0, 0, navBarHeight))

        val insets =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        vut.updateTranslationY(insets)

        assertThat(vut.translationY).isEqualTo(-navBarHeight.toFloat())
    }

    @Test
    fun onApplyWindowInsets_withImeInsets_updatesTranslationY() {
        val imeHeight = 300
        val insets =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        vut.onApplyWindowInsets(insets)

        val expectedOffset = -(imeHeight + imeBottomMargin - restingBottomMargin).toFloat()
        assertThat(vut.translationY).isEqualTo(expectedOffset)
    }

    @Test
    fun onKeyboardTranslationProgress_withImeInsets_updatesTranslationYAndReturnsTrue() {
        val imeHeight = 250
        val insets =
            WindowInsets.Builder()
                .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, imeHeight))
                .build()

        val handled = vut.onKeyboardTranslationProgress(insets)

        val expectedOffset = -(imeHeight + imeBottomMargin - restingBottomMargin).toFloat()
        assertThat(handled).isTrue()
        assertThat(vut.translationY).isEqualTo(expectedOffset)
    }

    @Test
    fun measuredHeight_matchesExpectedCalculatedHeight() {
        val expectedHeight = FloatingSearchInputView.calculateTotalHeight(vut.resources)

        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val widthSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
            val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            vut.measure(widthSpec, heightSpec)
        }

        // Allow up to 1px difference for float-to-int pixel rounding across display densities
        assertThat(Math.abs(vut.measuredHeight - expectedHeight)).isAtMost(1)
    }
}
