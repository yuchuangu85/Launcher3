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
package com.android.launcher3.appfunctions.workspace.validators

import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.isFolder
import com.android.launcher3.appfunctions.workspace.safeSpanX
import com.android.launcher3.appfunctions.workspace.safeSpanY
import com.android.launcher3.appfunctions.workspace.toWorkspaceItemSpec

/**
 * Validates a [LocationSelectorSpec]. Responsible for logic to verify locations in Launcher where
 * items may be placed.
 *
 * @param locationSelector The spatial constraints and targeting rules.
 * @param repository The data provider for Launcher's current workspace state.
 * @param spanX The horizontal cells required by the item.
 * @param spanY The vertical cells required by the item.
 * @param excludeItem Optional existing item to ignore in collision checks (useful for moves).
 * @param canAddItemToFolder True if placing this item onto an existing folder is valid.
 */
class LocationSelectorValidator(
    private val locationSelector: LocationSelectorSpec,
    private val repository: WorkspaceRepository,
    private val spanX: Int = 1,
    private val spanY: Int = 1,
    private val excludeItem: WorkspaceItemSpec? = null,
    private val canAddItemToFolder: Boolean = false,
) : SelectorValidator {

    companion object {
        const val DEFAULT_MAX_COLUMNS = 5
        const val DEFAULT_MAX_ROWS = 5
    }

    override suspend fun validate(): ValidationResult {
        val workspace = repository.getWorkspace()

        val result =
            when {
                locationSelector.isCoordinates ->
                    locationSelector.validateCoordinates(workspace, spanX, spanY, excludeItem)
                locationSelector.isFirstAvailable ->
                    locationSelector.validateFirstAvailable(workspace, spanX, spanY, excludeItem)
                locationSelector.isHotseat ->
                    locationSelector.validateHotseat(workspace, spanX, spanY)
                else ->
                    ValidationResult.Invalid(
                        "Invalid location selector",
                        ErrorCode(ErrorCode.INVALID_PARAMETERS),
                    )
            }

        if (
            result is ValidationResult.Invalid &&
                result.errorCode?.code == ErrorCode.LOCATION_OCCUPIED
        ) {
            val overlappingItem =
                locationSelector.screenIndex?.let { screenIndex ->
                    val targetRect =
                        IntRect(locationSelector.x ?: 0, locationSelector.y ?: 0, spanX, spanY)
                    workspace.screens.getOrNull(screenIndex)?.items?.find { item ->
                        item != excludeItem &&
                            IntRect(item.x, item.y, item.safeSpanX, item.safeSpanY)
                                .intersects(targetRect)
                    }
                } ?: locationSelector.findItem(workspace)

            if (overlappingItem != null && overlappingItem.isFolder) {
                return if (canAddItemToFolder) {
                    ValidationResult.Valid
                } else {
                    ValidationResult.Invalid(
                        "The item cannot be placed in a folder.",
                        ErrorCode(ErrorCode.INVALID_PARAMETERS),
                    )
                }
            }
        }

        return result
    }
}

private val LocationSelectorSpec.isCoordinates: Boolean
    get() = screenIndex != null && x != null && y != null

private val LocationSelectorSpec.isFirstAvailable: Boolean
    get() = firstAvailableScreenIndex != null && searchFrom != null

private val LocationSelectorSpec.isHotseat: Boolean
    get() =
        rank != null ||
            (screenIndex == null &&
                x == null &&
                y == null &&
                firstAvailableScreenIndex == null &&
                searchFrom == null)

private fun LocationSelectorSpec.validateCoordinates(
    workspace: WorkspaceSpec,
    spanX: Int,
    spanY: Int,
    excludeItem: WorkspaceItemSpec? = null,
): ValidationResult {
    // Allow adding to existing screens OR exactly the NEXT new screen
    if (screenIndex!! !in 0..workspace.screens.size) {
        return ValidationResult.Invalid(
            "Target screen index out of range. You can only add to existing screens or the next new screen (index ${workspace.screens.size}).",
            ErrorCode(ErrorCode.SCREEN_NOT_FOUND),
        )
    }

    if (workspace.isOutOfBounds(screenIndex, x!!, y!!, spanX, spanY)) {
        return ValidationResult.Invalid(
            "Target location is out of bounds",
            ErrorCode(ErrorCode.INVALID_PARAMETERS),
        )
    }

    val screen = workspace.screens.getOrNull(screenIndex)
    if (screen?.isAreaOccupied(x!!, y!!, spanX, spanY, excludeItem) == true) {
        return ValidationResult.Invalid(
            "Target location is occupied",
            ErrorCode(ErrorCode.LOCATION_OCCUPIED),
        )
    }
    return ValidationResult.Valid
}

