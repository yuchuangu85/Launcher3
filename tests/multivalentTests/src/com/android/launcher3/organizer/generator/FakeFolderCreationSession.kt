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

package com.android.launcher3.organizer.generator

import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import kotlinx.coroutines.delay

/** Fake implementation of [CreationSession] for testing purposes. */
class FakeFolderCreationSession : CreationSession {
    var classificationResult: List<TopicClassifiedItem> = emptyList()
    var generationResult: CreationSession.GenerationResult =
        CreationSession.GenerationResult.Folders(emptyList())

    var startClassificationCalled = false
        private set

    var startGenerationCalled = false
        private set

    var lastSelectedTopics: List<Topic>? = null
        private set

    var shouldThrowError = false

    override suspend fun startClassification(): List<TopicClassifiedItem> {
        if (shouldThrowError) {
            throw RuntimeException("Classification failed")
        }
        startClassificationCalled = true
        // Delay is intentional to allow testing the 'isLoading' state in the ViewModel
        // using 'runCurrent()' before classification completes.
        delay(1)
        return classificationResult
    }

    override suspend fun startGeneration(
        classifiedItems: List<TopicClassifiedItem>,
        selectedTopics: List<Topic>,
    ): CreationSession.GenerationResult {
        startGenerationCalled = true
        lastSelectedTopics = selectedTopics
        return generationResult
    }

    override suspend fun cancelSession() {}
}
