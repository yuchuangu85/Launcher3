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

import com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository

/**
 * Validates a [CreateFolderParamsSpec]. Responsible for verifying that the specified apps exist on
 * the system and that the target workspace destination is unoccupied and valid.
 *
 * @param params The specification detailing the apps to bundle and their intended folder location.
 * @param repository The repository to query existing launcher state.
 */
class CreateFolderValidator(
    private val params: CreateFolderParamsSpec,
    private val repository: WorkspaceRepository,
) : SelectorValidator {

    override suspend fun validate(): ValidationResult {
        val unplacedFolderSpec = UnplacedItemSpec(title = params.title, items = params.items)

        val itemResult = UnplacedItemValidator(unplacedFolderSpec, repository).validate()
        if (itemResult is ValidationResult.Invalid) {
            return itemResult
        }

        return LocationSelectorValidator(
                locationSelector = params.location,
                repository = repository,
                spanX = 1,
                spanY = 1,
                canAddItemToFolder = false,
            )
            .validate()
    }
}
