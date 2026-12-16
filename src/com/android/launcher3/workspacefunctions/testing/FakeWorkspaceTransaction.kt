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

import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTransaction

/** A fake implementation of [WorkspaceTransaction] for testing purposes. */
class FakeWorkspaceTransaction : WorkspaceTransaction {
    var executeCalled = false
    var resultWorkspace: WorkspaceSpec? = null

    override suspend fun execute(): WorkspaceSpec {
        executeCalled = true
        return resultWorkspace ?: WorkspaceSpec(emptyList(), HotseatSpec(emptyList()), null, null)
    }
}
