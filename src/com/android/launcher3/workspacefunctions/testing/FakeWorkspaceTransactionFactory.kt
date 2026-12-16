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
package com.android.launcher3.workspacefunctions.testing

import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.MoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.RemoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction
import com.android.launcher3.appfunctions.workspace.WorkspaceTransactionFactory

/** A fake implementation of [WorkspaceTransactionFactory] for testing purposes. */
class FakeWorkspaceTransactionFactory : WorkspaceTransactionFactory {
    var lastRemoveItemParams: RemoveItemParamsSpec? = null
    var lastMoveItemParams: MoveItemParamsSpec? = null
    var lastAddItemParams: AddItemParamsSpec? = null
    var lastRemoveScreenIndex: Int? = null
    var lastCreatedTransaction: FakeWorkspaceTransaction? = null
    var nextTransactionResult: WorkspaceSpec? = null

    override fun createRemoveItemTransaction(params: RemoveItemParamsSpec): WorkspaceTransaction {
        lastRemoveItemParams = params
        lastCreatedTransaction = FakeWorkspaceTransaction().apply {
            resultWorkspace = nextTransactionResult
        }
        return lastCreatedTransaction!!
    }

    override fun createMoveItemTransaction(params: MoveItemParamsSpec): WorkspaceTransaction {
        lastMoveItemParams = params
        lastCreatedTransaction = FakeWorkspaceTransaction().apply {
            resultWorkspace = nextTransactionResult
        }
        return lastCreatedTransaction!!
    }

    override fun createAddItemTransaction(params: AddItemParamsSpec): WorkspaceTransaction {
        lastAddItemParams = params
        lastCreatedTransaction = FakeWorkspaceTransaction().apply {
            resultWorkspace = nextTransactionResult
        }
        return lastCreatedTransaction!!
    }

    override fun createRemoveScreenTransaction(screenIndex: Int): WorkspaceTransaction {
        lastRemoveScreenIndex = screenIndex
        lastCreatedTransaction = FakeWorkspaceTransaction().apply {
            resultWorkspace = nextTransactionResult
        }
        return lastCreatedTransaction!!
    }

    override fun createCreateFolderTransaction(
        params: com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
    ): WorkspaceTransaction {
        lastCreatedTransaction = FakeWorkspaceTransaction().apply {
            resultWorkspace = nextTransactionResult
        }
        return lastCreatedTransaction!!
    }
}
