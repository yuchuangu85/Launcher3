/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.homescreenfiles

import android.content.Context
import android.os.SystemClock
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Flags.enableHomeScreenFilesPerfMitigations
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherModel
import com.android.launcher3.R
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate.Type.DELAYED_INIT
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate.Type.INCREMENTAL_UPDATE
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate.Type.PLACEHOLDER_UPDATE
import com.android.launcher3.icons.IconCache
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_COUNT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_MAX_ITEM_COUNT_EXCEEDED
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.ModelTaskController
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.util.IntSet
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * A task which processes updates to file items shown on the home screen.
 *
 * @param context The application context used for stats logging.
 * @param iconCache The cache used to resolve file item icons.
 * @param idp The device profile used to conditionally reserve space for the search container.
 * @param uiExecutorService The executor service for performing work on the UI thread.
 * @param update The update to file items to be processed.
 * @param workspaceItemSpaceFinder The finder used to place any newly created file items.
 * @param statsLogManagerFactory The manager factory used for stats logging.
 */
class HomeScreenFilesUpdateTask
@AssistedInject
constructor(
    @ApplicationContext private val context: Context,
    private val iconCache: IconCache,
    private val idp: InvariantDeviceProfile,
    @Ui private val uiExecutorService: ExecutorService,
    @Assisted @get:VisibleForTesting val update: HomeScreenFilesUpdate,
    private val workspaceItemSpaceFinder: WorkspaceItemSpaceFinder,
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory,
) : LauncherModel.ModelUpdateTask {

    companion object {
        private const val TAG = "HomeScreenFilesUpdateTask"
        private const val HOME_SCREEN_FILE_ICON_SPAN = 1

        // NOTE: This value is only modifiable for testing purposes.
        @VisibleForTesting var MAX_ITEM_COUNT = HomeScreenFilesProvider.MAX_ITEM_COUNT
    }

    override fun execute(
        taskController: ModelTaskController,
        dataModel: BgDataModel,
        apps: AllAppsList,
    ) {
        Log.d(TAG, "Executing update (${update.type})")

        if (update.cancellationSignal?.isCanceled == true) {
            Log.d(TAG, "Cancelled update before retrieving files")
            return
        }

        val filesByUri = update.filesByUri.get()

        if (update.cancellationSignal?.isCanceled == true) {
            Log.d(TAG, "Cancelled update after retrieving files")
            return
        }

        val addedItems = filesByUri.values.filterNotNull().distinct().toMutableList()
        val deletedItems = mutableSetOf<Int>()
        val existingItems = mutableListOf<ItemInfo>()

        dataModel
            .updateAndCollectWorkspaceItemInfos(
                update.user,
                { itemInfo ->
                    // NOTE: Updates only affect file system items.
                    if (!itemInfo.isFileSystemItem()) {
                        return@updateAndCollectWorkspaceItemInfos false
                    }

                    existingItems.add(itemInfo)

                    val uri = itemInfo.intent?.data

                    val (file, deleteItemIfFileAbsent) =
                        when (update.type) {
                            DELAYED_INIT ->
                                // NOTE: During delayed init, any item without a file is deleted.
                                Pair(uri?.run(filesByUri::get), true)
                            INCREMENTAL_UPDATE ->
                                // NOTE: During incremental updates, only the item being updated is
                                // a candidate for deletion.
                                if (itemInfo.hasId(update.extras.placeholderItemId)) {
                                    Pair(filesByUri.values.first(), true)
                                } else if (uri != null && filesByUri.containsKey(uri)) {
                                    Pair(filesByUri[uri], true)
                                } else {
                                    Pair(null, false)
                                }
                            PLACEHOLDER_UPDATE ->
                                // NOTE: During placeholder updates, only the item being updated is
                                // a candidate for deletion and even then only if it has not already
                                // been finalized.
                                if (
                                    itemInfo.hasId(update.extras.placeholderItemId) &&
                                        itemInfo.isFileSystemItemPlaceholder()
                                ) {
                                    Pair(filesByUri.values.first(), true)
                                } else {
                                    Pair(null, false)
                                }
                        }

                    if (file == null) {
                        if (deleteItemIfFileAbsent) deletedItems.add(itemInfo.id)
                        return@updateAndCollectWorkspaceItemInfos false
                    }

                    addedItems.remove(file)

                    // NOTE: If a file item is ready, it has already been initialized and can be
                    // ignored during delayed initialization. This avoids unnecessary rework and
                    // interruption of any scheduled animations.
                    if (update.isDelayedInit && itemInfo.isFileSystemItemReady()) {
                        return@updateAndCollectWorkspaceItemInfos false
                    }

                    // NOTE: The presence of a file item in an update implies that the file system
                    // is ready so the associated shortcut no longer needs to be disabled.
                    itemInfo.apply(file, forceIconUpdate = true, update)
                    itemInfo.setFileSystemItemReady(true)

                    return@updateAndCollectWorkspaceItemInfos true
                },
            )
            .also {
                val updatedItems = it.toMutableList()
                if (enableHomeScreenFilesPerfMitigations()) {
                    enforceMaxItemCount(addedItems, deletedItems, existingItems, updatedItems)
                }
                processUpdatedItems(updatedItems, taskController)
                processDeletedItems(deletedItems, taskController)
                processAddedItems(addedItems, taskController, update)
            }

        if (update.isDelayedInit) {
            filesByUri.values
                .count { it != null }
                .takeIf { it > 0 }
                ?.let { count ->
                    statsLogManagerFactory
                        .create(context)
                        .logger()
                        .withCardinality(count)
                        .log(LAUNCHER_HOME_SCREEN_FILES_COUNT)
                }
        }
    }

    // NOTE: We intentionally do *not* back-fill when deleting items mid-session because doing so
    // might break CUJs like "restore from trash". Instead, back-filling will only happen during
    // data model initialization.
    private fun enforceMaxItemCount(
        addedItems: MutableList<HomeScreenFile>,
        deletedItems: MutableSet<Int>,
        existingItems: MutableList<ItemInfo>,
        updatedItems: MutableList<ItemInfo>,
    ) {
        Log.d(TAG, "Enforcing max item count restriction")

        val itemCount = existingItems.size + addedItems.size - deletedItems.size
        if (itemCount <= MAX_ITEM_COUNT) {
            return
        }

        var didSortExistingItems = false
        val excessItemCount = itemCount - MAX_ITEM_COUNT

        Log.i(TAG, "Dropping $excessItemCount item(s) to satisfy max item count restriction")

        repeat(excessItemCount) {
            if (addedItems.isNotEmpty()) {
                addedItems.removeLast()
                return@repeat
            }
            if (existingItems.isNotEmpty()) {
                if (!didSortExistingItems) {
                    // NOTE: The `id` field is a proxy for age.
                    existingItems.sortBy(ItemInfo::id)
                    didSortExistingItems = true
                }
                val existingItem = existingItems.removeLast()
                deletedItems.add(existingItem.id)
                updatedItems.remove(existingItem)
                return@repeat
            }
        }

        MaxItemCountExceededToast.showRateLimited(
            context,
            statsLogManagerFactory,
            uiExecutorService,
        )
    }

    private fun processAddedItems(
        addedItems: List<HomeScreenFile>,
        taskController: ModelTaskController,
        update: HomeScreenFilesUpdate,
    ) {
        if (addedItems.isEmpty()) {
            return
        }

        Log.d(TAG, "Processing added items")

        val knownItems = ArrayList<ItemInfo>()
        addedItems
            .mapNotNull { file ->
                // NOTE: The icon will be updated when the workspace item is bound to the view
                // hierarchy so we don't need to forcibly update it here.
                runCatching {
                        workspaceItemSpaceFinder.findSpaceForItem(
                            knownItems,
                            /* spanX= */ HOME_SCREEN_FILE_ICON_SPAN,
                            /* spanY= */ HOME_SCREEN_FILE_ICON_SPAN,
                            /* excludedScreens= */ IntSet(),
                            update.extras.findSpaceStartingFrom,
                        )
                    }
                    .map { coords ->
                        WorkspaceItemInfo()
                            .apply(file, forceIconUpdate = false, update)
                            .apply(coords::applyTo)
                            .also { knownItems.add(it) }
                    }
                    .getOrElse { exception ->
                        Log.e(TAG, "Failed to find space, discarding item", exception)
                        null
                    }
            }
            .toList()
            .run {
                taskController.getModelWriter().addItemsToDatabase(this)
                taskController.scheduleCallbackTask { it.bindItemsAdded(this) }
            }
    }

    private fun processDeletedItems(deletedItems: Set<Int>, taskController: ModelTaskController) {
        if (deletedItems.isNotEmpty()) {
            Log.d(TAG, "Processing deleted items")
            taskController.deleteAndBindComponentsRemoved(
                { deletedItems.contains(it?.id) },
                "The file system item no longer exists",
            )
        }
    }

    private fun processUpdatedItems(
        updatedItems: List<ItemInfo>,
        taskController: ModelTaskController,
    ) {
        if (updatedItems.isNotEmpty()) {
            Log.d(TAG, "Processing updated items")
            taskController.getModelWriter().run { updatedItems.forEach(::updateItemInDatabase) }
            taskController.bindUpdatedWorkspaceItems(updatedItems)
        }
    }

    private fun WorkspaceItemInfo.apply(
        file: HomeScreenFile,
        forceIconUpdate: Boolean,
        update: HomeScreenFilesUpdate,
    ) = apply {
        // NOTE: If the item doesn't already have an ID and this is a placeholder update, then a new
        // placeholder is being created and an ID can be assigned now.
        if (id == ItemInfo.NO_ID && update.isPlaceholderUpdate) {
            id = update.extras.placeholderItemId
        }

        intent = HomeScreenFilesUtils.buildLaunchIntent(file.uri, file)
        itemType = HomeScreenFilesUtils.buildItemType(file)
        title = file.displayName
        user = file.user

        // The presence of a file in a placeholder update implies that the item is serving as a
        // placeholder; the presence of a file in other update types implies the opposite.
        setFileSystemItemPlaceholder(update.isPlaceholderUpdate)

        if (forceIconUpdate) {
            // Update icon in cache.
            iconCache.addIconToDBAndMemCache(
                file,
                HomeScreenFilesCachingLogic,
                iconCache.getSerialNumberForUser(file.user),
            )

            // Apply icon from cache.
            iconCache.getTitleAndIcon(this, matchingLookupFlag)
        }
    }

    private fun WorkspaceItemInfo.hasId(id: Int): Boolean =
        this.id != ItemInfo.NO_ID && this.id == id

    @AssistedFactory
    interface Factory {
        fun create(update: HomeScreenFilesUpdate): HomeScreenFilesUpdateTask
    }
}

/**
 * Helper to show a rate-limited toast when the max number of items that can be shown on the home
 * screen has been exceeded. Rate-limiting prevents the user from being spammed by the toast while
 * performing bulk file management operations.
 */
@VisibleForTesting
object MaxItemCountExceededToast {

    @VisibleForTesting val SHOW_TIMEOUT_MILLIS = TimeUnit.MINUTES.toMillis(5L)
    @VisibleForTesting var lastShownUptimeMillis = Long.MIN_VALUE

    @Synchronized
    fun showRateLimited(
        context: Context,
        statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory,
        uiExecutorService: ExecutorService,
    ) {
        val uptimeMillis = SystemClock.uptimeMillis()
        if (uptimeMillis < lastShownUptimeMillis + SHOW_TIMEOUT_MILLIS) {
            return
        }

        lastShownUptimeMillis = uptimeMillis

        statsLogManagerFactory
            .create(context)
            .logger()
            .log(LAUNCHER_HOME_SCREEN_FILES_MAX_ITEM_COUNT_EXCEEDED)

        uiExecutorService.execute {
            Toast.makeText(
                    context,
                    R.string.home_screen_files_max_item_count_exceeded,
                    Toast.LENGTH_SHORT,
                )
                .show()
        }
    }
}
