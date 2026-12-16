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

package com.android.launcher3.folder

import android.animation.Animator
import android.content.Context
import android.widget.LinearLayout
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.whenever
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext

@SmallTest
@RunWith(AndroidJUnit4::class)
class FolderOpenCloseAnimationListenerTest {

    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val context = TestActivityContext(app)

    private lateinit var folder: Folder
    private lateinit var content: FolderPagedView
    private lateinit var footer: LinearLayout
    private lateinit var folderName: FolderNameEditText

    @Before
    fun setUp() {
        folder = spy(Folder(context, null))
        content = mock()
        footer = mock()
        folderName = mock()

        folder.mContent = content
        folder.mFooter = footer
        doReturn(folderName).whenever(folder).folderName
        doReturn(content).whenever(folder).content
    }

    @Test
    fun onAnimationEnd_whenClosing_doesNotResetTranslationZ() {
        val listener = FolderOpenCloseAnimationListener(folder, isOpening = false)
        folder.translationZ = -8.0f

        listener.onAnimationEnd(mock<Animator>())

        assertEquals(-8.0f, folder.translationZ, 0.01f)
    }

    @Test
    fun onAnimationEnd_whenOpening_resetsTranslationZToZero() {
        val listener = FolderOpenCloseAnimationListener(folder, isOpening = true)
        folder.translationZ = -8.0f

        listener.onAnimationEnd(mock<Animator>())

        assertEquals(0.0f, folder.translationZ, 0.01f)
    }
}
