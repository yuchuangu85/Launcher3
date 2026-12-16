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

package com.android.launcher3.organizer.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData
import com.android.launcher3.model.data.WorkspaceData.MutableWorkspaceData
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.util.MutableDiffAwareRef
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class WorkspaceSignalProviderTest {

    private val homeScreenRepository = mock<HomeScreenRepository>()
    private val idp = mock<InvariantDeviceProfile>().apply {
        numColumns = 5
        numRows = 5
    }

    private val workspaceStateRef = MutableDiffAwareRef<WorkspaceData, WorkspaceChangeEvent>(
        WorkspaceData.ImmutableWorkspaceData(0, 0, android.util.SparseArray())
    )

    private lateinit var provider: WorkspaceSignalProvider

    @Before
    fun setUp() {
        whenever(homeScreenRepository.workspaceState) doReturn workspaceStateRef.asListenable()
        provider = WorkspaceSignalProvider(homeScreenRepository, idp, Dispatchers.Unconfined)
    }

    @Test
    fun getSignals_emptyWorkspace_returnsOnlyGridSize() = runTest {
        workspaceStateRef.dispatchValue(
            WorkspaceData.ImmutableWorkspaceData(1, 0, android.util.SparseArray()),
            WorkspaceChangeEvent.FullRefresh("test")
        )

        val signals = provider.getSignals()

        assertThat(signals).hasSize(1)
        assertThat(signals[0].source).isEqualTo("WorkspaceStyle")
        assertThat(signals[0].content).isEqualTo("Grid size: 5x5")
    }

    @Test
    fun getSignals_hasItems_serializesSpatialCoordinates() = runTest {
        val workspaceData = MutableWorkspaceData()

        val app = ItemInfo().apply {
            id = 1
            container = Favorites.CONTAINER_DESKTOP
            itemType = Favorites.ITEM_TYPE_APPLICATION
            cellX = 0
            cellY = 1
            spanX = 1
            spanY = 1
            screenId = 0
        }
        val folder = ItemInfo().apply {
            id = 2
            container = Favorites.CONTAINER_DESKTOP
            itemType = Favorites.ITEM_TYPE_FOLDER
            cellX = 3
            cellY = 4
            spanX = 1
            spanY = 1
            screenId = 0
        }
        val widget = ItemInfo().apply {
            id = 3
            container = Favorites.CONTAINER_DESKTOP
            itemType = Favorites.ITEM_TYPE_APPWIDGET
            cellX = 1
            cellY = 0
            spanX = 2
            spanY = 2
            screenId = 1
        }
        val hotseatApp = ItemInfo().apply {
            id = 4
            container = Favorites.CONTAINER_HOTSEAT
            itemType = Favorites.ITEM_TYPE_APPLICATION
            cellX = 0
            cellY = 0
            spanX = 1
            spanY = 1
            screenId = 0
        }

        val itemsMap = android.util.SparseArray<ItemInfo>().apply {
            put(1, app)
            put(2, folder)
            put(3, widget)
            put(4, hotseatApp)
        }
        workspaceData.replaceDataMap(itemsMap)
        workspaceStateRef.dispatchValue(
            workspaceData.copy(),
            WorkspaceChangeEvent.FullRefresh("test")
        )

        val signals = provider.getSignals()

        assertThat(signals).hasSize(1)
        assertThat(signals[0].source).isEqualTo("WorkspaceStyle")

        val expectedContent = """
            Grid size: 5x5
            Screen 0:
            - App at (0,1)
            - Folder at (3,4)
            Screen 1:
            - Widget 2x2 at (1,0)
        """.trimIndent()

        assertThat(signals[0].content).isEqualTo(expectedContent)
    }
}
