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

package com.android.launcher3.widgetpicker.ui.components

import android.content.Context
import android.view.View
import android.view.ViewGroup
import androidx.compose.ui.unit.IntSize
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetPreviewHostViewTest {
    private lateinit var context: Context
    private lateinit var view: WidgetPreviewHostView

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        view = WidgetPreviewHostView(context)
    }

    @Test
    fun setPadding_doesNothing() {
        view.setPadding(10, 10, 10, 10)
        assertThat(view.paddingLeft).isEqualTo(0)
        assertThat(view.paddingTop).isEqualTo(0)
        assertThat(view.paddingRight).isEqualTo(0)
        assertThat(view.paddingBottom).isEqualTo(0)
    }

    @Test
    fun onMeasure_withContainerSize_noChild_delegatesToSuper() {
        view.setContainerSizePx(IntSize(200, 200))
        val widthSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)

        assertThat(view.measuredWidth).isEqualTo(300)
        assertThat(view.measuredHeight).isEqualTo(300)
    }

    @Test
    fun onMeasure_withChildSizeZero_setsScaleToOne() {
        val child = View(context)
        child.layoutParams = ViewGroup.MarginLayoutParams(0, 0)
        view.addView(child)

        view.setContainerSizePx(IntSize(200, 200))
        val widthSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)

        assertThat(child.scaleX).isEqualTo(1f)
        assertThat(child.scaleY).isEqualTo(1f)
        assertThat(view.measuredWidth).isEqualTo(0)
        assertThat(view.measuredHeight).isEqualTo(0)
    }

    @Test
    fun onMeasure_computesCorrectScaleAndDimensions() {
        val child = View(context)
        child.layoutParams = ViewGroup.MarginLayoutParams(100, 50)
        view.addView(child)

        view.setContainerSizePx(IntSize(200, 150))
        val widthSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(300, View.MeasureSpec.EXACTLY)
        view.measure(widthSpec, heightSpec)

        assertThat(child.scaleX).isEqualTo(2f)
        assertThat(child.scaleY).isEqualTo(2f)
        assertThat(view.measuredWidth).isEqualTo(200)
        assertThat(view.measuredHeight).isEqualTo(100)
    }
}
