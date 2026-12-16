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

package com.android.launcher3.organizer.domain.interactor

import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem

/**
 * A [ItemInfoClassifier] that delegates to multiple other classifiers and aggregates their results.
 */
class CompositeClassifier(private val classifiers: List<ItemInfoClassifier>) : ItemInfoClassifier {

    override suspend fun classify(
        items: List<ItemInfo>,
        topics: List<Topic>,
    ): List<TopicClassifiedItem> {
        return classifiers.flatMap { it.classify(items, topics) }
    }
}
