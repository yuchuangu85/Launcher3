/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.homescreenfiles

import android.content.Context
import android.net.Uri
import android.os.CancellationSignal
import android.os.UserHandle
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.widget.Toast
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherModel
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.R
import com.android.launcher3.Workspace
import com.android.launcher3.WorkspaceLayoutManager.FIRST_SCREEN_ID
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.IconCache
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.model.AllAppsList
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.ModelTaskController
import com.android.launcher3.model.ModelWriter
import com.android.launcher3.model.WorkspaceItemSpaceFinder
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.StaticMockRule
import com.android.launcher3.util.StaticMockRule.Companion.staticMockHelper
import com.google.common.truth.Truth.assertThat
import com.google.common.util.concurrent.MoreExecutors
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.supplyAsync
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Predicate
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers.RETURNS_SELF
import org.mockito.Mock
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

@RunWith(LauncherMultivalentJUnit::class)
class HomeScreenFilesUpdateTaskTest {

    private val toast = staticMockHelper<Toast>()

    @get:Rule(order = 1) val flags = SetFlagsRule()
    @get:Rule(order = 2) val mockito = StaticMockRule(toast)

    @Mock private lateinit var context: Context
    @Mock private lateinit var apps: AllAppsList
    @Mock private lateinit var dataModel: BgDataModel
    @Mock private lateinit var dataModelCallback: BgDataModel.Callbacks
    @Mock private lateinit var iconCache: IconCache
    @Mock private lateinit var idp: InvariantDeviceProfile
    @Mock private lateinit var modelWriter: ModelWriter
    @Mock private lateinit var taskController: ModelTaskController
    @Mock private lateinit var user: UserHandle
    @Mock private lateinit var workspaceItemSpaceFinder: WorkspaceItemSpaceFinder
    @Mock private lateinit var statsLogManagerFactory: StatsLogManager.StatsLogManagerFactory
    @Mock private lateinit var statsLogManager: StatsLogManager
    @Mock(answer = RETURNS_SELF) private lateinit var statsLogger: StatsLogManager.StatsLogger

    private val iconsByUri = mutableMapOf<Uri, BitmapInfo>()
    private val items = mutableListOf<ItemInfo>()
    private val nextCellX = AtomicInteger(1)
    private val nextCellY = AtomicInteger(1)
    private val nextId = AtomicInteger(1)

    @Before
    fun setUp() {
        HomeScreenFilesUpdateTask.MAX_ITEM_COUNT = 5
        MaxItemCountExceededToast.lastShownUptimeMillis = Long.MIN_VALUE

        // Mock data model updates.
        whenever(dataModel.updateAndCollectWorkspaceItemInfos(eq(user), any(), anyOrNull()))
            .thenAnswer {
                val predicate = it.getArgument<(WorkspaceItemInfo) -> Boolean>(1)
                items.filterIsInstance<WorkspaceItemInfo>().filter(predicate)
            }

        // Mock data model additions.
        whenever(dataModelCallback.bindItemsAdded(any())).thenAnswer {
            items.addAll(it.getArgument<List<ItemInfo>>(0))
        }

        // Mock icon caching.
        val userSerial = System.currentTimeMillis()
        whenever(iconCache.getSerialNumberForUser(eq(user))).thenReturn(userSerial)
        whenever(
                iconCache.addIconToDBAndMemCache(
                    any(),
                    eq(HomeScreenFilesCachingLogic),
                    eq(userSerial),
                )
            )
            .thenAnswer { iconsByUri.put(it.getArgument<HomeScreenFile>(0).uri, mock()) }

        // Mock icon lookup.
        whenever(iconCache.getTitleAndIcon(any(), any())).thenAnswer {
            with(it.getArgument<ItemInfoWithIcon>(0)) {
                bitmap = iconsByUri[intent?.data] ?: BitmapInfo.LOW_RES_INFO
            }
        }

        // Mock data model deletions.
        whenever(
                taskController.deleteAndBindComponentsRemoved(
                    any(),
                    eq("The file system item no longer exists"),
                )
            )
            .thenAnswer { items.removeIf(it.getArgument<Predicate<ItemInfo?>>(0)) }

        // Mock data model writer.
        whenever(taskController.getModelWriter()).thenReturn(modelWriter)

        // Mock task scheduling.
        whenever(taskController.scheduleCallbackTask(any())).thenAnswer {
            it.getArgument<LauncherModel.CallbackTask>(0).execute(dataModelCallback)
        }

        // Mock user event logging.
        whenever(statsLogManagerFactory.create(context)).thenReturn(statsLogManager)
        whenever(statsLogManager.logger()).thenReturn(statsLogger)
    }

