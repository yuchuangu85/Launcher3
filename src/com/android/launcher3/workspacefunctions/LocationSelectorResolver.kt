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

import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceData
import com.android.launcher3.util.GridOccupancy
import javax.inject.Inject

/** A resolver that converts a [LocationSelectorSpec] into concrete Launcher coordinates. */
class LocationSelectorResolver @Inject constructor(private val idp: InvariantDeviceProfile) {

    /**
     * Resolves the [spec] into a [ResolvedLocation].
     *
     * @param spec The location specification to resolve.
     * @param workspaceData The current state of the workspace.
     * @param itemToExclude An optional item to ignore when calculating occupancy.
     * @return The resolved concrete location.
     */
    fun resolve(
        spec: LocationSelectorSpec,
        workspaceData: WorkspaceData,
        canAddItemToFolder: Boolean = false,
        itemToExclude: ItemInfo? = null,
    ): ResolvedLocation {
        val (screenIndex, x, y, rank, firstAvailableScreenIndex, searchFrom) = spec

        return when {
            screenIndex != null && x != null && y != null ->
                resolveCoordinates(
                    screenIndex,
                    x,
                    y,
                    workspaceData,
                    canAddItemToFolder,
                    itemToExclude,
                )
            rank != null ->
                ResolvedLocation(
                    container = Favorites.CONTAINER_HOTSEAT,
                    screenId = rank,
                    cellX = -1,
                    cellY = -1,
                )
            firstAvailableScreenIndex != null && searchFrom != null ->
                resolveFirstAvailableDesktop(
                    firstAvailableScreenIndex,
                    searchFrom,
                    workspaceData,
                    itemToExclude,
                )
            screenIndex == null -> resolveFirstAvailableHotseat(workspaceData, itemToExclude)
            else ->
                ResolvedLocation(
                    container = Favorites.CONTAINER_DESKTOP,
                    screenId = 0,
                    cellX = 0,
                    cellY = 0,
                )
        }
    }

    private fun resolveCoordinates(
        screenIndex: Int,
        x: Int,
        y: Int,
        workspaceData: WorkspaceData,
        canAddItemToFolder: Boolean,
        itemToExclude: ItemInfo? = null,
    ): ResolvedLocation {
        val workspaceScreens = workspaceData.collectWorkspaceScreens()

        // Ensure we always have at least screen 0
        val screens =
            if (workspaceScreens.isEmpty || workspaceScreens.get(0) != 0) {
                val list = mutableListOf(0)
                for (i in 0 until workspaceScreens.size()) {
                    if (workspaceScreens.get(i) != 0) list.add(workspaceScreens.get(i))
                }
                list
            } else {
                val list = mutableListOf<Int>()
                for (i in 0 until workspaceScreens.size()) list.add(workspaceScreens.get(i))
                list
            }

        val safeScreenIndex = screenIndex.coerceAtMost(screens.size)

        val targetScreenId =
            if (safeScreenIndex < screens.size) {
                screens[safeScreenIndex]
            } else {
                screens.last() + 1
            }

        val overlappingItem =
            workspaceData.find {
                it.id != itemToExclude?.id &&
                    it.container == Favorites.CONTAINER_DESKTOP &&
                    it.screenId == targetScreenId &&
                    x >= it.cellX &&
                    x < it.cellX + it.spanX &&
                    y >= it.cellY &&
                    y < it.cellY + it.spanY
            }

        if (overlappingItem != null) {
            if (overlappingItem.itemType == Favorites.ITEM_TYPE_FOLDER) {
                if (canAddItemToFolder) {
                    return ResolvedLocation(
                        container = overlappingItem.id,
                        screenId = -1,
                        cellX = -1,
                        cellY = -1,
                    )
                } else {
                    throw IllegalArgumentException("Item cannot be placed in a folder")
                }
            } else {
                throw IllegalArgumentException("Cell is already occupied by another item")
            }
        }

        return ResolvedLocation(
            container = Favorites.CONTAINER_DESKTOP,
            screenId = targetScreenId,
            cellX = x,
            cellY = y,
        )
    }

    private fun resolveFirstAvailableHotseat(
        workspaceData: WorkspaceData,
        itemToExclude: ItemInfo?,
    ): ResolvedLocation {
        val occupiedRanks =
            workspaceData
                .filter {
                    it.container == Favorites.CONTAINER_HOTSEAT && it.id != itemToExclude?.id
                }
                .map { it.screenId }
                .toSet()
        val targetRank =
            (0 until (idp.numDatabaseHotseatIcons)).firstOrNull { it !in occupiedRanks } ?: 0
        return ResolvedLocation(
            container = Favorites.CONTAINER_HOTSEAT,
            screenId = targetRank,
            cellX = -1,
            cellY = -1,
        )
    }

    private fun resolveFirstAvailableDesktop(
        startingScreenIndex: Int,
        searchFrom: String,
        workspaceData: WorkspaceData,
        itemToExclude: ItemInfo?,
    ): ResolvedLocation {
        val workspaceScreens = workspaceData.collectWorkspaceScreens()
        val numColumns = idp.numColumns
        val numRows = idp.numRows

        for (i in startingScreenIndex until workspaceScreens.size()) {
            val screenId = workspaceScreens.get(i)
            val occupancy = GridOccupancy(numColumns, numRows)
            workspaceData.forEach {
                if (
                    it.container == Favorites.CONTAINER_DESKTOP &&
                        it.screenId == screenId &&
                        it.id != itemToExclude?.id
                ) {
                    occupancy.markCells(it, true)
                }
            }

            val vacantCell = findVacantCellWithDirection(occupancy, searchFrom)
            if (vacantCell != null) {
                return ResolvedLocation(
                    container = Favorites.CONTAINER_DESKTOP,
                    screenId = screenId,
                    cellX = vacantCell.first,
                    cellY = vacantCell.second,
                )
            }
        }

        val newScreenId =
            if (workspaceScreens.isEmpty) 0
            else workspaceScreens.get(workspaceScreens.size() - 1) + 1
        return ResolvedLocation(
            container = Favorites.CONTAINER_DESKTOP,
            screenId = newScreenId,
            cellX = 0,
            cellY = 0,
        )
    }

    private fun findVacantCellWithDirection(
        occupancy: GridOccupancy,
        searchFrom: String,
    ): Pair<Int, Int>? {
        val numColumns = idp.numColumns
        val numRows = idp.numRows

        val yRange =
            when (searchFrom) {
                "FROM_TOP_LEFT",
                "FROM_TOP_RIGHT" -> 0 until numRows
                "FROM_BOTTOM_LEFT",
                "FROM_BOTTOM_RIGHT" -> (numRows - 1) downTo 0
                else -> 0 until numRows
            }

        val xRange =
            when (searchFrom) {
                "FROM_TOP_LEFT",
                "FROM_BOTTOM_LEFT" -> 0 until numColumns
                "FROM_TOP_RIGHT",
                "FROM_BOTTOM_RIGHT" -> (numColumns - 1) downTo 0
                else -> 0 until numColumns
            }

        for (y in yRange) {
            for (x in xRange) {
                if (!occupancy.cells[x][y]) {
                    return Pair(x, y)
                }
            }
        }
        return null
    }
}

/** Represents a resolved concrete location in the Launcher workspace. */
data class ResolvedLocation(val container: Int, val screenId: Int, val cellX: Int, val cellY: Int)
