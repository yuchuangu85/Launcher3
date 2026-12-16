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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoveScreenValidatorTest {

    private val workspaceRepository = FakeWorkspaceRepository()

    @Test
    fun validate_validScreenIndex_returnsValid(): Unit = runBlocking {
        workspaceRepository.workspace =
            createWorkspace(screens = listOf(WorkspaceScreenSpec(items = emptyList())))
        val validator = RemoveScreenValidator(screenIndex = 0, repository = workspaceRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_invalidScreenIndexNegative_returnsInvalid(): Unit = runBlocking {
        workspaceRepository.workspace =
            createWorkspace(screens = listOf(WorkspaceScreenSpec(items = emptyList())))
        val validator = RemoveScreenValidator(screenIndex = -1, repository = workspaceRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        assertThat((result as ValidationResult.Invalid).errorCode?.code)
            .isEqualTo(ErrorCode.SCREEN_NOT_FOUND)
    }

    @Test
    fun validate_invalidScreenIndexOutOfBounds_returnsInvalid(): Unit = runBlocking {
        workspaceRepository.workspace =
            createWorkspace(screens = listOf(WorkspaceScreenSpec(items = emptyList())))
        val validator = RemoveScreenValidator(screenIndex = 1, repository = workspaceRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        assertThat((result as ValidationResult.Invalid).errorCode?.code)
            .isEqualTo(ErrorCode.SCREEN_NOT_FOUND)
    }

    private fun createWorkspace(
        screens: List<WorkspaceScreenSpec> = emptyList(),
        hotseat: HotseatSpec = HotseatSpec(emptyList()),
    ) = WorkspaceSpec(screens = screens, hotseat = hotseat, rows = null, columns = null)
}
