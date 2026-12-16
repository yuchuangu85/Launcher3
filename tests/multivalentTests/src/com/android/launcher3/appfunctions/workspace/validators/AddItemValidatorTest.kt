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
import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.AppInFolderSpec
import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.HotseatItemSpec
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.UnplacedWidgetSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AddItemValidatorTest {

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
                    createUnplacedAppSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                    createUnplacedAppSpec(packageName = "p1", className = "c1"),
                    createUnplacedAppSpec(packageName = "p2", className = "c2"),
                )
        }

    @Test
    fun validate_validAddItem_returnsValid(): Unit = runBlocking {
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(screenIndex = 0, x = 0, y = 0),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_invalidLocation_returnsInvalid(): Unit = runBlocking {
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(screenIndex = 0, x = -1, y = 0),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_invalidUnplacedItem_returnsInvalid(): Unit = runBlocking {
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "non.existent", className = "App"),
                location = createLocationSelector(screenIndex = 0, x = 0, y = 0),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.ITEM_NOT_FOUND)
    }

    @Test
    fun validate_addToFolder_returnsValid(): Unit = runBlocking {
        fakeRepository.workspace =
            fakeRepository.workspace.copy(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 1,
                                        y = 1,
                                        title = "Folder",
                                        items =
                                            listOf(
                                                AppInFolderSpec(
                                                    packageName = "p1",
                                                    className = "c1",
                                                ),
                                                AppInFolderSpec(
                                                    packageName = "p2",
                                                    className = "c2",
                                                ),
                                            ),
                                    )
                                )
                        ),
                        WorkspaceScreenSpec(items = emptyList()),
                    )
            )
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(screenIndex = 0, x = 1, y = 1),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_addWidgetToFolder_returnsInvalid(): Unit = runBlocking {
        fakeRepository.installedWidgets =
            listOf(
                UnplacedWidgetSpec(
                    packageName = "com.pkg",
                    className = "com.pkg.Class",
                    spanX = 2,
                    spanY = 2,
                )
            )
        fakeRepository.workspace =
            fakeRepository.workspace.copy(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 1,
                                        y = 1,
                                        title = "Folder",
                                        items =
                                            listOf(
                                                AppInFolderSpec(
                                                    packageName = "p1",
                                                    className = "c1",
                                                ),
                                                AppInFolderSpec(
                                                    packageName = "p2",
                                                    className = "c2",
                                                ),
                                            ),
                                    )
                                )
                        ),
                        WorkspaceScreenSpec(items = emptyList()),
                    )
            )
        val params =
            AddItemParamsSpec(
                item =
                    createUnplacedItemSpec(
                        packageName = "com.pkg",
                        className = "com.pkg.Class",
                        spanX = 2,
                        spanY = 2,
                    ),
                location = createLocationSelector(screenIndex = 0, x = 1, y = 1),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_addToHotseat_returnsValid(): Unit = runBlocking {
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(rank = 1),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_addToNewScreen_returnsValid(): Unit = runBlocking {
        // Target screen index 1 when only screen 0 exists
        val params =
            AddItemParamsSpec(
                item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(screenIndex = 1, x = 0, y = 0),
            )
        val validator = AddItemValidator(params, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    private fun createUnplacedItemSpec(
        appLabel: String? = null,
        packageName: String? = null,
        className: String? = null,
        label: String? = null,
        category: String? = null,
        title: String? = null,
        items: List<UnplacedAppSpec>? = null,
        spanX: Int? = null,
        spanY: Int? = null,
        description: String? = null,
        shortcutId: String? = null,
        shortLabel: String? = null,
        longLabel: String? = null,
    ) =
        UnplacedItemSpec(
            appLabel,
            packageName,
            className,
            label,
            category,
            title,
            items,
            spanX,
            spanY,
            description,
            shortcutId,
            shortLabel,
            longLabel,
        )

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
