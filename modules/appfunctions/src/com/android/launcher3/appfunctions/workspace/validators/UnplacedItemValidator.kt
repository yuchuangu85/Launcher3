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
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.UnplacedWidgetSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.isFolder
import com.android.launcher3.appfunctions.workspace.isShortcut
import com.android.launcher3.appfunctions.workspace.isWidget

/**
 * Validates an [UnplacedItemSpec] against the system state. Responsible for logic around
 * identifying valid, available items to place on Launcher.
 *
 * @param item The incoming spec descriptor to resolve against local device apps/widgets.
 * @param repository The database accessor for fetching locally installed resources.
 */
class UnplacedItemValidator(
    private val item: UnplacedItemSpec,
    private val repository: WorkspaceRepository,
) : SelectorValidator {

    override suspend fun validate(): ValidationResult {
        return when {
            item.isFolder -> item.validateUnplacedFolder(repository)
            item.isShortcut -> item.validateUnplacedShortcut(repository)
            item.isWidget -> item.validateUnplacedWidget(repository)
            else -> item.validateUnplacedApp(repository)
        }
    }
}

/** Validates that an [UnplacedItemSpec] represents a valid installed app. */
suspend fun UnplacedItemSpec.validateUnplacedApp(
    repository: WorkspaceRepository
): ValidationResult {
    if (packageName.isNullOrEmpty() && appLabel.isNullOrEmpty()) {
        return ValidationResult.Invalid(
            "Invalid unplaced item",
            ErrorCode(ErrorCode.INVALID_PARAMETERS),
        )
    }
    val installedApps = repository.getInstalledApps(orderByUsageStats = false)
    val resolvedApp =
        resolveApp(installedApps)
            ?: return ValidationResult.Invalid(
                "App not found: ${appLabel ?: packageName}",
                ErrorCode(ErrorCode.ITEM_NOT_FOUND),
            )
    return ValidationResult.Valid
}

/** Validates that an [UnplacedItemSpec] represents a valid installed widget with correct spans. */
suspend fun UnplacedItemSpec.validateUnplacedWidget(
    repository: WorkspaceRepository
): ValidationResult {
    val spanX = spanX ?: 0
    val spanY = spanY ?: 0
    if (spanX <= 0 || spanY <= 0) {
        return ValidationResult.Invalid(
            "Invalid widget spans: ${spanX}x${spanY}",
            ErrorCode(ErrorCode.INVALID_PARAMETERS),
        )
    }

    val installedWidgets = repository.getInstalledWidgets(orderByUsageStats = false)
    val resolvedWidget =
        resolveWidget(installedWidgets)
            ?: return ValidationResult.Invalid(
                "Widget not found: ${packageName}/${className}",
                ErrorCode(ErrorCode.ITEM_NOT_FOUND),
            )

    return ValidationResult.Valid
}

/** Validates that an [UnplacedItemSpec] represents a valid shortcut. */
suspend fun UnplacedItemSpec.validateUnplacedShortcut(
    repository: WorkspaceRepository
): ValidationResult {
    // TODO: add functionality for requesting shortcuts.
    // This should include adding a getInstalledShortcuts function to discover valid shortcut IDs.
    return validateUnplacedApp(repository)
}

/** Validates that an [UnplacedItemSpec] represents a valid folder containing installed apps. */
suspend fun UnplacedItemSpec.validateUnplacedFolder(
    repository: WorkspaceRepository
): ValidationResult {
    val folderItems = items
    if (folderItems == null || folderItems.size < 2) {
        return ValidationResult.Invalid(
            "Folder must contain at least two items",
            ErrorCode(ErrorCode.INVALID_PARAMETERS),
        )
    }
    val installedApps = repository.getInstalledApps(orderByUsageStats = false)
    for (folderItem in folderItems) {
        val found =
            installedApps.any {
                it.packageName == folderItem.packageName && it.className == folderItem.className
            }
        if (!found) {
            return ValidationResult.Invalid(
                "Folder item not installed: ${folderItem.packageName}",
                ErrorCode(ErrorCode.ITEM_NOT_FOUND),
            )
        }
    }
    return ValidationResult.Valid
}

/** Resolves an [UnplacedItemSpec] to an installed [UnplacedAppSpec]. */
fun UnplacedItemSpec.resolveApp(installed: List<UnplacedAppSpec>): UnplacedAppSpec? {
    if (packageName != null && className != null) {
        return installed.find { it.packageName == packageName && it.className == className }
    }
    if (appLabel != null) {
        return installed.find { it.label?.equals(appLabel, ignoreCase = true) == true }
    }
    if (packageName != null) {
        return installed.find { it.packageName == packageName }
    }
    return null
}

/** Resolves an [UnplacedItemSpec] to an installed [UnplacedWidgetSpec]. */
fun UnplacedItemSpec.resolveWidget(installed: List<UnplacedWidgetSpec>): UnplacedWidgetSpec? {
    return installed.find { it.packageName == packageName && it.className == className }
}
