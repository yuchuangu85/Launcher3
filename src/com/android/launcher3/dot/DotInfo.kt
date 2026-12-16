/*
 * Copyright (C) 2017 The Android Open Source Project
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

import com.android.launcher3.notification.NotificationKeyData

/**
 * Contains immutable data to be used for a notification dot.
 */
data class DotInfo private constructor(
    val notificationKeys: List<NotificationKeyData>
) {
    val notificationCount: Int by lazy {
        notificationKeys.sumOf { it.count }.coerceAtMost(MAX_COUNT)
    }

    /**
     * Creates a new [Builder] pre-populated with this [DotInfo]'s state.
     */
    fun toBuilder(): Builder = Builder(this)

    /**
     * Builder for creating immutable [DotInfo] instances.
     */
    class Builder @JvmOverloads constructor(
        dotInfo: DotInfo? = null
    ) {
        private val notificationKeyMap: MutableMap<String, NotificationKeyData> =
            dotInfo?.notificationKeys?.associateByTo(mutableMapOf()) { it.notificationKey }
                ?: mutableMapOf()

        constructor(keys: List<NotificationKeyData>) : this(DotInfo(keys))

        /**
         * @return whether the notification was added or its count changed.
         */
        fun addOrUpdateNotificationKey(notificationKeyData: NotificationKeyData): Boolean {
            val prev =
                notificationKeyMap.put(notificationKeyData.notificationKey, notificationKeyData)
            return prev == null || prev.count != notificationKeyData.count
        }

        /**
         * @return whether the notification was removed (false if it didn't exist).
         */
        fun removeNotificationKey(notificationKeyData: NotificationKeyData): Boolean {
            return notificationKeyMap.remove(notificationKeyData.notificationKey) != null
        }

        fun build(): DotInfo = DotInfo(notificationKeyMap.values.toList())
    }

    companion object {
        const val MAX_COUNT: Int = 999
    }
}
