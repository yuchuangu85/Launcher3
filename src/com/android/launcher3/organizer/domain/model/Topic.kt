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

package com.android.launcher3.organizer.domain.model

import android.content.Context
import androidx.annotation.StringRes

/**
 * Data class representing a topic with a stable ID, a localized label resource, and a description.
 *
 * @param id the stable, language-independent ID of the topic.
 * @param labelRes the localized string resource for the topic's display name.
 * @param descriptionRes the localized string resource for a description of the topic.
 * @param isSpecialTopic true if this topic is a special, system-defined topic, false otherwise.
 */
data class Topic(
    val id: String,
    @StringRes val labelRes: Int,
    @StringRes val descriptionRes: Int = 0,
    val isSpecialTopic: Boolean = false,
    val labelText: String? = null,
    val descriptionText: String? = null,
    val isDynamic: Boolean = false,
) {
    companion object {
        /** Returns the resolved display label for the given topic. */
        @JvmStatic
        fun getLabel(context: Context, topic: Topic): String =
            if (topic.labelRes != 0) context.getString(topic.labelRes) else (topic.labelText ?: "")

        /** Returns the resolved description for the given topic. */
        @JvmStatic
        fun getDescription(context: Context, topic: Topic): String =
            if (topic.descriptionRes != 0) context.getString(topic.descriptionRes)
            else (topic.descriptionText ?: "")
    }
}
