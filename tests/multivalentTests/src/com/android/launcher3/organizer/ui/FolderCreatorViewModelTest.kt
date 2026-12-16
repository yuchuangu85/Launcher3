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

import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import android.os.Process
import android.util.SparseArray
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_COMPLETED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_ENTER
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_PERSIST_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPICS_COUNT
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPIC_SELECTED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_FOLDER_CREATOR_TOPIC_SURFACED
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.TransactionContext
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceChangeEvent
import com.android.launcher3.model.data.WorkspaceData
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.model.testing.FakeModelWriter
import com.android.launcher3.model.testing.WriterAction
import com.android.launcher3.organizer.data.OrganizerTransactionContext
import com.android.launcher3.organizer.ui.viewmodel.FolderCreatorViewModel
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.generator.FakeFolderCreationSession
import com.android.launcher3.organizer.generator.FakeTopicProvider
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.domain.model.TopicClassifiedItem
import com.android.launcher3.util.FakeSimpleBlurHelper
import com.android.launcher3.util.MutableDiffAwareRef
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
import org.mockito.kotlin.verify
import org.mockito.kotlin.times

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class FolderCreatorViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    private val fakeFolderCreationSession = FakeFolderCreationSession()
    private val creationSessionFactory =
        CreationSession.Factory(
            screenSessionProvider = { mock() },
            folderSessionProvider = { fakeFolderCreationSession },
        )

    private val fakeModelWriter = FakeModelWriter()
    private val bgDataModel = BgDataModel(mock(), { mock() }, mock(), mock())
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
        on { withFolderCreatorRemoveDuplicates(any()) } doReturn it
        on { withTopicId(any()) } doReturn it
        on { withTopicAppsCount(any()) } doReturn it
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
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
        transactionContextDelegateMock = null
        dispatchWorkspaceData(emptyList())
    }

    private fun setupDuplicateOnDesktop(appInfo: AppInfo): WorkspaceItemInfo {
        val desktopItem = appInfo.makeWorkspaceItem(context).apply {
            container = Favorites.CONTAINER_DESKTOP
        }
        dispatchWorkspaceData(listOf(desktopItem))
        return desktopItem
    }

    private fun dispatchWorkspaceData(items: List<ItemInfo>) {
        val workspaceData = WorkspaceData.MutableWorkspaceData()
        workspaceData.modifyItems {
            items.forEach { put(it.id, it) }
        }
        workspaceStateRef.dispatchValue(
            workspaceData.copy(),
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

    private fun createViewModel(): FolderCreatorViewModel {
        return FolderCreatorViewModel(
            creationSessionFactory,
            testDispatcher,
            fakeModelWriter,
            organizerTransactionContextFactory,
            fakeTopicProvider,
            FakeSimpleBlurHelper(),
            context,
            statsLogManagerFactory,
            InstanceId.fakeInstanceId(0),
        )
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

            val classifiedItems =
                listOf(
                    TopicClassifiedItem(app1, topic1),
                    TopicClassifiedItem(app2, topic1),
                    TopicClassifiedItem(app3, topic1),
                    TopicClassifiedItem(app4, topic2),
                    TopicClassifiedItem(app5, topic2),
                    TopicClassifiedItem(app6, topic3),
                )
            fakeFolderCreationSession.classificationResult = classifiedItems

            val viewModel = createViewModel()

            testDispatcher.scheduler.runCurrent()
            assertThat(viewModel.state.value.isLoading).isTrue()

            advanceUntilIdle()

            val state = viewModel.state.value
            assertThat(state.isLoading).isFalse()
            assertThat(state.topics).hasSize(2)

            assertThat(state.topics[0].topic).isEqualTo(topic1)
            assertThat(state.topics[0].icons).hasSize(3)

            assertThat(state.topics[1].topic).isEqualTo(topic2)
            assertThat(state.topics[1].icons).hasSize(2)

            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_ENTER)
            verify(statsLogger).withCardinality(2)
            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_TOPICS_COUNT)

            verify(statsLogger).withTopicId("topic_1")
            verify(statsLogger).withTopicAppsCount(3)

            verify(statsLogger).withTopicId("topic_2")
            verify(statsLogger).withTopicAppsCount(2)

            verify(statsLogger, times(2)).log(LAUNCHER_FOLDER_CREATOR_TOPIC_SURFACED)
        }

    @Test
    fun init_noTopics_logsClassificationFailed() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeFolderCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.state.value
            assertThat(state.topics).isEmpty()

            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_ENTER)
            verify(statsLogger).withCardinality(0)
            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_TOPICS_COUNT)
            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED)
        }

    @Test
    fun toggleSelection_updatesSelectedTopics() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeFolderCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val topic = Topic("topic_1", 101)

            viewModel.toggleSelection(topic)
            assertThat(viewModel.state.value.selectedTopics).containsExactly(topic)

            viewModel.toggleSelection(topic)
            assertThat(viewModel.state.value.selectedTopics).isEmpty()
        }

    @Test
    fun toggleRemoveDuplicates_updatesRemoveDuplicates() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()
            fakeFolderCreationSession.classificationResult = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            assertThat(viewModel.state.value.removeDuplicates).isFalse()

            viewModel.toggleRemoveDuplicates()
            assertThat(viewModel.state.value.removeDuplicates).isTrue()

            viewModel.toggleRemoveDuplicates()
            assertThat(viewModel.state.value.removeDuplicates).isFalse()
        }

    @Test
    fun generateFolders_success_persistsFoldersAndLogsCompleted() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val selectedTopics = listOf(Topic("topic_1", 101))
            val appInfo = createAppInfoWithIcon(1)
            val folderItem = appInfo.makeWorkspaceItem(context)
            val folder1 = FolderInfo().apply { add(folderItem) }
            val resultFolders = listOf(folder1)

            // Setup duplicate on desktop
            val desktopItem = setupDuplicateOnDesktop(appInfo)

            fakeFolderCreationSession.classificationResult = emptyList()
            fakeFolderCreationSession.generationResult =
                CreationSession.GenerationResult.Folders(resultFolders)

            viewModel.generateFolders(selectedTopics)
            advanceUntilIdle()

            assertThat(fakeFolderCreationSession.startGenerationCalled).isTrue()
            assertThat(fakeFolderCreationSession.lastSelectedTopics).isEqualTo(selectedTopics)
            verify(statsLogger).withFolderCreatorRemoveDuplicates(false)
            verify(statsLogger).withCardinality(1)
            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_COMPLETED)

            verify(statsLogger).withTopicId("topic_1")
            verify(statsLogger).withTopicAppsCount(0)
            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_TOPIC_SELECTED)

            // Verify folder and its items are added to database
            val addActions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
            assertThat(addActions).hasSize(2) // folder + 1 folder item
            assertThat(addActions[0].item).isEqualTo(folder1)
            assertThat(addActions[1].item).isEqualTo(folderItem)

            // Because removeDuplicates is false, the duplicate item on desktop
            // should NOT be deleted
            val deleteActions = fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>()
            assertThat(deleteActions).isEmpty()
        }

    @Test
    fun generateFolders_withRemoveDuplicates_persistsWithRemoveDuplicatesTrue() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            viewModel.toggleRemoveDuplicates()

            val selectedTopics = listOf(Topic("topic_1", 101))
            val appInfo = createAppInfoWithIcon(1)
            val folderItem = appInfo.makeWorkspaceItem(context)
            val folder1 = FolderInfo().apply { add(folderItem) }
            val resultFolders = listOf(folder1)

            // Setup duplicate on desktop
            val desktopItem = setupDuplicateOnDesktop(appInfo)

            fakeFolderCreationSession.classificationResult = emptyList()
            fakeFolderCreationSession.generationResult =
                CreationSession.GenerationResult.Folders(resultFolders)

            viewModel.generateFolders(selectedTopics)
            advanceUntilIdle()

            // Verify folder and its items are added to database
            val addActions = fakeModelWriter.actions.filterIsInstance<WriterAction.AddItem>()
            assertThat(addActions).hasSize(2)
            assertThat(addActions[0].item).isEqualTo(folder1)
            assertThat(addActions[1].item).isEqualTo(folderItem)

            // Verify duplicate item on desktop is deleted
            val deleteActions = fakeModelWriter.actions.filterIsInstance<WriterAction.DeleteItem>()
            assertThat(deleteActions).hasSize(1)
            assertThat(deleteActions[0].item).isEqualTo(desktopItem)
        }

    @Test
    fun generateFolders_persistenceFails_logsPersistFailed() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = emptyList()

            val viewModel = createViewModel()
            advanceUntilIdle()

            val selectedTopics = listOf(Topic("topic_1", 101))
            val folder1 = FolderInfo()
            val resultFolders = listOf(folder1)

            fakeFolderCreationSession.classificationResult = emptyList()
            fakeFolderCreationSession.generationResult =
                CreationSession.GenerationResult.Folders(resultFolders)

            // Stub the delegate to throw on database operation
            transactionContextDelegateMock = mock {
                on { addItemToDatabase(any()) } doThrow RuntimeException("DB error")
            }

            viewModel.generateFolders(selectedTopics)
            advanceUntilIdle()

            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_PERSIST_FAILED)
        }

    @Test
    fun init_classificationThrowsException_logsClassificationFailed() =
        runTest(testDispatcher) {
            fakeTopicProvider.availableTopics = listOf(Topic("topic_1", 101))
            fakeFolderCreationSession.shouldThrowError = true

            val viewModel = createViewModel()
            advanceUntilIdle()

            val state = viewModel.state.value
            assertThat(state.topics).isEmpty()
            assertThat(state.isLoading).isFalse()

            verify(statsLogger).log(LAUNCHER_FOLDER_CREATOR_CLASSIFICATION_FAILED)
        }
}
