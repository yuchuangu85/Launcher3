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

package com.android.launcher3.dot

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.notification.NotificationKeyData
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class DotInfoTest {

    @Test
    fun addAndRemoveNotificationKey_updatesCountAndState() {
        val builder = DotInfo.Builder()
        val notifData1 = NotificationKeyData("key1")

        val added = builder.addOrUpdateNotificationKey(notifData1)
        assertThat(added).isTrue()

        val dotWith1 = builder.build()
        assertThat(dotWith1.notificationKeys).containsExactly(notifData1)
        assertThat(dotWith1.notificationCount).isEqualTo(1)

        val builder2 = dotWith1.toBuilder()
        val removed = builder2.removeNotificationKey(notifData1)
        assertThat(removed).isTrue()

        val emptyDot = builder2.build()
        assertThat(emptyDot.notificationKeys).isEmpty()
        assertThat(emptyDot.notificationCount).isEqualTo(0)
    }

    @Test
    fun addOrUpdateNotificationKey_withCountGreaterThanOne_sumsCountsCorrectly() {
        val builder = DotInfo.Builder()
        val notifData1 = NotificationKeyData("key1").apply { count = 3 }
        val notifData2 = NotificationKeyData("key2").apply { count = 5 }

        builder.addOrUpdateNotificationKey(notifData1)
        builder.addOrUpdateNotificationKey(notifData2)

        val dot = builder.build()
        assertThat(dot.notificationCount).isEqualTo(8)
    }

    @Test
    fun addOrUpdateNotificationKey_withDifferentCount_returnsTrueAndUpdatesCount() {
        val builder = DotInfo.Builder()
        val notifData1 = NotificationKeyData("key1").apply { count = 2 }
        builder.addOrUpdateNotificationKey(notifData1)

        val notifData1Updated = NotificationKeyData("key1").apply { count = 7 }
        val updated = builder.addOrUpdateNotificationKey(notifData1Updated)

        assertThat(updated).isTrue()
        val dot = builder.build()
        assertThat(dot.notificationCount).isEqualTo(7)
    }

    @Test
    fun addOrUpdateNotificationKey_sameCount_returnsFalse() {
        val builder = DotInfo.Builder()
        val notifData1 = NotificationKeyData("key1").apply { count = 4 }
        builder.addOrUpdateNotificationKey(notifData1)

        val notifData1Same = NotificationKeyData("key1").apply { count = 4 }
        val updated = builder.addOrUpdateNotificationKey(notifData1Same)

        assertThat(updated).isFalse()
        val dot = builder.build()
        assertThat(dot.notificationCount).isEqualTo(4)
        assertThat(dot.notificationKeys.size).isEqualTo(1)
    }

    @Test
    fun removeNotificationKey_nonExistent_returnsFalse() {
        val notifData1 = NotificationKeyData("key1")
        val dotWith1 = DotInfo.Builder().apply { addOrUpdateNotificationKey(notifData1) }.build()

        val builder = dotWith1.toBuilder()
        val notifData2 = NotificationKeyData("key2")
        val removed = builder.removeNotificationKey(notifData2)

        assertThat(removed).isFalse()
        val unchangedDot = builder.build()
        assertThat(unchangedDot.notificationKeys.size).isEqualTo(1)
        assertThat(unchangedDot.notificationCount).isEqualTo(1)
    }

    @Test
    fun getNotificationCount_capsAtMaxCount() {
        val builder = DotInfo.Builder()
        val notifData = NotificationKeyData("key1").apply { count = 1500 }
        builder.addOrUpdateNotificationKey(notifData)
        val dot = builder.build()

        assertThat(dot.notificationCount).isEqualTo(DotInfo.MAX_COUNT)
    }

    @Test
    fun notificationKeys_isUnmodifiableList() {
        val notifData = NotificationKeyData("key1")
        val dot = DotInfo.Builder().apply { addOrUpdateNotificationKey(notifData) }.build()

        assertThrows(UnsupportedOperationException::class.java) {
            (dot.notificationKeys as MutableList).add(NotificationKeyData("key2"))
        }
    }
}
