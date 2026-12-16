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
import android.content.pm.LauncherActivityInfo
import android.os.UserHandle
import android.util.SparseArray
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.appfunctions.workspace.CreateFolderParamsSpec
import com.android.launcher3.appfunctions.workspace.LocationSelectorSpec
import com.android.launcher3.appfunctions.workspace.UnplacedAppSpec
import com.android.launcher3.appfunctions.workspace.WorkspaceTypeTranslator
import com.android.launcher3.appfunctions.workspace.provider.InstalledItemsProvider
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData.ImmutableWorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.util.SandboxApplication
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
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class CreateFolderTransactionTest {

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
    fun execute_createsFolderWithAppsOnWorkspace() = runTest {
        setupWorkspace()
        val user = UserHandle.of(0)
        val activityInfo1 = mock<LauncherActivityInfo>()
        whenever(activityInfo1.componentName).thenReturn(ComponentName("com.p1", "com.p1.C1"))
        whenever(activityInfo1.label).thenReturn("App1")
        whenever(activityInfo1.user).thenReturn(user)

        val activityInfo2 = mock<LauncherActivityInfo>()
        whenever(activityInfo2.componentName).thenReturn(ComponentName("com.p2", "com.p2.C2"))
        whenever(activityInfo2.label).thenReturn("App2")
        whenever(activityInfo2.user).thenReturn(user)

        whenever(installedAppsProvider.getInstalledItems(any()))
            .thenReturn(listOf(activityInfo1, activityInfo2))

        val params =
            CreateFolderParamsSpec(
                title = "Folder",
                items =
                    listOf(
                        UnplacedAppSpec("com.p1", "com.p1.C1"),
                        UnplacedAppSpec("com.p2", "com.p2.C2"),
                    ),
                location = LocationSelectorSpec(screenIndex = 0, x = 1, y = 1, null, null, null),
            )

        val transaction =
            CreateFolderTransaction(
                params = params,
                modelWriterFactory = modelWriterFactory,
                homeScreenRepository = homeScreenRepository,
                workspaceProvider = workspaceProvider,
                translators = translators,
                locationResolver = locationResolver,
                installedAppsProvider = installedAppsProvider,
                context = context,
            )

        transaction.execute()

        val addedItems = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
        assertThat(addedItems).hasSize(3)

        val folderItem = addedItems.first().item as FolderInfo
        assertThat(folderItem.title.toString()).isEqualTo("Folder")
        assertThat(folderItem.container).isEqualTo(Favorites.CONTAINER_DESKTOP)
        assertThat(folderItem.screenId).isEqualTo(0)
        assertThat(folderItem.cellX).isEqualTo(1)
        assertThat(folderItem.cellY).isEqualTo(1)

        val app1 = addedItems[1].item as WorkspaceItemInfo
        assertThat(app1.container).isEqualTo(folderItem.id)
        assertThat(app1.title.toString()).isEqualTo("App1")
        assertThat(app1.rank).isEqualTo(0)

        val app2 = addedItems[2].item as WorkspaceItemInfo
        assertThat(app2.container).isEqualTo(folderItem.id)
        assertThat(app2.title.toString()).isEqualTo("App2")
        assertThat(app2.rank).isEqualTo(1)
    }

    private fun setupWorkspace() {
        val workspaceData = ImmutableWorkspaceData(1, 0, SparseArray())
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("Initial Load"),
        )
    }
}
