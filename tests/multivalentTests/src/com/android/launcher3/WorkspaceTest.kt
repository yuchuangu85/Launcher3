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

package com.android.launcher3

import android.content.ClipDescription
import android.content.ContentResolver.SCHEME_CONTENT
import android.content.Context
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.net.Uri
import android.os.Process
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.util.Log
import android.util.Size
import android.view.KeyEvent
import android.view.View
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.android.launcher3.DropTarget.DragObject
import com.android.launcher3.Flags.FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS
import com.android.launcher3.Flags.FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH
import com.android.launcher3.Flags.FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS
import com.android.launcher3.Flags.enableDragStartEndMultiDispatch
import com.android.launcher3.Flags.enableFileSystemFoldersAsDropTargets
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_SYSTEM_DRAG
import com.android.launcher3.LauncherState.DESKTOP_DRAG_MODE
import com.android.launcher3.LauncherState.NORMAL
import com.android.launcher3.LauncherState.SPRING_LOADED
import com.android.launcher3.celllayout.CellInfo
import com.android.launcher3.celllayout.CellLayoutLayoutParams
import com.android.launcher3.celllayout.ItemConfiguration
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dragndrop.DragOptions
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.dragndrop.SystemDragItemInfo
import com.android.launcher3.dragndrop.SystemDragItemInfo.EmptyPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.ItemInfoPayload
import com.android.launcher3.dragndrop.SystemDragItemInfo.Payload
import com.android.launcher3.dragndrop.SystemDragItemInfo.UriListPayload
import com.android.launcher3.folder.Folder
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.homescreenfiles.HomeScreenFile
import com.android.launcher3.homescreenfiles.HomeScreenFilesNoOpIconProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils
import com.android.launcher3.homescreenfiles.setFileSystemItemPlaceholder
import com.android.launcher3.homescreenfiles.setFileSystemItemReady
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.testutil.rule.TestRules.overrideApplicationInActivity
import com.android.launcher3.util.ReflectionHelpers
import com.android.launcher3.util.SandboxApplication
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@LargeTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class WorkspaceTest {

    companion object {
        private const val TAG = "WorkspaceTest"
    }

    @get:Rule(order = 1) val flags = SetFlagsRule()
    @get:Rule(order = 2) val app = SandboxApplication().withModelDependency()
    @get:Rule(order = 3) val mockito = MockitoJUnit.rule()
    @get:Rule(order = 4) val appOverride = overrideApplicationInActivity(app, mockito)
    @get:Rule(order = 5) val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @BindValue @Mock lateinit var homeScreenFilesProvider: HomeScreenFilesProvider

    private val nextUniqueId = AtomicInteger(1)

    @Before
    fun setUp() {
        whenever(homeScreenFilesProvider.onReady()).thenReturn(CompletableFuture())
        whenever(homeScreenFilesProvider.iconProvider).thenReturn(HomeScreenFilesNoOpIconProvider())
        app.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    @DisableFlags(FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH)
    fun testLauncherStateChangesDuringDragOperationWithMultiDispatchDisabled() {
        testLauncherStateChangesDuringDragOperation()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DRAG_START_END_MULTI_DISPATCH)
    fun testLauncherStateChangesDuringDragOperationWithMultiDispatchEnabled() {
        testLauncherStateChangesDuringDragOperation()
    }

    private fun testLauncherStateChangesDuringDragOperation() {
        launcherActivity.executeOnLauncher { launcher ->
            // Verify initial state.
            assertThat(launcher.getTargetOrElseStableState()).isEqualTo(NORMAL)

            // Set up drag object.
            val dragObject = createDragObject(launcher, ITEM_TYPE_APPLICATION)
            dragObject.dragSource = mock<DragSource>()

            // Set up drag options.
            val options = DragOptions()
            launcher.dragController.mOptions = options

            // Start drag session.
            launcher.workspace.onDragSessionStart(dragObject, options)
            assertThat(launcher.getTargetOrElseStableState())
                .isEqualTo(if (!enableDragStartEndMultiDispatch()) SPRING_LOADED else NORMAL)

            // Move the drag into the Launcher.
            launcher.workspace.onDragStart(dragObject, options)
            assertThat(launcher.getTargetOrElseStableState()).isEqualTo(SPRING_LOADED)

            // Move the drag out of the Launcher.
            launcher.workspace.onDragEnd()
            assertThat(launcher.getTargetOrElseStableState())
                .isEqualTo(if (enableDragStartEndMultiDispatch()) NORMAL else SPRING_LOADED)

            // Begin winding down the drag session.
            // NOTE: [LauncherDragController] updates state in [exitDrag()].
            launcher.dragController.exitDrag()
            assertThat(launcher.getTargetOrElseStableState()).isEqualTo(NORMAL)

            // End drag session.
            launcher.workspace.onDragSessionEnd()
            assertThat(launcher.getTargetOrElseStableState()).isEqualTo(NORMAL)
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS)
    fun testTouchDrag_RemainsInSpringLoaded() {
        val dragObject =
            launcherActivity.getFromLauncher { launcher ->
                createDragObject(launcher, ITEM_TYPE_APPLICATION).also {
                    val options = DragOptions().apply { isMouseDrag = false }
                    launcher.dragController.mOptions = options
                    launcher.workspace.onDragSessionStart(it, options)
                    launcher.workspace.onDragStart(it, options)
                }
            }!!

        // Ensure launcher enters SPRING_LOADED after starting touch drag.
        launcherActivity.waitUntil("Launcher didn't switch to SPRING_LOADED") {
            it.stateManager.state == SPRING_LOADED
        }

        launcherActivity.executeOnLauncher { launcher ->
            dragObject.x = 10 // near left edge
            launcher.workspace.onDragOver(dragObject)
        }
        // Ensure launcher remains in SPRING_LOADED after touch drag over screen edge.
        launcherActivity.waitUntil("Launcher didn't switch to SPRING_LOADED") {
            it.stateManager.state == SPRING_LOADED
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_CURSOR_DRIVEN_WORKFLOWS)
    fun testMouseDrag_TransitionsToDesktopDragMode() {
        val dragObject =
            launcherActivity.getFromLauncher { launcher ->
                createDragObject(launcher, ITEM_TYPE_APPLICATION).also {
                    val options = DragOptions().apply { isMouseDrag = true }
                    launcher.dragController.mOptions = options
                    launcher.workspace.onDragSessionStart(it, options)
                    launcher.workspace.onDragStart(it, options)
                }
            }!!

        // Ensure launcher enters DESKTOP_DRAG_MODE after starting mouse drag.
        launcherActivity.waitUntil("Launcher didn't switch to DESKTOP_DRAG_MODE") {
            it.stateManager.state == DESKTOP_DRAG_MODE
        }

        launcherActivity.executeOnLauncher { launcher ->
            dragObject.x = 10 // near left edge
            launcher.workspace.onDragOver(dragObject)
        }
        // Ensure launcher changes to SPRING_LOADED after dragging to screen edge.
        launcherActivity.waitUntil("Launcher didn't switch to SPRING_LOADED") {
            it.stateManager.state == SPRING_LOADED
        }

        launcherActivity.executeOnLauncher { launcher ->
            dragObject.x = launcher.workspace.width / 2 // center of workspace
            launcher.workspace.onDragOver(dragObject)
        }

        // Ensure launcher changes back to DESKTOP_DRAG_MODE when dragging away from the screen
        // edge.
        launcherActivity.waitUntil("Launcher didn't switch to SPRING_LOADED") {
            it.stateManager.state == DESKTOP_DRAG_MODE
        }
    }

    @Test
    @DisableFlags(FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS)
    fun testAddToExistingFileSystemFolderWithFeatureDisabled() {
        testAddToExistingFileSystemFolder()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS)
    fun testAddToExistingFileSystemFolderWithFeatureEnabled() {
        testAddToExistingFileSystemFolder()
    }

    private fun testAddToExistingFileSystemFolder() {
        launcherActivity.executeOnLauncher { launcher ->
            val displayName = "Folder"
            val dragController = launcher.dragController
            val dropOverView = createDropOverView(createFolder(displayName))
            val dropOverInfo = dropOverView.tag as ItemInfoWithIcon
            val expected = enableFileSystemFoldersAsDropTargets()
            val workspace = launcher.workspace

            data class TestCase(
                val label: String,
                val itemType: Int,
                val isExistingFileSystemFolderPlaceholder: Boolean = false,
                val isExistingFileSystemFolderReady: Boolean = true,
                val isFileSystemItemPlaceholder: Boolean = false,
                val isFileSystemItemReady: Boolean = true,
                val metaState: Int? = null,
                val expectAddToExistingFileSystemFolder: Boolean,
            )

            // Define test cases.
            val testCases =
                listOf(
                    TestCase(
                        label = "Dropping internal file on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
                        expectAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping internal file on folder (placeholder).",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
                        isExistingFileSystemFolderPlaceholder = true,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file on folder (unready).",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
                        isExistingFileSystemFolderReady = false,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file (placeholder) on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
                        isFileSystemItemPlaceholder = true,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file (unready) on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
                        isFileSystemItemReady = false,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
                        expectAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder (placeholder).",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
                        isExistingFileSystemFolderPlaceholder = true,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder (unready).",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
                        isExistingFileSystemFolderReady = false,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder (placeholder) on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
                        isFileSystemItemPlaceholder = true,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder (unready) on folder.",
                        itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
                        isFileSystemItemReady = false,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external file/folder on folder.",
                        itemType = ITEM_TYPE_SYSTEM_DRAG,
                        expectAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping external file/folder on folder with meta state.",
                        itemType = ITEM_TYPE_SYSTEM_DRAG,
                        metaState = KeyEvent.META_CTRL_ON,
                        expectAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping external file/folder on folder (placeholder).",
                        itemType = ITEM_TYPE_SYSTEM_DRAG,
                        isExistingFileSystemFolderPlaceholder = true,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external file/folder on folder (unready).",
                        itemType = ITEM_TYPE_SYSTEM_DRAG,
                        isExistingFileSystemFolderReady = false,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping application on folder.",
                        itemType = ITEM_TYPE_APPLICATION,
                        expectAddToExistingFileSystemFolder = false,
                    ),
                )

            // Execute test cases.
            testCases.forEachIndexed { index, testCase ->
                Log.i(TAG, "[$index]: $testCase")

                // Configure existing folder.
                with(dropOverInfo) {
                    setFileSystemItemPlaceholder(testCase.isExistingFileSystemFolderPlaceholder)
                    setFileSystemItemReady(testCase.isExistingFileSystemFolderReady)
                }

                // Configure drag object.
                val uri = createUniqueMediaStoreUri()
                val dragObject = createDragObject(launcher, testCase.itemType, uri)
                with(dragObject.dragInfo as ItemInfoWithIcon) {
                    setFileSystemItemReady(testCase.isFileSystemItemReady)
                    setFileSystemItemPlaceholder(testCase.isFileSystemItemPlaceholder)
                    (this as? SystemDragItemInfo)?.run {
                        this.clipDescription = mock<ClipDescription>()
                        this.metaState = testCase.metaState
                    }
                }
                dragController.mDragObject = dragObject

                // Attempt to add to existing folder.
                clearInvocations(homeScreenFilesProvider)
                assertEquals(
                    testCase.expectAddToExistingFileSystemFolder,
                    workspace.addToExistingFolder(
                        dropOverView,
                        dragObject.dragView,
                        dragObject,
                        false,
                    ),
                )

                // Verify expected provider interactions.
                if (testCase.expectAddToExistingFileSystemFolder) {
                    verify(homeScreenFilesProvider)
                        .copyOrMoveToHomeScreen(
                            (dragObject.dragInfo as? SystemDragItemInfo)?.clipDescription,
                            listOf(
                                uri to
                                    HomeScreenFilesUpdate.Extras.builder()
                                        .findSpaceStartingFrom(dropOverInfo)
                                        .build()
                            ),
                            displayName,
                            testCase.metaState,
                        )
                } else {
                    verify(homeScreenFilesProvider, never())
                        .copyOrMoveToHomeScreen(anyOrNull(), any(), anyOrNull(), anyOrNull())
                }
            }
        }
    }

    @Test
    @DisableFlags(FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS)
    fun testWillAddToExistingFileSystemFolderWithFeatureDisabled() {
        testWillAddToExistingFileSystemFolder()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS)
    fun testWillAddToExistingFileSystemFolderWithFeatureEnabled() {
        testWillAddToExistingFileSystemFolder()
    }

    private fun testWillAddToExistingFileSystemFolder() {
        launcherActivity.executeOnLauncher { launcher ->
            val dropOverView = createDropOverView(createFolder("Folder"))
            val dropOverInfo = dropOverView.tag as ItemInfoWithIcon
            val expected = enableFileSystemFoldersAsDropTargets()

            data class TestCase(
                val label: String,
                val itemInfo: () -> ItemInfo,
                val isExistingFileSystemFolderPlaceholder: Boolean = false,
                val isExistingFileSystemFolderReady: Boolean = true,
                val expectWillAddToExistingFileSystemFolder: Boolean,
            )

            // Define test cases.
            val testCases =
                listOf(
                    TestCase(
                        label = "Dropping internal file on folder",
                        itemInfo = { createFileSystemFileItem() },
                        expectWillAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping internal file on folder (placeholder)",
                        itemInfo = { createFileSystemFileItem() },
                        isExistingFileSystemFolderPlaceholder = true,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file on folder (unready)",
                        itemInfo = { createFileSystemFileItem() },
                        isExistingFileSystemFolderReady = false,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file (placeholder) on folder.",
                        itemInfo = { createFileSystemFileItem(isPlaceholder = true) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal file (unready) on folder.",
                        itemInfo = { createFileSystemFileItem(isReady = false) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder.",
                        itemInfo = { createFileSystemFolderItem() },
                        expectWillAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder (placeholder).",
                        itemInfo = { createFileSystemFolderItem() },
                        isExistingFileSystemFolderPlaceholder = true,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder on folder (unready).",
                        itemInfo = { createFileSystemFolderItem() },
                        isExistingFileSystemFolderReady = false,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder (placeholder) on folder.",
                        itemInfo = { createFileSystemFolderItem(isPlaceholder = true) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping internal folder (unready) on folder.",
                        itemInfo = { createFileSystemFolderItem(isReady = false) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external file/folder payload on folder.",
                        itemInfo = { createSystemDragFileItemInfo() },
                        expectWillAddToExistingFileSystemFolder = expected,
                    ),
                    TestCase(
                        label = "Dropping external file/folder payload on folder (placeholder).",
                        itemInfo = { createSystemDragFileItemInfo() },
                        isExistingFileSystemFolderPlaceholder = true,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external file/folder payload on folder (unready).",
                        itemInfo = { createSystemDragFileItemInfo() },
                        isExistingFileSystemFolderReady = false,
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external URI list payload on folder.",
                        itemInfo = { createSystemDragItemInfo(mock<UriListPayload>()) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external empty payload on folder.",
                        itemInfo = { createSystemDragItemInfo(mock<EmptyPayload>()) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping external item info payload on folder",
                        itemInfo = { createSystemDragItemInfo(mock<ItemInfoPayload>()) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                    TestCase(
                        label = "Dropping application on folder.",
                        itemInfo = { createWorkspaceItemInfo(ITEM_TYPE_APPLICATION) },
                        expectWillAddToExistingFileSystemFolder = false,
                    ),
                )

            // Execute test cases.
            testCases.forEachIndexed { index, testCase ->
                Log.i(TAG, "[$index]: $testCase")

                // Configure existing folder.
                with(dropOverInfo) {
                    setFileSystemItemPlaceholder(testCase.isExistingFileSystemFolderPlaceholder)
                    setFileSystemItemReady(testCase.isExistingFileSystemFolderReady)
                }

                // Verify will add to existing folder.
                assertEquals(
                    testCase.expectWillAddToExistingFileSystemFolder,
                    launcher.workspace.willAddToExistingUserFolder(
                        testCase.itemInfo.invoke(),
                        dropOverView,
                    ),
                )
            }
        }
    }

    @Test
    fun testWillAddToExistingUserFolder() {
        launcherActivity.executeOnLauncher { launcher ->
            val dropOverView =
                mock<FolderIcon>(defaultAnswer = CALLS_REAL_METHODS).apply {
                    folder = mock<Folder>()
                    layoutParams = mock<CellLayoutLayoutParams>()
                }

            // Case: Dropping app shortcut on folder.
            assertTrue(
                launcher.workspace.willAddToExistingUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_APPLICATION),
                    dropOverView,
                )
            )

            // Case: Dropping internal file system file on folder.
            assertFalse(
                launcher.workspace.willAddToExistingUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_FILE_SYSTEM_FILE),
                    dropOverView,
                )
            )

            // Case: Dropping internal file system folder on folder.
            assertFalse(
                launcher.workspace.willAddToExistingUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_FILE_SYSTEM_FOLDER),
                    dropOverView,
                )
            )

            // Case: Dropping external URI list payload on folder.
            assertFalse(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<UriListPayload>()),
                    dropOverView,
                )
            )

            // Case: Dropping external empty payload on folder.
            assertFalse(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()),
                    dropOverView,
                )
            )

            // Case: Dropping external item info payload containing app folder on folder.
            assertFalse(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_FOLDER
                    },
                    dropOverView,
                )
            )

            // Case: Dropping external item info payload containing app group on folder.
            assertTrue(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_APP_GROUP
                    },
                    dropOverView,
                )
            )

            // Case: Dropping external item info payload containing app shortcut on folder.
            assertTrue(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_APPLICATION
                    },
                    dropOverView,
                )
            )

            // Case: Dropping external item info payload containing deep shortcut on folder.
            assertTrue(
                launcher.workspace.willAddToExistingUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_DEEP_SHORTCUT
                    },
                    dropOverView,
                )
            )
        }
    }

    @Test
    fun testWillCreateUserFolder() {
        launcherActivity.executeOnLauncher { launcher ->
            val dropOverView = createDropOverView(ITEM_TYPE_APPLICATION)

            // Case: Dropping app shortcut on app shortcut.
            assertTrue(
                launcher.workspace.willCreateUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_APPLICATION),
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping internal file system file on app shortcut.
            assertFalse(
                launcher.workspace.willCreateUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_FILE_SYSTEM_FILE),
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping internal file system folder on app shortcut.
            assertFalse(
                launcher.workspace.willCreateUserFolder(
                    createWorkspaceItemInfo(ITEM_TYPE_FILE_SYSTEM_FOLDER),
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external URI list payload on app shortcut.
            assertFalse(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<UriListPayload>()),
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external empty payload on app shortcut.
            assertFalse(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()),
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external item info payload containing app folder on app shortcut.
            assertFalse(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_FOLDER
                    },
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external item info payload containing app group on app shortcut.
            assertTrue(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_APP_GROUP
                    },
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external item info payload containing app shortcut on app shortcut.
            assertTrue(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_APPLICATION
                    },
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )

            // Case: Dropping external item info payload containing deep shortcut on app shortcut.
            assertTrue(
                launcher.workspace.willCreateUserFolder(
                    createSystemDragItemInfo(mock<EmptyPayload>()).apply {
                        itemTypeHint = ITEM_TYPE_DEEP_SHORTCUT
                    },
                    dropOverView,
                    /* considerTimeout= */ false,
                )
            )
        }
    }

    @Test
    fun testAddToExistingFolder_withDragInfoClearedDuringDrop() {
        launcherActivity.executeOnLauncher { launcher ->
            val workspace = launcher.workspace
            val targetCellLayout =
                (0 until workspace.childCount)
                    .map { workspace.getChildAt(it) }
                    .filterIsInstance<CellLayout>()
                    .first()

            val viewToDrag = View(launcher)
            val lp = CellLayoutLayoutParams(0, 0, 1, 1)
            targetCellLayout.shortcutsAndWidgets.addView(viewToDrag, lp)

            // Mock a folder to accept drops and simulate the race condition.
            val dropOverView =
                mock<com.android.launcher3.folder.FolderIcon>().apply {
                    whenever(acceptDrop(any())).thenReturn(true)
                    whenever(onDrop(any(), any())).thenAnswer {
                        // This simulates a condition where an ending deferred drag session
                        // animation gets finalized in response to a new drag session drop event.
                        workspace.onDragSessionEnd()
                        null
                    }
                }

            // Set up initial drag state via reflection to bypass startDrag dependencies.
            val cellInfo = CellInfo(viewToDrag, 0, CONTAINER_DESKTOP, 0, 0, 1, 1)
            ReflectionHelpers.setField(workspace, "mDragInfo", cellInfo)

            val dragObject = createDragObject(launcher, ITEM_TYPE_APPLICATION)

            // Call addToExistingFolder directly. This will trigger dropOverView.onDrop(),
            // which in turn fires the mid-drop cleanup event.
            val result = workspace.addToExistingFolder(dropOverView, viewToDrag, dragObject, false)

            assertThat(result).isTrue()
            assertThat(targetCellLayout.shortcutsAndWidgets.indexOfChild(viewToDrag)).isEqualTo(-1)
        }
    }

    @Test
    fun testAcceptDropOfSystemDragItemInfoWhenPayloadIsEmpty() {
        testAcceptDrop(
            SystemDragItemInfo().apply { payload = EmptyPayload },
            expectAcceptance = false,
        )
    }

    @Test
    fun testAcceptDropOfSystemDragItemInfoWhenPayloadIsItemInfo() {
        testAcceptDrop(
            SystemDragItemInfo().apply { payload = ItemInfoPayload(mock()) },
            expectAcceptance = true,
        )
    }

    @Test
    fun testAcceptDropOfSystemDragItemInfoWhenPayloadIsUriList() {
        val clipDescription = mock<ClipDescription>()
        val uriList = listOf(mock<Uri>())

        val itemInfo =
            SystemDragItemInfo().apply {
                this.clipDescription = clipDescription
                this.payload = UriListPayload(mock(), uriList)
            }

        // Case: Home screen files provider *can* copy/move to home screen.
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.TRUE)
        testAcceptDrop(itemInfo, expectAcceptance = true)

        // Case: Home screen files provider *cannot* copy/move to home screen (empty batch).
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.FALSE_EMPTY_BATCH)
        testAcceptDrop(itemInfo, expectAcceptance = false)

        // Case: Home screen files provider *cannot* copy/move to home screen (max batch size).
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.FALSE_MAX_BATCH_SIZE_EXCEEDED)
        testAcceptDrop(itemInfo, expectAcceptance = false)

        // Case: Home screen files provider *cannot* copy/move to home screen (stub).
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.FALSE_STUB)
        testAcceptDrop(itemInfo, expectAcceptance = false)

        // Case: Home screen files provider *cannot* copy/move to home screen (unsupported dst).
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_DESTINATION)
        testAcceptDrop(itemInfo, expectAcceptance = false)

        // Case: Home screen files provider *cannot* copy/move to home screen (unsupported src).
        whenever(homeScreenFilesProvider.canCopyOrMoveToHomeScreen(clipDescription, uriList))
            .thenReturn(CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_SOURCE)
        testAcceptDrop(itemInfo, expectAcceptance = false)
    }

    private fun testAcceptDrop(dragInfo: ItemInfo, expectAcceptance: Boolean) {
        launcherActivity.executeOnLauncher { launcher ->
            val dragObject = createDragObject(launcher, dragInfo)
            val dragOptions = mock<DragOptions>()

            with(launcher.workspace) {
                dragObject.x = width / 2
                dragObject.y = height / 2

                onDragSessionStart(dragObject, dragOptions)
                onDragStart(dragObject, dragOptions)
                onDragEnter(dragObject)
                onDragExit(dragObject)

                assertThat(acceptDrop(dragObject)).isEqualTo(expectAcceptance)
            }
        }
    }

    @Test
    fun testCellLayout_deferResetSolution() {
        launcherActivity.executeOnLauncher { launcher ->
            val workspace = launcher.workspace
            val targetCellLayout =
                (0 until workspace.childCount)
                    .map { workspace.getChildAt(it) }
                    .filterIsInstance<CellLayout>()
                    .first()

            // 1. Verify initial state
            assertThat(targetCellLayout.deferResetSolution).isFalse()

            // 2. Set defer reset solution to true
            targetCellLayout.setDeferResetSolution(true)
            assertThat(targetCellLayout.deferResetSolution).isTrue()

            // 3. Simulate an existing drag solution and verify onDragExit() preserves it when
            // deferred
            val mockSolution = ItemConfiguration()
            ReflectionHelpers.setField(targetCellLayout, "mPreviousSolution", mockSolution)

            targetCellLayout.onDragExit()
            val preservedSolution =
                ReflectionHelpers.getField<Any>(targetCellLayout, "mPreviousSolution")
            assertThat(preservedSolution).isNotNull()
            assertThat(preservedSolution).isEqualTo(mockSolution)

            // 4. Call clearPreviousDragSolution() and verify cleanup
            targetCellLayout.clearPreviousDragSolution()
            val clearedSolution =
                ReflectionHelpers.getField<Any>(targetCellLayout, "mPreviousSolution")
            assertThat(clearedSolution).isNull()
            assertThat(targetCellLayout.deferResetSolution).isFalse()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_FILE_SYSTEM_FOLDERS_AS_DROP_TARGETS)
    fun testDragFilesFolderOverAppIconAndDrop_preservesReorderSolution() {
        launcherActivity.executeOnLauncher { launcher ->
            val workspace = launcher.workspace
            val targetCellLayout =
                (0 until workspace.childCount)
                    .map { workspace.getChildAt(it) }
                    .filterIsInstance<CellLayout>()
                    .first()

            // 1. Add an app icon to CellLayout at cell (1, 1)
            val appIconInfo =
                createWorkspaceItemInfo(ITEM_TYPE_APPLICATION).apply {
                    cellX = 1
                    cellY = 1
                    spanX = 1
                    spanY = 1
                }
            val appIconView = View(launcher).apply { tag = appIconInfo }
            val lp = CellLayoutLayoutParams(1, 1, 1, 1)
            targetCellLayout.shortcutsAndWidgets.addView(appIconView, lp)

            // 2. Create DragObject for a Files folder
            val filesFolderUri = createUniqueMediaStoreUri()
            val filesFolderDragObject =
                createDragObject(launcher, ITEM_TYPE_FILE_SYSTEM_FOLDER, filesFolderUri).apply {
                    // Set pixel coordinates directly over cell (1, 1)
                    val center = IntArray(2)
                    targetCellLayout.regionToCenterPoint(1, 1, 1, 1, center)
                    x = center[0]
                    y = center[1]
                    dragView =
                        mock<DragView>().apply {
                            whenever(dragRegion).thenReturn(Rect(0, 0, 50, 50))
                        }
                }
            launcher.dragController.mDragObject = filesFolderDragObject

            // 3. Start drag session and simulate dragging over the app icon
            val options = DragOptions()
            workspace.onDragSessionStart(filesFolderDragObject, options)
            workspace.onDragStart(filesFolderDragObject, options)
            workspace.onDragEnter(filesFolderDragObject)
            workspace.onDragOver(filesFolderDragObject)

            // Verify that dragOver calculated a reorder solution (MODE_SHOW_REORDER_HINT)
            val cachedSolution =
                ReflectionHelpers.getField<Any>(targetCellLayout, "mPreviousSolution")
            assertThat(cachedSolution).isNotNull()

            // 4. Simulate DragController.drop() which first sets dragComplete = true then calls
            // onDragExit()
            filesFolderDragObject.dragComplete = true
            workspace.onDragExit(filesFolderDragObject)
            val solutionAfterDragExit =
                ReflectionHelpers.getField<Any>(targetCellLayout, "mPreviousSolution")
            assertThat(solutionAfterDragExit).isNotNull()
            assertThat(solutionAfterDragExit).isEqualTo(cachedSolution)

            // 5. Simulate Workspace.onDrop() which performs reorder using the preserved solution
            // CellLayout.performReorder automatically resets mPreviousSolution to null upon drop
            workspace.onDrop(filesFolderDragObject, options)
            val solutionAfterDrop =
                ReflectionHelpers.getField<Any>(targetCellLayout, "mPreviousSolution")
            assertThat(solutionAfterDrop).isNull()
        }
    }

    private fun createDragObject(context: Context, itemType: Int, uri: Uri? = null) =
        createDragObject(context, createWorkspaceItemInfo(itemType, uri))

    private fun createDragObject(context: Context, dragInfo: ItemInfo) =
        DragObject(context).apply {
            this.dragInfo = dragInfo
            this.originalDragInfo = dragInfo.makeShallowCopy()
            this.dragView = mock<DragView>().apply { whenever(dragRegion).thenReturn(Rect()) }
        }

    private fun createDropOverView(folder: HomeScreenFile) =
        createDropOverView(
            WorkspaceItemInfo().apply {
                intent = HomeScreenFilesUtils.buildLaunchIntent(folder.uri, folder)
                itemType = HomeScreenFilesUtils.buildItemType(folder)
                title = folder.displayName
            }
        )

    private fun createDropOverView(itemInfo: WorkspaceItemInfo) =
        mock<View>().apply {
            val cell = Point(1, 2)
            val span = Size(3, 4)

            itemInfo.cellX = cell.x
            itemInfo.cellY = cell.y
            itemInfo.spanX = span.width
            itemInfo.spanY = span.height

            doReturn(CellLayoutLayoutParams(cell.x, cell.y, span.width, span.height))
                .whenever(this@apply)
                .layoutParams

            doReturn(itemInfo).whenever(this@apply).tag
        }

    private fun createDropOverView(itemType: Int) =
        createDropOverView(createWorkspaceItemInfo(itemType))

    private fun createFileSystemFileItem(isPlaceholder: Boolean = false, isReady: Boolean = true) =
        createFileSystemItem(
            itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
            isPlaceholder = isPlaceholder,
            isReady = isReady,
        )

    private fun createFileSystemFolderItem(
        isPlaceholder: Boolean = false,
        isReady: Boolean = true,
    ) =
        createFileSystemItem(
            itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
            isPlaceholder = isPlaceholder,
            isReady = isReady,
        )

    private fun createFileSystemItem(
        itemType: Int,
        isPlaceholder: Boolean = false,
        isReady: Boolean = true,
    ) =
        when (itemType) {
            ITEM_TYPE_FILE_SYSTEM_FILE,
            ITEM_TYPE_FILE_SYSTEM_FOLDER ->
                createWorkspaceItemInfo(itemType).apply {
                    setFileSystemItemPlaceholder(isPlaceholder)
                    setFileSystemItemReady(isReady)
                }
            else -> throw IllegalArgumentException()
        }

    private fun createFolder(displayName: String) =
        HomeScreenFile(
            displayName = displayName,
            isDirectory = true,
            mimeType = MIME_TYPE_DIR,
            uri = createUniqueMediaStoreUri(),
            user = Process.myUserHandle(),
        )

    // NOTE: Files are represented as content URIs.
    private fun createSystemDragFileItemInfo() =
        createWorkspaceItemInfo(itemType = ITEM_TYPE_SYSTEM_DRAG, uri = createUniqueMediaStoreUri())

    private fun createSystemDragItemInfo(payload: Payload) =
        SystemDragItemInfo().apply {
            this.payload =
                payload.also {
                    itemTypeHint =
                        when (it) {
                            is EmptyPayload -> ITEM_TYPE_SYSTEM_DRAG
                            is ItemInfoPayload -> it.itemInfo?.itemType
                            is UriListPayload -> {
                                val uriList = it.uriList
                                val containsFiles = uriList?.any { it.scheme == SCHEME_CONTENT }
                                if (containsFiles == true) ITEM_TYPE_FILE_SYSTEM_FILE
                                else ITEM_TYPE_SYSTEM_DRAG
                            }
                        }
                }
        }

    private fun createWorkspaceItemInfo(itemType: Int, uri: Uri? = null): WorkspaceItemInfo {
        return when (itemType) {
            ITEM_TYPE_SYSTEM_DRAG -> {
                val payload = uri?.let { UriListPayload(mock(), listOf(it)) } ?: EmptyPayload
                createSystemDragItemInfo(payload)
            }
            else ->
                WorkspaceItemInfo().apply {
                    if (uri != null) intent = Intent().apply { data = uri }
                    this.itemType = itemType
                }
        }
    }

    private fun createUniqueMediaStoreUri(): Uri =
        "content://media/external_primary/file/${nextUniqueId.getAndIncrement()}".toUri()

    private fun Launcher.getTargetOrElseStableState() =
        stateManager.let { it.targetState ?: it.state }
}
