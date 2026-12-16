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
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.UnplacedWidgetSpec
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UnplacedItemValidatorTest {

    private val fakeRepository = FakeWorkspaceRepository()

    @Test
    fun validate_validAppByComponent_returnsValid(): Unit = runBlocking {
        fakeRepository.installedApps =
            listOf(
                createUnplacedAppSpec(
                    packageName = "com.pkg",
                    className = "com.pkg.Class",
                    label = "App",
                )
            )
        val item = createUnplacedItemSpec(packageName = "com.pkg", className = "com.pkg.Class")
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_validAppByLabel_returnsValid(): Unit = runBlocking {
        fakeRepository.installedApps =
            listOf(
                createUnplacedAppSpec(
                    packageName = "com.pkg",
                    className = "com.pkg.Class",
                    label = "App",
                )
            )
        val item = createUnplacedItemSpec(appLabel = "App")
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_appNotFound_returnsInvalid(): Unit = runBlocking {
        fakeRepository.installedApps = emptyList()
        val item = createUnplacedItemSpec(appLabel = "NonExistent")
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.ITEM_NOT_FOUND)
    }

    @Test
    fun validate_validWidget_returnsValid(): Unit = runBlocking {
        fakeRepository.installedWidgets =
            listOf(
                createUnplacedWidgetSpec(
                    packageName = "com.pkg",
                    className = "com.pkg.Widget",
                    spanX = 2,
                    spanY = 2,
                )
            )
        val item =
            createUnplacedItemSpec(
                packageName = "com.pkg",
                className = "com.pkg.Widget",
                spanX = 2,
                spanY = 2,
            )
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_widgetInvalidSpans_returnsInvalid(): Unit = runBlocking {
        val item =
            createUnplacedItemSpec(
                packageName = "com.pkg",
                className = "com.pkg.Widget",
                spanX = 0,
                spanY = 2,
            )
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_validFolder_returnsValid(): Unit = runBlocking {
        fakeRepository.installedApps =
            listOf(
                createUnplacedAppSpec(packageName = "com.pkg1", className = "com.pkg1.Class"),
                createUnplacedAppSpec(packageName = "com.pkg2", className = "com.pkg2.Class"),
            )
        val item =
            createUnplacedItemSpec(
                items =
                    listOf(
                        createUnplacedAppSpec(
                            packageName = "com.pkg1",
                            className = "com.pkg1.Class",
                        ),
                        createUnplacedAppSpec(
                            packageName = "com.pkg2",
                            className = "com.pkg2.Class",
                        ),
                    )
            )
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isEqualTo(ValidationResult.Valid)
    }

    @Test
    fun validate_oneItemFolder_returnsInvalid(): Unit = runBlocking {
        fakeRepository.installedApps =
            listOf(createUnplacedAppSpec(packageName = "com.pkg1", className = "com.pkg1.Class"))
        val item =
            createUnplacedItemSpec(
                items =
                    listOf(
                        createUnplacedAppSpec(
                            packageName = "com.pkg1",
                            className = "com.pkg1.Class",
                        )
                    )
            )
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
    }

    @Test
    fun validate_emptyFolder_returnsInvalid(): Unit = runBlocking {
        val item = createUnplacedItemSpec(items = emptyList())
        val validator = UnplacedItemValidator(item, fakeRepository)

        val result = validator.validate()

        assertThat(result).isInstanceOf(ValidationResult.Invalid::class.java)
        val invalidResult = result as ValidationResult.Invalid
        assertThat(invalidResult.errorCode?.code).isEqualTo(ErrorCode.INVALID_PARAMETERS)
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

    private fun createUnplacedWidgetSpec(
        packageName: String,
        className: String,
        spanX: Int,
        spanY: Int,
        label: String? = null,
        description: String? = null,
        category: String? = null,
    ) = UnplacedWidgetSpec(packageName, className, spanX, spanY, label, description, category)
}