private fun LocationSelectorSpec.validateFirstAvailable(
    workspace: WorkspaceSpec,
    spanX: Int,
    spanY: Int,
    excludeItem: WorkspaceItemSpec? = null,
): ValidationResult {
    // Allow targeting existing screens OR exactly the NEXT new screen
    if (firstAvailableScreenIndex!! !in 0..workspace.screens.size) {
        return ValidationResult.Invalid(
            "Target screen index out of range. You can only target existing screens or the next new screen (index ${workspace.screens.size}).",
            ErrorCode(ErrorCode.SCREEN_NOT_FOUND),
        )
    }

    val screen = workspace.screens.getOrNull(firstAvailableScreenIndex)
    if (screen == null) {
        // If it's the next new screen, it's definitely empty and valid
        return ValidationResult.Valid
    }

    val maxColumns = workspace.columns ?: LocationSelectorValidator.DEFAULT_MAX_COLUMNS
    val maxRows = workspace.rows ?: LocationSelectorValidator.DEFAULT_MAX_ROWS

    // Check if any space exists for the given spans on this screen
    val spaceExists =
        screen.findFirstAvailableSpace(maxColumns, maxRows, spanX, spanY, excludeItem) != null
    if (!spaceExists) {
        return ValidationResult.Invalid(
            "No available space found for ${spanX}x${spanY} item on screen $firstAvailableScreenIndex",
            ErrorCode(ErrorCode.LOCATION_OCCUPIED),
        )
    }

    return ValidationResult.Valid
}

/** Finds the first available (x, y) coordinate for a given span on the screen. */
fun WorkspaceScreenSpec.findFirstAvailableSpace(
    columns: Int,
    rows: Int,
    spanX: Int,
    spanY: Int,
    excludeItem: WorkspaceItemSpec? = null,
): Pair<Int, Int>? {
    for (y in 0..rows - spanY) {
        for (x in 0..columns - spanX) {
            if (!isAreaOccupied(x, y, spanX, spanY, excludeItem)) {
                return Pair(x, y)
            }
        }
    }
    return null
}

private fun LocationSelectorSpec.validateHotseat(
    workspace: WorkspaceSpec,
    spanX: Int,
    spanY: Int,
): ValidationResult {
    if (spanX > 1 || spanY > 1) {
        return ValidationResult.Invalid(
            "Items in hotseat must be 1x1",
            ErrorCode(ErrorCode.INVALID_PARAMETERS),
        )
    }

    if (rank != null) {
        val maxHotseatSize = workspace.columns ?: LocationSelectorValidator.DEFAULT_MAX_COLUMNS
        if (rank >= maxHotseatSize) {
            return ValidationResult.Invalid(
                "Target hotseat location is out of bounds",
                ErrorCode(ErrorCode.INVALID_PARAMETERS),
            )
        }
        if (workspace.isHotseatRankOccupied(rank)) {
            return ValidationResult.Invalid(
                "Target hotseat location is occupied",
                ErrorCode(ErrorCode.LOCATION_OCCUPIED),
            )
        }
    }
    return ValidationResult.Valid
}

/** Returns true if the area defined by (x, y, spanX, spanY) is out of workspace bounds. */
fun WorkspaceSpec.isOutOfBounds(screenIndex: Int, x: Int, y: Int, spanX: Int, spanY: Int): Boolean {
    // TODO: Handle larger grid sizes (e.g. tablets)
    val maxColumns = columns ?: LocationSelectorValidator.DEFAULT_MAX_COLUMNS
    val maxRows = rows ?: LocationSelectorValidator.DEFAULT_MAX_ROWS
    return x < 0 || y < 0 || x + spanX > maxColumns || y + spanY > maxRows
}

/** Returns true if the hotseat rank is occupied by an item. */
fun WorkspaceSpec.isHotseatRankOccupied(rank: Int): Boolean {
    val item = hotseat.items.getOrNull(rank) ?: return false
    return item.packageName != null || item.items != null || item.title != null
}

/** Returns true if any part of the area (x, y, spanX, spanY) is occupied by an item. */
fun WorkspaceScreenSpec.isAreaOccupied(
    x: Int,
    y: Int,
    spanX: Int,
    spanY: Int,
    excludeItem: WorkspaceItemSpec? = null,
): Boolean {
    val targetRect = IntRect(x, y, spanX, spanY)
    return items.any { item ->
        if (item == excludeItem) return@any false
        val itemRect = IntRect(item.x, item.y, item.safeSpanX, item.safeSpanY)
        targetRect.intersects(itemRect)
    }
}

/** Helper for rectangle intersection tests. */
private data class IntRect(val x: Int, val y: Int, val spanX: Int, val spanY: Int) {
    fun intersects(other: IntRect): Boolean {
        return x < other.x + other.spanX &&
            x + spanX > other.x &&
            y < other.y + other.spanY &&
            y + spanY > other.y
    }
}

/** Finds an item in the [WorkspaceSpec] at the location defined by [LocationSelectorSpec]. */
fun LocationSelectorSpec.findItem(workspace: WorkspaceSpec): WorkspaceItemSpec? {
    if (screenIndex != null && x != null && y != null) {
        return workspace.screens.getOrNull(screenIndex)?.items?.find { it.x == x && it.y == y }
    }
    if (rank != null) {
        return workspace.hotseat.items.getOrNull(rank)?.toWorkspaceItemSpec()
    }
    return null
}
