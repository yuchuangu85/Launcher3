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

/** A factory for creating [WorkspaceTransaction] instances. */
interface WorkspaceTransactionFactory {
    /**
     * Creates a new [WorkspaceTransaction] for removing an item.
     *
     * @param params Parameters for the remove operation.
     * @return A [WorkspaceTransaction] instance.
     */
    fun createRemoveItemTransaction(params: RemoveItemParamsSpec): WorkspaceTransaction

    /**
     * Creates a new [WorkspaceTransaction] for removing a screen.
     *
     * @param screenIndex Index of screen to remove.
     * @return A [WorkspaceTransaction] instance.
     */
    fun createRemoveScreenTransaction(screenIndex: Int): WorkspaceTransaction

    /**
     * Creates a new [WorkspaceTransaction] for moving an item.
     *
     * @param params Parameters for the move operation.
     * @return A [WorkspaceTransaction] instance.
     */
    fun createMoveItemTransaction(params: MoveItemParamsSpec): WorkspaceTransaction

    /**
     * Creates a new [WorkspaceTransaction] for adding an item.
     *
     * @param params Parameters for the add operation.
     * @return A [WorkspaceTransaction] instance.
     */
    fun createAddItemTransaction(params: AddItemParamsSpec): WorkspaceTransaction

    /**
     * Creates a new [WorkspaceTransaction] for creating a folder.
     *
     * @param params Parameters for the create folder operation.
     * @return A [WorkspaceTransaction] instance.
     */
    fun createCreateFolderTransaction(params: CreateFolderParamsSpec): WorkspaceTransaction
}
