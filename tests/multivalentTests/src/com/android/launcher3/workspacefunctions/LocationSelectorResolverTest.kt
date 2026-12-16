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

import android.util.SparseArray
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class LocationSelectorResolverTest {

    private val idp =
        mock<InvariantDeviceProfile>().apply {
            numRows = 5
            numColumns = 4
            numDatabaseHotseatIcons = 4
        }
    private val resolver = LocationSelectorResolver(idp)

    @Test
    fun resolve_coordinates_returnsDirectCoordinates() = runTest {
        val workspaceData = createWorkspaceData(createItem(id = 1, screenId = 0, x = 0, y = 0))
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(2)
        assertThat(resolved.cellY).isEqualTo(2)
    }

    @Test
    fun resolve_coordinates_missingScreenZero_stillResolvesIndexZeroToIdZero() = runTest {
        // WorkspaceData only has screen 1, but screen 0 should always be the first index
        val workspaceData = createWorkspaceData(createItem(id = 1, screenId = 1, x = 0, y = 0))
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(2)
        assertThat(resolved.cellY).isEqualTo(2)
    }

    @Test
    fun resolve_hotseatRank_returnsHotseatCoordinates() = runTest {
        val workspaceData = createWorkspaceData()
        val spec =
            LocationSelectorSpec(
                rank = 3,
                screenIndex = null,
                x = null,
                y = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_HOTSEAT)
        assertThat(resolved.screenId).isEqualTo(3)
    }

    @Test
    fun resolve_hotseatFirstAvailable_returnsFirstEmptyRank() = runTest {
        val workspaceData =
            createWorkspaceData(
                createItem(id = 1, container = Favorites.CONTAINER_HOTSEAT, screenId = 0),
                createItem(id = 2, container = Favorites.CONTAINER_HOTSEAT, screenId = 1),
            )
        val spec =
            LocationSelectorSpec(
                rank = null,
                screenIndex = null,
                x = null,
                y = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_HOTSEAT)
        assertThat(resolved.screenId).isEqualTo(2)
    }

    @Test
    fun resolve_hotseatFirstAvailable_excludesItemToMove() = runTest {
        val itemToMove = createItem(id = 1, container = Favorites.CONTAINER_HOTSEAT, screenId = 0)
        val otherItem = createItem(id = 2, container = Favorites.CONTAINER_HOTSEAT, screenId = 1)
        val workspaceData = createWorkspaceData(itemToMove, otherItem)

        val spec =
            LocationSelectorSpec(
                rank = null,
                screenIndex = null,
                x = null,
                y = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        val resolved = resolver.resolve(spec, workspaceData, itemToExclude = itemToMove)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_HOTSEAT)
        assertThat(resolved.screenId).isEqualTo(0)
    }

    @Test
    fun resolve_desktopFirstAvailable_fromTopLeft_returnsFirstEmptyCell() = runTest {
        val workspaceData =
            createWorkspaceData(
                createItem(id = 1, screenId = 0, x = 0, y = 0),
                createItem(id = 2, screenId = 0, x = 1, y = 0),
            )
        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_TOP_LEFT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(2)
        assertThat(resolved.cellY).isEqualTo(0)
    }

    @Test
    fun resolve_desktopFirstAvailable_fromTopRight_returnsFirstEmptyCell() = runTest {
        val workspaceData =
            createWorkspaceData(
                createItem(id = 1, screenId = 0, x = 3, y = 0),
                createItem(id = 2, screenId = 0, x = 2, y = 0),
            )
        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_TOP_RIGHT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(1)
        assertThat(resolved.cellY).isEqualTo(0)
    }

    @Test
    fun resolve_desktopFirstAvailable_fromBottomLeft_returnsFirstEmptyCell() = runTest {
        val workspaceData =
            createWorkspaceData(
                createItem(id = 1, screenId = 0, x = 0, y = 4),
                createItem(id = 2, screenId = 0, x = 1, y = 4),
            )
        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_BOTTOM_LEFT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(2)
        assertThat(resolved.cellY).isEqualTo(4)
    }

    @Test
    fun resolve_desktopFirstAvailable_fromBottomRight_returnsFirstEmptyCell() = runTest {
        val workspaceData =
            createWorkspaceData(
                createItem(id = 1, screenId = 0, x = 3, y = 4),
                createItem(id = 2, screenId = 0, x = 2, y = 4),
            )
        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_BOTTOM_RIGHT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(1)
        assertThat(resolved.cellY).isEqualTo(4)
    }

    @Test
    fun resolve_desktopFirstAvailable_excludesItemToMove() = runTest {
        val itemToMove = createItem(id = 1, screenId = 0, x = 0, y = 0)
        val otherItem = createItem(id = 2, screenId = 0, x = 1, y = 0)
        val workspaceData = createWorkspaceData(itemToMove, otherItem)

        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_TOP_LEFT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData, itemToExclude = itemToMove)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isEqualTo(0)
        assertThat(resolved.cellX).isEqualTo(0)
        assertThat(resolved.cellY).isEqualTo(0)
    }

    @Test
    fun resolve_desktopFirstAvailable_screenFull_returnsNextScreen() = runTest {
        val items = mutableListOf<ItemInfo>()
        for (y in 0 until 5) {
            for (x in 0 until 4) {
                items.add(createItem(id = x + y * 4, screenId = 0, x = x, y = y))
            }
        }
        val workspaceData = createWorkspaceData(*items.toTypedArray())
        val spec =
            LocationSelectorSpec(
                firstAvailableScreenIndex = 0,
                searchFrom = "FROM_TOP_LEFT",
                screenIndex = null,
                x = null,
                y = null,
                rank = null,
            )

        val resolved = resolver.resolve(spec, workspaceData)

        assertThat(resolved.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(resolved.screenId).isNotEqualTo(0)
    }

    @Test
    fun resolve_coordinates_occupiedByApp_throwsException() = runTest {
        // Given
        val occupiedItem = createItem(id = 1, screenId = 0, x = 2, y = 2)
        val workspaceData = createWorkspaceData(occupiedItem)
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        // When/Then
        try {
            resolver.resolve(spec, workspaceData)
            assert(false) { "Expected IllegalArgumentException was not thrown" }
        } catch (e: IllegalArgumentException) {
            assertThat(e.message).isEqualTo("Cell is already occupied by another item")
        }
    }

    @Test
    fun resolve_coordinates_occupiedByWidget_throwsException() = runTest {
        // Given
        val widget =
            createItem(id = 1, screenId = 0, x = 1, y = 1).apply {
                spanX = 2
                spanY = 2
            }
        val workspaceData = createWorkspaceData(widget)
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        // When/Then
        try {
            resolver.resolve(spec, workspaceData)
            assert(false) { "Expected IllegalArgumentException was not thrown" }
        } catch (e: IllegalArgumentException) {
            assertThat(e.message).isEqualTo("Cell is already occupied by another item")
        }
    }

    @Test
    fun resolve_coordinates_targetIsFolder_itemAllowedInFolder_returnsFolderContainer() = runTest {
        // Given
        val folder =
            createItem(id = 1, screenId = 0, x = 2, y = 2).apply {
                itemType = Favorites.ITEM_TYPE_FOLDER
            }
        val workspaceData = createWorkspaceData(folder)
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        // When
        val resolved = resolver.resolve(spec, workspaceData, canAddItemToFolder = true)

        // Then
        assertThat(resolved.container).isEqualTo(folder.id)
        assertThat(resolved.screenId).isEqualTo(-1)
        assertThat(resolved.cellX).isEqualTo(-1)
        assertThat(resolved.cellY).isEqualTo(-1)
    }

    @Test
    fun resolve_coordinates_targetIsFolder_itemNotAllowedInFolder_throwsException() = runTest {
        // Given
        val folder =
            createItem(id = 1, screenId = 0, x = 2, y = 2).apply {
                itemType = Favorites.ITEM_TYPE_FOLDER
            }
        val workspaceData = createWorkspaceData(folder)
        val spec =
            LocationSelectorSpec(
                screenIndex = 0,
                x = 2,
                y = 2,
                rank = null,
                firstAvailableScreenIndex = null,
                searchFrom = null,
            )

        // When/Then
        try {
            resolver.resolve(spec, workspaceData, canAddItemToFolder = false)
            assert(false) { "Expected IllegalArgumentException was not thrown" }
        } catch (e: IllegalArgumentException) {
            assertThat(e.message).isEqualTo("Item cannot be placed in a folder")
        }
    }

    private fun createItem(
        id: Int,
        container: Int = Favorites.CONTAINER_DESKTOP,
        screenId: Int = 0,
        x: Int = -1,
        y: Int = -1,
    ) =
        WorkspaceItemInfo().apply {
            this.id = id
            this.container = container
            this.screenId = screenId
            this.cellX = x
            this.cellY = y
        }

    private fun createWorkspaceData(vararg items: ItemInfo): ImmutableWorkspaceData {
        val sparseArray = SparseArray<ItemInfo>()
        items.forEach { sparseArray.put(it.id, it) }
        return ImmutableWorkspaceData(1, 0, sparseArray)
    }
}
