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

import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.concurrent.annotations.BackgroundContext
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.organizer.domain.interactor.UserSignalProvider
import com.android.launcher3.organizer.domain.model.UserSignal
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext

class WorkspaceSignalProvider @Inject constructor(
    private val homeScreenRepository: HomeScreenRepository,
    private val idp: InvariantDeviceProfile,
    @BackgroundContext private val bgContext: CoroutineContext
) : UserSignalProvider {
    override suspend fun getSignals(): List<UserSignal> = withContext(bgContext) {
        val workspaceData = homeScreenRepository.workspaceState.value
        val screensMap = sortedMapOf<Int, MutableList<String>>()

        workspaceData.forEach { item ->
            if (item.container != Favorites.CONTAINER_DESKTOP) {
                return@forEach
            }
            val typeStr = when (item.itemType) {
                Favorites.ITEM_TYPE_APPLICATION, Favorites.ITEM_TYPE_DEEP_SHORTCUT -> "App"
                Favorites.ITEM_TYPE_FOLDER -> "Folder"
                Favorites.ITEM_TYPE_APPWIDGET, Favorites.ITEM_TYPE_CUSTOM_APPWIDGET -> "Widget ${item.spanX}x${item.spanY}"
                else -> return@forEach
            }

            val itemDesc = "$typeStr at (${item.cellX},${item.cellY})"
            screensMap.getOrPut(item.screenId) { mutableListOf() }.add(itemDesc)
        }

        val serializedLayout = StringBuilder()
        serializedLayout.append("Grid size: ${idp.numColumns}x${idp.numRows}\n")
        for ((screen, items) in screensMap) {
            serializedLayout.append("Screen $screen:\n")
            for (item in items.sorted()) {
                serializedLayout.append("- $item\n")
            }
        }

        listOf(
            UserSignal(
                source = "WorkspaceStyle",
                content = serializedLayout.toString().trim()
            )
        )
    }
}
