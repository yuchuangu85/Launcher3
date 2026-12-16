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

package com.android.launcher3.appfunctions.workspace

import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions.Proof
import com.android.launcher3.appfunctions.workspace.validators.AddItemValidator
import com.android.launcher3.appfunctions.workspace.validators.CreateFolderValidator
import com.android.launcher3.appfunctions.workspace.validators.MoveItemValidator
import com.android.launcher3.appfunctions.workspace.validators.RemoveItemValidator
import com.android.launcher3.appfunctions.workspace.validators.RemoveScreenValidator
import com.android.launcher3.appfunctions.workspace.validators.SelectorValidator
import com.android.launcher3.appfunctions.workspace.validators.ValidationResult

/** Manages workspace mutations by validating requests before execution. */
class WorkspaceMutationManager(
    private val repository: WorkspaceRepository,
    private val transactionFactory: WorkspaceTransactionFactory,
    private val logbook: AppFunctionLogbook,
    private val workspaceReloader: WorkspaceReloader,
) {
    /**
     * Executes a remove item operation after validation.
     *
     * @param params Parameters for the remove operation.
     * @return [WorkspaceUpdateResult] indicating success or failure.
     */
    suspend fun removeItem(params: RemoveItemParamsSpec): WorkspaceUpdateResult {
        logbook.log(TAG, "Executing removeItem with params: $params")
        return executeMutation(
            validator = RemoveItemValidator(params, repository),
            executeTransaction = {
                transactionFactory.createRemoveItemTransaction(params).execute()
            },
            successMessage = "Item removed",
            proof = Proof.REMOVE_ITEM_PROOF,
        )
    }

    /**
     * Executes a move item operation after validation.
     *
     * @param params Parameters for the move operation.
     * @return [WorkspaceUpdateResult] indicating success or failure.
     */
    suspend fun moveItem(params: MoveItemParamsSpec): WorkspaceUpdateResult {
        logbook.log(TAG, "Executing moveItem with params: $params")
        return executeMutation(
            validator = MoveItemValidator(params, repository),
            executeTransaction = { transactionFactory.createMoveItemTransaction(params).execute() },
            successMessage = "Item moved",
            proof = Proof.MOVE_ITEM_PROOF,
        )
    }

    /**
     * Executes an add item operation after validation.
     *
     * @param params Parameters for the add operation.
     * @return [WorkspaceUpdateResult] indicating success or failure.
     */
    suspend fun addItem(params: AddItemParamsSpec): WorkspaceUpdateResult {
        logbook.log(TAG, "Executing addItem with params: $params")
        return executeMutation(
            validator = AddItemValidator(params, repository),
            executeTransaction = { transactionFactory.createAddItemTransaction(params).execute() },
            successMessage = "Item added",
            proof = Proof.ADD_ITEM_PROOF,
        )
    }

    /**
     * Executes a remove screen operation after validation.
     *
     * @param screenIndex Index of screen to remove.
     * @return [WorkspaceUpdateResult] indicating success or failure.
     */
    suspend fun removeScreen(screenIndex: Int): WorkspaceUpdateResult {
        logbook.log(TAG, "Executing removeScreen for index: $screenIndex")
        return executeMutation(
            validator = RemoveScreenValidator(screenIndex, repository),
            executeTransaction = {
                transactionFactory.createRemoveScreenTransaction(screenIndex).execute()
            },
            successMessage = "Screen removed",
            proof = Proof.REMOVE_SCREEN_PROOF,
        )
    }

    /**
     * Executes a create folder operation after validation.
     *
     * @param params Parameters for the create folder operation.
     * @return [WorkspaceUpdateResult] indicating success or failure.
     */
    suspend fun createFolder(params: CreateFolderParamsSpec): WorkspaceUpdateResult {
        logbook.log(TAG, "Executing createFolder with params: $params")
        return executeMutation(
            validator = CreateFolderValidator(params, repository),
            executeTransaction = {
                transactionFactory.createCreateFolderTransaction(params).execute()
            },
            successMessage = "Folder created",
            proof = Proof.CREATE_FOLDER_PROOF,
        )
    }

    private suspend fun executeMutation(
        validator: SelectorValidator,
        executeTransaction: suspend () -> WorkspaceSpec,
        successMessage: String,
        proof: Proof,
    ): WorkspaceUpdateResult {
        logbook.log(TAG, "Validating mutation...")
        return when (val validationResult = validator.validate()) {
            is ValidationResult.Valid -> {
                logbook.log(TAG, "Validation successful, executing transaction")
                val beforeWorkspace = repository.getWorkspace()
                val afterWorkspace = try {
                    val after = executeTransaction()
                    workspaceReloader.reload()
                    after
                } catch (e: Exception) {
                    logbook.log(TAG, "Transaction failed: ${e.message}")
                    throw ErrorCode(ErrorCode.PROVIDER_ERROR)
                        .toAppFunctionException(e.message ?: "Unknown error")
                }

                val diffString = WorkspaceDiff.diff(beforeWorkspace, afterWorkspace)

                // TODO b/493993708: replace any dummy data with real implementation
                WorkspaceUpdateResult(
                    success = true,
                    message = successMessage,
                    changes = diffString,
                    errorCode = null,
                    resolvedItemIdentifier = null,
                    resolutionDetails = null,
                    proof = proof,
                )
            }

            is ValidationResult.Invalid -> {
                logbook.log(TAG, "Validation failed: ${validationResult.message}")
                throw requireNotNull(validationResult.errorCode)
                    .toAppFunctionException(validationResult.message)
            }
        }
    }

    companion object {
        private const val TAG = "WorkspaceMutationManager"
    }
}
