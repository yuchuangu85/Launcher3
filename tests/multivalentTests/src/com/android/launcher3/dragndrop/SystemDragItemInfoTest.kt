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

import android.view.KeyEvent
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_SYSTEM_DRAG
import com.android.launcher3.util.LauncherMultivalentJUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

/** Tests for {@link SystemDragItemInfo}. */
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
class SystemDragItemInfoTest {

    @Test
    fun testClone() {
        val original = SystemDragItemInfo()
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_SYSTEM_DRAG
        original.metaState = KeyEvent.META_CTRL_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        original.title = "Title"

        // Verify [original] can be cloned.
        val clone = original.clone() as SystemDragItemInfo
        assertEquals(original.clipDescription, clone.clipDescription)
        assertEquals(original.itemType, clone.itemType)
        assertEquals(original.itemTypeHint, clone.itemTypeHint)
        assertEquals(original.metaState, clone.metaState)
        assertEquals(original.payload, clone.payload)
        assertEquals(original.title, clone.title)

        // Verify modifying [original] does not modify [clone].
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FILE
        original.metaState = KeyEvent.META_META_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertNotEquals(original.clipDescription, clone.clipDescription)
        assertNotEquals(original.itemTypeHint, clone.itemTypeHint)
        assertNotEquals(original.metaState, clone.metaState)
        assertNotEquals(original.payload, clone.payload)

        // Verify modifying [clone] does not modify [original].
        clone.clipDescription = mock()
        clone.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FOLDER
        clone.metaState = KeyEvent.META_SHIFT_ON
        clone.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertNotEquals(clone.clipDescription, original.clipDescription)
        assertNotEquals(clone.itemTypeHint, original.itemTypeHint)
        assertNotEquals(clone.metaState, original.metaState)
        assertNotEquals(clone.payload, original.payload)
    }

    @Test
    fun testCopyFrom() {
        val original = SystemDragItemInfo()
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_SYSTEM_DRAG
        original.metaState = KeyEvent.META_CTRL_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        original.title = "Title"

        // Verify [original] can be copied.
        val copy = SystemDragItemInfo().apply { copyFrom(original) }
        assertEquals(original.clipDescription, copy.clipDescription)
        assertEquals(original.itemType, copy.itemType)
        assertEquals(original.itemTypeHint, copy.itemTypeHint)
        assertEquals(original.metaState, copy.metaState)
        assertEquals(original.payload, copy.payload)
        assertEquals(original.title, copy.title)

        // Verify modifying [original] does not modify [copy].
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FILE
        original.metaState = KeyEvent.META_META_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertNotEquals(original.clipDescription, copy.clipDescription)
        assertNotEquals(original.itemTypeHint, copy.itemTypeHint)
        assertNotEquals(original.metaState, copy.metaState)
        assertNotEquals(original.payload, copy.payload)

        // Verify modifying [copy] does not modify [original].
        copy.clipDescription = mock()
        copy.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FOLDER
        copy.metaState = KeyEvent.META_SHIFT_ON
        copy.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertNotEquals(copy.clipDescription, original.clipDescription)
        assertNotEquals(copy.itemTypeHint, original.itemTypeHint)
        assertNotEquals(copy.metaState, original.metaState)
        assertNotEquals(copy.payload, original.payload)
    }

    @Test
    fun testEmptyPayloadIsNotAcceptable() {
        assertFalse(SystemDragItemInfo.EmptyPayload.isAcceptable())
    }

    @Test
    fun testItemInfoPayloadIsAcceptable() {
        assertTrue(SystemDragItemInfo.ItemInfoPayload(mock()).isAcceptable())
    }

    @Test
    fun testMakeShallowCopy() {
        val original = SystemDragItemInfo()
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_SYSTEM_DRAG
        original.metaState = KeyEvent.META_CTRL_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        original.title = "Title"

        // Verify [original] can be shallow copied.
        val shallowCopy = original.makeShallowCopy() as SystemDragItemInfo
        assertEquals(original.clipDescription, shallowCopy.clipDescription)
        assertEquals(original.itemType, shallowCopy.itemType)
        assertEquals(original.itemTypeHint, shallowCopy.itemTypeHint)
        assertEquals(original.metaState, shallowCopy.metaState)
        assertEquals(original.payload, shallowCopy.payload)
        assertEquals(original.title, shallowCopy.title)

        // Verify modifying [original] modifies [shallowCopy].
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FILE
        original.metaState = KeyEvent.META_META_ON
        original.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertEquals(original.clipDescription, shallowCopy.clipDescription)
        assertEquals(original.itemTypeHint, shallowCopy.itemTypeHint)
        assertEquals(original.metaState, shallowCopy.metaState)
        assertEquals(original.payload, shallowCopy.payload)

        // Verify modifying [shallowCopy] modifies [original].
        original.clipDescription = mock()
        original.itemTypeHint = ITEM_TYPE_FILE_SYSTEM_FOLDER
        original.metaState = KeyEvent.META_SHIFT_ON
        shallowCopy.payload = mock<SystemDragItemInfo.UriListPayload>()
        assertEquals(shallowCopy.clipDescription, original.clipDescription)
        assertEquals(shallowCopy.itemTypeHint, original.itemTypeHint)
        assertEquals(shallowCopy.metaState, original.metaState)
        assertEquals(shallowCopy.payload, original.payload)
    }

    @Test
    fun testUriListPayloadIsAcceptableWhenFullyPopulated() {
        val payload = SystemDragItemInfo.UriListPayload(mock(), listOf(mock()))
        assertTrue(payload.isAcceptable())
    }

    @Test
    fun testUriListPayloadIsNotAcceptableWhenPermissionsAreNull() {
        val payload = SystemDragItemInfo.UriListPayload(null, listOf(mock()))
        assertFalse(payload.isAcceptable())
    }

    @Test
    fun testUriListPayloadIsNotAcceptableWhenUriListIsEmpty() {
        val payload = SystemDragItemInfo.UriListPayload(mock(), emptyList())
        assertFalse(payload.isAcceptable())
    }

    @Test
    fun testUriListPayloadIsNotAcceptableDropWhenUriListIsNull() {
        val payload = SystemDragItemInfo.UriListPayload(mock(), null)
        assertFalse(payload.isAcceptable())
    }
}
