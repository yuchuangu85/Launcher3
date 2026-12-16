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

package com.android.launcher3.organizer.data

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.organizer.domain.interactor.ItemInfoClassifier
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import javax.inject.Inject

/**
 * A [ItemInfoClassifier] that uses Android's package manager (via [LauncherApps]) to classify apps
 * based on their system-defined categories.
 *
 * It maps system constants (e.g., [ApplicationInfo.CATEGORY_GAME]) to [Topic] IDs.
 */
class PackageManagerItemInfoClassifier
@Inject
constructor(@ApplicationContext private val context: Context) : ItemInfoClassifier {

    private val launcherApps = context.getSystemService(LauncherApps::class.java)

    /**
     * Resolves the [ApplicationInfo] for each item's intent and extracts its category.
     *
     * @return A list of [TopicClassifiedItem] based on package manager categories.
     */
    override suspend fun classify(
        items: List<ItemInfo>,
        topics: List<Topic>,
    ): List<TopicClassifiedItem> {
        val appItems = items.filter { it.intent != null }
        val widgetItems = items.filterIsInstance<LauncherAppWidgetInfo>()
        val classifiedAppItems =
            appItems.mapNotNull { item ->
                val appInfo =
                    item.intent?.let {
                        launcherApps?.resolveActivity(it, item.user)?.applicationInfo
                    } ?: return@mapNotNull null

                val targetId = getTopicIdForCategory(appInfo.category)
                val categoryTopic =
                    topics.find { it.id == targetId } ?: topics.find { it.id == "OTHER" }

                categoryTopic?.let { TopicClassifiedItem(item, it) }
            }
        val componentNameToTopicMap =
            classifiedAppItems.associateBy { it.itemInfo.targetComponent?.packageName }
        // The widgets get the same topic and score as the app they belong to.
        val classifiedWidgetItems =
            widgetItems.mapNotNull { widget ->
                val classifiedItem =
                    componentNameToTopicMap[widget.targetComponent?.packageName]
                        ?: return@mapNotNull null
                TopicClassifiedItem(widget, classifiedItem.topic)
            }
        return classifiedAppItems + classifiedWidgetItems
    }

    private fun getTopicIdForCategory(category: Int): String {
        return when (category) {
            ApplicationInfo.CATEGORY_GAME -> "GAMES"
            ApplicationInfo.CATEGORY_AUDIO -> "AUDIO"
            ApplicationInfo.CATEGORY_VIDEO -> "VIDEO"
            ApplicationInfo.CATEGORY_IMAGE -> "IMAGE"
            ApplicationInfo.CATEGORY_SOCIAL -> "SOCIAL"
            ApplicationInfo.CATEGORY_NEWS -> "NEWS"
            ApplicationInfo.CATEGORY_MAPS -> "MAPS"
            ApplicationInfo.CATEGORY_PRODUCTIVITY -> "PRODUCTIVITY"
            ApplicationInfo.CATEGORY_ACCESSIBILITY -> "ACCESSIBILITY"
            else -> "OTHER"
        }
    }
}
