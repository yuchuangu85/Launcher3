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

import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.canBeInFolder
import com.android.launcher3.appfunctions.workspace.safeSpanX
import com.android.launcher3.appfunctions.workspace.safeSpanY

/**
 * Validates a [AddItemParamsSpec].
 *
 * @param params The specification detailing the item and its intended location.
 * @param repository The repository to query existing launcher state.
 */
class AddItemValidator(
    private val params: AddItemParamsSpec,
    private val repository: WorkspaceRepository,
) : SelectorValidator {
    override suspend fun validate(): ValidationResult {
        val itemResult = UnplacedItemValidator(params.item, repository).validate()
        if (itemResult is ValidationResult.Invalid) {
            return itemResult
        }

        val spanX = params.item.safeSpanX
        val spanY = params.item.safeSpanY

        val locationResult =
            LocationSelectorValidator(
                    locationSelector = params.location,
                    repository = repository,
                    spanX = spanX,
                    spanY = spanY,
                    canAddItemToFolder = params.item.canBeInFolder,
                )
                .validate()

        return locationResult
    }
}
