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

package com.android.launcher3.popup

import android.graphics.Rect
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ArrowPopupTest {

    @get:Rule
    val context = TestActivityContext(themeResId = com.android.launcher3.R.style.LauncherTheme)

    // A minimal ArrowPopup implementation for testing
    private class TestArrowPopup(context: TestActivityContext) :
        ArrowPopup<TestActivityContext>(context, null, 0) {

        override fun handleClose(animate: Boolean) {}

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {}

        override fun getTargetObjectLocation(outPos: Rect) {
            outPos.set(0, 0, 100, 100) // Dummy location
        }

        override fun isOfType(type: Int): Boolean = false

        override fun onControllerInterceptTouchEvent(ev: MotionEvent): Boolean = false
    }

    @Test
    fun testRepositionAndShow_doesNotCrash() {
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {
            val arrowPopup = TestArrowPopup(context)

            // First call should add the arrow to dragLayer
            arrowPopup.positionAndShow(100)

            // Second call should not crash (before fix it throws IllegalStateException)
            arrowPopup.positionAndShow(100)
        }
    }
}
