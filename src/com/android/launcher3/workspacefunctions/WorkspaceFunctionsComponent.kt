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

import com.android.launcher3.appfunctions.workspace.WorkspaceReloader
import com.android.launcher3.appfunctions.workspace.WorkspaceRepository
import com.android.launcher3.appfunctions.workspace.WorkspaceTransactionFactory
import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import dagger.Subcomponent

/** Subcomponent for Dagger injection for WorkspaceFunctions. */
@WorkspaceFunctionsSingletonScope
@Subcomponent(modules = [WorkspaceFunctionsModule::class])
interface WorkspaceFunctionsComponent {

    /** Returns the WorkspaceRepository instance. */
    fun getWorkspaceRepository(): WorkspaceRepository

    /** Returns the WorkspaceTransactionFactory instance. */
    fun getWorkspaceTransactionFactory(): WorkspaceTransactionFactory

    /** Returns the AppFunctionLogbook instance. */
    fun getAppFunctionLogbook(): AppFunctionLogbook

    /** Returns the WorkspaceReloader instance. */
    fun getWorkspaceReloader(): WorkspaceReloader

    /** Builder for WorkspaceFunctionsComponent. */
    @Subcomponent.Builder
    interface Builder {
        fun build(): WorkspaceFunctionsComponent
    }
}
