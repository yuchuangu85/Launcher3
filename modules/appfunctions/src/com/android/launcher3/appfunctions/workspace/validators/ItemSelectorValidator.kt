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

import com.android.launcher3.appfunctions.workspace.AppInFolderSpec
import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.HotseatItemSpec
import com.android.launcher3.appfunctions.workspace.ItemSelectorSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.toWorkspaceItemSpec

/**
 * Validates that an [ItemSelectorSpec] is correctly specified. Responsible for logic to find any
 * existing item placed in the Launcher model.
 *
 * @param selector The criteria used to find matching elements in the hierarchy.
 */
class ItemSelectorValidator(private val selector: ItemSelectorSpec) : SelectorValidator {
    override suspend fun validate(): ValidationResult {
        return if (selector.isComplete()) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid(
                message = "Invalid item selector",
                errorCode = ErrorCode(ErrorCode.INVALID_PARAMETERS),
            )
        }
    }
}

/** Returns true if the selector has enough information to identify an item. */
fun ItemSelectorSpec.isComplete(): Boolean {
    return (label != null) ||
        (hotseatRank != null) ||
        (screenIndex != null && x != null && y != null) ||
        (packageName != null && className != null)
}

/** Matches a [WorkspaceItemSpec] at a specific screen index. */
fun ItemSelectorSpec.matchesItemSpec(item: WorkspaceItemSpec, screenIndex: Int): Boolean {
    return matchesItemSpec(
        packageName = item.packageName,
        className = item.className,
        labels = listOf(item.label, item.appLabel, item.title),
        screenIndex = screenIndex,
        x = item.x,
        y = item.y,
        isInDesktop = true,
    )
}

/** Matches a [HotseatItemSpec] at a specific hotseat rank. */
fun ItemSelectorSpec.matchesItemSpec(item: HotseatItemSpec, hotseatRank: Int): Boolean {
    return matchesItemSpec(
        packageName = item.packageName,
        className = item.className,
        labels = listOf(item.label, item.appLabel, item.title),
        hotseatRank = hotseatRank,
        isInHotseat = true,
    )
}

/** Matches an [AppInFolderSpec] */
fun ItemSelectorSpec.matchesItemSpec(item: AppInFolderSpec): Boolean {
    return matchesItemSpec(
        packageName = item.packageName,
        className = item.className,
        labels = listOf(item.label),
    )
}

/**
 * Base matching logic shared across all item types.
 *
 * This function handles the actual property comparison logic of the [ItemSelectorSpec].
 */
fun ItemSelectorSpec.matchesItemSpec(
    packageName: String? = null,
    className: String? = null,
    labels: List<CharSequence?> = emptyList(),
    screenIndex: Int? = null,
    x: Int? = null,
    y: Int? = null,
    hotseatRank: Int? = null,
    isInHotseat: Boolean = false,
    isInDesktop: Boolean = false,
): Boolean {
    if (this.hotseatRank != null) {
        if (!isInHotseat || this.hotseatRank != hotseatRank) return false
    }
    if (this.screenIndex != null && this.x != null && this.y != null) {
        if (!isInDesktop || this.screenIndex != screenIndex || this.x != x || this.y != y) {
            return false
        }
    }
    if (this.packageName != null) {
        if (this.packageName != packageName) return false
    }
    if (this.className != null) {
        if (this.className != className) return false
    }
    if (this.label != null) {
        if (!labels.any { it?.toString()?.equals(this.label, ignoreCase = true) == true }) {
            return false
        }
    }
    return true
}

/** Finds an item in the [WorkspaceSpec] matching the [ItemSelectorSpec]. */
fun ItemSelectorSpec.findItem(workspace: WorkspaceSpec): WorkspaceItemSpec? {
    // Targeted workspace search
    if (screenIndex != null && x != null && y != null) {
        val item = workspace.screens.getOrNull(screenIndex)?.items?.find { it.x == x && it.y == y }
        return item?.takeIf { matchesItemSpec(it, screenIndex) } ?: findInFolder(item?.items, x, y)
    }

    // Targeted hotseat search
    hotseatRank?.let { rank ->
        val item = workspace.hotseat.items.getOrNull(rank)
        return item?.takeIf { matchesItemSpec(it, rank) }?.toWorkspaceItemSpec()
            ?: findInFolder(item?.items, -1, -1)
    }

    // Global search fallback
    return findInWorkspace(workspace) ?: findInHotseat(workspace) ?: findInFolders(workspace)
}

private fun ItemSelectorSpec.findInFolder(
    items: List<AppInFolderSpec>?,
    x: Int,
    y: Int,
): WorkspaceItemSpec? {
    return items
        ?.find { matchesItemSpec(it) }
        ?.let { matched ->
            WorkspaceItemSpec(
                packageName = matched.packageName,
                className = matched.className,
                label = matched.label,
                x = x,
                y = y,
                spanX = 1,
                spanY = 1,
            )
        }
}

private fun ItemSelectorSpec.findInWorkspace(workspace: WorkspaceSpec): WorkspaceItemSpec? {
    for ((screenIndex, screen) in workspace.screens.withIndex()) {
        val item = screen.items.find { matchesItemSpec(it, screenIndex) }
        if (item != null) return item
    }
    return null
}

private fun ItemSelectorSpec.findInHotseat(workspace: WorkspaceSpec): WorkspaceItemSpec? {
    for ((index, item) in workspace.hotseat.items.withIndex()) {
        if (matchesItemSpec(item, index)) return item.toWorkspaceItemSpec()
    }
    return null
}

private fun ItemSelectorSpec.findInFolders(workspace: WorkspaceSpec): WorkspaceItemSpec? {
    // Search screens
    for (screen in workspace.screens) {
        for (item in screen.items) {
            findInFolder(item.items, item.x, item.y)?.let {
                return it
            }
        }
    }
    // Search hotseat
    for ((index, item) in workspace.hotseat.items.withIndex()) {
        findInFolder(item.items, -1, -1)?.let {
            return it
        }
    }
    return null
}
