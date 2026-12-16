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

package com.android.launcher3.util

import android.content.Context
import android.content.res.Resources
import android.view.View
import android.view.ViewRootImpl
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.R
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.SimpleBlurHelperImpl
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SimpleBlurHelperImplTest {

    private val context: Context = mock()
    private val resources: Resources = mock()
    private val blurState = MutableListenableRef(false)

    private lateinit var helper: SimpleBlurHelperImpl

    @Before
    fun setUp() {
        whenever(context.resources).doReturn(resources)
        helper = SimpleBlurHelperImpl(blurState)
    }

    @Test
    fun isBlurEnabled_reduceBlurUsageTrue_returnsFalse() {
        whenever(resources.getBoolean(eq(R.bool.reduce_workspace_blur_usage))).doReturn(true)
        blurState.dispatchValue(true)

        val result = helper.isBlurEnabled(context)

        assertThat(result).isFalse()
    }

    @Test
    fun isBlurEnabled_blurStateFalse_returnsFalse() {
        whenever(resources.getBoolean(eq(R.bool.reduce_workspace_blur_usage))).doReturn(false)
        blurState.dispatchValue(false)

        val result = helper.isBlurEnabled(context)

        assertThat(result).isFalse()
    }

    @Test
    fun isBlurEnabled_bothAllowed_returnsTrue() {
        whenever(resources.getBoolean(eq(R.bool.reduce_workspace_blur_usage))).doReturn(false)
        blurState.dispatchValue(true)

        val result = helper.isBlurEnabled(context)

        assertThat(result).isTrue()
    }

    @Test
    fun createBlurDrawable_configuresAndReturnsDrawable() {
        val view: View = mock()
        val viewRootImpl: ViewRootImpl = mock()
        val blurDrawable: BackgroundBlurDrawable = mock()

        whenever(view.viewRootImpl).doReturn(viewRootImpl)
        whenever(viewRootImpl.createBackgroundBlurDrawable()).doReturn(blurDrawable)

        val radius = 10
        val cornerRadius = 5f

        val result = helper.createBlurDrawable(view, radius, cornerRadius)

        assertThat(result).isEqualTo(blurDrawable)
        verify(blurDrawable).setBlurRadius(radius)
        verify(blurDrawable).setCornerRadius(cornerRadius)
    }
}
