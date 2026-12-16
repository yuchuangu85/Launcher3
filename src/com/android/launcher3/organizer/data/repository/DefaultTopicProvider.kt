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

package com.android.launcher3.organizer.data.repository

import androidx.annotation.StringRes
import com.android.launcher3.R
import com.android.launcher3.organizer.domain.interactor.TopicProvider
import com.android.launcher3.organizer.domain.model.Topic
import javax.inject.Inject

/** Provides the default set of topics for classification. */
class DefaultTopicProvider @Inject constructor() : TopicProvider {
    override suspend fun getTopics(): List<Topic> {
        return DefaultTopic.entries.map { Topic(it.name, it.labelRes) }
    }

    private enum class DefaultTopic(@StringRes val labelRes: Int) {
        GAMES(R.string.topic_category_games),
        AUDIO(R.string.topic_category_audio),
        VIDEO(R.string.topic_category_video),
        IMAGE(R.string.topic_category_image),
        SOCIAL(R.string.topic_category_social),
        NEWS(R.string.topic_category_news),
        MAPS(R.string.topic_category_maps),
        PRODUCTIVITY(R.string.topic_category_productivity),
        ACCESSIBILITY(R.string.topic_category_accessibility),
    }
}
