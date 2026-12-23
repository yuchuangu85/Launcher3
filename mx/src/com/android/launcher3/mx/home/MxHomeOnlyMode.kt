package com.android.launcher3.mx.home

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import com.android.launcher3.LauncherModel.ModelUpdateTask
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.HOME_ONLY_ADDED_ITEMS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.tasks.AddWorkspaceItemsTask
import com.android.launcher3.pm.UserCache
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.ItemInfoMatcher
import java.util.concurrent.ConcurrentHashMap
import java.util.function.Consumer
import java.util.function.Supplier

/** Helpers for Home-only mode workspace synchronization, cleanup, and item removal protection. */
object MxHomeOnlyMode {

    private data class TrackedItem(val id: Int, val userSerial: Long, val target: String)

    private val suppressDissolveIds = ConcurrentHashMap.newKeySet<Int>()

    /**
     * Creates a model update task that places any missing regular launcher activities on Home.
     * Private space apps (marked with [FLAG_NOT_PINNABLE]) remain excluded.
     *
     * When [trackAdded] is true (default for full Home-only syncs), newly added items are recorded
     * in [HOME_ONLY_ADDED_ITEMS] so they can be removed when switching back to App Drawer mode.
     * Per-package syncs for apps installed during Home-only mode default to [trackAdded] = false so
     * those newly installed apps remain on Home after switching back.
     */
    @JvmStatic
    @JvmOverloads
    fun createSyncTask(
        packagesFilter: Set<String>? = null,
        userFilter: UserHandle? = null,
        trackAdded: Boolean = packagesFilter == null,
    ): ModelUpdateTask = ModelUpdateTask { taskController, dataModel, apps ->
        val context = taskController.context
        if (!LauncherPrefs.isHomeOnlyModeEnabled(context)) {
            return@ModelUpdateTask
        }
        val itemSuppliers = ArrayList<Supplier<ItemInfo>>()
        for (app in apps.data) {
            if ((app.runtimeStatusFlags and FLAG_NOT_PINNABLE) != 0) {
                continue
            }
            if (userFilter != null && userFilter != app.user) {
                continue
            }
            if (packagesFilter != null) {
                val pkg = app.componentName?.packageName ?: app.targetPackage
                if (pkg == null || pkg !in packagesFilter) {
                    continue
                }
            }
            itemSuppliers.add(Supplier { app.makeWorkspaceItem(context) })
        }
        if (itemSuppliers.isEmpty()) {
            return@ModelUpdateTask
        }
        val onAdded =
            if (trackAdded) Consumer<List<ItemInfo>> { added -> recordAddedItems(context, added) }
            else null
        AddWorkspaceItemsTask(
                itemSuppliers,
                taskController.workspaceItemSpaceFinder,
                /* homeOnlyMode= */ true,
                onAdded,
            )
            .execute(taskController, dataModel, apps)
    }

    /** Returns whether tracked Home-only items still need cleanup after disabling the mode. */
    @JvmStatic
    fun hasPendingCleanup(context: Context): Boolean =
        !LauncherPrefs.isHomeOnlyModeEnabled(context) &&
            LauncherPrefs.get(context).get(HOME_ONLY_ADDED_ITEMS).isNotBlank()

    /**
     * Creates a model update task that removes workspace items previously bulk-added by Home-only
     * mode, while preserving pre-existing Home icons and apps newly installed during Home-only
     * mode.
     */
    @JvmStatic
    fun createCleanupTask(): ModelUpdateTask = ModelUpdateTask { taskController, dataModel, _ ->
        val context = taskController.context
        if (LauncherPrefs.isHomeOnlyModeEnabled(context)) {
            return@ModelUpdateTask
        }
        val prefs = LauncherPrefs.get(context)
        val raw = prefs.get(HOME_ONLY_ADDED_ITEMS)
        if (raw.isBlank()) {
            return@ModelUpdateTask
        }
        val tracked = parseTrackedItems(raw)
        if (tracked.isEmpty()) {
            prefs.putSync(HOME_ONLY_ADDED_ITEMS.to(""))
            return@ModelUpdateTask
        }

        val userCache = UserCache.INSTANCE.get(context)
        val idsToDelete = IntSet()
        synchronized(dataModel) {
            val unmatched = ArrayList<TrackedItem>()
            // Pass 1: exact DB item ID match (normal case without grid migration).
            for (record in tracked) {
                val existing = dataModel.itemsIdMap[record.id]
                if (existing != null && matchesTracked(existing, record, userCache)) {
                    idsToDelete.add(existing.id)
                } else {
                    unmatched.add(record)
                }
            }
            // Pass 2: fallback match by (userSerial, component) in case grid migration rebuilt IDs.
            if (unmatched.isNotEmpty()) {
                val candidates = ArrayList<ItemInfo>()
                for (item in dataModel.itemsIdMap) {
                    if (item.id != ItemInfo.NO_ID &&
                        !item.isPredictedItem &&
                        item.itemType == ITEM_TYPE_APPLICATION &&
                        !idsToDelete.contains(item.id)
                    ) {
                        candidates.add(item)
                    }
                }
                for (record in unmatched) {
                    val matched =
                        candidates.firstOrNull {
                            !idsToDelete.contains(it.id) &&
                                it.container != CONTAINER_HOTSEAT &&
                                matchesTracked(it, record, userCache)
                        }
                            ?: candidates.firstOrNull {
                                !idsToDelete.contains(it.id) &&
                                    matchesTracked(it, record, userCache)
                            }
                    if (matched != null) {
                        idsToDelete.add(matched.id)
                    }
                }
            }
        }

        if (!idsToDelete.isEmpty) {
            val snapshot = HashSet<Int>(idsToDelete.size())
            idsToDelete.forEach { id ->
                suppressDissolveIds.add(id)
                snapshot.add(id)
            }
            taskController.deleteAndBindComponentsRemoved(
                ItemInfoMatcher.ofItemIds(idsToDelete),
                "home-only mode disabled",
            )
            MAIN_EXECUTOR.post { suppressDissolveIds.removeAll(snapshot) }
        }
        prefs.putSync(HOME_ONLY_ADDED_ITEMS.to(""))
    }

