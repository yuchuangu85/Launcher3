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
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository

/**
 * Validates that the screen requested to be removed exists in the workspace.
 *
 * @param screenIndex The index mapping to the screen targeted for deletion.
 * @param repository The source providing available screen topologies.
 */
class RemoveScreenValidator(
    private val screenIndex: Int,
    private val repository: WorkspaceRepository,
) : SelectorValidator {
    override suspend fun validate(): ValidationResult {
        val workspace = repository.getWorkspace()
        return if (screenIndex >= 0 && screenIndex < workspace.screens.size) {
            ValidationResult.Valid
        } else {
            ValidationResult.Invalid(
                message = "Screen index out of bounds",
                errorCode = ErrorCode(ErrorCode.SCREEN_NOT_FOUND),
            )
        }
    }
}
