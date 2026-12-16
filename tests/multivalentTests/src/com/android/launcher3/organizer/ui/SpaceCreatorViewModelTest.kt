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
package com.android.launcher3.organizer.ui

import android.app.WallpaperColors
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Process
import android.util.SparseArray
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_CLASSIFICATION_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_ADDED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_CHOOSER_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_LAYOUT_SURFACED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_PERSIST_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_TOPICS_COUNT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_TOPIC_SURFACED
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.TransactionContext
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.data.repository.DeviceProfileRepository
import com.android.launcher3.organizer.data.repository.WallpaperRepository
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepository
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import com.android.launcher3.organizer.generator.FakeScreenCreationSession
import com.android.launcher3.organizer.generator.FakeTopicProvider
import com.android.launcher3.organizer.ui.viewmodel.ChooseLayoutGridSize
import com.android.launcher3.organizer.ui.viewmodel.SpaceCreatorViewModel
import com.android.launcher3.util.MutableDiffAwareRef
import com.android.launcher3.util.OnColorHintListener
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.WallpaperColorHints
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class SpaceCreatorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private val fakeScreenCreationSession = FakeScreenCreationSession()
    private val creationSessionFactory =
        CreationSession.Factory(
            screenSessionProvider = { fakeScreenCreationSession },
            folderSessionProvider = { mock() },
        )
    private val mockWidgetPreviewRepository: WidgetPreviewRepository = mock()
    private val mockWallpaperRepository: WallpaperRepository = mock()
    private val wallpaperFlow = MutableStateFlow<Bitmap?>(null)
    private val idp: InvariantDeviceProfile = mock()
    private val deviceProfileRepository = DeviceProfileRepository(idp)
    private val fakeModelWriter = FakeModelWriter()
    private val bgDataModel =
        BgDataModel(
            mock(),
            { homeScreenRepository },
            mock {
                on { register(any()) } doReturn mock<com.android.launcher3.util.SafeCloseable>()
            },
            mock(),
        )
    private val spaceFinder: WorkspaceItemSpaceFinder = mock {
        on { findSpaceForItem(any(), any(), any(), any()) } doReturn
            WorkspaceItemCoordinates(0, 0, 0)
    }
    private val workspaceStateRef =
        MutableDiffAwareRef<WorkspaceData, WorkspaceChangeEvent>(
            WorkspaceData.ImmutableWorkspaceData(0, 0, SparseArray())
        )
    private val homeScreenRepository: HomeScreenRepository = mock {
        on { workspaceState } doReturn workspaceStateRef.asListenable()
    }
    private val widgetHolderFactory: WidgetHolderFactory = mock()
    private val mockWallpaperColorHints: WallpaperColorHints = mock()
    private var registeredColorHintListener: OnColorHintListener? = null

    private var transactionContextDelegateMock: TransactionContext? = null

    private val organizerTransactionContextFactory =
        object : OrganizerTransactionContext.Factory {
            override fun create(delegate: TransactionContext): OrganizerTransactionContext {
                return OrganizerTransactionContext(
                    delegate = transactionContextDelegateMock ?: delegate,
                    bgDataModel = bgDataModel,
                    spaceFinder = spaceFinder,
                    homeScreenRepository = homeScreenRepository,
                    context = context,
                    widgetHolderFactory = widgetHolderFactory,
                )
            }
        }
    private val fakeTopicProvider = FakeTopicProvider()
    @get:Rule val context = SandboxApplication()
    private val statsLogger: StatsLogManager.StatsLogger = mock {
        on { withCardinality(any()) } doReturn it
        on { withTopicId(any()) } doReturn it
        on { withTopicAppsCount(any()) } doReturn it
        on { withTopicWidgetsCount(any()) } doReturn it
        on { withLayoutArchetypeId(any()) } doReturn it
    }
    private val statsLogManager: StatsLogManager = mock {
        on { withDefaultInstanceId(any()) } doReturn it
        on { logger() } doReturn statsLogger
    }
    private val statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory = mock {
        on { create(any()) } doReturn statsLogManager
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        idp.numColumns = 5
        idp.numRows = 6
        registeredColorHintListener = null
        wallpaperFlow.value = null
        whenever(mockWallpaperRepository.wallpaper).thenReturn(wallpaperFlow)
        whenever(mockWallpaperColorHints.registerOnColorHintsChangedListener(any())).thenAnswer {
            invocation ->
            registeredColorHintListener = invocation.getArgument(0) as OnColorHintListener
            null
        }
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        transactionContextDelegateMock = null
        workspaceStateRef.dispatchValue(
            WorkspaceData.ImmutableWorkspaceData(0, 0, SparseArray()),
            WorkspaceChangeEvent.FullRefresh("test"),
        )
    }

    private fun createAppInfoWithIcon(index: Int): AppInfo {
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        val appInfo =
            AppInfo(
                ComponentName("com.example.app$index", "Activity$index"),
                "App$index",
                Process.myUserHandle(),
                Intent(),
            )
        appInfo.bitmap = BitmapInfo.of(bitmap, 0)
        return appInfo
    }

    private fun createViewModel(initialHints: Int = 0): SpaceCreatorViewModel {
        whenever(mockWallpaperColorHints.hints).thenReturn(initialHints)
        return SpaceCreatorViewModel(
            idp,
            creationSessionFactory,
            mockWidgetPreviewRepository,
            mockWallpaperRepository,
            deviceProfileRepository,
            testDispatcher,
            fakeModelWriter,
            organizerTransactionContextFactory,
            fakeTopicProvider,
            context,
            statsLogManagerFactory,
            InstanceId.fakeInstanceId(0),
            mockWallpaperColorHints,
        )
    }

    private fun setupSelectedLayout(
        viewModel: SpaceCreatorViewModel,
        appInfo: AppInfo = createAppInfoWithIcon(1),
    ): WorkspaceItemInfo {
        val item = appInfo.makeWorkspaceItem(context)
        viewModel.updateLayouts(listOf(listOf(item)))
        viewModel.setSelectedLayout(0)
        return item
    }

    @Test
    fun init_loadsTopicsCorrectly() =
        runTest(testDispatcher) {
            val topic1 = Topic("topic_1", 101)
            val topic2 = Topic("topic_2", 102)
            val topic3 = Topic("topic_3", 103)
            fakeTopicProvider.availableTopics = listOf(topic1, topic2, topic3)

            val app1 = createAppInfoWithIcon(1)
            val app2 = createAppInfoWithIcon(2)
            val app3 = createAppInfoWithIcon(3)
            val app4 = createAppInfoWithIcon(4)
            val app5 = createAppInfoWithIcon(5)
            val app6 = createAppInfoWithIcon(6)
            val app7 = createAppInfoWithIcon(7)
            val app8 = createAppInfoWithIcon(8)

            val classifiedItems =
                listOf(
                    TopicClassifiedItem(app1, topic1),
                    TopicClassifiedItem(app2, topic1),
                    TopicClassifiedItem(app3, topic1),
                    TopicClassifiedItem(app4, topic1),
                    TopicClassifiedItem(app5, topic1),
                    TopicClassifiedItem(app6, topic2),
                    TopicClassifiedItem(app7, topic2),
                    TopicClassifiedItem(app8, topic3),
                )
            fakeScreenCreationSession.classificationResult = classifiedItems

            val viewModel = createViewModel()

            testDispatcher.scheduler.runCurrent()
            assertThat(viewModel.loadingClassification).isTrue()

            advanceUntilIdle()

            assertThat(viewModel.loadingClassification).isFalse()

            val state = viewModel.createScreenState.value
            // topic1 has 3 apps (>= 3) -> should load
            // topic2 has 2 apps (< 3) -> should not load
            // topic3 has 1 app (< 3) -> should not load
            assertThat(state.topics).hasSize(1)
            assertThat(state.topics[0].topic).isEqualTo(topic1)
            assertThat(state.topics[0].icons).hasSize(5)

            val gridState = viewModel.chooseLayoutState
            assertThat(gridState.chooseLayoutGridSize).isEqualTo(ChooseLayoutGridSize(5, 6))

            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_ENTER)
            verify(statsLogger).withCardinality(1)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_TOPICS_COUNT)

            verify(statsLogger).withTopicId("topic_1")
            verify(statsLogger).withTopicAppsCount(5)
            verify(statsLogger).withTopicWidgetsCount(0)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_TOPIC_SURFACED)
        }

    @Test
    fun init_noTopics_logsClassificationFailed() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.createScreenState.value
            assertThat(state.topics).isEmpty()

            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_ENTER)
            verify(statsLogger).withCardinality(0)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_TOPICS_COUNT)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_CLASSIFICATION_FAILED)
        }

    @Test
    fun prepareLayoutsForTopic_success_updatesLayouts() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val topic = Topic("topic_1", 101)
            val itemsPage1 = listOf(ItemInfo().apply { itemType = Favorites.ITEM_TYPE_APPLICATION })
            val itemsPage2 = listOf(ItemInfo().apply { itemType = Favorites.ITEM_TYPE_APPLICATION })
            val pages = listOf(itemsPage1, itemsPage2)

            fakeScreenCreationSession.generationResult =
                CreationSession.GenerationResult.Screens(pages)

            viewModel.prepareLayoutsForTopic(topic)
            advanceUntilIdle()

            assertThat(fakeScreenCreationSession.startGenerationCalled).isTrue()
            assertThat(fakeScreenCreationSession.lastSelectedTopics).containsExactly(topic)

            verify(statsLogger, times(3)).withTopicId("topic_1")
            verify(statsLogger).withCardinality(2)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_LAYOUT_CHOOSER_ENTER)

            verify(statsLogger, times(2)).withTopicAppsCount(1)
            verify(statsLogger, times(2)).withTopicWidgetsCount(0)
            verify(statsLogger, times(2)).withLayoutArchetypeId("UNKNOWN")
            verify(statsLogger, times(2)).log(LAUNCHER_SPACE_CREATOR_LAYOUT_SURFACED)

            assertThat(viewModel.chooseLayoutState.layouts).isEqualTo(pages)
        }

    @Test
    fun setSelectedLayout_updatesSelectedLayout() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.setSelectedLayout(2)
            assertThat(viewModel.chooseLayoutState.selectedLayout).isEqualTo(2)
        }

    @Test
    fun addSelectedLayoutToWorkspace_success_persistsAndLogsAdded() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val item1 = setupSelectedLayout(viewModel)

            viewModel.addSelectedLayoutToWorkspace()
            advanceUntilIdle()

            // Verify database actions
            val addActions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
            assertThat(addActions).hasSize(1)
            assertThat(addActions[0].item).isEqualTo(item1)

            verify(statsLogger).withTopicId("")
            verify(statsLogger).withTopicAppsCount(1)
            verify(statsLogger).withTopicWidgetsCount(0)
            verify(statsLogger).withLayoutArchetypeId("UNKNOWN")
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_LAYOUT_ADDED)
        }

    @Test
    fun addSelectedLayoutToWorkspace_fails_logsPersistFailed() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val item1 = setupSelectedLayout(viewModel)

            // Stub delegate to throw on database operation
            transactionContextDelegateMock = mock {
                on { addItemToDatabase(any()) } doThrow RuntimeException("Database persist error")
            }

            viewModel.addSelectedLayoutToWorkspace()
            advanceUntilIdle()

            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_PERSIST_FAILED)
        }

    @Test
    fun addSelectedLayoutToWorkspace_invalidIndex_doesNotPersist() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.setSelectedLayout(0)

            viewModel.addSelectedLayoutToWorkspace()
            advanceUntilIdle()

            // Verify no database actions were performed
            assertThat(fakeModelWriter.actions).isEmpty()
            verify(statsLogger, never()).log(LAUNCHER_SPACE_CREATOR_LAYOUT_ADDED)
            verify(statsLogger, never()).log(LAUNCHER_SPACE_CREATOR_PERSIST_FAILED)
        }

    @Test
    fun updateLayouts_withTailoredIndices_updatesChooseLayoutState() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            val item = createAppInfoWithIcon(1).makeWorkspaceItem(context)

            viewModel.updateLayouts(listOf(listOf(item)), listOf(0))

            assertThat(viewModel.chooseLayoutState.layouts).hasSize(1)
            assertThat(viewModel.chooseLayoutState.tailoredPageIndices).containsExactly(0)
        }

    @Test
    fun prepareLayoutsForTopic_withTailoredLayouts_updatesChooseLayoutState() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeScreenCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val topic = Topic("topic_1", 101)
            val itemsPage1 = listOf(mock<ItemInfo>())
            val pages = listOf(itemsPage1)

            fakeScreenCreationSession.generationResult =
                CreationSession.GenerationResult.Screens(pages, listOf(0))

            viewModel.prepareLayoutsForTopic(topic)
            advanceUntilIdle()

            assertThat(fakeScreenCreationSession.startGenerationCalled).isTrue()
            assertThat(fakeScreenCreationSession.lastSelectedTopics).containsExactly(topic)
            verify(statsLogger).log(LAUNCHER_SPACE_CREATOR_LAYOUT_CHOOSER_ENTER)
            assertThat(viewModel.chooseLayoutState.layouts).isEqualTo(pages)
            assertThat(viewModel.chooseLayoutState.tailoredPageIndices).containsExactly(0)
        }

    @Test
    fun isWorkspaceDarkText_initializesCorrectlyBasedOnWallpaperHints() =
        runTest(testDispatcher) {
            // Case 1: Wallpaper supports dark text
            val viewModel1 = createViewModel(WallpaperColors.HINT_SUPPORTS_DARK_TEXT)
            advanceUntilIdle()
            assertThat(viewModel1.chooseLayoutState.isWorkspaceDarkText).isTrue()

            // Case 2: Wallpaper does NOT support dark text
            val viewModel2 = createViewModel(0)
            advanceUntilIdle()
            assertThat(viewModel2.chooseLayoutState.isWorkspaceDarkText).isFalse()
        }

    @Test
    fun isWorkspaceDarkText_updatesDynamicallyWhenWallpaperColorHintsChange() =
        runTest(testDispatcher) {
            val viewModel = createViewModel()
            advanceUntilIdle()
            assertThat(viewModel.chooseLayoutState.isWorkspaceDarkText).isFalse()
            assertThat(registeredColorHintListener).isNotNull()

            // Trigger color hints changed -> dark text support
            registeredColorHintListener!!.onColorHintsChanged(
                WallpaperColors.HINT_SUPPORTS_DARK_TEXT
            )
            assertThat(viewModel.chooseLayoutState.isWorkspaceDarkText).isTrue()

            // Trigger color hints changed -> light text support (0 hints)
            registeredColorHintListener!!.onColorHintsChanged(0)
            assertThat(viewModel.chooseLayoutState.isWorkspaceDarkText).isFalse()
        }

    @Test
    fun onCleared_unregistersWallpaperColorHintsListener() =
        runTest(testDispatcher) {
            val store = androidx.lifecycle.ViewModelStore()
            val factory =
                object : androidx.lifecycle.ViewModelProvider.Factory {
                    override fun <T : androidx.lifecycle.ViewModel> create(
                        modelClass: Class<T>
                    ): T {
                        return createViewModel() as T
                    }
                }
            val viewModel =
                androidx.lifecycle
                    .ViewModelProvider(store, factory)[SpaceCreatorViewModel::class.java]
            advanceUntilIdle()
            assertThat(registeredColorHintListener).isNotNull()

            store.clear()

            verify(mockWallpaperColorHints)
                .unregisterOnColorsChangedListener(registeredColorHintListener!!)
        }

    @Test
    fun init_loadsWallpaper_updatesChooseLayoutState() =
        runTest(testDispatcher) {
            val testBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            wallpaperFlow.value = testBitmap

            val viewModel = createViewModel()
            advanceUntilIdle()

            verify(mockWallpaperRepository).refreshWallpaper()
            assertThat(viewModel.chooseLayoutState.wallpaper?.asAndroidBitmap())
                .isEqualTo(testBitmap)
        }

    @Test
    fun init_wallpaperUnavailable_leavesWallpaperNull() =
        runTest(testDispatcher) {
            wallpaperFlow.value = null

            val viewModel = createViewModel()
            advanceUntilIdle()

            verify(mockWallpaperRepository).refreshWallpaper()
            assertThat(viewModel.chooseLayoutState.wallpaper).isNull()
        }

    @Test
    fun init_wallpaperLoadingRaceCondition_initialStateIsNullBeforeIdle() =
        runTest(testDispatcher) {
            val testBitmap = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)

            val viewModel = createViewModel()

            // State is initially null before flow emission
            assertThat(viewModel.chooseLayoutState.wallpaper).isNull()

            // Emit value dynamically to flow
            wallpaperFlow.value = testBitmap
            advanceUntilIdle()

            // State is populated after flow emission
            assertThat(viewModel.chooseLayoutState.wallpaper?.asAndroidBitmap())
                .isEqualTo(testBitmap)
        }
}
