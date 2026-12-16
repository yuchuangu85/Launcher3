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

import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.MoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.RemoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.UnplacedWidgetSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions
import com.android.launcher3.appfunctions.workspace.WorkspaceReloader
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction
import com.android.launcher3.appfunctions.workspace.WorkspaceTransactionFactory
import dagger.Module
import dagger.Provides

/**
 * A module that provides a dummy [WorkspaceAppFunctions] for dagger graph that doesn't involve
 * workspace functions e.g. launcher preview.
 */
@Module
class NoOpWorkspaceFunctionsModule {

    @Provides
    fun provideWorkspaceAppFunctions(): WorkspaceAppFunctions {
        return WorkspaceAppFunctions(
            NoOpWorkspaceRepository(),
            NoOpWorkspaceTransactionFactory(),
            NoOpAppFunctionLogbook(),
            object : WorkspaceReloader {
                override suspend fun reload() {
                    // Do nothing
                }
            },
        )
    }

    private class NoOpAppFunctionLogbook : AppFunctionLogbook {
        override suspend fun log(component: String, message: String) {
            // Do nothing
        }
    }

    private class NoOpWorkspaceRepository : WorkspaceRepository {
        override suspend fun getWorkspace(): WorkspaceSpec {
            return WorkspaceSpec(
                screens = listOf(),
                hotseat = HotseatSpec(listOf()),
                rows = null,
                columns = null,
            )
        }

        override suspend fun getInstalledApps(orderByUsageStats: Boolean): List<UnplacedAppSpec> {
            return listOf()
        }

        override suspend fun getInstalledWidgets(
            orderByUsageStats: Boolean
        ): List<UnplacedWidgetSpec> {
            return listOf()
        }
    }

    private class NoOpWorkspaceTransactionFactory : WorkspaceTransactionFactory {
        override fun createRemoveItemTransaction(
            params: RemoveItemParamsSpec
        ): WorkspaceTransaction {
            return object : WorkspaceTransaction {
                override suspend fun execute(): WorkspaceSpec {
                    throw UnsupportedOperationException("Not implemented")
                }
            }
        }

        override fun createRemoveScreenTransaction(screenIndex: Int): WorkspaceTransaction {
            return object : WorkspaceTransaction {
                override suspend fun execute(): WorkspaceSpec {
                    throw UnsupportedOperationException("Not implemented")
                }
            }
        }

        override fun createMoveItemTransaction(params: MoveItemParamsSpec): WorkspaceTransaction {
            return object : WorkspaceTransaction {
                override suspend fun execute(): WorkspaceSpec {
                    throw UnsupportedOperationException("Not implemented")
                }
            }
        }

        override fun createAddItemTransaction(params: AddItemParamsSpec): WorkspaceTransaction {
            return object : WorkspaceTransaction {
                override suspend fun execute(): WorkspaceSpec {
                    throw UnsupportedOperationException("Not implemented")
                }
            }
        }

        override fun createCreateFolderTransaction(
            params: com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
        ): WorkspaceTransaction {
            return object : WorkspaceTransaction {
                override suspend fun execute(): WorkspaceSpec {
                    throw UnsupportedOperationException("Not implemented")
                }
            }
        }
    }
}
