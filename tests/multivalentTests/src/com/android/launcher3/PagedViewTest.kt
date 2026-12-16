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

package com.android.launcher3

import android.content.Context
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.AllowedDevices
import android.platform.test.rule.DeviceProduct
import android.platform.test.rule.LimitDevicesRule
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_MOUSE_INTERACTION_CHANGES
import com.android.launcher3.pageindicators.PageIndicatorDots
import com.android.launcher3.util.EdgeEffectCompat
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class PagedViewTest {
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val limitDevicesRule = LimitDevicesRule()

    private lateinit var context: Context
    private lateinit var pagedView: TestPagedView

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        pagedView = TestPagedView(context)
    }

    private fun obtainMouseEvent(action: Int, x: Float = 0f, y: Float = 0f): MotionEvent {
        return MotionEvent.obtain(0, 0, action, x, y, 0).apply { source = InputDevice.SOURCE_MOUSE }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MOUSE_INTERACTION_CHANGES)
    @AllowedDevices(allowed = [DeviceProduct.CF_DESKTOP])
    fun onInterceptTouchEvent_mouseEvent_returnsFalse() {
        val res = spy(context.resources)
        doReturn(true).whenever(res).getBoolean(R.bool.desktop_form_factor)
        val spyContext = spy(context)
        whenever(spyContext.resources).thenReturn(res)
        pagedView = TestPagedView(spyContext)

        pagedView.addView(View(context))

        val downEvent = obtainMouseEvent(MotionEvent.ACTION_DOWN, x = 10f, y = 10f)
        val moveEvent = obtainMouseEvent(MotionEvent.ACTION_MOVE, x = 100f, y = 10f)
        assertThat(pagedView.onInterceptTouchEvent(downEvent)).isFalse()
        assertThat(pagedView.onInterceptTouchEvent(moveEvent)).isFalse()
        downEvent.recycle()
        moveEvent.recycle()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MOUSE_INTERACTION_CHANGES)
    @AllowedDevices(allowed = [DeviceProduct.CF_DESKTOP])
    fun onTouchEvent_mouseEvent_returnsFalse() {
        val res = spy(context.resources)
        doReturn(true).whenever(res).getBoolean(R.bool.desktop_form_factor)
        val spyContext = spy(context)
        whenever(spyContext.resources).thenReturn(res)
        pagedView = TestPagedView(spyContext)

        pagedView.addView(View(context))

        val downEvent = obtainMouseEvent(MotionEvent.ACTION_DOWN, x = 10f, y = 10f)
        val moveEvent = obtainMouseEvent(MotionEvent.ACTION_MOVE, x = 100f, y = 10f)
        assertThat(pagedView.onTouchEvent(downEvent)).isFalse()
        assertThat(pagedView.onTouchEvent(moveEvent)).isFalse()
        downEvent.recycle()
        moveEvent.recycle()
    }

    @Test
    fun setEndEdgeEffect_ltr_assignsToRight() {
        pagedView.setRtl(false)
        val edgeEffect: EdgeEffectCompat = mock()

        pagedView.setEndEdgeEffect(edgeEffect)

        assertThat(pagedView.getEdgeGlowRight()).isEqualTo(edgeEffect)
    }

    @Test
    fun setEndEdgeEffect_rtl_assignsToLeft() {
        pagedView.setRtl(true)
        val edgeEffect: EdgeEffectCompat = mock()

        pagedView.setEndEdgeEffect(edgeEffect)

        assertThat(pagedView.getEdgeGlowLeft()).isEqualTo(edgeEffect)
    }

    private class TestPagedView(context: Context) : PagedView<PageIndicatorDots>(context) {
        fun setRtl(rtl: Boolean) {
            mIsRtl = rtl
        }

        fun getEdgeGlowLeft(): EdgeEffectCompat = mEdgeGlowLeft
        fun getEdgeGlowRight(): EdgeEffectCompat = mEdgeGlowRight
    }
}
