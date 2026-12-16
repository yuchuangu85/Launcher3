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
import com.android.launcher3.appfunctions.workspace.ItemSelectorSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.MoveItemParamsSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTypeTranslator
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.workspacefunctions.translators.HotseatItemTranslator
import com.android.launcher3.workspacefunctions.translators.LauncherWorkspaceTypeTranslator
import com.android.launcher3.workspacefunctions.translators.TranslatorRegistry
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemInfoHotseatTranslator
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemInfoWorkspaceTranslator
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemTranslator
import com.google.common.truth.Truth.assertThat
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock

@RunWith(AndroidJUnit4::class)
class MoveItemTransactionTest {

    private val homeScreenRepository = HomeScreenRepository()
    private val workspaceProvider = LauncherWorkspaceProvider(homeScreenRepository)
    private val fakeModelWriter = FakeModelWriter()

    private val modelWriterFactory =
        object : ModelWriterFactory {
            override fun create(
                verifyChanges: Boolean,
                cellPosMapper: CellPosMapper,
                modificationSource: BgDataModel.ModificationSource,
                owner: BgDataModel.Callbacks?,
                modelExecutor: java.util.concurrent.Executor,
                uiExecutor: java.util.concurrent.Executor?,
            ): IModelWriter = fakeModelWriter
        }

    private val idp =
        mock<InvariantDeviceProfile>().apply {
            numRows = 5
            numColumns = 4
            numDatabaseHotseatIcons = 4
        }

    private val locationResolver = LocationSelectorResolver(idp)

    private val workspaceItemTranslators =
        mutableMapOf<Class<*>, Provider<WorkspaceItemTranslator<*>>>()
    private val hotseatItemTranslators =
        mutableMapOf<Class<*>, Provider<HotseatItemTranslator<*>>>()
    private val workspaceTypeTranslators =
        mutableMapOf<Class<*>, Provider<WorkspaceTypeTranslator<*>>>()
    private val translators =
        TranslatorRegistry(
            workspaceItemTranslators = workspaceItemTranslators,
            hotseatItemTranslators = hotseatItemTranslators,
            appInFolderTranslators = emptyMap(),
            workspaceTypeTranslators = workspaceTypeTranslators,
            unplacedAppTypeTranslators = emptyMap(),
            unplacedWidgetTypeTranslators = emptyMap(),
        )

    init {
        workspaceItemTranslators[WorkspaceItemInfo::class.java] = Provider {
            WorkspaceItemInfoWorkspaceTranslator()
        }
        hotseatItemTranslators[WorkspaceItemInfo::class.java] = Provider {
            WorkspaceItemInfoHotseatTranslator()
        }
        workspaceTypeTranslators[ImmutableWorkspaceData::class.java] = Provider {
            LauncherWorkspaceTypeTranslator(translators, idp)
        }
    }

    @Test
    fun execute_movesItemOnSameScreen() = runTest {
        val item =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 0
                cellX = 0
                cellY = 0
            }
        setupWorkspace(item)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App 1",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 2,
                        y = 2,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val actions = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>()
        assertThat(actions).hasSize(1)
        val action = actions.first()
        assertThat(action.item.id).isEqualTo(item.id)
        assertThat(action.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(action.screenId).isEqualTo(0)
        assertThat(action.cellX).isEqualTo(2)
        assertThat(action.cellY).isEqualTo(2)
    }

    @Test
    fun execute_movesItemToDifferentScreen() = runTest {
        val item =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 0
                cellX = 0
                cellY = 0
            }
        setupWorkspace(item)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App 1",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 1,
                        x = 0,
                        y = 0,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.screenId).isEqualTo(1)
    }

    @Test
    fun execute_movesItemFromDesktopToHotseat() = runTest {
        val item =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 1
                cellX = 0
                cellY = 0
            }
        setupWorkspace(item)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App 1",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = null,
                        x = null,
                        y = null,
                        rank = 2,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.container).isEqualTo(Favorites.CONTAINER_HOTSEAT)
        assertThat(action.screenId).isEqualTo(2)
    }

    @Test
    fun execute_movesItemFromHotseatToDesktop() = runTest {
        val item =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_HOTSEAT
                screenId = 0
                cellX = -1
                cellY = -1
            }
        setupWorkspace(item)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        hotseatRank = 0,
                        label = null,
                        screenIndex = null,
                        x = null,
                        y = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 1,
                        y = 1,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(action.screenId).isEqualTo(0)
    }

    @Test
    fun execute_sourceNotFound_returnsUnchangedWorkspace() = runTest {
        setupWorkspace()

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "Unknown",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 1,
                        y = 1,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        assertThat(fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>()).isEmpty()
    }

    @Test
    fun execute_respectsSelectorPrecedence() = runTest {
        val item1 =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 1
                cellX = 0
                cellY = 0
            }
        val item2 =
            WorkspaceItemInfo().apply {
                id = 2
                title = "App 2"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 1
                cellX = 1
                cellY = 1
            }
        setupWorkspace(item1, item2)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App 1",
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 2,
                        y = 2,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.item.id).isEqualTo(item1.id)
    }

    @Test
    fun execute_movesItemToFirstAvailableSlot() = runTest {
        val itemToMove =
            WorkspaceItemInfo().apply {
                id = 1
                title = "Target"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 1
                cellX = 0
                cellY = 0
            }
        val itemOccupying =
            WorkspaceItemInfo().apply {
                id = 2
                container = Favorites.CONTAINER_DESKTOP
                screenId = 1
                cellX = 0
                cellY = 0
            }
        itemOccupying.cellX = 0
        itemOccupying.cellY = 0
        itemToMove.cellX = 1
        itemToMove.cellY = 1

        setupWorkspace(itemToMove, itemOccupying)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "Target",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        firstAvailableScreenIndex = 0,
                        searchFrom = "FROM_TOP_LEFT",
                        screenIndex = null,
                        x = null,
                        y = null,
                        rank = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.screenId).isEqualTo(1)
        assertThat(action.cellX).isEqualTo(1)
        assertThat(action.cellY).isEqualTo(0)
    }

    @Test
    fun execute_updatesInMemoryItemProperties() = runTest {
        val item =
            WorkspaceItemInfo().apply {
                id = 1
                title = "App 1"
                container = Favorites.CONTAINER_DESKTOP
                screenId = 0
                cellX = 0
                cellY = 0
            }
        setupWorkspace(item)

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App 1",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 2,
                        y = 2,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val action = fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().first()
        assertThat(action.item.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(action.item.screenId).isEqualTo(0)
        assertThat(action.item.cellX).isEqualTo(2)
        assertThat(action.item.cellY).isEqualTo(2)
    }

    private fun setupWorkspace(vararg items: ItemInfo) {
        val sparseArray = SparseArray<ItemInfo>()
        items.forEach { sparseArray.put(it.id, it) }
        val workspaceData = ImmutableWorkspaceData(1, 0, sparseArray)
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("Initial Load"),
        )
    }

    private fun createTransaction(params: MoveItemParamsSpec) =
        MoveItemTransaction(
            params = params,
            modelWriterFactory = modelWriterFactory,
            homeScreenRepository = homeScreenRepository,
            workspaceProvider = workspaceProvider,
            translators = translators,
            locationResolver = locationResolver,
        )
}
