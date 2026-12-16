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

package com.android.launcher3.accessibility

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipDescription.MIMETYPE_UNKNOWN
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.view.View
import androidx.test.filters.SmallTest
import com.android.launcher3.CellLayout
import com.android.launcher3.DropTargetBar
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings
import com.android.launcher3.PendingAddItemInfo
import com.android.launcher3.Workspace
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.ADD_TO_WORKSPACE
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.COPY
import com.android.launcher3.accessibility.LauncherAccessibilityDelegate.PASTE
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy
import com.android.launcher3.homescreenfiles.HomeScreenFile
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils
import com.android.launcher3.homescreenfiles.homeScreenFile
import com.android.launcher3.homescreenfiles.setFileSystemItemPlaceholder
import com.android.launcher3.homescreenfiles.setFileSystemItemReady
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.IntArray as LauncherIntArray
import com.android.launcher3.util.IntSet
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.rule.setFlags
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CompletableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.stub
import org.mockito.kotlin.stubbing
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

/** Tests for {@link LauncherAccessibilityDelegate}. */
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class LauncherAccessibilityDelegateTest {

    @get:Rule val flags = SetFlagsRule()
    @get:Rule val app = SandboxApplication()
    @get:Rule val mockito = MockitoJUnit.rule()

    @BindValue @Mock lateinit var apiWrapper: ApiWrapper
    @BindValue @Mock lateinit var fileOperationServiceProxy: FileOperationServiceProxy
    @BindValue @Mock lateinit var homeScreenFilesProvider: HomeScreenFilesProvider

    @Mock private lateinit var dragLayer: DragLayer
    @Mock private lateinit var dropTargetBar: DropTargetBar
    @Mock private lateinit var host: View
    @Mock private lateinit var launcher: Launcher
    @Mock private lateinit var workspace: Workspace<*>

    private lateinit var delegate: LauncherAccessibilityDelegate

    @Before
    fun setUp() {
        whenever(dropTargetBar.dropTargets).thenReturn(emptyArray())
        whenever(dragLayer.childCount).thenReturn(0)

        stubbing(launcher) {
            on { applicationContext } doReturn app
            on { dropTargetBar } doReturn dropTargetBar
            on { workspace } doReturn workspace
            on { dragLayer } doReturn dragLayer
            on { getDragLayer() } doReturn dragLayer
            on { getSystemService(any<Class<*>>()) } doAnswer
                {
                    val clazz = it.getArgument<Class<*>>(0)
                    app.getSystemService(clazz)
                }

            on { asContext() } doReturn launcher
        }

        app.initDaggerComponent(mutatedComponentBuilder())
        delegate = LauncherAccessibilityDelegate(launcher)
    }

    @Test
    fun testSupportsAddToWorkspaceWithAppInfo() {
        testSupportsAddToWorkspace(AppInfo())
    }

    @Test
    fun testSupportsAddToWorkspaceWithPendingAddItemInfo() {
        testSupportsAddToWorkspace(PendingAddItemInfo())
    }

    @Test
    fun testSupportsAddToWorkspaceWithWorkspaceItemInfo() {
        testSupportsAddToWorkspace(WorkspaceItemInfo())
    }

    private fun testSupportsAddToWorkspace(itemInfo: ItemInfoWithIcon) {
        testSupportsAddToWorkspace(
            itemInfo.apply {
                container = LauncherSettings.Favorites.CONTAINER_ALL_APPS
                runtimeStatusFlags = 0
            },
            expectSupport = true,
        )
        testSupportsAddToWorkspace(
            itemInfo.apply {
                container = LauncherSettings.Favorites.CONTAINER_ALL_APPS
                runtimeStatusFlags = FLAG_NOT_PINNABLE
            },
            expectSupport = false,
        )
        testSupportsAddToWorkspace(
            itemInfo.apply {
                container = LauncherSettings.Favorites.CONTAINER_DESKTOP
                runtimeStatusFlags = 0
            },
            expectSupport = false,
        )
        testSupportsAddToWorkspace(
            itemInfo.apply {
                container = LauncherSettings.Favorites.CONTAINER_DESKTOP
                runtimeStatusFlags = FLAG_NOT_PINNABLE
            },
            expectSupport = false,
        )
    }

    private fun testSupportsAddToWorkspace(itemInfo: ItemInfo, expectSupport: Boolean) {
        val actions = mutableListOf<BaseAccessibilityDelegate<Launcher>.LauncherAction>()
        delegate.getSupportedActions(host, itemInfo, actions)
        assertEquals(
            expectSupport,
            actions.any { action -> action.accessibilityAction.id == ADD_TO_WORKSPACE },
        )
    }

    @Test
    fun testFindSpaceOnWorkspaceDelegatesToWorkspace() {
        val itemInfo =
            AppInfo().apply {
                spanX = 1
                spanY = 1
            }
        val outCoordinates = IntArray(2)
        val cellLayout = mock<CellLayout>()
        whenever(cellLayout.findCellForSpan(any(), eq(1), eq(1))).thenReturn(true)
        whenever(workspace.screenOrder).thenReturn(LauncherIntArray.wrap(0))
        whenever(workspace.currentPage).thenReturn(0)
        whenever(workspace.getPageAt(0)).thenReturn(cellLayout)

        val screenId = delegate.findSpaceOnWorkspace(itemInfo, outCoordinates)

        assertThat(screenId).isEqualTo(0)
        verify(cellLayout).findCellForSpan(outCoordinates, 1, 1)
    }

    @Test
    fun testAddToWorkspaceWhenNoSpaceAvailableReturnsFalse() {
        val itemInfo =
            AppInfo().apply {
                spanX = 1
                spanY = 1
            }
        val cellLayout = mock<CellLayout>()
        whenever(cellLayout.findCellForSpan(any(), eq(1), eq(1))).thenReturn(false)
        whenever(workspace.screenOrder).thenReturn(LauncherIntArray.wrap(0))
        whenever(workspace.currentPage).thenReturn(0)
        whenever(workspace.getPageAt(0)).thenReturn(cellLayout)
        whenever(workspace.commitExtraEmptyScreens()).thenReturn(IntSet())

        val result =
            delegate.addToWorkspace(
                /* itemInfo= */ itemInfo,
                /* accessibility= */ false,
                /* finishCallback= */ null,
            )

        assertThat(result).isFalse()
    }

    @Test
    fun testSupportsCopyWithFileSystemFileWhenProviderCannotCopyToHomeScreen() {
        testSupportsCopyWithFileSystemItem(
            isFolder = false,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsCopyWithFileSystemFileWhenProviderCanCopyToHomeScreen() {
        testSupportsCopyWithFileSystemItem(
            isFolder = false,
            providerCanCopyToHomeScreen = true,
            expectSupport = true,
        )
    }

    @Test
    fun testSupportsCopyWithFileSystemFolderWhenProviderCannotCopyToHomeScreen() {
        testSupportsCopyWithFileSystemItem(
            isFolder = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsCopyWithFileSystemFolderWhenProviderCanCopyToHomeScreen() {
        testSupportsCopyWithFileSystemItem(
            isFolder = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = true,
        )
    }

    private fun testSupportsCopyWithFileSystemItem(
        isFolder: Boolean,
        providerCanCopyToHomeScreen: Boolean,
        expectSupport: Boolean,
    ) {
        val file =
            HomeScreenFile(
                displayName = if (isFolder) "Folder" else "File",
                mimeType = if (isFolder) MIME_TYPE_DIR else MIMETYPE_UNKNOWN,
                isDirectory = isFolder,
                uri = mock(),
                user = mock(),
            )

        testSupportsCopy(
            itemInfo =
                WorkspaceItemInfo().apply {
                    itemType = HomeScreenFilesUtils.buildItemType(file)
                    intent = HomeScreenFilesUtils.buildLaunchIntent(file.uri, file)
                },
            providerCanCopyToHomeScreen = providerCanCopyToHomeScreen,
            expectSupport = expectSupport,
        )
    }

    @Test
    fun testSupportsCopyWithNonFileSystemItemWhenProviderCannotCopyToHomeScreen() {
        testSupportsCopy(
            itemInfo = ItemInfo(),
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsCopyWithNonFileSystemItemWhenProviderCanCopyToHomeScreen() {
        testSupportsCopy(
            itemInfo = ItemInfo(),
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    private fun testSupportsCopy(
        itemInfo: ItemInfo,
        providerCanCopyToHomeScreen: Boolean,
        expectSupport: Boolean,
    ) {
        // Mock provider.
        stubbing(homeScreenFilesProvider) {
            on { canCopyToHomeScreen() } doReturn providerCanCopyToHomeScreen
            on { canCopyToHomeScreen(anyOrNull(), anyOrNull()) } doAnswer
                {
                    if (providerCanCopyToHomeScreen) CanCopyOrMoveToHomeScreen.TRUE
                    else CanCopyOrMoveToHomeScreen.FALSE_STUB
                }
        }

        // Verify action support.
        val actions = mutableListOf<BaseAccessibilityDelegate<Launcher>.LauncherAction>()
        delegate.getSupportedActions(host, itemInfo, actions)
        assertEquals(expectSupport, actions.any { action -> action.accessibilityAction.id == COPY })

        // Mock clipboard.
        val clipboardManager =
            mock<ClipboardManager>().also { cliboardManager ->
                app.mockService(
                    Context.CLIPBOARD_SERVICE,
                    ClipboardManager::class.java,
                    cliboardManager,
                )
            }

        // Verify action performance.
        assertEquals(
            expectSupport,
            delegate.performAction(host, itemInfo, COPY, /* fromKeyboard= */ true),
        )

        // Verify clipboard state.
        if (expectSupport) {
            val file = itemInfo.homeScreenFile!!
            val mimeType = if (file.isDirectory) MIME_TYPE_DIR else file.mimeType
            verify(clipboardManager)
                .setPrimaryClip(
                    argThat {
                        description.mimeTypeCount == 1 &&
                            description.getMimeType(0) == mimeType &&
                            itemCount == 1 &&
                            getItemAt(0).uri == file.uri
                    }
                )
        }
        verifyNoMoreInteractions(clipboardManager)
    }

    @Test
    fun testSupportsPasteWhenFeatureFlagIsDisabled() {
        testSupportsPaste(
            itemInfo = null,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = false,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWhenProviderCannotCopyToHomeScreen() {
        testSupportsPaste(
            itemInfo = null,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWhenProviderCanCopyToHomeScreen() {
        testSupportsPaste(
            itemInfo = null,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFileWhenProviderCannotCopyToHomeScreen() {
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFileWhenProviderCanCopyToHomeScreen() {
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFileWhenItemIsDisabled() {
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = true,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = false,
            isItemPlaceholder = false,
            isItemReady = false,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFolderWhenProviderCannotCopyToHomeScreen() {
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFolderWhenProviderCanCopyToHomeScreen() {
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = true,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithFileSystemFolderWhenItemIsDisabled() {
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = true,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
        testSupportsPasteWithFileSystemItem(
            isFolder = true,
            isItemPlaceholder = false,
            isItemReady = false,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    private fun testSupportsPasteWithFileSystemItem(
        isFolder: Boolean,
        isItemPlaceholder: Boolean,
        isItemReady: Boolean,
        featureFlagIsEnabled: Boolean,
        clipboardHasContentUri: Boolean,
        providerCanCopyToHomeScreen: Boolean,
        expectSupport: Boolean,
    ) {
        val file =
            HomeScreenFile(
                displayName = if (isFolder) "Folder" else "File",
                mimeType = if (isFolder) MIME_TYPE_DIR else MIMETYPE_UNKNOWN,
                isDirectory = isFolder,
                uri = mock(),
                user = mock(),
            )

        testSupportsPaste(
            itemInfo =
                WorkspaceItemInfo().apply {
                    itemType = HomeScreenFilesUtils.buildItemType(file)
                    intent = HomeScreenFilesUtils.buildLaunchIntent(file.uri, file)
                },
            isItemPlaceholder = isItemPlaceholder,
            isItemReady = isItemReady,
            featureFlagIsEnabled = featureFlagIsEnabled,
            clipboardHasContentUri = clipboardHasContentUri,
            providerCanCopyToHomeScreen = providerCanCopyToHomeScreen,
            expectSupport = expectSupport,
        )
    }

    @Test
    fun testSupportsPasteWithNonFileSystemItemWhenProviderCannotCopyToHomeScreen() {
        testSupportsPaste(
            itemInfo = ItemInfo(),
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
        testSupportsPaste(
            itemInfo = ItemInfo(),
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = false,
            expectSupport = false,
        )
    }

    @Test
    fun testSupportsPasteWithNonFileSystemItemWhenProviderCanCopyToHomeScreen() {
        testSupportsPaste(
            itemInfo = ItemInfo(),
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = true,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
        testSupportsPaste(
            itemInfo = ItemInfo(),
            isItemPlaceholder = false,
            isItemReady = true,
            featureFlagIsEnabled = true,
            clipboardHasContentUri = false,
            providerCanCopyToHomeScreen = true,
            expectSupport = false,
        )
    }

    // TODO(b/513324014): Mock [HomeScreenFilesUtils] interactions.
    private fun testSupportsPaste(
        itemInfo: ItemInfo?,
        isItemPlaceholder: Boolean,
        isItemReady: Boolean,
        featureFlagIsEnabled: Boolean,
        clipboardHasContentUri: Boolean,
        providerCanCopyToHomeScreen: Boolean,
        expectSupport: Boolean,
    ) {
        flags.setFlags(featureFlagIsEnabled, FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE)

        (itemInfo as? ItemInfoWithIcon)?.run {
            setFileSystemItemPlaceholder(isItemPlaceholder)
            setFileSystemItemReady(isItemReady)
        }

        // Mock API wrapper.
        stubbing(apiWrapper) { on { hasContentUri(any()) } doReturn clipboardHasContentUri }

        val uriList = buildList {
            if (clipboardHasContentUri) {
                add(Uri.parse("content://foo/1"))
                add(Uri.parse("content://foo/2"))
            }
            add(Uri.parse("file://foo/3"))
            add(Uri.parse("https://foo.com/4"))
        }

        // Mock clipboard.
        val clipDescription = mock<ClipDescription>()
        app.mockService(
            Context.CLIPBOARD_SERVICE,
            ClipboardManager::class.java,
            mock<ClipboardManager> {
                on { primaryClipDescription } doReturn clipDescription
                on { primaryClip } doReturn
                    ClipData.newPlainText("label", "text").apply {
                        uriList.map(ClipData::Item).forEach(::addItem)
                    }
            },
        )

        // Mock file operation service proxy.
        fileOperationServiceProxy.stub { on { isSupportedUntrusted(anyOrNull()) } doReturn true }

        // Mock home screen files provider.
        stubbing(homeScreenFilesProvider) {
            on { canCopyToHomeScreen() } doReturn providerCanCopyToHomeScreen
            on { canCopyToHomeScreen(anyOrNull(), anyOrNull()) } doAnswer
                {
                    if (providerCanCopyToHomeScreen) CanCopyOrMoveToHomeScreen.TRUE
                    else CanCopyOrMoveToHomeScreen.FALSE_STUB
                }
            on { copyToHomeScreen(anyOrNull(), any(), anyOrNull()) } doAnswer
                {
                    val size = it.getArgument<List<Uri>>(1).size
                    List(size) { CompletableFuture<Boolean>() }
                }
        }

        // Verify action support.
        val actions = mutableListOf<BaseAccessibilityDelegate<Launcher>.LauncherAction>()
        delegate.getSupportedActions(if (itemInfo != null) host else null, itemInfo, actions)
        assertEquals(
            expectSupport,
            actions.any { action -> action.accessibilityAction.id == PASTE },
        )

        if (!expectSupport) {
            return
        }

        // Mock workspace.
        val currentScreen = WorkspaceItemCoordinates(1)
        stubbing(workspace) {
            on { currentPage } doAnswer { currentScreen.screenId }
            on { getScreenIdForPageIndex(any()) } doAnswer { it.getArgument<Int>(0) }
        }

        // Verify action performance.
        assertTrue(delegate.performAction(host, itemInfo, PASTE, /* fromKeyboard= */ true))

        // Cache expected extras.
        val extras =
            HomeScreenFilesUpdate.Extras.builder()
                .createPlaceholder(itemInfo == null)
                .findSpaceStartingFrom(currentScreen)
                .build()

        // Verify home screen provider interactions.
        verify(homeScreenFilesProvider)
            .copyToHomeScreen(
                clipDescription,
                uriList
                    .filter { it.scheme == ContentResolver.SCHEME_CONTENT }
                    .map { uri -> uri to extras },
                relativeFolderPath = itemInfo?.homeScreenFile!!.displayName,
            )
    }
}
