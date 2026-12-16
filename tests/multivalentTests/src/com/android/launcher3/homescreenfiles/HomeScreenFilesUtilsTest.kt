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

package com.android.launcher3.homescreenfiles

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Environment
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE
import com.android.launcher3.Flags.FLAG_SHOW_FILES_ON_HOME_SCREEN
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FOLDER
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils.Companion.LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.LauncherMultivalentJUnit.Companion.isRunningInRobolectric
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.StaticMockRule
import com.android.launcher3.util.StaticMockRule.Companion.staticMockHelper
import com.android.launcher3.util.rule.setFlags
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [HomeScreenFilesUtils]. */
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class HomeScreenFilesUtilsTest {

    private val environment = staticMockHelper<Environment>()

    @get:Rule(order = 1) val flags = SetFlagsRule()
    @get:Rule(order = 2) val mockito = StaticMockRule(environment)
    @get:Rule(order = 3) val app = SandboxApplication()

    @BindValue @Mock lateinit var apiWrapper: ApiWrapper
    @BindValue @Mock lateinit var fileOperationServiceProxy: FileOperationServiceProxy
    @BindValue @Mock lateinit var homeScreenFilesProvider: HomeScreenFilesProvider

    @Before
    fun setUp() {
        app.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    @EnableFlags(FLAG_SHOW_FILES_ON_HOME_SCREEN)
    fun testIsFeatureEnabledHandlesExceptions() {
        // NOTE: [HomeScreenFilesUtils.isFeatureEnabled] is lazily computed and statically cached so
        // it can only be re-evaluated for testing purposes in Robolectric.
        Assume.assumeTrue(isRunningInRobolectric)

        environment
            .whenever { Environment.isExternalStorageManager() }
            .thenThrow(RuntimeException())

        assertThat(HomeScreenFilesUtils.isFeatureEnabled).isFalse()
    }

    @Test
    fun testCanPasteFromClipboard() {
        // Case: Not supported by feature flag.
        testCanPasteFromClipboard(isSupportedByFeatureFlag = false, expectCanPaste = false)

        // Case: Not supported due to file item disablement.
        testCanPasteFromClipboard(
            itemType = ITEM_TYPE_FILE_SYSTEM_FILE,
            isItemDisabled = true,
            expectCanPaste = false,
        )

        // Case: Not supported due to folder item disablement.
        testCanPasteFromClipboard(
            itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER,
            isItemDisabled = true,
            expectCanPaste = false,
        )

        // Case: Not supported due to item type.
        testCanPasteFromClipboard(itemType = ITEM_TYPE_APPLICATION, expectCanPaste = false)

        // Case: Not supported by file operation service proxy.
        testCanPasteFromClipboard(
            isSupportedByFileOperationServiceProxy = false,
            expectCanPaste = false,
        )

        // Case: Not supported by home screen files provider.
        testCanPasteFromClipboard(
            isSupportedByHomeScreenFilesProvider = false,
            expectCanPaste = false,
        )

        // Case: Not supported for clipboard contents.
        testCanPasteFromClipboard(isSupportedForClipboardContents = false, expectCanPaste = false)

        // Case: Supported with [null] item info.
        testCanPasteFromClipboard(itemType = null, expectCanPaste = true)

        // Case: Supported with [ITEM_TYPE_FILE_SYSTEM_FOLDER] item info.
        testCanPasteFromClipboard(itemType = ITEM_TYPE_FILE_SYSTEM_FOLDER, expectCanPaste = true)
    }

    private fun testCanPasteFromClipboard(
        itemType: Int? = null,
        isItemDisabled: Boolean = false,
        isSupportedByFeatureFlag: Boolean = true,
        isSupportedByFileOperationServiceProxy: Boolean = true,
        isSupportedByHomeScreenFilesProvider: Boolean = true,
        isSupportedForClipboardContents: Boolean = true,
        expectCanPaste: Boolean,
    ) {
        flags.setFlags(isSupportedByFeatureFlag, FLAG_ENABLE_HOME_SCREEN_FILES_COPY_PASTE)

        val item = itemType?.let {
            mock<WorkspaceItemInfo>().apply {
                this.itemType = itemType
                whenever(isDisabled).thenReturn(isItemDisabled)
            }
        }

        val clipDescription = mock<ClipDescription>()
        val clipData = mock<ClipData>()

        // Mock API wrapper.
        whenever(apiWrapper.hasContentUri(clipDescription))
            .thenReturn(isSupportedForClipboardContents)

        // Mock clipboard.
        app.mockService(
            Context.CLIPBOARD_SERVICE,
            ClipboardManager::class.java,
            mock<ClipboardManager> {
                on { primaryClipDescription } doReturn clipDescription
                on { primaryClip } doReturn clipData
            },
        )

        // Mock file operation service proxy.
        whenever(fileOperationServiceProxy.isSupportedUntrusted(clipDescription))
            .thenReturn(isSupportedByFileOperationServiceProxy)

        // Mock home screen files provider.
        whenever(homeScreenFilesProvider.canCopyToHomeScreen())
            .thenReturn(isSupportedByHomeScreenFilesProvider)

        // Assert expectations.
        assertThat(HomeScreenFilesUtils.canPasteFromClipboard(app, item)).isEqualTo(expectCanPaste)
    }

    @Test
    fun testCopyToClipboard() {
        testCopyToClipboard(useDirectory = false)
        testCopyToClipboard(useDirectory = true)
    }

    private fun testCopyToClipboard(useDirectory: Boolean) {
        val file =
            HomeScreenFile(
                uri = mock(),
                displayName = if (useDirectory) "Folder" else "File",
                mimeType = if (useDirectory) MIME_TYPE_DIR else "text/plain",
                isDirectory = useDirectory,
                user = mock(),
            )

        // Mock clipboard.
        val clipboardManager =
            mock<ClipboardManager>().also { clipboardManager ->
                app.mockService(
                    Context.CLIPBOARD_SERVICE,
                    ClipboardManager::class.java,
                    clipboardManager,
                )
            }

        // Attempt to copy to clipboard.
        assertTrue(HomeScreenFilesUtils.copyToClipboard(app, file))

        // Verify expected clipboard interactions.
        val clipData = argumentCaptor<ClipData>()
        verify(clipboardManager).setPrimaryClip(clipData.capture())
        with(clipData.firstValue) {

            // Verify expected description.
            assertThat(description.label.isEmpty()).isTrue()
            assertThat(description.mimeTypeCount).isEqualTo(1)
            assertThat(description.getMimeType(0)).isEqualTo(file.mimeType)

            // Verify expected item.
            assertThat(itemCount).isEqualTo(1)
            assertThat(getItemAt(0).uri).isEqualTo(file.uri)

            // Verify the description has been marked as supported.
            verify(fileOperationServiceProxy).markSupportedUntrusted(description)
        }
    }

    @Test
    fun testFileSystemItemPlaceholder() {
        testFileSystemItemPlaceholder(ITEM_TYPE_APPLICATION, expectSupport = false)
        testFileSystemItemPlaceholder(ITEM_TYPE_FILE_SYSTEM_FILE, expectSupport = true)
        testFileSystemItemPlaceholder(ITEM_TYPE_FILE_SYSTEM_FOLDER, expectSupport = true)
    }

    private fun testFileSystemItemPlaceholder(itemType: Int, expectSupport: Boolean) {
        val item =
            WorkspaceItemInfo().apply {
                this.intent = Intent()
                this.itemType = itemType
            }

        // Case: Default state.
        assertThat(item.isFileSystemItemPlaceholder()).isFalse()
        assertThat(item.getBooleanIntentExtra(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER)).isNull()
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER)).isFalse()

        // Case: Set file system item placeholder.
        item.setFileSystemItemPlaceholder(true)
        assertThat(item.isFileSystemItemPlaceholder()).isEqualTo(expectSupport)
        assertThat(item.getBooleanIntentExtra(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER))
            .isEqualTo(if (expectSupport) true else null)
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER))
            .isEqualTo(expectSupport)

        // Case: Unset file system item placeholder.
        item.setFileSystemItemPlaceholder(false)
        assertThat(item.isFileSystemItemPlaceholder()).isFalse()
        assertThat(item.getBooleanIntentExtra(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER)).isNull()
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER)).isFalse()
    }

    @Test
    fun testFileSystemItemReady() {
        testFileSystemItemReady(ITEM_TYPE_APPLICATION, expectSupport = false)
        testFileSystemItemReady(ITEM_TYPE_FILE_SYSTEM_FILE, expectSupport = true)
        testFileSystemItemReady(ITEM_TYPE_FILE_SYSTEM_FOLDER, expectSupport = true)
    }

    private fun testFileSystemItemReady(itemType: Int, expectSupport: Boolean) {
        val item =
            WorkspaceItemInfo().apply {
                this.intent = Intent()
                this.itemType = itemType
            }

        // Case: Default state.
        assertThat(item.isFileSystemItemReady()).isEqualTo(expectSupport)
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY)).isFalse()

        // Case: Set file system item ready.
        item.setFileSystemItemReady(false)
        assertThat(item.isFileSystemItemReady()).isFalse()
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY))
            .isEqualTo(expectSupport)

        // Case: Unset file system item ready.
        item.setFileSystemItemReady(true)
        assertThat(item.isFileSystemItemReady()).isEqualTo(expectSupport)
        assertThat(item.hasRuntimeStatusFlag(FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY)).isFalse()
    }

    private fun ItemInfoWithIcon.getBooleanIntentExtra(key: String): Boolean? =
        intent?.extras?.getBoolean(key)

    private fun ItemInfoWithIcon.hasRuntimeStatusFlag(flag: Int): Boolean =
        runtimeStatusFlags or flag == runtimeStatusFlags
}
