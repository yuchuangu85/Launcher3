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

import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.lifecycle.ViewModel
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.InstanceId

import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPICS_COUNT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_COMPLETED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_PERSIST_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPIC_SELECTED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPIC_SURFACED
import androidx.lifecycle.viewModelScope
import com.android.launcher3.concurrent.annotations.LightweightBackgroundContext
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.interactor.TopicProvider
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import com.android.launcher3.util.SimpleBlurHelper
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext

class FolderCreatorViewModel
@Inject
constructor(
    creationSessionFactory: CreationSession.Factory,
    @LightweightBackgroundContext(priority = UI)
    private val lightweightBackgroundContext: CoroutineContext,
    private val modelWriter: IModelWriter,
    private val organizerTransactionContextFactory: OrganizerTransactionContext.Factory,
    private val topicProvider: TopicProvider,
    val blurHelper: SimpleBlurHelper,
    @ApplicationContext private val context: Context,
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory,
    private val sessionInstanceId: InstanceId,
) : ViewModel() {
    private val statsLogManager = statsLogManagerFactory.create(context)
        .withDefaultInstanceId(sessionInstanceId)

    private val _state = MutableStateFlow(FolderCreatorState())
    val state: StateFlow<FolderCreatorState> = _state.asStateFlow()

    private val folderCreationSession =
        creationSessionFactory.createSession(CreationSession.SessionType.FOLDER)

    private var classifiedItems: List<TopicClassifiedItem> = emptyList()

    init {
        statsLogManager.logger().log(LAUNCHER_FOLDER_CREATOR_ENTER)
        viewModelScope.launch(lightweightBackgroundContext) {
            _state.value = _state.value.copy(isLoading = true)
            try {
                val availableTopics = topicProvider.getTopics()
                classifiedItems = folderCreationSession.startClassification()
                val topicIcons =
                    classifiedItems
                        .filter { it.itemInfo is AppInfo }
                        .groupBy({ it.topic }, { (it.itemInfo as AppInfo).bitmap.icon })

                val topicDataList =
                    availableTopics
                        .map { topic -> FolderTopicData(topic, topicIcons[topic] ?: emptyList()) }
                        .filter { it.icons.size >= 2 }
                        .sortedWith(
                            compareByDescending<FolderTopicData> { it.topic.isSpecialTopic }
                                .thenByDescending { it.icons.size }
                        )
                        .take(6)
                updateState(topicDataList)

                statsLogManager.logger()
                    .withCardinality(topicDataList.size)
                    .log(LAUNCHER_FOLDER_CREATOR_TOPICS_COUNT)

                topicDataList.forEach { topicData ->
                    statsLogManager.logger()
                        .withTopicId(topicData.topic.id)
                        .withTopicAppsCount(topicData.icons.size)
                        .log(LAUNCHER_FOLDER_CREATOR_TOPIC_SURFACED)
                }

                if (topicDataList.isEmpty()) {
                    statsLogManager.logger().log(LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to load topics or classify items", e)
                _state.value = _state.value.copy(isLoading = false)
                statsLogManager.logger().log(LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED)
            }
        }
    }

    /**
     * Update the state with new topics and icons.
     *
     * @param topics The new list of topics.
     */
    private fun updateState(topics: List<FolderTopicData>) {
        _state.value = _state.value.copy(topics = topics, isLoading = false)
    }

    /**
     * Toggles the selection of a topic.
     *
     * @param topic The topic to toggle.
     */
    fun toggleSelection(topic: Topic) {
        val currentSelected = _state.value.selectedTopics
        val newSelected =
            if (currentSelected.contains(topic)) {
                currentSelected - topic
            } else {
                currentSelected + topic
            }
        _state.value = _state.value.copy(selectedTopics = newSelected)
    }

    /** Toggles the remove duplicates option. */
    fun toggleRemoveDuplicates() {
        _state.value = _state.value.copy(removeDuplicates = !_state.value.removeDuplicates)
    }

    /**
     * Generates a list of folders based on the selected topics.
     *
     * @param selectedTopics The list of topics selected by the user.
     */
    fun generateFolders(selectedTopics: List<Topic>) {
        viewModelScope.launch(lightweightBackgroundContext) {
            val result = folderCreationSession.startGeneration(classifiedItems, selectedTopics)

            if (result is CreationSession.GenerationResult.Folders) {
                persistAndBindFolders(result.folders, selectedTopics)
            }
        }
    }

    @WorkerThread
    private suspend fun persistAndBindFolders(
        folders: List<FolderInfo>,
        selectedTopics: List<Topic>
    ) {
        withContext(NonCancellable) {
            try {
                modelWriter.scheduleTransactionSuspending { context ->
                    organizerTransactionContextFactory
                        .create(context)
                        .addFolders(folders, state.value.removeDuplicates)
                }

                statsLogManager.logger()
                    .withFolderCreatorRemoveDuplicates(state.value.removeDuplicates)
                    .withCardinality(selectedTopics.size)
                    .log(LAUNCHER_FOLDER_CREATOR_COMPLETED)

                selectedTopics.forEach { topic ->
                    val appsCount = classifiedItems.count { it.topic == topic }
                    statsLogManager.logger()
                        .withTopicId(topic.id)
                        .withTopicAppsCount(appsCount)
                        .log(LAUNCHER_FOLDER_CREATOR_TOPIC_SELECTED)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist folders", e)
                statsLogManager.logger().log(LAUNCHER_FOLDER_CREATOR_PERSIST_FAILED)
            }
        }
    }

    companion object {
        private const val TAG = "FolderCreatorViewModel"
    }
}
