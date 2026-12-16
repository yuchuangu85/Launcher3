/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.overlay

import android.content.pm.ActivityInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Launcher
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.overlay.StartingWindowView.Companion.INDEX_OVERLAY
import com.android.launcher3.util.TestActivityContext
import com.google.common.truth.Truth
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class StartingWindowViewTest {
    @get:Rule val viewContext = TestActivityContext()

    private val launcher = mock<Launcher>()
    private val overlayHost = mock<OverlayHost>()

    private lateinit var underTest: StartingWindowView

    @Before
    fun setup() {
        whenever(overlayHost.asContext()).thenReturn(viewContext)
        underTest = StartingWindowView(overlayHost, viewContext)
    }

    @Test
    fun onOverlayScrollChanged_updatesTranslationX_fromDragLayer() {
        val dragLayer = mock<DragLayer>().also { whenever(it.translationX).thenReturn(99f) }
        whenever(overlayHost.getOverlayTransitionView()).thenReturn(dragLayer)

        underTest.onOverlayScrollChanged(0f)

        Truth.assertThat(underTest.translate[INDEX_OVERLAY].value).isEqualTo(dragLayer.translationX)
    }

    @Test
    fun loadBackgroundColor_shortcircuits_whenThemeResourceIs0() {
        val info =
            mock<ActivityInfo>().also {
                whenever(it.themeResource).thenReturn(0)
                it.packageName = "testPackage"
            }

        underTest.loadBackgroundColor(info)

        verify(launcher, never()).createPackageContext(info.packageName, 0)
    }
}
