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

import android.Manifest
import android.content.Context
import android.graphics.Point
import androidx.annotation.RequiresPermission
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.repository.AppsListRepository
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepository
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import com.android.launcher3.organizer.domain.model.Template
import com.android.launcher3.organizer.domain.model.TemplateArchetype
import com.android.launcher3.organizer.domain.model.TemplateGenerationParams
import javax.inject.Inject

/**
 * A [CreationSession] that handles the generation of new workspace screens.
 *
 * This session uses a combination of classifiers to categorize apps into topics and then uses a
 * template-based approach to arrange items on new screens.
 *
 * @param context The application context.
 * @param appsListRepository Repository for retrieving the list of installed applications.
 * @param idp The invariant device profile used to get screen layout.
 * @param classifier Classifier that categorizes apps into topics.
 * @param topicProvider Provider for the list of potential topics.
 */
class ScreenCreationSession
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val appsListRepository: AppsListRepository,
    private val widgetPreviewRepository: WidgetPreviewRepository,
    private val idp: InvariantDeviceProfile,
    private val classifier: ItemInfoClassifier,
    private val topicProvider: TopicProvider,
    private val templateGenerator: TemplateGenerator,
    private val placer: Placer,
) : CreationSession {

    /**
     * Categorizes apps using both usage statistics and system categories.
     *
     * This method includes a blocking call to fetch available widgets.
     *
     * Classification results are stored internally for use in [startGeneration].
     */
    @RequiresPermission(Manifest.permission.PACKAGE_USAGE_STATS)
    override suspend fun startClassification(): List<TopicClassifiedItem> {
        val apps = appsListRepository.appsListStateRef.value.apps.toList()
        val topics = topicProvider.getTopics()

        val classifiedApps = classifier.classify(items = apps, topics = topics)
        val packageToTopics =
            classifiedApps.groupBy({ it.itemInfo.targetComponent?.packageName }, { it.topic })
        val widgets =
            widgetPreviewRepository.getAvailableWidgets().flatMap { widgetInfo ->
                val pkg = widgetInfo.provider.packageName
                val topicsForPkg = packageToTopics[pkg] ?: return@flatMap emptyList<TopicClassifiedItem>()

                topicsForPkg.map { topic ->
                    val widgetItem =
                        LauncherAppWidgetInfo(/* appWidgetId= */ -1, /* providerInfo= */ widgetInfo)
                            .apply {
                                spanX = widgetInfo.spanX
                                spanY = widgetInfo.spanY
                            }
                    TopicClassifiedItem(widgetItem, topic)
                }
            }

        return classifiedApps + widgets
    }

    /**
     * Generates a set of workspace screens for the [selectedTopics].
     *
     * It uses [PresetTemplateGenerator] to create layout templates and [HeuristicScreenPlacer] to
     * fill those templates with the classified items.
     *
     * @param selectedTopics The list of topic objects selected by the user for generation.
     */
    override suspend fun startGeneration(
        classifiedItems: List<TopicClassifiedItem>,
        selectedTopics: List<Topic>
    ): CreationSession.GenerationResult {
        val selectedTopicSet = selectedTopics.toSet()
        val filteredItems = classifiedItems.filter { it.topic in selectedTopicSet }

        val availableWidgetSpans = filteredItems
            .filter { it.itemInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPWIDGET }
            .map { it.itemInfo.spanX to it.itemInfo.spanY }

        val availableAppCount = filteredItems
            .count { it.itemInfo.itemType == LauncherSettings.Favorites.ITEM_TYPE_APPLICATION }

        val topicId = selectedTopics.firstOrNull()?.id ?: ""
        val templates =
            templateGenerator.generateTemplates(
                TemplateGenerationParams(
                    n = NUM_PAGES_TO_GENERATE,
                    gridSize = Point(idp.numColumns, idp.numRows),
                    availableWidgetSpans = availableWidgetSpans,
                    availableAppCount = availableAppCount,
                    topicId = topicId,
                )
            )
        val pages = placer.place(filteredItems, templates)
        val tailoredPageIndices = templates.mapIndexedNotNull { index, template ->
            if (template.archetype == TemplateArchetype.TAILORED) index else null
        }
        return CreationSession.GenerationResult.Screens(
            pages = pages,
            tailoredPageIndices = tailoredPageIndices,
            archetypeIds = templates.map { it.archetype }
        )
    }

    override suspend fun cancelSession() {
        TODO("Not yet implemented")
    }

    companion object {
        private const val NUM_PAGES_TO_GENERATE = 3
    }
}
