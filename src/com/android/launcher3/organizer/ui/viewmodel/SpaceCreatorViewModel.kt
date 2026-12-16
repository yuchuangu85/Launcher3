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

import android.app.WallpaperColors
import android.content.Context
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings
import com.android.launcher3.concurrent.annotations.LightweightBackgroundContext
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_CLASSIFICATION_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_ADDED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_CHOOSER_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_SURFACED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_PERSIST_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_TOPICS_COUNT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_TOPIC_SURFACED
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.organizer.OrganizerScope
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.data.repository.DeviceProfileRepository
import com.android.launcher3.organizer.data.repository.WallpaperRepository
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepository
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.interactor.TopicProvider
import com.android.launcher3.organizer.domain.model.TemplateArchetype
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import com.android.launcher3.util.OnColorHintListener
import com.android.launcher3.util.WallpaperColorHints
import com.android.launcher3.widget.DatabaseWidgetPreviewLoader
import com.android.launcher3.widgetpicker.shared.model.WidgetId
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OrganizerScope
class SpaceCreatorViewModel
@Inject
constructor(
    idp: InvariantDeviceProfile,
    creationSessionFactory: CreationSession.Factory,
    val widgetsRepository: WidgetPreviewRepository,
    private val wallpaperRepository: WallpaperRepository,
    private val deviceProfileRepository: DeviceProfileRepository,
    @LightweightBackgroundContext(priority = UI)
    private val lightweightBackgroundContext: CoroutineContext,
    private val modelWriter: IModelWriter,
    private val organizerTransactionContextFactory: OrganizerTransactionContext.Factory,
    private val topicProvider: TopicProvider,
    @ApplicationContext private val context: Context,
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory,
    private val sessionInstanceId: InstanceId,
    private val wallpaperColorHints: WallpaperColorHints,
) : ViewModel() {
    private val statsLogManager =
        statsLogManagerFactory.create(context).withDefaultInstanceId(sessionInstanceId)

    private val colorHintListener =
        object : OnColorHintListener {
            override fun onColorHintsChanged(colorHints: Int) {
                val supportsDarkText = (colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT) != 0
                chooseLayoutState = chooseLayoutState.copy(isWorkspaceDarkText = supportsDarkText)
            }
        }

    var chooseLayoutState: ChooseLayoutState by
        mutableStateOf(
            ChooseLayoutState(
                chooseLayoutGridSize = ChooseLayoutGridSize(idp.numColumns, idp.numRows)
            )
        )
        private set

    private val _createScreenState = MutableStateFlow(CreateScreenState())
    val createScreenState: StateFlow<CreateScreenState> = _createScreenState.asStateFlow()

    private val screenCreationSession =
        creationSessionFactory.createSession(CreationSession.SessionType.SCREEN)

    private var classifiedItems: List<TopicClassifiedItem> = emptyList()
    private var activeTopic: Topic? = null
    private var generatedArchetypeIds: List<TemplateArchetype> = emptyList()

    var loadingClassification by mutableStateOf(true)
        private set

    var loadingGeneration by mutableStateOf(false)
        private set

    init {
        statsLogManager.logger().log(LAUNCHER_SPACE_CREATOR_ENTER)

        viewModelScope.launch {
            wallpaperRepository.wallpaper.collect { bitmap ->
                chooseLayoutState = chooseLayoutState.copy(wallpaper = bitmap?.asImageBitmap())
            }
        }

        viewModelScope.launch(lightweightBackgroundContext) {
            wallpaperRepository.refreshWallpaper()

            wallpaperColorHints.registerOnColorHintsChangedListener(colorHintListener)
            colorHintListener.onColorHintsChanged(wallpaperColorHints.hints)

            updateGridSize(ChooseLayoutGridSize(idp.numColumns, idp.numRows))
            loadingClassification = true
            val availableTopics = topicProvider.getTopics()
            classifiedItems = screenCreationSession.startClassification()
            val topicIcons =
                classifiedItems
                    .filter { it.itemInfo is AppInfo }
                    .groupBy({ it.topic }, { (it.itemInfo as AppInfo).bitmap.icon })

            val appsCountByTopic =
                classifiedItems
                    .filter { it.itemInfo is AppInfo }
                    .groupingBy { it.topic }
                    .eachCount()
            val widgetsCountByTopic =
                classifiedItems
                    .filter { it.itemInfo is LauncherAppWidgetInfo }
                    .groupingBy { it.topic }
                    .eachCount()
            val topicDataList =
                availableTopics
                    .mapNotNull { topic ->
                        val count = appsCountByTopic[topic] ?: 0
                        if (count >= idp.numColumns) {
                            TopicData(topic, topicIcons[topic] ?: emptyList())
                        } else {
                            null
                        }
                    }
                    .sortedByDescending { it.topic.isSpecialTopic }
            updateState(topicDataList)
            loadingClassification = false

            launch {
                deviceProfileRepository.deviceProfile.collect { profile ->
                    val workspaceProfile = profile?.workspaceProfile ?: return@collect
                    chooseLayoutState =
                        chooseLayoutState.copy(
                            cellSize = workspaceProfile.cellSize,
                            widgetPadding = workspaceProfile.widgetPadding,
                            cellLayoutBorderSpacePxX = workspaceProfile.cellLayoutBorderSpacePx.x,
                            cellLayoutBorderSpacePxY = workspaceProfile.cellLayoutBorderSpacePx.y,
                            cellAspectRatio =
                                workspaceProfile.cellWidthPx.toFloat() /
                                    workspaceProfile.cellHeightPx.toFloat(),
                            topInsetPx = profile.insets.top,
                            bottomInsetPx = profile.insets.bottom,
                        )
                }
            }

            statsLogManager
                .logger()
                .withCardinality(topicDataList.size)
                .log(LAUNCHER_SPACE_CREATOR_TOPICS_COUNT)

            topicDataList.forEach { topicData ->
                val topic = topicData.topic
                val widgetsCount = widgetsCountByTopic[topic] ?: 0
                statsLogManager
                    .logger()
                    .withTopicId(topic.id)
                    .withTopicAppsCount(topicData.icons.size)
                    .withTopicWidgetsCount(widgetsCount)
                    .log(LAUNCHER_SPACE_CREATOR_TOPIC_SURFACED)
            }

            if (topicDataList.isEmpty()) {
                statsLogManager.logger().log(LAUNCHER_SPACE_CREATOR_CLASSIFICATION_FAILED)
            }
        }
    }

    /**
     * Update the state with new topics and icons.
     *
     * @param topics The new list of topics.
     */
    private fun updateState(topics: List<TopicData>) {
        _createScreenState.value = _createScreenState.value.copy(topics = topics)
    }

    /**
     * Generates layouts for the selected topic and updates the state.
     *
     * @param topic The selected topic.
     */
    fun prepareLayoutsForTopic(topic: Topic) {
        activeTopic = topic
        viewModelScope.launch(lightweightBackgroundContext) {
            loadingGeneration = true
            val result = screenCreationSession.startGeneration(classifiedItems, listOf(topic))
            if (result is CreationSession.GenerationResult.Screens) {
                updateLayouts(result.pages, result.tailoredPageIndices)
                generatedArchetypeIds = result.archetypeIds

                statsLogManager
                    .logger()
                    .withTopicId(topic.id)
                    .withCardinality(result.pages.size)
                    .log(LAUNCHER_SPACE_CREATOR_LAYOUT_CHOOSER_ENTER)

                for (i in result.pages.indices) {
                    val page = result.pages[i]
                    val archetype = result.archetypeIds.getOrNull(i) ?: TemplateArchetype.UNKNOWN
                    val archetypeId = archetype.name
                    val appsCount = page.count {
                        it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                    }
                    val widgetsCount = page.count {
                        it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
                    }

                    statsLogManager
                        .logger()
                        .withTopicId(topic.id)
                        .withTopicAppsCount(appsCount)
                        .withTopicWidgetsCount(widgetsCount)
                        .withLayoutArchetypeId(archetypeId)
                        .log(LAUNCHER_SPACE_CREATOR_LAYOUT_SURFACED)
                }
            }
            loadingGeneration = false
        }
    }

    /**
     * Set to keep track of the currently selected Layout.
     *
     * @param index The index of the selected layout.
     */
    fun setSelectedLayout(index: Int) {
        chooseLayoutState = chooseLayoutState.copy(selectedLayout = index)
    }

    /** Update the Layouts to be shown. Each list is a different page. */
    fun updateLayouts(items: List<List<ItemInfo>>, tailoredPageIndices: List<Int> = emptyList()) {
        chooseLayoutState =
            chooseLayoutState.copy(layouts = items, tailoredPageIndices = tailoredPageIndices)
    }

    /** Update the [ChooseLayoutGridSize] for the chooseLayoutState. */
    fun updateGridSize(chooseLayoutGridSize: ChooseLayoutGridSize) {
        chooseLayoutState = chooseLayoutState.copy(chooseLayoutGridSize = chooseLayoutGridSize)
    }

    /** Persists the currently selected layout to the workspace database. */
    fun addSelectedLayoutToWorkspace() {
        viewModelScope.launch(lightweightBackgroundContext) {
            val selectedLayoutIndex = chooseLayoutState.selectedLayout
            val itemsInScreen =
                chooseLayoutState.layouts.getOrNull(selectedLayoutIndex) ?: return@launch
            persistAndBindScreen(itemsInScreen, selectedLayoutIndex)
        }
    }

    @WorkerThread
    private suspend fun persistAndBindScreen(
        itemsInScreen: List<ItemInfo>,
        selectedLayoutIndex: Int,
    ) {
        withContext(NonCancellable) {
            try {
                modelWriter.scheduleTransactionSuspending { context ->
                    organizerTransactionContextFactory.create(context).addScreen(itemsInScreen)
                }

                val appsCount = itemsInScreen.count {
                    it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                }
                val widgetsCount = itemsInScreen.count {
                    it.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET
                }

                val archetype =
                    generatedArchetypeIds.getOrNull(selectedLayoutIndex)
                        ?: TemplateArchetype.UNKNOWN
                val archetypeId = archetype.name

                statsLogManager
                    .logger()
                    .withTopicId(activeTopic?.id ?: "")
                    .withTopicAppsCount(appsCount)
                    .withTopicWidgetsCount(widgetsCount)
                    .withLayoutArchetypeId(archetypeId)
                    .log(LAUNCHER_SPACE_CREATOR_LAYOUT_ADDED)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to persist screen", e)
                statsLogManager.logger().log(LAUNCHER_SPACE_CREATOR_PERSIST_FAILED)
            }
        }
    }

    /**
     * Obtain the [WidgetPreviewInfo] for a given WidgetId. This data is used to render
     * WidgetPreviews
     */
    suspend fun getWidgetPreviewInfo(id: WidgetId): DatabaseWidgetPreviewLoader.WidgetPreviewInfo? {
        return widgetsRepository.getWidgetPreviewInfo(id)
    }

    override fun onCleared() {
        super.onCleared()
        wallpaperColorHints.unregisterOnColorsChangedListener(colorHintListener)
    }

    companion object {
        private const val TAG = "SpaceCreatorViewModel"
    }
}
