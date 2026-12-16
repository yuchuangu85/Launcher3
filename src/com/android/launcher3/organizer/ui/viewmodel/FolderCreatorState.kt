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

package com.android.launcher3.organizer.ui.viewmodel

import android.graphics.Bitmap
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.model.Topic

/**
 * Data class for topic information.
 *
 * @property topic the [Topic] object.
 * @property icons list of icons associated with the topic.
 */
data class FolderTopicData(val topic: Topic, val icons: List<Bitmap> = emptyList())

/**
 * State for [FolderCreator].
 *
 * @property topics list of topic data.
 * @property selectedTopics list of topics that the user selected
 * @property generatedFolders list of folders, each being a list of [ItemInfo].
 * @property isLoading whether the session is currently loading.
 */
data class FolderCreatorState(
    val topics: List<FolderTopicData> = emptyList(),
    val selectedTopics: Set<Topic> = emptySet(),
    val generatedFolders: CreationSession.GenerationResult? = null,
    val removeDuplicates: Boolean = false,
    val isLoading: Boolean = false,
)
