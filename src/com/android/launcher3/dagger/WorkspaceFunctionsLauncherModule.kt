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

package com.android.launcher3.dagger

import com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions
import com.android.launcher3.logging.DumpManager
import com.android.launcher3.workspacefunctions.WorkspaceFunctionsComponent
import dagger.Module
import dagger.Provides

/** A module that installs workspace functions for launcher. */
@Module(subcomponents = [WorkspaceFunctionsComponent::class])
object WorkspaceFunctionsLauncherModule {

    @Provides
    @LauncherAppSingleton
    fun provideWorkspaceAppFunctions(
        builder: WorkspaceFunctionsComponent.Builder,
        dumpManager: DumpManager,
    ): WorkspaceAppFunctions {
        val component = builder.build()
        val repository = component.getWorkspaceRepository()
        val transactionFactory = component.getWorkspaceTransactionFactory()
        val logbook = component.getAppFunctionLogbook()
        val workspaceReloader = component.getWorkspaceReloader()

        if (logbook is DumpManager.LauncherDumpable) {
            dumpManager.register(logbook)
        }

        return WorkspaceAppFunctions(repository, transactionFactory, logbook, workspaceReloader)
    }
}
