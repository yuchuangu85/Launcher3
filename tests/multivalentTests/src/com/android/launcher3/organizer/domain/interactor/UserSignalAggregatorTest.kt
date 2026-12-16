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

package com.android.launcher3.organizer.domain.interactor

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.organizer.domain.model.UserSignal
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class UserSignalAggregatorTest {

    @Test
    fun getAggregatedSignals_emptyProviders_returnsEmptyString() = runTest {
        val aggregator = UserSignalAggregator(emptySet(), Dispatchers.Unconfined)
        val result = aggregator.getAggregatedSignals()
        assertThat(result).isEmpty()
    }

    @Test
    fun getAggregatedSignals_singleProvider_returnsFormattedSignals() = runTest {
        val provider = mock<UserSignalProvider>()
        whenever(provider.getSignals()).thenReturn(
            listOf(
                UserSignal("source1", "content1"),
                UserSignal("source1", "content2")
            )
        )
        val aggregator = UserSignalAggregator(setOf(provider), Dispatchers.Unconfined)
        val result = aggregator.getAggregatedSignals()
        assertThat(result).isEqualTo("source1: content1\nsource1: content2")
    }

    @Test
    fun getAggregatedSignals_multipleProviders_returnsAggregatedSignals() = runTest {
        val provider1 = mock<UserSignalProvider>()
        val provider2 = mock<UserSignalProvider>()

        whenever(provider1.getSignals()).thenReturn(
            listOf(UserSignal("source1", "content1"))
        )
        whenever(provider2.getSignals()).thenReturn(
            listOf(UserSignal("source2", "content2"))
        )

        val aggregator = UserSignalAggregator(setOf(provider1, provider2), Dispatchers.Unconfined)
        val result = aggregator.getAggregatedSignals()

        val lines = result.split("\n")
        assertThat(lines).containsExactly("source1: content1", "source2: content2")
    }
}
