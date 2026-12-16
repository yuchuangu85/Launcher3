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

package com.android.launcher3.allapps.edu.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsEduPrefsTest {

    private lateinit var context: Context
    private lateinit var underTest: AllAppsEduPrefs

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // Clear preferences before each test
        context
            .getSharedPreferences(AllAppsEduPrefs.PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .clear()
            .apply()
        underTest = AllAppsEduPrefs(context)
    }

    @Test
    fun initialValues_areFalse() {
        assertThat(underTest.hasNegativeFeedback).isFalse()
    }

    @Test
    fun hasNegativeFeedback_updatesCorrectly() {
        underTest.hasNegativeFeedback = true
        assertThat(underTest.hasNegativeFeedback).isTrue()

        underTest.hasNegativeFeedback = false
        assertThat(underTest.hasNegativeFeedback).isFalse()
    }
}
