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

package com.android.launcher3.dragndrop

import android.content.ClipDescription
import android.graphics.Point
import android.graphics.Rect
import android.platform.test.flag.junit.SetFlagsRule
import android.view.DragEvent
import android.view.InputDevice
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_TASK
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dragndrop.BaseItemDragListener.MIME_TYPE_INTERNAL_APP_ACTIVITY
import com.android.launcher3.dragndrop.BaseItemDragListener.MIME_TYPE_INTERNAL_APP_GROUP
import com.android.launcher3.dragndrop.BaseItemDragListener.MIME_TYPE_INTERNAL_APP_SHORTCUT
import com.android.launcher3.dragndrop.BaseItemDragListener.MIME_TYPE_INTERNAL_FOLDER
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.verify
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

/** Tests for [BaseItemDragListener]. */
@SmallTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class BaseItemDragListenerTest() {

    @get:Rule val flags: SetFlagsRule = SetFlagsRule()
    @get:Rule val mockito = MockitoJUnit.rule()
    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val context = TestActivityContext(app)

    @BindValue @Mock lateinit var apiWrapper: ApiWrapper

    @Mock private lateinit var startDragCallback: (DragOptions) -> Unit

    private lateinit var listener: TestBaseItemDragListener

    @Before
    fun setUp() {
        app.initDaggerComponent(mutatedComponentBuilder())
        listener = TestBaseItemDragListener(startDragCallback)
        listener.init(context, /* isHomeStarted= */ false)
    }

    @Test
    fun testDragStartPropagatesIsMouseDragWhenSourceIsMouse() {
        testDragStartPropagatesIsMouseDrag(
            source = InputDevice.SOURCE_MOUSE,
            expectIsMouseDrag = true,
        )
    }

    @Test
    fun testDragStartPropagatesIsMouseDragWhenSourceIsNotMouse() {
        testDragStartPropagatesIsMouseDrag(
            source = InputDevice.SOURCE_KEYBOARD,
            expectIsMouseDrag = false,
        )
    }

    @Test
    fun testDragStartPropagatesIsMouseDragWhenSourceIsUnknown() {
        testDragStartPropagatesIsMouseDrag(source = null, expectIsMouseDrag = false)
    }

    @Test
    fun testGetInternalMimeTypeForItem_returnsExpectedMimeTypeForSupportedTypes() {
        val appItem = ItemInfo().apply { itemType = ITEM_TYPE_APPLICATION }
        assertThat(BaseItemDragListener.getInternalMimeTypeForItem(appItem))
            .isEqualTo(MIME_TYPE_INTERNAL_APP_ACTIVITY)

        val shortcutItem = ItemInfo().apply { itemType = ITEM_TYPE_DEEP_SHORTCUT }
        assertThat(BaseItemDragListener.getInternalMimeTypeForItem(shortcutItem))
            .isEqualTo(MIME_TYPE_INTERNAL_APP_SHORTCUT)

        val folderItem = ItemInfo().apply { itemType = ITEM_TYPE_FOLDER }
        assertThat(BaseItemDragListener.getInternalMimeTypeForItem(folderItem))
            .isEqualTo(MIME_TYPE_INTERNAL_FOLDER)

        val appGroupItem = ItemInfo().apply { itemType = ITEM_TYPE_APP_GROUP }
        assertThat(BaseItemDragListener.getInternalMimeTypeForItem(appGroupItem))
            .isEqualTo(MIME_TYPE_INTERNAL_APP_GROUP)
    }

    @Test
    fun testGetInternalMimeTypeForItem_returnsNullForUnsupportedItemTypes() {
        val taskItem = ItemInfo().apply { itemType = ITEM_TYPE_TASK }
        assertThat(BaseItemDragListener.getInternalMimeTypeForItem(taskItem)).isNull()
    }

    private fun testDragStartPropagatesIsMouseDrag(source: Int?, expectIsMouseDrag: Boolean) {
        val clipDescription = mock<ClipDescription>()
        val event = mock<DragEvent>()
        val options = argumentCaptor<DragOptions>()

        whenever(apiWrapper.getInputSource(event)).thenReturn(source)
        whenever(clipDescription.hasMimeType(any<String>())).thenReturn(true)
        whenever(event.action).thenReturn(DragEvent.ACTION_DRAG_STARTED)
        whenever(event.clipDescription).thenReturn(clipDescription)

        listener.onDrag(event)

        verify(startDragCallback).invoke(options.capture())
        assertThat(options.firstValue.isMouseDrag).isEqualTo(expectIsMouseDrag)
    }

    private class TestBaseItemDragListener(private val startDragCallback: (DragOptions) -> Unit) :
        BaseItemDragListener<TestActivityContext>(Rect(), 0, 0) {
        override fun startDrag(
            previewRect: Rect,
            previewBitmapWidth: Int,
            previewViewWidth: Int,
            screenPos: Point,
            options: DragOptions,
        ) {
            startDragCallback.invoke(options)
        }
    }
}
