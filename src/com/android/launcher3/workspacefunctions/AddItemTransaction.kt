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

import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.os.Process
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction
import com.android.launcher3.appfunctions.workspace.canBeInFolder
import com.android.launcher3.appfunctions.workspace.provider.InstalledItemsProvider
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.model.BgDataModel.ModificationSource.ModelTask
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.scheduleTransactionSuspending
import com.android.launcher3.shortcuts.ShortcutRequest
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.android.launcher3.widget.WidgetManagerHelper
import com.android.launcher3.workspacefunctions.translators.TranslatorRegistry
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/** Concrete implementation of a [WorkspaceTransaction] for adding an item. */
class AddItemTransaction
@AssistedInject
constructor(
    @Assisted private val params: AddItemParamsSpec,
    private val modelWriterFactory: ModelWriterFactory,
    private val homeScreenRepository: HomeScreenRepository,
    private val workspaceProvider: LauncherWorkspaceProvider,
    private val translators: TranslatorRegistry,
    private val locationResolver: LocationSelectorResolver,
    private val installedAppsProvider: InstalledItemsProvider<LauncherActivityInfo>,
    private val installedWidgetsProvider: InstalledItemsProvider<LauncherAppWidgetProviderInfo>,
    @ApplicationContext private val context: Context,
    private val widgetHolderFactory: WidgetHolderFactory,
) : WorkspaceTransaction {

    override suspend fun execute(): WorkspaceSpec {
        val workspaceData = homeScreenRepository.workspaceState.value
        val resolvedLocation =
            locationResolver.resolve(params.location, workspaceData, params.item.canBeInFolder)

        val itemToAdd = resolveItemToAdd(params.item)

        if (itemToAdd != null) {
            val modelWriter =
                modelWriterFactory.create(
                    verifyChanges = true,
                    cellPosMapper = CellPosMapper.DEFAULT,
                    modificationSource = ModelTask,
                    owner = null,
                )

            modelWriter.scheduleTransactionSuspending { context ->
                itemToAdd.container = resolvedLocation.container
                itemToAdd.screenId = resolvedLocation.screenId

                if (resolvedLocation.container > 0) { // It's a folder ID
                    val itemsInFolder =
                        workspaceData.filter { it.container == resolvedLocation.container }
                    itemToAdd.rank = itemsInFolder.size
                    itemToAdd.cellX = -1
                    itemToAdd.cellY = -1
                } else {
                    itemToAdd.cellX = resolvedLocation.cellX
                    itemToAdd.cellY = resolvedLocation.cellY
                }

                context.addItemToDatabase(itemToAdd)
            }
        }

        val workspace = workspaceProvider.getWorkspace()
        return translators.translate(workspace)
    }

    private suspend fun resolveItemToAdd(spec: UnplacedItemSpec): ItemInfo? {
        return when {
            spec.items != null -> createFolderItem(spec)
            spec.shortcutId != null -> createDeepShortcutItem(spec)
            spec.spanX != null || spec.spanY != null -> createWidgetItem(spec)
            else -> createAppItem(spec)
        }
    }

    private suspend fun createAppItem(spec: UnplacedItemSpec): WorkspaceItemInfo? {
        val apps = installedAppsProvider.getInstalledItems(false)
        val activityInfo =
            apps.find {
                if (spec.packageName != null && spec.className != null) {
                    it.componentName.packageName == spec.packageName &&
                        it.componentName.className == spec.className
                } else if (spec.appLabel != null) {
                    it.label.toString().equals(spec.appLabel, ignoreCase = true)
                } else {
                    false
                }
            }
        return activityInfo?.let {
            WorkspaceItemInfo().apply {
                user = it.user
                intent = AppInfo.makeLaunchIntent(it)
                title = it.label
                itemType = Favorites.ITEM_TYPE_APPLICATION
            }
        }
    }

    private suspend fun createDeepShortcutItem(spec: UnplacedItemSpec): WorkspaceItemInfo? {
        val shortcutId = spec.shortcutId ?: return null
        val packageName = spec.packageName ?: return null
        val user = Process.myUserHandle()

        val queryResult =
            ShortcutRequest(context, user)
                .forPackage(packageName, shortcutId)
                .query(ShortcutRequest.ALL)

        val shortcutInfo = queryResult.firstOrNull() ?: return null

        return WorkspaceItemInfo(shortcutInfo, context)
    }

    private suspend fun createWidgetItem(spec: UnplacedItemSpec): LauncherAppWidgetInfo? {
        val widgets = installedWidgetsProvider.getInstalledItems(false)
        val providerInfo =
            widgets.find {
                it.provider.packageName == spec.packageName &&
                    it.provider.className == spec.className
            }
        return providerInfo?.let {
            val appWidgetId = widgetHolderFactory.newInstance(context).allocateAppWidgetId()
            val bound = WidgetManagerHelper(context).bindAppWidgetIdIfAllowed(appWidgetId, it, null)
            if (bound) {
                LauncherAppWidgetInfo(appWidgetId, it.provider).apply {
                    spanX = spec.spanX ?: it.spanX
                    spanY = spec.spanY ?: it.spanY
                    user = it.user
                    restoreStatus = LauncherAppWidgetInfo.FLAG_UI_NOT_READY
                }
            } else {
                null
            }
        }
    }

    private fun createFolderItem(spec: UnplacedItemSpec): ItemInfo? {
        // TODO: Implement folder addition logic
        return null
    }

    /** Factory for creating instances of [AddItemTransaction]. */
    @AssistedFactory
    interface Factory {
        fun create(params: AddItemParamsSpec): AddItemTransaction
    }
}
