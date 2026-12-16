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

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.UserHandle
import android.util.SparseArray
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherApplication
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.logging.DumpManager
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.TransactionContext
import com.android.launcher3.model.WidgetsModel
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.widget.LauncherWidgetHolder
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class OrganizerTransactionContextTest {

    private val fakeModelWriter = FakeModelWriter()
    private val widgetsModel = mock<WidgetsModel>()
    private val dumpManager = mock<DumpManager> { on { register(any()) } doReturn SafeCloseable {} }
    private val tracker = mock<DaggerSingletonTracker>()
    private val homeScreenRepository = HomeScreenRepository()
    private val bgDataModel =
        BgDataModel(widgetsModel, { homeScreenRepository }, dumpManager, tracker)
    private val spaceFinder = mock<WorkspaceItemSpaceFinder>()

    private val appWidgetManager = mock<AppWidgetManager>()
    private val invariantDeviceProfile =
        mock<InvariantDeviceProfile>().apply {
            numColumns = 4
            numRows = 5
            supportedProfiles = emptyList()
        }

    private val appComponentMock =
        mock<LauncherAppComponent> { on { idp } doReturn invariantDeviceProfile }

    private val launcherAppMock =
        mock<LauncherApplication> { launcherApp ->
            on { appComponent } doReturn appComponentMock
            on { packageManager } doReturn mock<PackageManager>()
            on { applicationContext } doReturn launcherApp
        }

    private val context: Context by lazy {
        mock<Context> {
            on { resources } doReturn ApplicationProvider.getApplicationContext<Context>().resources
            on { getSystemService(Context.APPWIDGET_SERVICE) } doReturn appWidgetManager
            on { getSystemService(AppWidgetManager::class.java) } doReturn appWidgetManager
            on { applicationContext } doReturn launcherAppMock
        }
    }

    private val widgetHolder = mock<LauncherWidgetHolder>()
    private val widgetHolderFactory =
        mock<WidgetHolderFactory> { on { newInstance(any()) } doReturn widgetHolder }

    private val organizerTransactionContextFactory =
        object : OrganizerTransactionContext.Factory {
            override fun create(delegate: TransactionContext): OrganizerTransactionContext {
                return OrganizerTransactionContext(
                    delegate,
                    bgDataModel,
                    spaceFinder,
                    homeScreenRepository,
                    context,
                    widgetHolderFactory,
                )
            }
        }

    @Test
    fun addScreen_withWidget_allocatesAndBindsWidgetId() {
        val provider = ComponentName("com.example", "Widget")
        val widgetInfo = LauncherAppWidgetInfo(-1, provider).apply { user = UserHandle.of(0) }
        val items = listOf<ItemInfo>(widgetInfo)

        val allocatedId = 42
        whenever(widgetHolder.allocateAppWidgetId()).doReturn(allocatedId)

        // Mock AppWidgetManager to find the provider
        val appWidgetProviderInfo =
            AppWidgetProviderInfo().apply {
                this.provider = provider
                this.providerInfo =
                    ActivityInfo().apply { applicationInfo = ApplicationInfo().apply { uid = 0 } }
            }
        whenever(appWidgetManager.getInstalledProvidersForPackage(eq("com.example"), any()))
            .doReturn(listOf(appWidgetProviderInfo))

        // Mock binding to succeed
        whenever(
                appWidgetManager.bindAppWidgetIdIfAllowed(
                    eq(allocatedId),
                    any(),
                    eq(provider),
                    anyOrNull(),
                )
            )
            .doReturn(true)

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.addScreen(items)
        }

        // Verify allocation and binding
        verify(widgetHolder).allocateAppWidgetId()
        verify(appWidgetManager)
            .bindAppWidgetIdIfAllowed(eq(allocatedId), any(), eq(provider), anyOrNull())

        // Verify widget info was updated
        assertThat(widgetInfo.appWidgetId).isEqualTo(allocatedId)
        assertThat(widgetInfo.restoreStatus).isEqualTo(LauncherAppWidgetInfo.RESTORE_COMPLETED)

        // Verify added to database
        assertThat(fakeModelWriter.actions)
            .containsExactly(WriterAction.AddItem(widgetInfo, Favorites.CONTAINER_DESKTOP))
    }

    @Test
    fun addScreen_withWidget_bindFails_skipsAddingToDatabase() {
        val provider = ComponentName("com.example", "Widget")
        val widgetInfo = LauncherAppWidgetInfo(-1, provider).apply { user = UserHandle.of(0) }
        val items = listOf<ItemInfo>(widgetInfo)

        val allocatedId = 42
        whenever(widgetHolder.allocateAppWidgetId()).doReturn(allocatedId)

        // Mock AppWidgetManager to find the provider
        val appWidgetProviderInfo =
            AppWidgetProviderInfo().apply {
                this.provider = provider
                this.providerInfo =
                    ActivityInfo().apply { applicationInfo = ApplicationInfo().apply { uid = 0 } }
            }
        whenever(appWidgetManager.getInstalledProvidersForPackage(eq("com.example"), any()))
            .doReturn(listOf(appWidgetProviderInfo))

        // Mock binding to fail
        whenever(
                appWidgetManager.bindAppWidgetIdIfAllowed(
                    eq(allocatedId),
                    any(),
                    eq(provider),
                    anyOrNull(),
                )
            )
            .doReturn(false)

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.addScreen(items)
        }

        // Verify allocation and binding were attempted
        verify(widgetHolder).allocateAppWidgetId()
        verify(appWidgetManager)
            .bindAppWidgetIdIfAllowed(eq(allocatedId), any(), eq(provider), anyOrNull())

        // Verify widget info was NOT added to database
        assertThat(fakeModelWriter.actions).isEmpty()
    }

    @Test
    fun addScreen_withAppAndFolder_addsToDatabase() {
        val appInfo =
            WorkspaceItemInfo().apply {
                id = 1
                container = Favorites.CONTAINER_DESKTOP
            }
        val folderInfo =
            FolderInfo().apply {
                id = 2
                container = Favorites.CONTAINER_DESKTOP
            }
        val folderItem1 =
            WorkspaceItemInfo().apply {
                id = 3
                container = 2 // inside folder
            }
        val folderItem2 =
            WorkspaceItemInfo().apply {
                id = 4
                container = 2 // inside folder
            }
        folderInfo.add(folderItem1)
        folderInfo.add(folderItem2)

        val items = listOf(appInfo, folderInfo)

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.addScreen(items)
        }

        // Verify items were updated with screen ID
        assertThat(appInfo.screenId).isEqualTo(1)
        assertThat(folderInfo.screenId).isEqualTo(1)

        // Verify added to database
        assertThat(fakeModelWriter.actions)
            .containsExactly(
                WriterAction.AddItem(appInfo, Favorites.CONTAINER_DESKTOP),
                WriterAction.AddItem(folderInfo, Favorites.CONTAINER_DESKTOP),
                WriterAction.AddItem(folderItem1, folderInfo.id),
                WriterAction.AddItem(folderItem2, folderInfo.id),
            )
    }

    @Test
    fun moveScreen_updatesScreenIdsAndSaves() {
        val item0 =
            object : ItemInfo() {}.apply {
                id = 10
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
            }
        val item1 =
            object : ItemInfo() {}.apply {
                id = 11
                screenId = 1
                container = Favorites.CONTAINER_DESKTOP
            }
        val item2 =
            object : ItemInfo() {}.apply {
                id = 12
                screenId = 2
                container = Favorites.CONTAINER_DESKTOP
            }

        val workspaceData = createWorkspaceData(item0, item1, item2)
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        val orderedScreenIds = listOf(0, 1, 2)

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.moveScreen(
                currentIndex = 0,
                targetIndex = 2,
                orderedScreenIds = orderedScreenIds,
            )
        }

        // Verify screen IDs were updated
        assertThat(item0.screenId).isEqualTo(2)
        assertThat(item1.screenId).isEqualTo(0)
        assertThat(item2.screenId).isEqualTo(1)

        // Verify moveItemsInDatabase was called for shifted items
        assertThat(fakeModelWriter.actions)
            .containsExactly(
                WriterAction.MoveItems(listOf(item0, item1, item2), Favorites.CONTAINER_DESKTOP, -1)
            )
    }

    @Test
    fun deleteScreen_deletesItemsAndShiftsRemaining() {
        val item0 =
            object : ItemInfo() {}.apply {
                id = 10
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
            }
        val item1 =
            object : ItemInfo() {}.apply {
                id = 11
                screenId = 1
                container = Favorites.CONTAINER_DESKTOP
            }
        val item2 =
            object : ItemInfo() {}.apply {
                id = 12
                screenId = 2
                container = Favorites.CONTAINER_DESKTOP
            }

        val workspaceData = createWorkspaceData(item0, item1, item2)
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.deleteScreen(screenId = 1)
        }

        // Verify item2 screen ID shifted
        assertThat(item2.screenId).isEqualTo(1)
        assertThat(item0.screenId).isEqualTo(0)

        // Verify actions recorded in FakeModelWriter
        assertThat(fakeModelWriter.actions)
            .containsExactly(
                WriterAction.DeleteItem(item1),
                WriterAction.MoveItems(listOf(item2), Favorites.CONTAINER_DESKTOP, -1),
            )
    }

    @Test
    fun moveScreen_withMultipleItemsPerScreen_updatesAllAndSaves() {
        val item0A =
            object : ItemInfo() {}.apply {
                id = 10
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
            }
        val item0B =
            object : ItemInfo() {}.apply {
                id = 11
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
            }
        val item1 =
            object : ItemInfo() {}.apply {
                id = 12
                screenId = 1
                container = Favorites.CONTAINER_DESKTOP
            }
        val item2 =
            object : ItemInfo() {}.apply {
                id = 13
                screenId = 2
                container = Favorites.CONTAINER_DESKTOP
            }

        val workspaceData = createWorkspaceData(item0A, item0B, item1, item2)
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        val orderedScreenIds = listOf(0, 1, 2)

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.moveScreen(
                currentIndex = 0,
                targetIndex = 2,
                orderedScreenIds = orderedScreenIds,
            )
        }

        assertThat(item0A.screenId).isEqualTo(2)
        assertThat(item0B.screenId).isEqualTo(2)
        assertThat(item1.screenId).isEqualTo(0)
        assertThat(item2.screenId).isEqualTo(1)

        assertThat(fakeModelWriter.actions)
            .containsExactly(
                WriterAction.MoveItems(
                    listOf(item0A, item0B, item1, item2),
                    Favorites.CONTAINER_DESKTOP,
                    -1,
                )
            )
    }

    @Test
    fun deleteScreen_someScreensDoNotShift() {
        val item0 =
            object : ItemInfo() {}.apply {
                id = 10
                screenId = 0
                container = Favorites.CONTAINER_DESKTOP
            }
        val item1 =
            object : ItemInfo() {}.apply {
                id = 11
                screenId = 1
                container = Favorites.CONTAINER_DESKTOP
            }
        val item2 =
            object : ItemInfo() {}.apply {
                id = 12
                screenId = 2
                container = Favorites.CONTAINER_DESKTOP
            }
        val item3 =
            object : ItemInfo() {}.apply {
                id = 13
                screenId = 3
                container = Favorites.CONTAINER_DESKTOP
            }

        val workspaceData = createWorkspaceData(item0, item1, item2, item3)
        homeScreenRepository.dispatchWorkspaceDataChange(
            workspaceData,
            WorkspaceChangeEvent.FullRefresh("test"),
        )

        fakeModelWriter.scheduleTransaction {
            val organizerTransactionContext = organizerTransactionContextFactory.create(it)
            organizerTransactionContext.deleteScreen(screenId = 2)
        }

        assertThat(item0.screenId).isEqualTo(0) // unchanged
        assertThat(item1.screenId).isEqualTo(1) // unchanged
        assertThat(item3.screenId).isEqualTo(2) // shifted (3 -> 2)

        assertThat(fakeModelWriter.actions)
            .containsExactly(
                WriterAction.DeleteItem(item2),
                WriterAction.MoveItems(listOf(item3), Favorites.CONTAINER_DESKTOP, -1),
            )
    }

    private fun createWorkspaceData(vararg items: ItemInfo): WorkspaceData {
        val sparseArray = SparseArray<ItemInfo>()
        items.forEach { sparseArray.put(it.id, it) }
        return WorkspaceData.ImmutableWorkspaceData(1, 0, sparseArray)
    }
}
