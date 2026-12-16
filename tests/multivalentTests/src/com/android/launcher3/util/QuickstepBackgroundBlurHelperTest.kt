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
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.QuickstepBackgroundBlurHelper
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.views.ActivityContext
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doReturn
import org.mockito.Mockito.spy
import org.mockito.kotlin.any
import org.mockito.kotlin.doNothing
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class QuickstepBackgroundBlurHelperTest {

    private class FakeFolderView(context: Context) : AbstractFloatingView(context, null) {
        override fun isOfType(type: Int): Boolean = (type and TYPE_FOLDER) != 0

        override fun onControllerInterceptTouchEvent(ev: MotionEvent) = false

        override fun handleClose(animate: Boolean) {
            (parent as? ViewGroup)?.removeView(this)
        }
    }

    private class FakePopUpView(context: Context) : AbstractFloatingView(context, null) {
        override fun isOfType(type: Int): Boolean = (type and TYPE_OPTIONS_POPUP) != 0

        override fun onControllerInterceptTouchEvent(ev: MotionEvent) = false

        override fun handleClose(animate: Boolean) {
            (parent as? ViewGroup)?.removeView(this)
        }
    }

    private class TestQuickstepBackgroundBlurHelper(
        activityContext: ActivityContext,
        blurState: ListenableRef<Boolean>,
    ) : QuickstepBackgroundBlurHelper(activityContext, blurState) {
        override fun folderCloseComplete() {}
    }

    @get:Rule val flags: SetFlagsRule = SetFlagsRule()
    @get:Rule val activityContext = TestActivityContext()
    private val blurState = MutableListenableRef(true)

    private lateinit var helper: TestQuickstepBackgroundBlurHelper

    @Before
    fun setUp() {
        helper = TestQuickstepBackgroundBlurHelper(activityContext, blurState)
    }

    @Test
    @EnableFlags(Flags.FLAG_BLUR_ON_MORE_SURFACES)
    fun prepareToOpenFolder() {
        val folder = Folder(activityContext, null)
        val folderIcon = spy(FolderIcon(activityContext))
        val folderName = BubbleTextView(activityContext)
        doReturn(folderName).whenever(folderIcon).folderName
        doNothing().whenever(folderIcon).setTextVisible(any())
        folder.folderIcon = folderIcon

        helper.prepareToOpenFolder(folder)

        assertTrue(folderIcon.iconVisible)
    }

    @Test
    @EnableFlags(Flags.FLAG_BLUR_ON_MORE_SURFACES, Flags.FLAG_ENABLE_BLUR_FOR_COMPOSE_MENUS)
    fun prepareToOpenContextual() {
        val folderView = FakeFolderView(activityContext)
        val popUpView = FakePopUpView(activityContext)
        folderView.visibility = View.VISIBLE
        popUpView.visibility = View.VISIBLE
        activityContext.dragLayer.addView(folderView)
        activityContext.dragLayer.addView(popUpView)
        helper.prepareToOpenContextualMenu()

        assertEquals(folderView.visibility, View.VISIBLE)
        assertEquals(popUpView.visibility, View.VISIBLE)
    }
}
