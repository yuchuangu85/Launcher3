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
import com.android.launcher3.appfunctions.workspace.AppInFolderSpec
import com.android.launcher3.appfunctions.workspace.ErrorCode
import com.android.launcher3.appfunctions.workspace.HotseatItemSpec
import com.android.launcher3.appfunctions.workspace.HotseatSpec
import com.android.launcher3.appfunctions.workspace.ItemSelectorSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceScreenSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceSpec
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ItemSelectorValidatorTest {

    @Test
    fun validate_withLabel_returnsValid(): Unit = runBlocking {
        val selector = createSelector(label = "Gmail")
        val validator = ItemSelectorValidator(selector)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Valid::class.java)
    }

    @Test
    fun validate_withHotseatRank_returnsValid(): Unit = runBlocking {
        val selector = createSelector(hotseatRank = 0)
        val validator = ItemSelectorValidator(selector)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Valid::class.java)
    }

    @Test
    fun validate_withCoordinates_returnsValid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 1, y = 2)
        val validator = ItemSelectorValidator(selector)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Valid::class.java)
    }

    @Test
    fun validate_withComponent_returnsValid(): Unit = runBlocking {
        val selector = createSelector(packageName = "com.pkg", className = "com.cls")
        val validator = ItemSelectorValidator(selector)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Valid::class.java)
    }

    @Test
    fun validate_withIncompleteCoordinates_returnsInvalid(): Unit = runBlocking {
        val selector = createSelector(screenIndex = 0, x = 1)
        val validator = ItemSelectorValidator(selector)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.message).isEqualTo("Invalid item selector")
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun findItem_byLabel_findsCorrectItem(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items = listOf(WorkspaceItemSpec(x = 0, y = 0, label = "Gmail"))
                        )
                    )
            )
        val selector = createSelector(label = "gmail")

        val item = selector.findItem(workspace)

        assertThat(item).isNotNull()
        assertThat(item?.label).isEqualTo("Gmail")
    }

    @Test
    fun findItem_byComponent_findsCorrectItem(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 0,
                                        y = 0,
                                        packageName = "com.pkg",
                                        className = "com.cls",
                                    )
                                )
                        )
                    )
            )
        val selector = createSelector(packageName = "com.pkg", className = "com.cls")

        val item = selector.findItem(workspace)

        assertThat(item).isNotNull()
        assertThat(item?.packageName).isEqualTo("com.pkg")
    }

    @Test
    fun findItem_nestedInFolder_findsFolderAsItem(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 1,
                                        y = 1,
                                        items =
                                            listOf(
                                                AppInFolderSpec(
                                                    packageName = "com.inner",
                                                    className = "com.cls",
                                                    label = "Inner",
                                                )
                                            ),
                                    )
                                )
                        )
                    )
            )
        val selector = createSelector(label = "Inner")

        val item = selector.findItem(workspace)

        assertThat(item).isNotNull()
        assertThat(item?.packageName).isEqualTo("com.inner")
        assertThat(item?.x).isEqualTo(1)
        assertThat(item?.y).isEqualTo(1)
    }

    @Test
    fun findItem_inHotseat_findsCorrectItem(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                hotseat =
                    HotseatSpec(
                        items =
                            listOf(
                                HotseatItemSpec(
                                    packageName = "com.dock",
                                    className = "com.cls",
                                    label = "DockApp",
                                )
                            )
                    )
            )
        val selector = createSelector(label = "DockApp")

        val item = selector.findItem(workspace)

        assertThat(item).isNotNull()
        assertThat(item?.label).isEqualTo("DockApp")
        assertThat(item?.x).isEqualTo(-1)
    }

    @Test
    fun findItem_byHotseatRank_findsCorrectItem(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                hotseat =
                    HotseatSpec(
                        items =
                            listOf(HotseatItemSpec(label = "App0"), HotseatItemSpec(label = "App1"))
                    )
            )
        val selector = createSelector(hotseatRank = 1)

        val item = selector.findItem(workspace)

        assertThat(item).isNotNull()
        assertThat(item?.label).isEqualTo("App1")
    }

    @Test
    fun findItem_byCoordinatesAndComponent_findsOnlyWhenBothMatch(): Unit = runBlocking {
        val workspace =
            createWorkspace(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 0,
                                        y = 0,
                                        packageName = "com.pkg",
                                        className = "com.cls",
                                    )
                                )
                        )
                    )
            )

        val selectorValid =
            createSelector(
                screenIndex = 0,
                x = 0,
                y = 0,
                packageName = "com.pkg",
                className = "com.cls",
            )
        assertThat(selectorValid.findItem(workspace)).isNotNull()

        val selectorInvalid =
            createSelector(
                screenIndex = 0,
                x = 0,
                y = 0,
                packageName = "com.wrong",
                className = "com.cls",
            )
        assertThat(selectorInvalid.findItem(workspace)).isNull()
    }

    private fun createSelector(
        label: String? = null,
        screenIndex: Int? = null,
        x: Int? = null,
        y: Int? = null,
        hotseatRank: Int? = null,
        packageName: String? = null,
        className: String? = null,
    ) =
        ItemSelectorSpec(
            label = label,
            screenIndex = screenIndex,
            x = x,
            y = y,
            hotseatRank = hotseatRank,
            packageName = packageName,
            className = className,
        )

    private fun createWorkspace(
        screens: List<WorkspaceScreenSpec> = emptyList(),
        hotseat: HotseatSpec = HotseatSpec(emptyList()),
    ) = WorkspaceSpec(screens = screens, hotseat = hotseat, rows = null, columns = null)
}
