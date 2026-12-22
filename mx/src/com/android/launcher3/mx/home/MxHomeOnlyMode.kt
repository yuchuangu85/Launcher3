package com.android.launcher3.mx.home

import android.content.ComponentName
import android.content.Context
import android.os.UserHandle
import com.android.launcher3.LauncherModel.ModelUpdateTask
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.tasks.AddWorkspaceItemsTask
import java.util.function.Supplier

/** Helpers for Home-only mode workspace synchronization and item removal protection. */
object MxHomeOnlyMode {

    /**
     * Creates a model update task that places any missing regular launcher activities on Home.
     * Private space apps (marked with [FLAG_NOT_PINNABLE]) remain excluded.
     */
    @JvmStatic
    @JvmOverloads
    fun createSyncTask(
        packagesFilter: Set<String>? = null,
        userFilter: UserHandle? = null,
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
        AddWorkspaceItemsTask(
                itemSuppliers,
                taskController.workspaceItemSpaceFinder,
                /* homeOnlyMode= */ true,
            )
            .execute(taskController, dataModel, apps)
    }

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
