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

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.util.DefaultsValueProvider
import com.android.launcher3.util.TestActivityContext
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.Assume.assumeTrue

@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsSearchUiDelegateTest {

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val context = TestActivityContext()

    private lateinit var delegate: AllAppsSearchUiDelegate

    @Before
    fun setUp() {
        val appsView = context.appsView
        delegate = AllAppsSearchUiDelegate(appsView)
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_FLOATING_SEARCH_BAR)
    fun inflateSearchBar_whenAllAppsFloatingSearchBarEnabled_returnsFloatingSearchInputView() {
        assumeTrue(DefaultsValueProvider.get(context).supportsAllAppsFloatingSearchBar)
        val searchBar = delegate.inflateSearchBar()

        assertThat(searchBar).isNotNull()
        assertThat(searchBar).isInstanceOf(FloatingSearchInputView::class.java)
    }

    @Test
    @DisableFlags(Flags.FLAG_ALL_APPS_FLOATING_SEARCH_BAR)
    fun inflateSearchBar_whenFlagDisabled_returnsLegacySearchBar() {
        val searchBar = delegate.inflateSearchBar()

        assertThat(searchBar).isNotNull()
        assertThat(searchBar).isNotInstanceOf(FloatingSearchInputView::class.java)
    }

    @Test
    fun createMainAdapterProvider_returnsNonNull() {
        val adapterProvider = delegate.createMainAdapterProvider()
        assertThat(adapterProvider).isNotNull()
    }

    @Test
    fun createSearchAlgorithm_returnsNonNull() {
        val searchAlgorithm = delegate.createSearchAlgorithm()
        assertThat(searchAlgorithm).isNotNull()
    }
}
