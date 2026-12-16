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

import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
import com.android.launcher3.appfunctions.workspace.MoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.RemoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction
import com.android.launcher3.appfunctions.workspace.WorkspaceTransactionFactory
import javax.inject.Inject

/** Concrete implementation of [WorkspaceTransactionFactory]. */
class WorkspaceTransactionFactoryImpl
@Inject
constructor(
    private val removeItemFactory: RemoveItemTransaction.Factory,
    private val removeScreenFactory: RemoveScreenTransaction.Factory,
    private val moveItemFactory: MoveItemTransaction.Factory,
    private val addItemFactory: AddItemTransaction.Factory,
    private val createFolderFactory: CreateFolderTransaction.Factory,
) : WorkspaceTransactionFactory {

    override fun createRemoveItemTransaction(params: RemoveItemParamsSpec): WorkspaceTransaction {
        return removeItemFactory.create(params)
    }

    override fun createRemoveScreenTransaction(screenIndex: Int): WorkspaceTransaction {
        return removeScreenFactory.create(screenIndex)
    }

    override fun createMoveItemTransaction(params: MoveItemParamsSpec): WorkspaceTransaction {
        return moveItemFactory.create(params)
    }

    override fun createAddItemTransaction(params: AddItemParamsSpec): WorkspaceTransaction {
        return addItemFactory.create(params)
    }

    override fun createCreateFolderTransaction(
        params: CreateFolderParamsSpec
    ): WorkspaceTransaction {
        return createFolderFactory.create(params)
    }
}
