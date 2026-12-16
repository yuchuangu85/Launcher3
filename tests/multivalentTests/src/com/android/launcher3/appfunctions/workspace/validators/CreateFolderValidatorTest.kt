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
import com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.HotseatItemSpec
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CreateFolderValidatorTest {

    private val fakeRepository =
        FakeWorkspaceRepository().apply {
            workspace =
                WorkspaceSpec(
                    screens = listOf(WorkspaceScreenSpec(items = emptyList())),
                    hotseat = HotseatSpec(items = listOf(HotseatItemSpec())),
                    rows = null,
                    columns = null,
                )
            installedApps =
                listOf(
                    createUnplacedAppSpec(packageName = "p1", className = "c1"),
                    createUnplacedAppSpec(packageName = "p2", className = "c2"),
                )
        }

    @Test
    fun validate_validCreateFolder_returnsValid(): Unit = runBlocking {
        val params =
            CreateFolderParamsSpec(
                title = "TestFolder",
                items =
                    listOf(
                        createUnplacedAppSpec(packageName = "p1", className = "c1"),
                        createUnplacedAppSpec(packageName = "p2", className = "c2"),
                    ),
                location = createLocationSelector(screenIndex = 0, x = 0, y = 0),
            )
        val validator = CreateFolderValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_invalidLocation_returnsInvalid(): Unit = runBlocking {
        val params =
            CreateFolderParamsSpec(
                title = "TestFolder",
                items =
                    listOf(
                        createUnplacedAppSpec(packageName = "p1", className = "c1"),
                        createUnplacedAppSpec(packageName = "p2", className = "c2"),
                    ),
                location = createLocationSelector(screenIndex = 0, x = -1, y = 0),
            )
        val validator = CreateFolderValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_appNotInstalled_returnsInvalid(): Unit = runBlocking {
        val params =
            CreateFolderParamsSpec(
                title = "TestFolder",
                items =
                    listOf(
                        createUnplacedAppSpec(packageName = "non.existent", className = "c1"),
                        createUnplacedAppSpec(packageName = "p2", className = "c2"),
                    ),
                location = createLocationSelector(screenIndex = 0, x = 0, y = 0),
            )
        val validator = CreateFolderValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.ITEM_NOT_FOUND)
    }

    @Test
    fun validate_lessThanTwoItems_returnsInvalid(): Unit = runBlocking {
        val params =
            CreateFolderParamsSpec(
                title = "TestFolder",
                items = listOf(createUnplacedAppSpec(packageName = "p1", className = "c1")),
                location = createLocationSelector(screenIndex = 0, x = 0, y = 0),
            )
        val validator = CreateFolderValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    private fun createUnplacedAppSpec(
        packageName: String,
        className: String,
        label: String? = null,
        category: String? = null,
    ) = UnplacedAppSpec(packageName, className, label, category)

    private fun createLocationSelector(
        screenIndex: Int? = null,
        x: Int? = null,
        y: Int? = null,
        rank: Int? = null,
        firstAvailableScreenIndex: Int? = null,
        searchFrom: String? = null,
    ) = LocationSelectorSpec(screenIndex, x, y, rank, firstAvailableScreenIndex, searchFrom)
}
