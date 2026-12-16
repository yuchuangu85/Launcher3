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
import com.android.launcher3.appfunctions.workspace.HotseatItemSpec
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocationSelectorValidatorTest {

    private val fakeRepository =
        FakeWorkspaceRepository().apply {
            workspace =
                WorkspaceSpec(
                    screens =
                        listOf(
                            WorkspaceScreenSpec(items = listOf(WorkspaceItemSpec(x = 0, y = 0))),
                            WorkspaceScreenSpec(items = emptyList()),
                        ),
                    hotseat =
                        HotseatSpec(
                            items = listOf(HotseatItemSpec(packageName = "com.android.launcher3"))
                        ),
                    rows = null,
                    columns = null,
                )
        }

    @Test
    fun validate_validCoordinatesWithSpan_returnsValid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 1, y = 1)
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 2)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_coordinatesSpanOccupied_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 0, y = 0)
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 2)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_coordinatesSpanPartialOverlap_returnsInvalid(): Unit = runBlocking {
        fakeRepository.workspace =
            fakeRepository.workspace.copy(
                screens =
                    listOf(
                        WorkspaceScreenSpec(items = listOf(WorkspaceItemSpec(x = 2, y = 2))),
                        WorkspaceScreenSpec(items = emptyList()),
                    )
            )
        val selector = createSelector(screenIndex = 0, x = 1, y = 1)
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 2)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_coordinatesOutOfBounds_returnsInvalid(): Unit = runBlocking {
        fakeRepository.workspace = fakeRepository.workspace.copy(columns = 5, rows = 5)
        val selector = createSelector(screenIndex = 0, x = 4, y = 4)
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 2)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_hotseatWidget_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(rank = 1)
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 1)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_validCoordinates_returnsValid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 1, y = 1)
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_validFirstAvailable_returnsValid(): Unit = runBlocking {
        val selector = createSelector(firstAvailableScreenIndex = 0, searchFrom = "FROM_TOP_LEFT")
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_validFirstAvailableWithSpan_returnsValid(): Unit = runBlocking {
        val selector = createSelector(firstAvailableScreenIndex = 0, searchFrom = "FROM_TOP_LEFT")
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 2, spanY = 2)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_firstAvailableWithSpanOccupied_returnsInvalid(): Unit = runBlocking {
        // Fill screen so no 2x2 space is available
        fakeRepository.workspace =
            fakeRepository.workspace.copy(
                columns = 3,
                rows = 3,
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(x = 1, y = 1) // Blocks center of 3x3
                                )
                        )
                    ),
            )
        val selector = createSelector(firstAvailableScreenIndex = 0, searchFrom = "FROM_TOP_LEFT")
        val validator = LocationSelectorValidator(selector, fakeRepository, spanX = 3, spanY = 3)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_validHotseat_returnsValid(): Unit = runBlocking {
        val selector = createSelector(rank = 1) // 1 item is occupied, so rank 1 is free
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_validHotseatFirstAvailable_returnsValid(): Unit = runBlocking {
        val selector = createSelector() // All null -> hotseat first available
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_incompleteCoordinates_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 1) // Missing y
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_mixingParameters_evaluatesInOrder(): Unit = runBlocking {
        // Valid first available, but invalid coordinates
        val selector =
            createSelector(
                screenIndex = 5, // Screen 5 doesn't exist
                x = 1,
                y = 1,
                firstAvailableScreenIndex = 0, // Valid
                searchFrom = "FROM_TOP_LEFT",
            )
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        // It should fail on coordinates validation since coordinates are evaluated first,
        // and not fall back to evaluating first available.
        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.SCREEN_NOT_FOUND)
    }

    @Test
    fun validate_mixingParameters_usesFirstValidMatchInOrder(): Unit = runBlocking {
        // Valid coordinates, invalid first available
        val selector =
            createSelector(
                screenIndex = 0, // Valid
                x = 1,
                y = 1,
                firstAvailableScreenIndex = 5, // Invalid
                searchFrom = "FROM_TOP_LEFT",
            )
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        // It should succeed on coordinates validation since coordinates are evaluated first.
        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_coordinatesTargetScreenNotFound_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 5, x = 1, y = 1) // Screen 5 doesn't exist
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.SCREEN_NOT_FOUND)
    }

    @Test
    fun validate_firstAvailableTargetScreenNotFound_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(firstAvailableScreenIndex = 5, searchFrom = "FROM_TOP_LEFT")
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.SCREEN_NOT_FOUND)
    }

    @Test
    fun validate_coordinatesLocationOccupied_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 0, y = 0) // Item already at 0,0
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_hotseatLocationOccupied_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(rank = 0) // Item already at rank 0
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_hotseatLocationOutOfBounds_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(rank = 10) // Only 5 slots by default, so 10 is out of bounds
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_coordinatesLocationOccupiedByWidgetSpan_returnsInvalid(): Unit = runBlocking {
        fakeRepository.workspace =
            WorkspaceSpec(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items = listOf(WorkspaceItemSpec(x = 2, y = 2, spanX = 2, spanY = 2))
                        )
                    ),
                hotseat = HotseatSpec(emptyList()),
                rows = null,
                columns = null,
            )
        val selector = createSelector(screenIndex = 0, x = 3, y = 3) // Inside 2x2 widget at 2,2
        val validator = LocationSelectorValidator(selector, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.LOCATION_OCCUPIED)
    }

    @Test
    fun validate_folderOccupancyNotAllowed_returnsInvalid(): Unit = runBlocking {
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
                                        items = listOf(),
                                    )
                                )
                        )
                    )
            )
        val selector = createSelector(screenIndex = 0, x = 0, y = 0)
        val validator =
            LocationSelectorValidator(
                selector,
                fakeRepository,
                spanX = 2,
                spanY = 2,
                canAddItemToFolder = false,
            )

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_folderOccupancyAllowed_returnsValid(): Unit = runBlocking {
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
                                        items = listOf(),
                                    )
                                )
                        )
                    )
            )
        val selector = createSelector(screenIndex = 0, x = 1, y = 1)
        val validator =
            LocationSelectorValidator(selector, fakeRepository, canAddItemToFolder = true)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    private fun createSelector(
        screenIndex: Int? = null,
        x: Int? = null,
        y: Int? = null,
        rank: Int? = null,
        firstAvailableScreenIndex: Int? = null,
        searchFrom: String? = null,
    ) = LocationSelectorSpec(screenIndex, x, y, rank, firstAvailableScreenIndex, searchFrom)
}