    @After
    fun tearDown() {
        HomeScreenFilesUpdateTask.MAX_ITEM_COUNT = HomeScreenFilesProvider.MAX_ITEM_COUNT
        MaxItemCountExceededToast.lastShownUptimeMillis = Long.MIN_VALUE
    }

    @Test
    fun testExecuteDelayedInit() {
        // Create file system backed items.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)
        val fileToDelete = HomeScreenFile(mock(), "delete.txt", "text/plain", false, user)
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        var fileToUpdate = HomeScreenFile(mock(), "update.txt", "text/plain", false, user)
        val itemToAdd = createItem(fileToAdd, isInitialized = false)
        val itemToDelete = createItem(fileToDelete, isInitialized = false)
        val itemToIgnore = createItem(fileToIgnore, isInitialized = true)
        val itemToUpdate = createItem(fileToUpdate, isInitialized = false)

        // Mock space finding for [itemToAdd].
        whenever(
                workspaceItemSpaceFinder.findSpaceForItem(
                    argThat { knownItems -> knownItems.isEmpty() },
                    eq(itemToAdd.spanX),
                    eq(itemToAdd.spanY),
                    eq(IntSet()),
                    eq(
                        WorkspaceItemCoordinates(
                            Workspace.FIRST_SCREEN_ID,
                            /* cellX=*/ 0,
                            /* cellY=*/ 0,
                        )
                    ),
                )
            )
            .thenReturn(
                WorkspaceItemCoordinates(itemToAdd.screenId, itemToAdd.cellX, itemToAdd.cellY)
            )

        // Mock data model.
        items.addAll(listOf(itemToDelete, itemToIgnore, itemToUpdate))

        // Execute delayed initialization.
        fileToUpdate = fileToUpdate.copy(displayName = "updated.txt")
        val filesByUri = listOf(fileToAdd, fileToIgnore, fileToUpdate).associateByUri()
        val delayedInit = createDelayedInit(filesByUri)
        createTask(delayedInit).execute()

        // Verify expected data model modifications.
        with(items) {
            assertThat(size).isEqualTo(3)
            with(get(0) as WorkspaceItemInfo) {
                assertThat(this).isEqualTo(itemToIgnore)
                assertThat(bitmap).isEqualTo(BitmapInfo.LOW_RES_INFO)
                assertThat(isFileSystemItemReady()).isTrue()
                assertThat(isFileSystemItemPlaceholder()).isFalse()
                assertThat(title).isEqualTo(fileToIgnore.displayName)
                verify(modelWriter, never()).updateItemInDatabase(this)
            }
            with(get(1) as WorkspaceItemInfo) {
                assertThat(this).isEqualTo(itemToUpdate)
                assertThat(bitmap).isEqualTo(iconsByUri[itemToUpdate.intent?.data])
                assertThat(isFileSystemItemReady()).isTrue()
                assertThat(isFileSystemItemPlaceholder()).isFalse()
                assertThat(title).isEqualTo(fileToUpdate.displayName)
                verify(modelWriter).updateItemInDatabase(this)
            }
            with(get(2) as WorkspaceItemInfo) {
                assertThat(bitmap).isEqualTo(BitmapInfo.LOW_RES_INFO)
                assertThat(cellX).isEqualTo(itemToAdd.cellX)
                assertThat(cellY).isEqualTo(itemToAdd.cellY)
                assertThat(container).isEqualTo(itemToAdd.container)
                assertThat(isFileSystemItemReady()).isTrue()
                assertThat(isFileSystemItemPlaceholder()).isFalse()
                assertThat(intent?.data).isEqualTo(itemToAdd.intent?.data)
                assertThat(intent?.flags).isEqualTo(itemToAdd.intent?.flags)
                assertThat(intent?.scheme).isEqualTo(itemToAdd.intent?.scheme)
                assertThat(itemType).isEqualTo(itemToAdd.itemType)
                assertThat(screenId).isEqualTo(itemToAdd.screenId)
                assertThat(spanX).isEqualTo(itemToAdd.spanX)
                assertThat(spanY).isEqualTo(itemToAdd.spanY)
                assertThat(title).isEqualTo(itemToAdd.title)
                assertThat(user).isEqualTo(itemToAdd.user)
                verify(modelWriter).addItemsToDatabase(listOf(this))
            }
            verifyNoMoreInteractions(modelWriter)
            verify(statsLogger).withCardinality(3)
            verify(statsLogger).log(StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_COUNT)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)
    fun testExecuteDelayedInitWhenMaxItemCountRestrictionsAreImposed() {
        // Create files.
        val fileList = buildList {
            repeat(HomeScreenFilesUpdateTask.MAX_ITEM_COUNT + 1) {
                add(HomeScreenFile(mock(), "$it.txt", "text/plain", false, user))
            }
        }

        // Create file system backed items.
        val itemList =
            fileList.mapIndexed { index, file ->
                createItem(file, isInitialized = false).apply { id = index }
            }

        // Tag one item as being the newest.
        // NOTE: The `id` field is a proxy for age.
        val newestItem = itemList[itemList.size / 2]
        newestItem.id = Int.MAX_VALUE

        // Mock data model.
        items.addAll(itemList)

        // Mock toast creation.
        val maxItemCountExceededToast = mock<Toast>()
        toast
            .whenever {
                Toast.makeText(
                    eq(context),
                    eq(R.string.home_screen_files_max_item_count_exceeded),
                    eq(Toast.LENGTH_SHORT),
                )
            }
            .thenReturn(maxItemCountExceededToast)

        // Execute delayed initialization.
        val filesByUri = fileList.associateByUri()
        val delayedInit = createDelayedInit(filesByUri)
        createTask(delayedInit).execute()

        // Verify expected data model modifications.
        assertThat(items).isEqualTo(itemList - newestItem)

        // Verify expected toast.
        verify(maxItemCountExceededToast).show()
    }

    @Test
    fun testExecuteIncrementalUpdateWhenCancelled() {
        testExecuteIncrementalUpdateWhenCancelled(
            testAddItem = true,
            testCancelAfterRetrievingFile = true,
        )
        testExecuteIncrementalUpdateWhenCancelled(
            testAddItem = true,
            testCancelBeforeRetrievingFile = true,
        )
        testExecuteIncrementalUpdateWhenCancelled(
            testDeleteItem = true,
            testCancelAfterRetrievingFile = true,
        )
        testExecuteIncrementalUpdateWhenCancelled(
            testDeleteItem = true,
            testCancelBeforeRetrievingFile = true,
        )
        testExecuteIncrementalUpdateWhenCancelled(
            testIgnoreItem = true,
            testCancelAfterRetrievingFile = true,
        )
        testExecuteIncrementalUpdateWhenCancelled(
            testIgnoreItem = true,
            testCancelBeforeRetrievingFile = true,
        )
    }

    private fun testExecuteIncrementalUpdateWhenCancelled(
        testCancelAfterRetrievingFile: Boolean = false,
        testCancelBeforeRetrievingFile: Boolean = false,
        testAddItem: Boolean = false,
        testDeleteItem: Boolean = false,
        testIgnoreItem: Boolean = false,
    ) {
        // Validate parameters.
        assertThat(testCancelAfterRetrievingFile.xor(testCancelBeforeRetrievingFile)).isTrue()
        assertThat(testAddItem.xor(testDeleteItem.xor(testIgnoreItem))).isTrue()

        // Create file system backed items.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)
        val fileToDelete = HomeScreenFile(mock(), "delete.txt", "text/plain", false, user)
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToAdd = createItem(fileToAdd)
        val itemToDelete = createItem(fileToDelete)
        val itemToIgnore = createItem(fileToIgnore)

        // Mock data model.
        items.clear()
        items.addAll(listOf(itemToDelete, itemToIgnore))

        // Initialize URI/file.
        val (uri, file) =
            when {
                testAddItem -> fileToAdd.uri to fileToAdd
                testDeleteItem -> fileToDelete.uri to null
                testIgnoreItem -> fileToIgnore.uri to fileToIgnore
                else -> throw IllegalStateException()
            }

        // Initialize cancellation signal.
        val cancellationSignal = CancellationSignal()
        if (testCancelBeforeRetrievingFile) {
            cancellationSignal.cancel()
        }

        // Execute update.
        val update =
            createIncrementalUpdate(
                uri,
                supplyAsync {
                    file.also {
                        if (testCancelAfterRetrievingFile) {
                            cancellationSignal.cancel()
                        }
                    }
                },
                HomeScreenFilesUpdate.Extras.Default,
                cancellationSignal,
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToDelete, itemToIgnore)
    }

    @Test
    fun testExecuteIncrementalUpdateWhichAddsAnItem() {
        // Create file system backed items.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToAdd = createItem(fileToAdd)
        val itemToIgnore = createItem(fileToIgnore)

        // Mock space finding for [itemToAdd].
        whenever(
                workspaceItemSpaceFinder.findSpaceForItem(
                    argThat { knownItems -> knownItems.isEmpty() },
                    eq(itemToAdd.spanX),
                    eq(itemToAdd.spanY),
                    eq(IntSet()),
                    eq(
                        WorkspaceItemCoordinates(
                            itemToAdd.screenId,
                            itemToAdd.cellX,
                            itemToAdd.cellY,
                        )
                    ),
                )
            )
            .thenAnswer { it.getArgument(4) }

        // Mock data model.
        items.add(itemToIgnore)

        // Execute update.
        val update =
            createIncrementalUpdate(
                fileToAdd.uri,
                fileToAdd,
                HomeScreenFilesUpdate.Extras.builder().findSpaceStartingFrom(itemToAdd).build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        with(items) {
            assertThat(size).isEqualTo(2)
            assertThat(get(0)).isEqualTo(itemToIgnore)
            with(get(1) as WorkspaceItemInfo) {
                assertThat(bitmap).isEqualTo(BitmapInfo.LOW_RES_INFO)
                assertThat(cellX).isEqualTo(itemToAdd.cellX)
                assertThat(cellY).isEqualTo(itemToAdd.cellY)
                assertThat(container).isEqualTo(itemToAdd.container)
                assertThat(isFileSystemItemReady()).isTrue()
                assertThat(isFileSystemItemPlaceholder()).isFalse()
                assertThat(intent?.data).isEqualTo(itemToAdd.intent?.data)
                assertThat(intent?.flags).isEqualTo(itemToAdd.intent?.flags)
                assertThat(intent?.scheme).isEqualTo(itemToAdd.intent?.scheme)
                assertThat(itemType).isEqualTo(itemToAdd.itemType)
                assertThat(screenId).isEqualTo(itemToAdd.screenId)
                assertThat(spanX).isEqualTo(itemToAdd.spanX)
                assertThat(spanY).isEqualTo(itemToAdd.spanY)
                assertThat(title).isEqualTo(itemToAdd.title)
                assertThat(user).isEqualTo(itemToAdd.user)
                verify(modelWriter).addItemsToDatabase(listOf(this))
            }
            verifyNoMoreInteractions(modelWriter)
            verifyNoInteractions(statsLogger)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)
    fun testExecuteIncrementalUpdateWhichAddsItemWhenMaxItemCountRestrictionsAreImposed() {
        // Create files.
        val fileList = buildList {
            repeat(HomeScreenFilesUpdateTask.MAX_ITEM_COUNT) {
                add(HomeScreenFile(mock(), "$it.txt", "text/plain", false, user))
            }
        }

        // Create file system backed items.
        val itemList = fileList.map { createItem(it, isInitialized = true) }

        // Mock data model.
        items.addAll(itemList)

        // Mock space finding.
        whenever(workspaceItemSpaceFinder.findSpaceForItem(any(), any(), any(), any(), anyOrNull()))
            .thenAnswer { mock<WorkspaceItemCoordinates>() }

        // Mock toast creation.
        val maxItemCountExceededToast = mock<Toast>()
        toast
            .whenever {
                Toast.makeText(
                    eq(context),
                    eq(R.string.home_screen_files_max_item_count_exceeded),
                    eq(Toast.LENGTH_SHORT),
                )
            }
            .thenReturn(maxItemCountExceededToast)

        // Create file to add.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)

        // Execute update.
        val update = createIncrementalUpdate(fileToAdd.uri, fileToAdd, mock())
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).isEqualTo(itemList)

        // Verify expected toast.
        verify(maxItemCountExceededToast).show()
    }

    @Test
    fun testExecuteIncrementalUpdateWhichFailedToAddAndFindSpaceForNewItem() {
        // Create file system backed items.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)
        val itemToAdd = createItem(fileToAdd)

        // Mock space finding for [itemToAdd].
        whenever(workspaceItemSpaceFinder.findSpaceForItem(any(), any(), any(), any(), any()))
            .doThrow(RuntimeException())

        // Execute update.
        val update =
            createIncrementalUpdate(
                fileToAdd.uri,
                fileToAdd,
                HomeScreenFilesUpdate.Extras.builder().findSpaceStartingFrom(itemToAdd).build(),
            )
        createTask(update).execute()

        verify(workspaceItemSpaceFinder)
            .findSpaceForItem(
                any(),
                eq(itemToAdd.cellX),
                eq(itemToAdd.cellY),
                eq(IntSet()),
                eq(update.extras.findSpaceStartingFrom),
            )

        // Should not have any items added due to the failure.
        assertTrue(items.isEmpty())
    }

    @Test
    fun testExecuteIncrementalUpdateWhichDeletesAnItem() {
        // Create file system backed items.
        val fileToDelete = HomeScreenFile(mock(), "delete.txt", "text/plain", false, user)
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToDelete = createItem(fileToDelete)
        val itemToIgnore = createItem(fileToIgnore)

        // Mock data model.
        items.addAll(listOf(itemToDelete, itemToIgnore))

        // Execute update.
        val update = createIncrementalUpdate(fileToDelete.uri, null)
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToIgnore)
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    fun testExecuteIncrementalUpdateWhichUpdatesAnItem() {
        // Create file system backed items.
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        var fileToUpdate = HomeScreenFile(mock(), "update.txt", "text/plain", false, user)
        val itemToIgnore = createItem(fileToIgnore)
        val itemToUpdate = createItem(fileToUpdate)

        // Mock data model.
        items.addAll(listOf(itemToIgnore, itemToUpdate))

        // Execute update.
        fileToUpdate = fileToUpdate.copy(displayName = "updated.txt")
        val update = createIncrementalUpdate(fileToUpdate.uri, fileToUpdate)
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToIgnore, itemToUpdate)
        with(itemToUpdate) {
            assertThat(bitmap).isEqualTo(iconsByUri[intent?.data])
            assertThat(isFileSystemItemReady()).isTrue()
            assertThat(isFileSystemItemPlaceholder()).isFalse()
            assertThat(title).isEqualTo(fileToUpdate.displayName)
            verify(modelWriter).updateItemInDatabase(this)
        }
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    fun testExecuteIncrementalUpdateWhichUpdatesAnItemByPlaceholderId() {
        // Create file system backed items.
        var fileToUpdate = HomeScreenFile(mock(), "update.txt", "text/plain", false, user)
        val itemToUpdate = createItem(fileToUpdate, isPlaceholder = true)

        // Mock data model.
        items.add(itemToUpdate)

        // Execute update.
        fileToUpdate = fileToUpdate.copy(displayName = "updated.txt")
        val update =
            createIncrementalUpdate(
                mock(),
                fileToUpdate,
                HomeScreenFilesUpdate.Extras.builder().placeholderItemId(itemToUpdate.id).build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToUpdate)
        with(itemToUpdate) {
            assertThat(isFileSystemItemPlaceholder()).isFalse()
            assertThat(title).isEqualTo(fileToUpdate.displayName)
            verify(modelWriter).updateItemInDatabase(this)
        }
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    fun testExecutePlaceholderUpdateWhichAddsAnItem() {
        // Create file system backed items.
        var fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)
        val itemToAdd = createItem(fileToAdd, id = ItemInfo.NO_ID)
        var fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToIgnore = createItem(fileToIgnore)

        // Mock space finding for [itemToAdd].
        whenever(
                workspaceItemSpaceFinder.findSpaceForItem(
                    argThat { knownItems -> knownItems.isEmpty() },
                    eq(itemToAdd.spanX),
                    eq(itemToAdd.spanY),
                    eq(IntSet()),
                    eq(
                        WorkspaceItemCoordinates(
                            itemToAdd.screenId,
                            itemToAdd.cellX,
                            itemToAdd.cellY,
                        )
                    ),
                )
            )
            .thenAnswer { it.getArgument(4) }

        // Mock data model.
        items.add(itemToIgnore)

        // Execute update.
        val itemToAddId = nextId.getAndIncrement()
        val update =
            createPlaceholderUpdate(
                fileToAdd.uri,
                file = fileToAdd,
                HomeScreenFilesUpdate.Extras.builder()
                    .findSpaceStartingFrom(itemToAdd)
                    .placeholderItemId(itemToAddId)
                    .build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        with(items) {
            assertThat(size).isEqualTo(2)
            assertThat(get(0)).isEqualTo(itemToIgnore)
            with(get(1) as WorkspaceItemInfo) {
                assertThat(bitmap).isEqualTo(BitmapInfo.LOW_RES_INFO)
                assertThat(cellX).isEqualTo(itemToAdd.cellX)
                assertThat(cellY).isEqualTo(itemToAdd.cellY)
                assertThat(container).isEqualTo(itemToAdd.container)
                assertThat(id).isEqualTo(itemToAddId)
                assertThat(isFileSystemItemReady()).isTrue()
                assertThat(isFileSystemItemPlaceholder()).isTrue()
                assertThat(intent?.data).isEqualTo(itemToAdd.intent?.data)
                assertThat(intent?.flags).isEqualTo(itemToAdd.intent?.flags)
                assertThat(intent?.scheme).isEqualTo(itemToAdd.intent?.scheme)
                assertThat(itemType).isEqualTo(itemToAdd.itemType)
                assertThat(screenId).isEqualTo(itemToAdd.screenId)
                assertThat(spanX).isEqualTo(itemToAdd.spanX)
                assertThat(spanY).isEqualTo(itemToAdd.spanY)
                assertThat(title).isEqualTo(itemToAdd.title)
                assertThat(user).isEqualTo(itemToAdd.user)
                verify(modelWriter).addItemsToDatabase(listOf(this))
            }
            verifyNoMoreInteractions(modelWriter)
            verifyNoInteractions(statsLogger)
        }
    }

    @Test
    fun testExecutePlaceholderUpdateWhichDeletesAnItem() {
        // Create file system backed items.
        val fileToDelete = HomeScreenFile(mock(), "delete.txt", "text/plain", false, user)
        val itemToDelete = createItem(fileToDelete, isPlaceholder = true)
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToIgnore = createItem(fileToIgnore)

        // Mock data model.
        items.addAll(listOf(itemToDelete, itemToIgnore))

        // Execute update.
        val update =
            createPlaceholderUpdate(
                fileToDelete.uri,
                file = null,
                HomeScreenFilesUpdate.Extras.builder().placeholderItemId(itemToDelete.id).build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToIgnore)
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    fun testExecutePlaceholderUpdateWhichIgnoresAnItem() {
        // Create file system backed item.
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToIgnore = createItem(fileToIgnore, isPlaceholder = false)

        // Mock data model.
        items.add(itemToIgnore)

        // Execute update.
        // NOTE: Even though the [itemToIgnore] is being targeted via the supplied extras it should
        // be ignored during the placeholder update since it has already been finalized.
        val update =
            createPlaceholderUpdate(
                fileToIgnore.uri,
                file = null,
                HomeScreenFilesUpdate.Extras.builder().placeholderItemId(itemToIgnore.id).build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToIgnore)
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    fun testExecutePlaceholderUpdateWhichUpdatesAnItem() {
        // Create file system backed items.
        val fileToIgnore = HomeScreenFile(mock(), "ignore.txt", "text/plain", false, user)
        val itemToIgnore = createItem(fileToIgnore)
        var fileToUpdate = HomeScreenFile(mock(), "update.txt", "text/plain", false, user)
        val itemToUpdate = createItem(fileToUpdate, isPlaceholder = true)

        // Mock data model.
        items.addAll(listOf(itemToIgnore, itemToUpdate))

        // Execute update.
        fileToUpdate = fileToUpdate.copy(displayName = "updated.txt")
        val update =
            createPlaceholderUpdate(
                fileToUpdate.uri,
                fileToUpdate,
                HomeScreenFilesUpdate.Extras.builder().placeholderItemId(itemToUpdate.id).build(),
            )
        createTask(update).execute()

        // Verify expected data model modifications.
        assertThat(items).containsExactly(itemToIgnore, itemToUpdate)
        with(itemToUpdate) {
            assertThat(isFileSystemItemPlaceholder()).isTrue()
            assertThat(title).isEqualTo(fileToUpdate.displayName)
            verify(modelWriter).updateItemInDatabase(this)
        }
        verifyNoMoreInteractions(modelWriter)
        verifyNoInteractions(statsLogger)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)
    fun testMaxItemCountExceededToastShowRateLimited() {
        // Mock data model.
        items.addAll(
            buildList {
                repeat(HomeScreenFilesUpdateTask.MAX_ITEM_COUNT) {
                    add(
                        createItem(
                            HomeScreenFile(mock(), "$it.txt", "text/plain", false, user),
                            isInitialized = true,
                        )
                    )
                }
            }
        )

        // Mock toast creation.
        val maxItemCountExceededToast = mock<Toast>()
        toast
            .whenever {
                Toast.makeText(
                    eq(context),
                    eq(R.string.home_screen_files_max_item_count_exceeded),
                    eq(Toast.LENGTH_SHORT),
                )
            }
            .thenReturn(maxItemCountExceededToast)

        // Create file to add.
        val fileToAdd = HomeScreenFile(mock(), "add.txt", "text/plain", false, user)

        // Execute update and verify expected toast.
        createTask(createIncrementalUpdate(fileToAdd.uri, fileToAdd, mock())).execute()
        verify(maxItemCountExceededToast).show()

        // Execute another update and verify toast is rate-limited.
        createTask(createIncrementalUpdate(fileToAdd.uri, fileToAdd, mock())).execute()
        verifyNoMoreInteractions(maxItemCountExceededToast)

        // "Advance clock".
        MaxItemCountExceededToast.lastShownUptimeMillis -=
            MaxItemCountExceededToast.SHOW_TIMEOUT_MILLIS

        // Execute another update and verify expected toast.
        createTask(createIncrementalUpdate(fileToAdd.uri, fileToAdd, mock())).execute()
        verify(maxItemCountExceededToast, times(2)).show()
    }

    private fun createDelayedInit(filesByUri: Map<Uri, HomeScreenFile>) =
        HomeScreenFilesUpdate.createDelayedInit(supplyAsync { filesByUri }, user)

    private fun createIncrementalUpdate(
        uri: Uri,
        file: HomeScreenFile?,
        extras: HomeScreenFilesUpdate.Extras = HomeScreenFilesUpdate.Extras.Default,
    ) = createIncrementalUpdate(uri, supplyAsync { file }, extras)

    private fun createIncrementalUpdate(
        uri: Uri,
        file: CompletableFuture<HomeScreenFile?>,
        extras: HomeScreenFilesUpdate.Extras = HomeScreenFilesUpdate.Extras.Default,
        cancellationSignal: CancellationSignal? = null,
    ) = HomeScreenFilesUpdate.createIncrementalUpdate(uri, file, user, extras, cancellationSignal)

    private fun createPlaceholderUpdate(
        uri: Uri,
        file: HomeScreenFile?,
        extras: HomeScreenFilesUpdate.Extras = HomeScreenFilesUpdate.Extras.Default,
    ) = HomeScreenFilesUpdate.createPlaceholderUpdate(uri, file, user, extras)

    private fun createItem(
        file: HomeScreenFile,
        id: Int = nextId.getAndIncrement(),
        isInitialized: Boolean = true,
        isPlaceholder: Boolean = false,
    ) =
        WorkspaceItemInfo().apply {
            this.bitmap = BitmapInfo.LOW_RES_INFO
            this.cellX = nextCellX.getAndIncrement()
            this.cellY = nextCellY.getAndIncrement()
            this.container = CONTAINER_DESKTOP
            this.id = id
            this.intent = HomeScreenFilesUtils.buildLaunchIntent(file.uri, file)
            this.itemType = HomeScreenFilesUtils.buildItemType(file)
            this.screenId = FIRST_SCREEN_ID
            this.spanX = 1
            this.spanY = 1
            this.title = file.displayName
            user = file.user
            setFileSystemItemReady(isInitialized)
            setFileSystemItemPlaceholder(isPlaceholder)
        }

    private fun createTask(update: HomeScreenFilesUpdate) =
        HomeScreenFilesUpdateTask(
            context,
            iconCache,
            idp,
            MoreExecutors.newDirectExecutorService(),
            update,
            workspaceItemSpaceFinder,
            statsLogManagerFactory,
        )

    private fun HomeScreenFilesUpdateTask.execute() = execute(taskController, dataModel, apps)

    private fun List<HomeScreenFile>.associateByUri() = associateBy(HomeScreenFile::uri)
}
