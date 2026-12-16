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
import com.android.launcher3.appfunctions.workspace.MoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.canBeInFolder
import com.android.launcher3.appfunctions.workspace.safeSpanX
import com.android.launcher3.appfunctions.workspace.safeSpanY

/**
 * Validates a [MoveItemParamsSpec].
 *
 * @param params The specification detailing the source item and target destination.
 * @param repository The repository to check spatial availability and bounds.
 */
class MoveItemValidator(
    private val params: MoveItemParamsSpec,
    private val repository: WorkspaceRepository,
) : SelectorValidator {
    override suspend fun validate(): ValidationResult {
        // Bypass occupancy check if we're moving the item to its current location
        val isDestinationCoordinates =
            params.destination.screenIndex != null &&
                params.destination.x != null &&
                params.destination.y != null
        if (
            isDestinationCoordinates &&
                params.destination.screenIndex == params.source.screenIndex &&
                params.destination.x == params.source.x &&
                params.destination.y == params.source.y
        ) {
            return ValidationResult.Valid
        }

        val sourceValidation = ItemSelectorValidator(params.source).validate()
        if (sourceValidation is ValidationResult.Invalid) {
            return sourceValidation
        }

        val workspace = repository.getWorkspace()
        val item =
            params.source.findItem(workspace)
                ?: return ValidationResult.Invalid(
                    message = "Source item not found",
                    errorCode = ErrorCode(ErrorCode.ITEM_NOT_FOUND),
                )

        val destinationValidation =
            LocationSelectorValidator(
                    locationSelector = params.destination,
                    repository = repository,
                    spanX = item.safeSpanX,
                    spanY = item.safeSpanY,
                    excludeItem = item,
                    canAddItemToFolder = item.canBeInFolder,
                )
                .validate()

        return destinationValidation
    }
}
