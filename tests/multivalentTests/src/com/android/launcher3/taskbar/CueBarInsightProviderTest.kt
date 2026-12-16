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

package com.android.launcher3.taskbar

import android.service.personalcontext.RenderToken
import android.service.personalcontext.insight.PublishedContextInsight
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.quickstep.cuebar.data.CueBarInsightProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations

@RunWith(AndroidJUnit4::class)
class CueBarInsightProviderTest {

    @Mock private lateinit var mockInsight: PublishedContextInsight
    @Mock private lateinit var mockToken: RenderToken

    private lateinit var provider: CueBarInsightProvider

    @Before
    fun setup() {
        MockitoAnnotations.initMocks(this)
        provider = CueBarInsightProvider()
    }

    @Test
    fun onInsightReceived_updatesState() {
        provider.onInsightReceived(mockInsight, mockToken)

        val currentState = provider.state.value
        assertEquals(mockInsight, currentState?.contextInsight)
        assertEquals(mockToken, currentState?.token)
    }

    @Test
    fun clearCache_clearsState() {
        provider.onInsightReceived(mockInsight, mockToken)
        provider.clearCache()

        assertNull(provider.state.value)
    }
}
