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

import android.content.ComponentName
import android.content.Context
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.ShortcutInfo
import android.os.UserHandle
import android.util.SparseArray
import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.AddItemParamsSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.UnplacedItemSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTypeTranslator
import com.android.launcher3.appfunctions.workspace.provider.InstalledItemsProvider
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.LauncherWidgetHolder
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.android.launcher3.workspacefunctions.testing.FakeLauncherAppWidgetProviderInfo
import com.android.launcher3.workspacefunctions.translators.HotseatItemTranslator
import com.android.launcher3.workspacefunctions.translators.LauncherWorkspaceTypeTranslator
import com.android.launcher3.workspacefunctions.translators.TranslatorRegistry
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemInfoHotseatTranslator
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemInfoWorkspaceTranslator
import com.android.launcher3.workspacefunctions.translators.WorkspaceItemTranslator
import com.google.common.truth.Truth.assertThat
import javax.inject.Provider
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class AddItemTransactionTest {

    @get:Rule val context = SandboxApplication()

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

    private val installedAppsProvider = mock<InstalledItemsProvider<LauncherActivityInfo>>()
    private val installedWidgetsProvider =
        mock<InstalledItemsProvider<LauncherAppWidgetProviderInfo>>()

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
    fun execute_addsAppToWorkspace() = runTest {
        setupWorkspace()
        val user = UserHandle.of(0)
        val activityInfo = mock<LauncherActivityInfo>()
        whenever(activityInfo.componentName).thenReturn(ComponentName("com.pkg", "com.pkg.Class"))
        whenever(activityInfo.label).thenReturn("App")
        whenever(activityInfo.user).thenReturn(user)
        whenever(installedAppsProvider.getInstalledItems(any())).thenReturn(listOf(activityInfo))

        val params =
            AddItemParamsSpec(
                item = createUnplacedItem(packageName = "com.pkg", className = "com.pkg.Class"),
                location = createLocationSelector(screenIndex = 0, x = 1, y = 1),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val actions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
        assertThat(actions).hasSize(1)
        val action = actions.first()
        assertThat(action.item).isInstanceOf(WorkspaceItemInfo::class.java)
        val item = action.item as WorkspaceItemInfo
        assertThat(item.title.toString()).isEqualTo("App")
        assertThat(item.user).isEqualTo(user)
        assertThat(item.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(item.screenId).isEqualTo(0)
        assertThat(item.cellX).isEqualTo(1)
        assertThat(item.cellY).isEqualTo(1)
    }

    @Test
    fun execute_addsWidgetToWorkspace() = runTest {
        setupWorkspace()
        val user = UserHandle.of(0)
        val comp = ComponentName("com.pkg", "com.pkg.Widget")
        val providerInfo =
            FakeLauncherAppWidgetProviderInfo.create(
                context = getApplicationContext<Context>(),
                component = comp,
                spanXValue = 2,
                spanYValue = 2,
            )
        whenever(installedWidgetsProvider.getInstalledItems(any())).thenReturn(listOf(providerInfo))

        val params =
            AddItemParamsSpec(
                item =
                    createUnplacedItem(
                        packageName = "com.pkg",
                        className = "com.pkg.Widget",
                        spanX = 2,
                        spanY = 2,
                    ),
                location = createLocationSelector(screenIndex = 0, x = 2, y = 2),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val actions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
        assertThat(actions).hasSize(1)
        val action = actions.first()
        assertThat(action.item).isInstanceOf(LauncherAppWidgetInfo::class.java)
        val item = action.item as LauncherAppWidgetInfo
        assertThat(item.spanX).isEqualTo(2)
        assertThat(item.spanY).isEqualTo(2)
    }

    @Test
    fun execute_addsDeepShortcutToWorkspace() = runTest {
        setupWorkspace()

        val launcherApps = context.spyService(LauncherApps::class.java)
        val mockShortcutInfo =
            mock<ShortcutInfo> {
                on { id } doReturn "shortcut_123"
                on { `package` } doReturn "com.pkg"
                on { userHandle } doReturn android.os.Process.myUserHandle()
                on { shortLabel } doReturn "Label"
            }
        doReturn(listOf(mockShortcutInfo)).whenever(launcherApps).getShortcuts(any(), any())

        val params =
            AddItemParamsSpec(
                item =
                    createUnplacedItem(
                        packageName = "com.pkg",
                        shortcutId = "shortcut_123",
                        shortLabel = "Label",
                    ),
                location = createLocationSelector(screenIndex = 0, x = 1, y = 1),
            )
        val transaction = createTransaction(params)

        transaction.execute()

        val actions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
        assertThat(actions).hasSize(1)
        val action = actions.first()
        assertThat(action.item).isInstanceOf(WorkspaceItemInfo::class.java)
        val item = action.item as WorkspaceItemInfo
        assertThat(item.title.toString()).isEqualTo("Label")
    }

    private fun setupWorkspace() {
        val workspaceData = ImmutableWorkspaceData(1, 0, SparseArray())
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("Initial Load"),
        )
    }

    private fun createLocationSelector(
        screenIndex: Int? = null,
        x: Int? = null,
        y: Int? = null,
        rank: Int? = null,
        firstAvailableScreenIndex: Int? = null,
        searchFrom: String? = null,
    ) = LocationSelectorSpec(screenIndex, x, y, rank, firstAvailableScreenIndex, searchFrom)

    private fun createUnplacedItem(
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

    private fun createTransaction(params: AddItemParamsSpec): AddItemTransaction {
        val mockWidgetHolder = mock<LauncherWidgetHolder>()
        // For now, skip issue with hidden service call in WidgetManagerHelper by using a custom
        // widget id
        val widgetId = -101
        whenever(mockWidgetHolder.allocateAppWidgetId()).thenReturn(widgetId)
        val mockFactory = mock<WidgetHolderFactory>()
        whenever(mockFactory.newInstance(any())).thenReturn(mockWidgetHolder)
        return AddItemTransaction(
            params = params,
            modelWriterFactory = modelWriterFactory,
            homeScreenRepository = homeScreenRepository,
            workspaceProvider = workspaceProvider,
            translators = translators,
            locationResolver = locationResolver,
            installedAppsProvider = installedAppsProvider,
            installedWidgetsProvider = installedWidgetsProvider,
            context = context,
            widgetHolderFactory = mockFactory,
        )
    }
}
