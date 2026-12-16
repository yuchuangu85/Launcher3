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
package com.android.launcher3.appfunctions.workspace

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SparseArray
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionContext
import androidx.appfunctions.AppFunctionElementAlreadyExistsException
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions.Proof
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.TransactionContext
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.workspacefunctions.LauncherWorkspaceProvider
import com.android.launcher3.workspacefunctions.LocationSelectorResolver
import com.android.launcher3.workspacefunctions.MoveItemTransaction
import com.android.launcher3.workspacefunctions.RemoveItemTransaction
import com.android.launcher3.workspacefunctions.RemoveScreenTransaction
import com.android.launcher3.workspacefunctions.testing.FakeWorkspaceRepository
import com.android.launcher3.workspacefunctions.translators.TranslatorRegistry
import com.google.common.truth.Truth.assertThat
import javax.inject.Provider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.anyList
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class WorkspaceAppFunctionsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private val fakeModelWriter = FakeModelWriter()
    private val mockModelWriterFactory =
        mock<ModelWriterFactory> {
            on { create(any(), any(), any(), anyOrNull(), any(), anyOrNull()) } doReturn
                fakeModelWriter
        }
    private val homeScreenRepository = HomeScreenRepository()
    private val mockWorkspaceProvider = mock<LauncherWorkspaceProvider>()

    private val mockWorkspaceTranslator = mock<WorkspaceTypeTranslator<Any>>()
    private val mockTranslatorRegistry =
        TranslatorRegistry(
            workspaceItemTranslators = emptyMap(),
            hotseatItemTranslators = emptyMap(),
            appInFolderTranslators = emptyMap(),
            workspaceTypeTranslators =
                mapOf(Any::class.java to Provider { mockWorkspaceTranslator }),
            unplacedAppTypeTranslators = emptyMap(),
            unplacedWidgetTypeTranslators = emptyMap(),
        )

    private val mockIdp =
        mock<InvariantDeviceProfile>().apply {
            numColumns = 5
            numRows = 5
            numDatabaseHotseatIcons = 5
        }
    private val locationResolver = LocationSelectorResolver(mockIdp)

    private lateinit var workspaceAppFunctions: WorkspaceAppFunctions
    private val mockLogbook = mock<AppFunctionLogbook>()
    private val mockWorkspaceReloader = mock<WorkspaceReloader>()
    private val fakeWorkspaceRepository = FakeWorkspaceRepository()

    @Before
    fun setup() {
        runBlocking {
            whenever(mockWorkspaceTranslator.toSpec(any())).thenAnswer {
                fakeWorkspaceRepository.workspace
            }
            whenever(mockWorkspaceProvider.getWorkspace()).thenAnswer {
                homeScreenRepository.workspaceState.value
            }
        }

        fakeWorkspaceRepository.workspace =
            WorkspaceSpec(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 0,
                                        y = 0,
                                        label = "App Name",
                                        packageName = "com.example.app",
                                        className = "com.example.app.MainActivity",
                                    ),
                                    WorkspaceItemSpec(x = 1, y = 2),
                                    WorkspaceItemSpec(
                                        x = 2,
                                        y = 0,
                                        spanX = 2,
                                        spanY = 2,
                                        packageName = "com.example.widget",
                                    ),
                                )
                        )
                    ),
                hotseat =
                    HotseatSpec(
                        listOf(
                            HotseatItemSpec(packageName = null, items = null, title = null),
                            HotseatItemSpec(packageName = null, items = null, title = null),
                            HotseatItemSpec(packageName = null, items = null, title = null),
                            HotseatItemSpec(packageName = null, items = null, title = null),
                            HotseatItemSpec(
                                packageName = "com.hotseat.app",
                                className = "com.hotseat.app.MainActivity",
                            ),
                        )
                    ),
                rows = 5,
                columns = 5,
            )

        val items = SparseArray<ItemInfo>()
        items.put(
            1,
            WorkspaceItemInfo().apply {
                id = 1
                cellX = 0
                cellY = 0
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
                title = "App Name"
                intent =
                    Intent()
                        .setComponent(
                            ComponentName("com.example.app", "com.example.app.MainActivity")
                        )
            },
        )
        items.put(
            2,
            LauncherAppWidgetInfo().apply {
                id = 2
                cellX = 2
                cellY = 0
                screenId = 0
                spanX = 2
                spanY = 2
                container = Favorites.CONTAINER_DESKTOP
                providerName =
                    ComponentName("com.example.widget", "com.example.widget.WidgetProvider")
            },
        )
        items.put(
            4,
            WorkspaceItemInfo().apply {
                id = 4
                screenId = 4
                container = Favorites.CONTAINER_HOTSEAT
                intent =
                    Intent()
                        .setComponent(
                            ComponentName("com.hotseat.app", "com.hotseat.app.MainActivity")
                        )
            },
        )

        homeScreenRepository.dispatchWorkspaceDataChange(
            ImmutableWorkspaceData(1, 0, items),
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        val mockOrganizerFactory = mock<OrganizerTransactionContext.Factory>()
        whenever(mockOrganizerFactory.create(any<TransactionContext>())).thenAnswer { invocation ->
            val delegate = invocation.getArgument<TransactionContext>(0)
            mock<OrganizerTransactionContext>().apply {
                whenever(deleteItemsFromDatabase(anyList(), anyOrNull<String>())).thenAnswer { inv
                    ->
                    delegate.deleteItemsFromDatabase(
                        inv.getArgument<List<ItemInfo>>(0),
                        inv.getArgument<String?>(1),
                    )
                }
                whenever(deleteScreen(any<Int>())).thenAnswer { inv ->
                    val screenId = inv.getArgument<Int>(0)
                    val itemsToDelete =
                        homeScreenRepository.workspaceState.value.filter { it.screenId == screenId }
                    delegate.deleteItemsFromDatabase(itemsToDelete, "Screen deleted")
                }
            }
        }

        val mockTransactionFactory = mock<WorkspaceTransactionFactory>()
        whenever(mockTransactionFactory.createMoveItemTransaction(any())).thenAnswer { invocation ->
            MoveItemTransaction(
                invocation.getArgument(0),
                mockModelWriterFactory,
                homeScreenRepository,
                mockWorkspaceProvider,
                mockTranslatorRegistry,
                locationResolver,
            )
        }
        whenever(mockTransactionFactory.createRemoveItemTransaction(any())).thenAnswer { invocation
            ->
            RemoveItemTransaction(
                invocation.getArgument(0),
                mockModelWriterFactory,
                homeScreenRepository,
                mockWorkspaceProvider,
                mockTranslatorRegistry,
                mockOrganizerFactory,
            )
        }
        whenever(mockTransactionFactory.createRemoveScreenTransaction(any())).thenAnswer {
            invocation ->
            RemoveScreenTransaction(
                invocation.getArgument(0),
                mockModelWriterFactory,
                homeScreenRepository,
                mockWorkspaceProvider,
                mockTranslatorRegistry,
                mockOrganizerFactory,
            )
        }

        whenever(mockTransactionFactory.createAddItemTransaction(any())).thenAnswer {
            mock<com.android.launcher3.appfunctions.workspace.WorkspaceTransaction> {
                onBlocking { execute() } doReturn fakeWorkspaceRepository.workspace
            }
        }

        workspaceAppFunctions =
            WorkspaceAppFunctions(fakeWorkspaceRepository, mockTransactionFactory, mockLogbook, mockWorkspaceReloader)
    }

    @Test
    fun getCurrentWorkspace_returnsWorkspaceSpec(): Unit = runBlocking {
        val workspaceResponse =
            workspaceAppFunctions.getCurrentWorkspace(FakeAppFunctionContext(context))
        assertThat(workspaceResponse.workspace).isEqualTo(fakeWorkspaceRepository.getWorkspace())
        assertThat(workspaceResponse.proof).isEqualTo(Proof.GET_CURRENT_WORKSPACE_PROOF)
    }

    @Test
    fun removeItem_byCoordinates_returnsWorkspaceResponse(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    screenIndex = 0,
                    x = 0,
                    y = 0,
                    label = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val response =
            workspaceAppFunctions.removeItem(
                FakeAppFunctionContext(context),
                target,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().firstOrNull()
        assertThat(action?.item?.id).isEqualTo(1)
    }

    @Test
    fun removeItem_byLabel_returnsWorkspaceResponse(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    label = "App Name",
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val response =
            workspaceAppFunctions.removeItem(
                FakeAppFunctionContext(context),
                target,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().firstOrNull()
        assertThat(action?.item?.id).isEqualTo(1)
    }

    @Test
    fun removeItem_byPackageAndClass_returnsWorkspaceResponse(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    packageName = "com.example.app",
                    className = "com.example.app.MainActivity",
                    label = null,
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                )
            )
        val response =
            workspaceAppFunctions.removeItem(
                FakeAppFunctionContext(context),
                target,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().firstOrNull()
        assertThat(action?.item?.id).isEqualTo(1)
    }

    @Test
    fun removeItem_byHotseatRank_returnsWorkspaceResponse(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    hotseatRank = 4,
                    label = null,
                    screenIndex = null,
                    x = null,
                    y = null,
                    packageName = null,
                    className = null,
                )
            )
        val response =
            workspaceAppFunctions.removeItem(
                FakeAppFunctionContext(context),
                target,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().firstOrNull()
        assertThat(action?.item?.id).isEqualTo(4)
    }

    @Test
    fun moveItem_byCoordinatesToCoordinates_returnsWorkspaceUpdateResult(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        label = null,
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

        val response =
            workspaceAppFunctions.moveItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().firstOrNull()
        assertThat(action).isNotNull()
        assertThat(action?.cellX).isEqualTo(1)
        assertThat(action?.cellY).isEqualTo(1)
    }

    @Test
    fun moveItem_byLabelToHotseat_returnsWorkspaceUpdateResult(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App Name",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        rank = 2,
                        screenIndex = null,
                        x = null,
                        y = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val response =
            workspaceAppFunctions.moveItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().firstOrNull()
        assertThat(action?.container).isEqualTo(Favorites.CONTAINER_HOTSEAT)
        assertThat(action?.screenId).isEqualTo(2)
    }

    @Test
    fun moveItem_byPackageAndClassToFirstAvailable_returnsWorkspaceUpdateResult(): Unit =
        runBlocking {
            // Setup: Move item to (1,1) first so that (0,0) is empty
            val items = SparseArray<ItemInfo>()
            items.put(
                1,
                WorkspaceItemInfo().apply {
                    id = 1
                    cellX = 1
                    cellY = 1
                    screenId = 0
                    container = Favorites.CONTAINER_DESKTOP
                    title = "App Name"
                    intent =
                        Intent()
                            .setComponent(
                                ComponentName("com.example.app", "com.example.app.MainActivity")
                            )
                },
            )
            homeScreenRepository.dispatchWorkspaceDataChange(
                ImmutableWorkspaceData(1, 0, items),
                WorkspaceChangeEvent.FullRefresh("test"),
            )

            val params =
                MoveItemParamsSpec(
                    source =
                        ItemSelectorSpec(
                            packageName = "com.example.app",
                            className = "com.example.app.MainActivity",
                            label = null,
                            screenIndex = null,
                            x = null,
                            y = null,
                            hotseatRank = null,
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

            val response =
                workspaceAppFunctions.moveItem(
                    FakeAppFunctionContext(context),
                    params,
                    Proof.GET_CURRENT_WORKSPACE_PROOF,
                )

            assertThat(response.success).isTrue()
            val action =
                fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().firstOrNull()
            assertThat(action).isNotNull()
        }

    @Test
    fun moveItem_toSelf_isNoOp(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        label = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val response =
            workspaceAppFunctions.moveItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        assertThat(fakeModelWriter.actions).isEmpty()
    }

    @Test
    fun moveItem_toCellCoveredByWidgetSpan_throwsException(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        label = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 3,
                        y = 1,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val exception =
            assertThrows(AppFunctionElementAlreadyExistsException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo("[LOCATION_OCCUPIED] Target location is occupied")
        assertThat(fakeModelWriter.actions).isEmpty()
    }

    @Test
    fun moveItem_acrossScreens_resolvesCorrectScreenId(): Unit = runBlocking {
        val items = SparseArray<ItemInfo>()
        items.put(
            1,
            WorkspaceItemInfo().apply {
                id = 1
                cellX = 0
                cellY = 0
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
                title = "App 1"
                intent =
                    Intent()
                        .setComponent(
                            ComponentName("com.example.app", "com.example.app.MainActivity")
                        )
            },
        )
        items.put(
            3,
            WorkspaceItemInfo().apply {
                id = 3
                cellX = 0
                cellY = 0
                screenId = 10
                container = Favorites.CONTAINER_DESKTOP
                title = "App 3"
                intent =
                    Intent()
                        .setComponent(
                            ComponentName("com.example.other", "com.example.other.MainActivity")
                        )
            },
        )
        homeScreenRepository.dispatchWorkspaceDataChange(
            ImmutableWorkspaceData(3, 0, items),
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        fakeWorkspaceRepository.workspace =
            WorkspaceSpec(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 0,
                                        y = 0,
                                        label = "App 1",
                                        packageName = "com.example.app",
                                        className = "com.example.app.MainActivity",
                                    )
                                )
                        ),
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 0,
                                        y = 0,
                                        label = "App 3",
                                        packageName = "com.example.other",
                                        className = "com.example.other.MainActivity",
                                    )
                                )
                        ),
                    ),
                hotseat = HotseatSpec(emptyList()),
                rows = 5,
                columns = 5,
            )

        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        screenIndex = 0,
                        x = 0,
                        y = 0,
                        label = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 1,
                        x = 2,
                        y = 2,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val response =
            workspaceAppFunctions.moveItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.ModifyItem>().firstOrNull()
        assertThat(action?.screenId).isEqualTo(10)
    }

    @Test
    fun removeItem_offsetScreenIds_correctlyIdentifiesItem(): Unit = runBlocking {
        val items = SparseArray<ItemInfo>()
        items.put(
            1,
            WorkspaceItemInfo().apply {
                id = 1
                cellX = 2
                cellY = 2
                screenId = 10
                container = Favorites.CONTAINER_DESKTOP
                intent =
                    Intent()
                        .setComponent(
                            ComponentName("com.example.app", "com.example.app.MainActivity")
                        )
            },
        )
        homeScreenRepository.dispatchWorkspaceDataChange(
            ImmutableWorkspaceData(1, 0, items),
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        fakeWorkspaceRepository.workspace =
            WorkspaceSpec(
                screens =
                    listOf(
                        WorkspaceScreenSpec(
                            items =
                                listOf(
                                    WorkspaceItemSpec(
                                        x = 2,
                                        y = 2,
                                        packageName = "com.example.app",
                                        className = "com.example.app.MainActivity",
                                    )
                                )
                        )
                    ),
                hotseat = HotseatSpec(emptyList()),
                rows = 5,
                columns = 5,
            )

        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    screenIndex = 0,
                    x = 2,
                    y = 2,
                    label = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val response =
            workspaceAppFunctions.removeItem(
                FakeAppFunctionContext(context),
                target,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().firstOrNull()
        assertThat(action?.item?.screenId).isEqualTo(10)
    }

    @Test
    fun removeScreen_validIndex_isRecorded(): Unit = runBlocking {
        val response =
            workspaceAppFunctions.removeScreen(
                FakeAppFunctionContext(context),
                0,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
            )

        assertThat(response.success).isTrue()
        val action =
            fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>().isNotEmpty()
        assertThat(action).isTrue()
    }

    @Test
    fun addItem_app_validProofAndParameters_returnsSuccess(): Unit = runBlocking {
        fakeWorkspaceRepository.installedApps =
            listOf(
                UnplacedAppSpec(
                    packageName = "com.example.app",
                    className = "com.example.app.MainActivity",
                    label = "App Name",
                )
            )
        val params =
            AddItemParamsSpec(
                item = UnplacedItemSpec(appLabel = "App Name", packageName = "com.example.app"),
                location =
                    LocationSelectorSpec(
                        firstAvailableScreenIndex = 0,
                        searchFrom = "FROM_TOP_LEFT",
                        screenIndex = null,
                        x = null,
                        y = null,
                        rank = null,
                    ),
            )

        val response =
            workspaceAppFunctions.addItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
                installedAppsProof = Proof.GET_INSTALLED_APPS_PROOF,
            )

        assertThat(response.success).isTrue()
    }

    @Test
    fun addItem_widget_validProofAndParameters_returnsSuccess(): Unit = runBlocking {
        fakeWorkspaceRepository.installedWidgets =
            listOf(
                UnplacedWidgetSpec(
                    packageName = "com.example.widget",
                    className = "com.example.widget.WidgetProvider",
                    spanX = 2,
                    spanY = 2,
                )
            )
        val params =
            AddItemParamsSpec(
                item =
                    UnplacedItemSpec(
                        packageName = "com.example.widget",
                        className = "com.example.widget.WidgetProvider",
                        spanX = 2,
                        spanY = 2,
                    ),
                location =
                    LocationSelectorSpec(
                        screenIndex = 0,
                        x = 3,
                        y = 3,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val response =
            workspaceAppFunctions.addItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
                installedWidgetsProof = Proof.GET_INSTALLED_WIDGETS_PROOF,
            )

        assertThat(response.success).isTrue()
    }

    @Test
    fun addItem_deepShortcut_validProofAndParameters_returnsSuccess(): Unit = runBlocking {
        fakeWorkspaceRepository.installedApps =
            listOf(
                UnplacedAppSpec(
                    packageName = "com.example.app",
                    className = "com.example.app.MainActivity",
                    label = "App",
                )
            )
        val params =
            AddItemParamsSpec(
                item =
                    UnplacedItemSpec(packageName = "com.example.app", shortcutId = "shortcut_123"),
                location =
                    LocationSelectorSpec(
                        rank = 1,
                        screenIndex = null,
                        x = null,
                        y = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )

        val response =
            workspaceAppFunctions.addItem(
                FakeAppFunctionContext(context),
                params,
                Proof.GET_CURRENT_WORKSPACE_PROOF,
                installedAppsProof = Proof.GET_INSTALLED_APPS_PROOF,
            )

        assertThat(response.success).isTrue()
    }

    @Test
    fun removeItem_internalError_throwsException(): Unit = runBlocking {
        val mockTransactionFactory = mock<WorkspaceTransactionFactory>()
        whenever(mockTransactionFactory.createRemoveItemTransaction(any())).thenAnswer {
            mock<RemoveItemTransaction> {
                onBlocking { execute() } doThrow RuntimeException("Database error")
            }
        }
        val functionsWithError =
            WorkspaceAppFunctions(fakeWorkspaceRepository, mockTransactionFactory, mockLogbook, mockWorkspaceReloader)

        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    label = "App Name",
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )

        val exception =
            assertThrows(AppFunctionAppUnknownException::class.java) {
                runBlocking {
                    functionsWithError.removeItem(
                        FakeAppFunctionContext(context),
                        target,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage).contains("[PROVIDER_ERROR] Database error")
    }

    @Test
    fun moveItem_sourceNotFound_throwsException(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "Nonexistent",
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
        val exception =
            assertThrows(AppFunctionElementNotFoundException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage).isEqualTo("[ITEM_NOT_FOUND] Source item not found")
    }

    @Test
    fun removeItem_incompleteSelector_throwsException(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    label = null,
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val exception =
            assertThrows(AppFunctionInvalidArgumentException::class.java) {
                runBlocking {
                    workspaceAppFunctions.removeItem(
                        FakeAppFunctionContext(context),
                        target,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage).isEqualTo("[INVALID_PARAMETERS] Invalid item selector")
    }

    @Test
    fun moveItem_targetScreenNotFound_throwsException(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App Name",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        screenIndex = 99,
                        x = 0,
                        y = 0,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val exception =
            assertThrows(AppFunctionElementNotFoundException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo(
                "[SCREEN_NOT_FOUND] Target screen index out of range. You can only add to existing screens or the next new screen (index 1)."
            )
    }

    @Test
    fun moveItem_hotseatOutOfBounds_throwsException(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App Name",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        rank = 10,
                        screenIndex = null,
                        x = null,
                        y = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val exception =
            assertThrows(AppFunctionInvalidArgumentException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo("[INVALID_PARAMETERS] Target hotseat location is out of bounds")
    }

    @Test
    fun moveItem_toOccupiedHotseat_throwsException(): Unit = runBlocking {
        // rank 4 is occupied in setup
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App Name",
                        screenIndex = null,
                        x = null,
                        y = null,
                        hotseatRank = null,
                        packageName = null,
                        className = null,
                    ),
                destination =
                    LocationSelectorSpec(
                        rank = 4,
                        screenIndex = null,
                        x = null,
                        y = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val exception =
            assertThrows(AppFunctionElementAlreadyExistsException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo("[LOCATION_OCCUPIED] Target hotseat location is occupied")
    }

    @Test
    fun removeScreen_invalidProof_throwsException(): Unit = runBlocking {
        val exception =
            assertThrows(AppFunctionInvalidArgumentException::class.java) {
                runBlocking {
                    workspaceAppFunctions.removeScreen(
                        FakeAppFunctionContext(context),
                        0,
                        Proof.NO_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo(
                "[INVALID_PARAMETERS] Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
            )
    }

    @Test
    fun removeItem_itemNotFound_throwsException(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    label = "Nonexistent App",
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val exception =
            assertThrows(AppFunctionElementNotFoundException::class.java) {
                runBlocking {
                    workspaceAppFunctions.removeItem(
                        FakeAppFunctionContext(context),
                        target,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage).isEqualTo("[ITEM_NOT_FOUND] Item not found")
    }

    @Test
    fun removeScreen_screenNotFound_throwsException(): Unit = runBlocking {
        val exception =
            assertThrows(AppFunctionElementNotFoundException::class.java) {
                runBlocking {
                    workspaceAppFunctions.removeScreen(
                        FakeAppFunctionContext(context),
                        99,
                        Proof.GET_CURRENT_WORKSPACE_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo("[SCREEN_NOT_FOUND] Screen index out of bounds")
    }

    @Test
    fun moveItem_invalidProof_throwsException(): Unit = runBlocking {
        val params =
            MoveItemParamsSpec(
                source =
                    ItemSelectorSpec(
                        label = "App",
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
                        x = 0,
                        y = 0,
                        rank = null,
                        firstAvailableScreenIndex = null,
                        searchFrom = null,
                    ),
            )
        val exception =
            assertThrows(AppFunctionInvalidArgumentException::class.java) {
                runBlocking {
                    workspaceAppFunctions.moveItem(
                        FakeAppFunctionContext(context),
                        params,
                        Proof.NO_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo(
                "[INVALID_PARAMETERS] Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
            )
    }

    @Test
    fun removeItem_invalidProof_throwsException(): Unit = runBlocking {
        val target =
            RemoveItemParamsSpec(
                ItemSelectorSpec(
                    label = "App",
                    screenIndex = null,
                    x = null,
                    y = null,
                    hotseatRank = null,
                    packageName = null,
                    className = null,
                )
            )
        val exception =
            assertThrows(AppFunctionInvalidArgumentException::class.java) {
                runBlocking {
                    workspaceAppFunctions.removeItem(
                        FakeAppFunctionContext(context),
                        target,
                        Proof.NO_PROOF,
                    )
                }
            }

        assertThat(exception.errorMessage)
            .isEqualTo(
                "[INVALID_PARAMETERS] Invalid workspaceProof, make sure you called getCurrentWorkspace() first."
            )
    }

    private class FakeAppFunctionContext(override val context: Context) : AppFunctionContext
}