    /**
     * Returns true and clears the flag if [itemId] is part of a bulk Home-only cleanup and should
     * skip the per-icon dissolve particle burst.
     */
    @JvmStatic
    fun consumeSuppressDissolve(itemId: Int): Boolean = suppressDissolveIds.remove(itemId)

    /**
     * Returns whether [item] may be removed from the workspace without uninstalling.
     *
     * In Home-only mode, removing the sole icon of an installed app (or deleting a folder
     * containing an app's sole icon) would make that app unreachable. Duplicate app copies,
     * shortcuts, widgets, app pairs, and files remain removable.
     */
    @JvmStatic
    fun canRemoveFromWorkspace(context: Context, item: ItemInfo?): Boolean {
        if (item == null || item.id == ItemInfo.NO_ID || item.isPredictedItem) {
            return true
        }
        if (!LauncherPrefs.isHomeOnlyModeEnabled(context)) {
            return true
        }
        val workspaceData =
            LauncherComponentProvider.get(context).homeScreenRepository.workspaceState.value
        if (item.itemType == ITEM_TYPE_APPLICATION) {
            return hasOtherAppInstance(workspaceData, item, excludedIds = setOf(item.id))
        }
        if (item is FolderInfo) {
            val contents = item.getContents()
            if (contents.isEmpty()) {
                return true
            }
            val folderItemIds = HashSet<Int>(contents.size)
            for (child in contents) {
                folderItemIds.add(child.id)
            }
            for (child in contents) {
                if (child.itemType == ITEM_TYPE_APPLICATION &&
                    !hasOtherAppInstance(workspaceData, child, excludedIds = folderItemIds)
                ) {
                    return false
                }
            }
        }
        return true
    }

    private fun recordAddedItems(context: Context, items: List<ItemInfo>) {
        val prefs = LauncherPrefs.get(context)
        val userCache = UserCache.INSTANCE.get(context)
        val records = LinkedHashSet<String>()
        val existingRaw = prefs.get(HOME_ONLY_ADDED_ITEMS)
        if (existingRaw.isNotBlank()) {
            existingRaw.lineSequence().filter { it.isNotBlank() }.forEach(records::add)
        }
        var changed = false
        for (item in items) {
            if (item.itemType != ITEM_TYPE_APPLICATION || item.id == ItemInfo.NO_ID) {
                continue
            }
            val user = item.user ?: continue
            val target = itemTargetKey(item) ?: continue
            val serial = userCache.getSerialNumberForUser(user)
            if (records.add("${item.id}|$serial|$target")) {
                changed = true
            }
        }
        if (changed) {
            prefs.putSync(HOME_ONLY_ADDED_ITEMS.to(records.joinToString("\n")))
        }
    }

    private fun parseTrackedItems(raw: String): List<TrackedItem> =
        raw.lineSequence()
            .mapNotNull { line ->
                val parts = line.split('|', limit = 3)
                if (parts.size != 3) return@mapNotNull null
                val id = parts[0].toIntOrNull() ?: return@mapNotNull null
                val serial = parts[1].toLongOrNull() ?: return@mapNotNull null
                val target = parts[2]
                if (target.isEmpty()) return@mapNotNull null
                TrackedItem(id, serial, target)
            }
            .toList()

    private fun matchesTracked(
        item: ItemInfo,
        record: TrackedItem,
        userCache: UserCache,
    ): Boolean {
        if (item.itemType != ITEM_TYPE_APPLICATION || item.isPredictedItem) {
            return false
        }
        val user = item.user ?: return false
        if (userCache.getSerialNumberForUser(user) != record.userSerial) {
            return false
        }
        val key = itemTargetKey(item)
        return key == record.target || item.targetPackage == record.target
    }

    private fun itemTargetKey(item: ItemInfo): String? =
        item.targetComponent?.flattenToShortString() ?: item.targetPackage

    private fun hasOtherAppInstance(
        workspaceData: Iterable<ItemInfo>,
        target: ItemInfo,
        excludedIds: Set<Int>,
    ): Boolean {
        val targetUser = target.user ?: return false
        val targetCn: ComponentName? = target.targetComponent
        val targetPkg: String? = target.targetPackage
        if (targetCn == null && targetPkg == null) {
            return false
        }
        for (existing in workspaceData) {
            if (existing.id == ItemInfo.NO_ID ||
                existing.id in excludedIds ||
                existing.isPredictedItem ||
                existing.itemType != ITEM_TYPE_APPLICATION
            ) {
                continue
            }
            if (targetUser != existing.user) {
                continue
            }
            if (targetCn != null) {
                val existingCn = existing.targetComponent
                if (existingCn != null) {
                    if (targetCn == existingCn) return true
                    continue
                }
            }
            if (targetPkg != null && targetPkg == existing.targetPackage) {
                return true
            }
        }
        return false
    }
}
