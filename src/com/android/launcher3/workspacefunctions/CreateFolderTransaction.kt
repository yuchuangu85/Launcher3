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
package com.android.launcher3.workspacefunctions

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction
import com.android.launcher3.appfunctions.workspace.provider.InstalledItemsProvider
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.BgDataModel.ModificationSource.ModelTask
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.workspacefunctions.translators.TranslatorRegistry
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/** Concrete implementation of [WorkspaceTransaction] for creating a folder. */
class CreateFolderTransaction
@AssistedInject
constructor(
    @Assisted private val params: CreateFolderParamsSpec,
    private val modelWriterFactory: ModelWriterFactory,
    private val homeScreenRepository: HomeScreenRepository,
    private val workspaceProvider: LauncherWorkspaceProvider,
    private val translators: TranslatorRegistry,
    private val locationResolver: LocationSelectorResolver,
    private val installedAppsProvider: InstalledItemsProvider<LauncherActivityInfo>,
    @ApplicationContext private val context: Context,
) : WorkspaceTransaction {

    override suspend fun execute(): WorkspaceSpec {
        val workspaceData = homeScreenRepository.workspaceState.value
        val resolvedLocation = locationResolver.resolve(params.location, workspaceData, false)
        val apps = installedAppsProvider.getInstalledItems(false)

        val appsMap = apps.associateBy { it.componentName }

        val modelWriter =
            modelWriterFactory.create(
                verifyChanges = true,
                cellPosMapper = CellPosMapper.DEFAULT,
                modificationSource = ModelTask,
                owner = null,
            )

        modelWriter.scheduleTransactionSuspending { transactionContext ->
            val folderItem =
                FolderInfo().apply {
                    title = params.title
                    container = resolvedLocation.container
                    screenId = resolvedLocation.screenId
                    cellX = resolvedLocation.cellX
                    cellY = resolvedLocation.cellY
                }
            transactionContext.addItemToDatabase(folderItem)
            val generatedFolderId = folderItem.id

            params.items.forEachIndexed { index, appSpec ->
                val component = ComponentName(appSpec.packageName, appSpec.className)
                val activityInfo = appsMap[component]
                if (activityInfo != null) {
                    val appItem =
                        WorkspaceItemInfo().apply {
                            user = activityInfo.user
                            intent = AppInfo.makeLaunchIntent(activityInfo)
                            title = activityInfo.label
                            itemType = Favorites.ITEM_TYPE_APPLICATION
                            container = generatedFolderId
                            rank = index
                        }
                    folderItem.add(appItem)
                    transactionContext.addItemToDatabase(appItem)
                }
            }
        }

        val workspace = workspaceProvider.getWorkspace()
        return translators.translate(workspace)
    }

    /** Factory for creating instances of [CreateFolderTransaction]. */
    @AssistedFactory
    interface Factory {
        fun create(params: CreateFolderParamsSpec): CreateFolderTransaction
    }
}
