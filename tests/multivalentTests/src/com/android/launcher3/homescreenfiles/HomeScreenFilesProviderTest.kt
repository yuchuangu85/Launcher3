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

import android.content.ClipDescription
import android.content.ClipDescription.MIMETYPE_UNKNOWN
import android.content.ContentResolver
import android.content.ContentResolver.NOTIFY_INSERT
import android.content.ContentResolver.NOTIFY_UPDATE
import android.content.ContentUris
import android.content.ContentValues
import android.database.ContentObserver
import android.database.MatrixCursor
import android.net.Uri
import android.os.Environment
import android.os.Process
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.provider.DocumentsContract.EXTERNAL_STORAGE_PROVIDER_AUTHORITY
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns.DATA
import android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME
import android.provider.MediaStore.Files.FileColumns.IS_TRASHED
import android.provider.MediaStore.Files.FileColumns.MIME_TYPE
import android.provider.MediaStore.Files.FileColumns.RELATIVE_PATH
import android.provider.MediaStore.Files.FileColumns._ID
import android.view.KeyEvent
import android.webkit.MimeTypeMap
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS
import com.android.launcher3.R
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY_OR_MOVE
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_EMPTY_BATCH
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_MAX_BATCH_SIZE_EXCEEDED
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_DESTINATION
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_SOURCE
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.TRUE
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.Companion.HOME_SCREEN_FOLDER_RELATIVE_PATH
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.Companion.MAX_BATCH_SIZE
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyRule
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.StaticMockRule
import com.android.launcher3.util.StaticMockRule.Companion.staticMockHelper
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.rule.setFlags
import com.google.common.truth.Truth.assertThat
import java.io.File
import java.io.FileFilter
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Predicate
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.inOrder
import org.mockito.Mockito.spy
import org.mockito.Mockito.verifyNoMoreInteractions
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class HomeScreenFilesProviderTest {

    private val environment = staticMockHelper<Environment>()
    private val mediaStore = staticMockHelper<MediaStore>()

    @get:Rule val flagsRule = SetFlagsRule()
    @get:Rule val contextSpy = lazyRule { spy(SandboxApplication()) }
    @get:Rule val mockitoRule = StaticMockRule(environment, mediaStore)

    private val context: SandboxApplication by contextSpy
    @Mock private lateinit var contentResolver: ContentResolver
    @Mock private lateinit var executorService: ScheduledExecutorService
    @Mock private lateinit var fileFactory: FileFactory
    @Mock private lateinit var fileOperationServiceProxy: FileOperationServiceProxy
    @Mock private lateinit var iconProvider: HomeScreenFilesIconProvider
    @Mock private lateinit var modelDbController: ModelDbController
    @Mock private lateinit var orderedExecutorService: ExecutorService
    @Mock private lateinit var stats: HomeScreenFilesStats

    private val externalStorageDirectory = File("/storage/emulated/0")
    private val externalStorageDirectoryState = AtomicReference(Environment.MEDIA_MOUNTED)
    private val orderedExecutorServiceRunnableList = RunnableList()
    private lateinit var provider: HomeScreenFilesProvider

    @Before
    fun setUp() {
        initMocks()
        provider = createProvider()
    }

    @Test
    fun testOnReadyWhenExternalStorageProviderIsMountedAfterCall() {
        // Unmount external storage directory.
        externalStorageDirectoryState.set(Environment.MEDIA_UNMOUNTED)

        // Recreate [provider].
        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        // Invoke [#onReady()].
        val onReady = provider.onReady()
        assertFalse(onReady.isDone)

        // Mount external storage directory.
        externalStorageDirectoryState.set(Environment.MEDIA_MOUNTED)

        // Notify external storage directory mounted.
        captureContentObserver()
            .dispatchChange(
                /*selfChange=*/ false,
                Uri.parse("content://media/external_primary"),
                ContentResolver.NOTIFY_SYNC_TO_NETWORK,
            )

        // Wait.
        assertNull(onReady.get())
    }

    @Test
    fun testOnReadyWhenExternalStorageProviderIsMountedBeforeCall() {
        // Unmount external storage directory.
        externalStorageDirectoryState.set(Environment.MEDIA_UNMOUNTED)

        // Recreate [provider].
        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        // Mount external storage directory.
        externalStorageDirectoryState.set(Environment.MEDIA_MOUNTED)

        // Notify external storage directory mounted.
        captureContentObserver()
            .dispatchChange(
                /*selfChange=*/ false,
                Uri.parse("content://media/external_primary"),
                ContentResolver.NOTIFY_SYNC_TO_NETWORK,
            )

        // Invoke [#onReady()].
        assertNull(provider.onReady().get())
    }

    @Test
    fun testOnReadyWhenExternalStorageProviderIsMountedBeforeInit() {
        // Mount external storage directory.
        externalStorageDirectoryState.set(Environment.MEDIA_MOUNTED)

        // Recreate [provider].
        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        // Invoke [#onReady()].
        assertNull(provider.onReady().get())
    }

    @Test
    fun testOnReadyWhenMediaProviderConfirmsReadinessOnFirstPingAttempt() {
        testOnReadyWhenMediaProviderConfirmsReadinessOnPing(0, expectReady = true)
    }

    @Test
    fun testOnReadyWhenMediaProviderConfirmsReadinessAfterFirstPingAttempt() {
        testOnReadyWhenMediaProviderConfirmsReadinessOnPing(1, expectReady = true)
    }

    @Test
    fun testOnReadyWhenMediaProviderConfirmsReadinessOnLastPingAttempt() {
        testOnReadyWhenMediaProviderConfirmsReadinessOnPing(4, expectReady = true)
    }

    @Test
    fun testOnReadyWhenMediaProviderConfirmsReadinessAfterLastPingAttempt() {
        testOnReadyWhenMediaProviderConfirmsReadinessOnPing(5, expectReady = false)
    }

    private fun testOnReadyWhenMediaProviderConfirmsReadinessOnPing(
        attempt: Int,
        expectReady: Boolean,
    ) {
        val uri = Uri.parse("content://media/external_primary/file")

        // Mock files.
        val files =
            createFiles(
                fileCount = 2,
                tempFileCount = 2,
                emptyDirCount = 2,
                emptyTempDirCount = 2,
                populatedDirCount = 2,
                populatedTempDirCount = 2,
            )

        // Mock home screen directory.
        val path = externalStorageDirectory.resolve(HOME_SCREEN_FOLDER_RELATIVE_PATH).absolutePath
        whenever(fileFactory.create(path)).thenAnswer {
            mock<File> {
                on { isDirectory } doReturn true
                on { listFiles(any<FileFilter>()) } doAnswer
                    {
                        val filter = it.getArgument<FileFilter>(0)
                        files.allList.filter(filter::accept).toTypedArray()
                    }
            }
        }

        // Mock ping responses.
        whenever(
                contentResolver.query(
                    eq(uri),
                    /* projection= */ isNull(),
                    /* queryArgs= */ isNull(),
                    /* cancellationSignal= */ isNull(),
                )
            )
            .run {
                var stubbing = this
                for (i in 0 until attempt) stubbing = stubbing.thenThrow(RuntimeException())
                stubbing.thenReturn(MatrixCursor(emptyArray()).apply { addRow(emptyArray()) })
            }

        // Recreate [provider].
        clearInvocations(context, contentResolver, executorService)
        provider = createProvider()

        // Invoke [#onReady()].
        assertThat(provider.onReady().isDone).isEqualTo(expectReady)

        // Verify expected interactions.
        with(inOrder(contentResolver, executorService)) {
            for (i in 0 until min(5, attempt + 1)) {
                verify(contentResolver).query(eq(uri), isNull(), isNull(), isNull())
                if (i < attempt) {
                    val delay = 1L shl i
                    verify(executorService).schedule(any(), eq(delay), eq(TimeUnit.SECONDS))
                }
            }
            verify(contentResolver, never()).query(eq(uri), anyOrNull(), anyOrNull(), anyOrNull())
            verify(executorService, never()).schedule(any(), any(), any())
        }

        // Verify deletion of temporary directories.
        // NOTE: Deletion will fail if the temporary directory is not empty.
        if (expectReady) {
            files.allList
                .associateWith { file ->
                    when {
                        files.emptyTempDirList.contains(file) -> 1
                        files.populatedTempDirList.contains(file) -> 1
                        else -> 0
                    }
                }
                .forEach { (file, count) -> verify(file, times(count)).delete() }
        }
    }

    @Test
    fun testCanCreateNewFolderWhenExternalStorageProviderIsMounted() {
        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        assertTrue(provider.canCreateNewFolder())
    }

    @Test
    fun testCanCreateNewFolderWhenExternalStorageProviderIsUnmounted() {
        externalStorageDirectoryState.set(Environment.MEDIA_UNMOUNTED)

        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        assertFalse(provider.canCreateNewFolder())
    }

    @Test
    fun testCreateNewFolderWhenExternalStorageProviderIsMounted() {
        testCreateNewFolder(externalStorageDirectoryIsMounted = true, expectSuccess = true)
    }

    @Test
    fun testCreateNewFolderWhenExternalStorageProviderIsMountedButFolderCreationFails() {
        testCreateNewFolder(
            externalStorageDirectoryIsMounted = true,
            folderCreationSucceeds = false,
            expectSuccess = false,
        )
    }

    @Test
    fun testCreateNewFolderWhenExternalStorageProviderIsMountedButMediaStoreInsertionFails() {
        testCreateNewFolder(
            externalStorageDirectoryIsMounted = true,
            mediaStoreInsertionSucceeds = false,
            expectSuccess = false,
        )
    }

    @Test
    fun testCreateNewFolderWhenExternalStorageProviderIsMountedButMediaStoreQueryFails() {
        testCreateNewFolder(
            externalStorageDirectoryIsMounted = true,
            mediaStoreQuerySucceeds = false,
            expectSuccess = false,
        )
    }

    @Test
    fun testCreateNewFolderWhenExternalStorageProviderIsUnmounted() {
        testCreateNewFolder(externalStorageDirectoryIsMounted = false, expectSuccess = false)
    }

    private fun testCreateNewFolder(
        externalStorageDirectoryIsMounted: Boolean = true,
        mediaStoreInsertionSucceeds: Boolean = true,
        mediaStoreQuerySucceeds: Boolean = true,
        folderCreationSucceeds: Boolean = true,
        expectSuccess: Boolean = true,
    ) {
        val defaultNewFolderName = context.getString(R.string.default_new_folder_name)
        val data = "$HOME_SCREEN_FOLDER_RELATIVE_PATH/$defaultNewFolderName"
        val folder = mock<File>()
        val uri = createExternalPrimaryMediaStoreUri(1L)

        // Mock external storage directory state.
        externalStorageDirectoryState.set(
            if (externalStorageDirectoryIsMounted) Environment.MEDIA_MOUNTED
            else Environment.MEDIA_UNMOUNTED
        )

        // Mock media store insertion success/failure.
        whenever(
                contentResolver.insert(
                    eq(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)),
                    argThat {
                        get(DISPLAY_NAME) == defaultNewFolderName &&
                            get(MIME_TYPE) == MIME_TYPE_DIR &&
                            get(RELATIVE_PATH) == HOME_SCREEN_FOLDER_RELATIVE_PATH
                    },
                )
            )
            .thenReturn(if (mediaStoreInsertionSucceeds) uri else null)

        // Mock media store query success/failure.
        whenever(contentResolver.query(uri, arrayOf(DATA), null, null)).thenAnswer {
            if (mediaStoreQuerySucceeds) cursorOf(DATA).apply { addRow(arrayOf(data)) } else null
        }

        // Mock folder creation success/failure.
        whenever(folder.exists()).thenReturn(false)
        whenever(folder.mkdirs()).thenReturn(folderCreationSucceeds)
        whenever(fileFactory.create(data)).thenReturn(folder)

        // Init [provider].
        clearInvocations(context)
        clearInvocations(contentResolver)
        provider = createProvider()

        // Cache updates.
        val updates = mutableListOf<HomeScreenFilesUpdate>()
        val updatesStream = provider.updates.forEach(Runnable::run, updates::add)

        // Invoke [#createNewFolder()].
        val extras = mock<HomeScreenFilesUpdate.Extras>()
        assertEquals(
            expectSuccess,
            provider
                .createNewFolder(extras)
                .also { orderedExecutorServiceRunnableList.executeAllAndClear() }
                .get(),
        )

        // Verify [extras] propagation.
        if (expectSuccess) {
            captureContentObserver().dispatchChange(false, uri, NOTIFY_INSERT)
            orderedExecutorServiceRunnableList.executeAllAndClear()
            assertEquals(1, updates.size)
            assertEquals(extras, updates[0].extras)
        }
    }

    @Test
    fun testCanCopyOrMoveToHomeScreen() {
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = false,
            perfMitigationsEnabled = false,
            supportedDestination = true,
        )
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = false,
            supportedDestination = true,
        )
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = false,
            supportedDestination = false,
        )
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = false,
            perfMitigationsEnabled = true,
            supportedDestination = true,
        )
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = true,
            supportedDestination = true,
        )
        testCanCopyOrMoveToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = true,
            supportedDestination = false,
        )
    }

    private fun testCanCopyOrMoveToHomeScreen(
        fileOperationServiceProxyEnabled: Boolean,
        perfMitigationsEnabled: Boolean,
        supportedDestination: Boolean,
    ) {
        flagsRule.setFlags(perfMitigationsEnabled, FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)

        with(fileOperationServiceProxy) {
            whenever(isEnabled).thenReturn(fileOperationServiceProxyEnabled)
            whenever(isHomeScreenSupportedDestinationUntrusted(anyOrNull()))
                .thenReturn(supportedDestination)
        }

        val espUri = createExternalPrimaryStorageProviderUri("relativePath", "1")
        val usbUri = createExternalStorageProviderUri("usb", "relativePath", "2")
        val mediaStoreUri = createExternalPrimaryMediaStoreUri(3L)
        val contentUri = createTestUri(scheme = "content", id = "4")
        val webUri = createTestUri(scheme = "https", id = "5")

        // Case: Absent/empty URI list.
        assertEquals(FALSE_EMPTY_BATCH, provider.canCopyOrMoveToHomeScreen(mock(), null))
        assertEquals(FALSE_EMPTY_BATCH, provider.canCopyOrMoveToHomeScreen(mock(), emptyList()))

        // Case: Unsupported URI list.
        assertThat(provider.canCopyOrMoveToHomeScreen(mock(), listOf(webUri)))
            .isEqualTo(
                if (!supportedDestination) FALSE_UNSUPPORTED_DESTINATION
                else FALSE_UNSUPPORTED_SOURCE
            )

        // Case: Copyable URI list.
        assertThat(provider.canCopyOrMoveToHomeScreen(mock(), listOf(usbUri, contentUri)))
            .isEqualTo(
                when {
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    fileOperationServiceProxyEnabled -> TRUE
                    else -> FALSE_UNSUPPORTED_SOURCE
                }
            )

        // Case: Movable URI list.
        assertThat(provider.canCopyOrMoveToHomeScreen(mock(), listOf(espUri)))
            .isEqualTo(if (!supportedDestination) FALSE_UNSUPPORTED_DESTINATION else TRUE)
        assertThat(provider.canCopyOrMoveToHomeScreen(mock(), listOf(espUri, mediaStoreUri)))
            .isEqualTo(if (!supportedDestination) FALSE_UNSUPPORTED_DESTINATION else TRUE)

        // Case: Mixed copy-/move-able URI list.
        assertThat(
                provider.canCopyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    listOf(espUri, usbUri, mediaStoreUri, contentUri),
                )
            )
            .isEqualTo(
                when {
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    fileOperationServiceProxyEnabled -> TRUE
                    else -> FALSE_UNSUPPORTED_SOURCE
                }
            )

        // Case: Max batch size URI list.
        assertThat(
                provider.canCopyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE),
                )
            )
            .isEqualTo(if (!supportedDestination) FALSE_UNSUPPORTED_DESTINATION else TRUE)

        // Case: Max batch size exceeded URI list.
        assertThat(
                provider.canCopyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1),
                )
            )
            .isEqualTo(
                when {
                    perfMitigationsEnabled -> FALSE_MAX_BATCH_SIZE_EXCEEDED
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    else -> TRUE
                }
            )
    }

    @Test
    fun testCopyOrMoveToHomeScreen() {
        // Case: Copy or move to top-level directory succeeds.
        testCopyOrMoveToHomeScreen(
            relativeFolderPath = null,
            expectCopySuccess = true,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to sub-directory succeeds.
        testCopyOrMoveToHomeScreen(
            relativeFolderPath = "Folder",
            expectCopySuccess = true,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to top-level directory succeeds when meta state is propagated.
        testCopyOrMoveToHomeScreen(
            metaState = KeyEvent.META_CTRL_ON,
            relativeFolderPath = null,
            expectCopySuccess = true,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to sub-directory succeeds when meta state is propagated.
        testCopyOrMoveToHomeScreen(
            metaState = KeyEvent.META_CTRL_ON,
            relativeFolderPath = "Folder",
            expectCopySuccess = true,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to top-level directory when temp directory creation fails.
        testCopyOrMoveToHomeScreen(
            isTempDirCreationSuccessful = false,
            relativeFolderPath = null,
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )

        // Case: Copy or move to sub-directory when temp directory creation fails.
        testCopyOrMoveToHomeScreen(
            isTempDirCreationSuccessful = false,
            relativeFolderPath = "Folder",
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )

        // Case: Copy or move to top-level directory when file operation service proxy is disabled.
        testCopyOrMoveToHomeScreen(
            isFileOperationServiceProxyEnabled = false,
            relativeFolderPath = null,
            expectCopySuccess = false,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to sub-directory when file operation service proxy is disabled.
        testCopyOrMoveToHomeScreen(
            isFileOperationServiceProxyEnabled = false,
            relativeFolderPath = "Folder",
            expectCopySuccess = false,
            expectMoveSuccess = true,
        )

        // Case: Copy or move to top-level directory when file operation service proxy fails.
        testCopyOrMoveToHomeScreen(
            isCopyToTempDirSuccessful = false,
            relativeFolderPath = null,
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )

        // Case: Copy or move to sub-directory when file operation service proxy fails.
        testCopyOrMoveToHomeScreen(
            isCopyToTempDirSuccessful = false,
            relativeFolderPath = "Folder",
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )

        // Case: Copy or move to top-level directory when media store update fails.
        testCopyOrMoveToHomeScreen(
            isMoveFromTempDirSuccessful = false,
            relativeFolderPath = null,
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )

        // Case: Copy or move to sub-directory when media store update fails.
        testCopyOrMoveToHomeScreen(
            isMoveFromTempDirSuccessful = false,
            relativeFolderPath = "Folder",
            expectCopySuccess = false,
            expectMoveSuccess = false,
        )
    }

    private fun testCopyOrMoveToHomeScreen(
        isFileOperationServiceProxyEnabled: Boolean = true,
        isCopyToTempDirSuccessful: Boolean = true,
        isMoveFromTempDirSuccessful: Boolean = true,
        isTempDirCreationSuccessful: Boolean = true,
        metaState: Int? = null,
        relativeFolderPath: String?,
        expectCopySuccess: Boolean,
        expectMoveSuccess: Boolean,
    ) {
        val relativePath = "$HOME_SCREEN_FOLDER_RELATIVE_PATH${relativeFolderPath ?: ""}"

        val espUri = createExternalPrimaryStorageProviderUri("relativePath", "1")
        val usbUri = createExternalStorageProviderUri("usb", "relativePath", "2")
        val mediaStoreUri = createExternalPrimaryMediaStoreUri(3L)
        val mediaStoreUriResolvedFromEsp = createExternalPrimaryMediaStoreUri(4L)
        val mediaStoreUriResolvedFromUsb = createExternalPrimaryMediaStoreUri(5L)
        val mediaStoreFolderUri = createExternalPrimaryMediaStoreUri(6L)
        val contentUri = createTestUri(scheme = "content", id = "7")

        // Mock file operation service proxy enablement.
        with(fileOperationServiceProxy) {
            whenever(isEnabled).thenReturn(isFileOperationServiceProxyEnabled)
            if (isFileOperationServiceProxyEnabled) {
                whenever(isHomeScreenSupportedDestinationUntrusted(anyOrNull())).thenReturn(true)
            }
        }

        // Mock attempts to create temp directory.
        val tempDirs = mutableListOf<File>()
        val tempDirNames = mutableSetOf<String>()
        whenever(fileFactory.create(isTempDir())).thenAnswer { invocation ->
            mock<File> {
                    on { isDirectory } doReturn true
                    on { mkdirs() } doReturn isTempDirCreationSuccessful
                    on { name } doReturn File(invocation.getArgument<String>(0)).name
                }
                .also { tempDir ->
                    tempDirs.add(tempDir)
                    tempDirNames.add(tempDir.name)
                }
        }

        // Mock attempts to copy or move to temp directory.
        val tempDirUris = mutableMapOf<Uri, Uri>()
        whenever(
                fileOperationServiceProxy.copyOrMoveToHomeScreen(
                    eq(COPY_OR_MOVE),
                    any(),
                    argThat(tempDirNames::contains),
                    eq(relativeFolderPath ?: ""),
                    eq(metaState),
                )
            )
            .thenAnswer {
                val uriList = it.getArgument<List<Uri>>(1)
                List(uriList.size) { index ->
                    when (isCopyToTempDirSuccessful) {
                        false -> CompletableFuture.completedFuture<Uri>(null)
                        true -> {
                            val uri = uriList[index]
                            CompletableFuture.completedFuture(
                                tempDirUris.supplyIfAbsent(uri) {
                                    val id = System.identityHashCode(uri).toLong()
                                    createExternalPrimaryMediaStoreUri(id)
                                }
                            )
                        }
                    }
                }
            }

        // Mock attempts to resolve media store URIs.
        mediaStore
            .whenever { MediaStore.getMediaUri(eq(context), any()) }
            .thenAnswer { invocation ->
                when (invocation.getArgument<Uri>(1)) {
                    espUri -> mediaStoreUriResolvedFromEsp
                    usbUri -> mediaStoreUriResolvedFromUsb
                    mediaStoreUri -> mediaStoreUri
                    mediaStoreUriResolvedFromEsp -> mediaStoreUriResolvedFromEsp
                    mediaStoreUriResolvedFromUsb -> mediaStoreUriResolvedFromUsb
                    mediaStoreFolderUri -> mediaStoreFolderUri
                    else -> null
                }
            }

        // Mock attempts to resolve a media store URI.
        val path = "/storage/emulated/0/Download"
        whenever(contentResolver.query(any(), any(), isNull(), isNull(), isNull(), isNull()))
            .thenAnswer { invocation ->
                val answer = cursorOf(DISPLAY_NAME, MIME_TYPE, DATA)
                val uri = invocation.getArgument<Uri>(0)
                val id = ContentUris.parseId(uri)
                when (uri) {
                    mediaStoreFolderUri -> answer.addRow(arrayOf("Folder", null, "$path/Folder"))
                    else -> answer.addRow(arrayOf("File\\ $id.png", "image/png", "$path/File/$id"))
                }
                return@thenAnswer answer
            }
        whenever(fileFactory.create(startsWith(path))).thenAnswer { invocation ->
            val file = mock<File>()
            val isDirectory = invocation.getArgument<String>(0) == "$path/Folder"
            whenever(file.exists()).thenReturn(true)
            whenever(file.isDirectory).thenReturn(isDirectory)
            file
        }

        // Mock attempts to update media store.
        whenever(
                contentResolver.update(
                    /*uri=*/ any(),
                    /*values=*/ any(),
                    /*where=*/ eq("$RELATIVE_PATH != ?"),
                    /*selectionArgs=*/ eq(arrayOf(relativePath)),
                )
            )
            .thenAnswer { invocation ->
                when (val uri = invocation.getArgument<Uri>(0)) {
                    mediaStoreUri,
                    mediaStoreUriResolvedFromEsp,
                    mediaStoreUriResolvedFromUsb -> {
                        assertThat(invocation.getArgument<ContentValues>(1))
                            .isEqualTo(ContentValues().apply { put(RELATIVE_PATH, relativePath) })
                        1
                    }
                    mediaStoreFolderUri -> {
                        assertThat(invocation.getArgument<ContentValues>(1))
                            .isEqualTo(
                                ContentValues().apply {
                                    put(MIME_TYPE, MIME_TYPE_DIR)
                                    put(RELATIVE_PATH, relativePath)
                                }
                            )
                        1
                    }
                    else -> {
                        if (!tempDirUris.containsValue(uri)) throw RuntimeException()
                        if (isMoveFromTempDirSuccessful) 1 else 0
                    }
                }
            }

        // Init [provider].
        clearInvocations(context, contentResolver)
        provider = createProvider()
        clearInvocations(executorService)

        // Cache updates.
        val updates = mutableListOf<HomeScreenFilesUpdate>()
        val updatesStream = provider.updates.forEach(Runnable::run, updates::add)

        data class TestCase(val uri: Uri, val expectSuccess: Boolean)
        val expectSuccessByUri = buildList {
            addAll(
                listOf(
                    TestCase(espUri, expectMoveSuccess),
                    TestCase(usbUri, expectCopySuccess),
                    TestCase(mediaStoreUri, expectMoveSuccess),
                    TestCase(mediaStoreFolderUri, expectMoveSuccess),
                    TestCase(contentUri, expectCopySuccess),
                )
            )
            // NOTE: Overlapping move attempts for a given URI are disallowed when the file
            // operation service is not being used. Explicitly test that case.
            if (!isFileOperationServiceProxyEnabled) {
                add(TestCase(mediaStoreUri, expectSuccess = false))
            }
        }

        // Mock item ID generation.
        val nextItemId = AtomicInteger(1)
        val generatedItemIds = mutableListOf<Int>()
        whenever(modelDbController.generateNewItemId()).thenAnswer {
            nextItemId.getAndIncrement().also(generatedItemIds::add)
        }

        // Create extras for each URI.
        // Note: We explicitly test both with and without placeholders.
        val extrasByUri: MutableMap<Uri, HomeScreenFilesUpdate.Extras> =
            expectSuccessByUri
                .map(TestCase::uri)
                .distinct()
                .mapIndexed { index, uri ->
                    uri to
                        HomeScreenFilesUpdate.Extras.builder()
                            .createPlaceholder(index == 0)
                            .placeholderItemId(
                                if (index != 0 && index % 2 == 0) nextItemId.getAndIncrement()
                                else ItemInfo.NO_ID
                            )
                            .build()
                }
                .toMap()
                .toMutableMap()

        // Attempt to copy or move URIs to home screen.
        assertEquals(
            expectSuccessByUri.map(TestCase::expectSuccess),
            provider
                .copyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    expectSuccessByUri.map { it.uri to extrasByUri.getValue(it.uri) },
                    relativeFolderPath,
                    metaState,
                )
                .map(CompletableFuture<Boolean>::get)
                .also { orderedExecutorServiceRunnableList.executeAllAndClear() },
        )

        // NOTE: Copies/moves are only attempted when temp dir creation succeeds.
        val expectedCopyOrMoveAttempts =
            if (isFileOperationServiceProxyEnabled && isTempDirCreationSuccessful) {
                expectSuccessByUri.size
            } else {
                0
            }

        // NOTE: Temp dir creation is only attempted when delegating to the file operation service.
        val expectedCreateTempDirAttempts = if (isFileOperationServiceProxyEnabled) 1 else 0

        // NOTE: Temp dir deletion is only attempted when temp dir creation succeeds.
        val expectedDeleteTempDirAttempts = if (expectedCopyOrMoveAttempts > 0) 1 else 0

        // NOTE: Placeholder creation is triggered by extras.
        val expectedPlaceholderCreations =
            if (expectedCopyOrMoveAttempts > 0) {
                expectSuccessByUri
                    .map(TestCase::uri)
                    .map(extrasByUri::getValue)
                    .count(HomeScreenFilesUpdate.Extras::createPlaceholder)
            } else {
                0
            }

        // NOTE: Placeholder updates are triggered by extras.
        val expectedPlaceholderUpdates =
            if (expectedCopyOrMoveAttempts > 0) {
                expectSuccessByUri.map(TestCase::uri).map(extrasByUri::getValue).count {
                    it.createPlaceholder || it.placeholderItemId != ItemInfo.NO_ID
                }
            } else {
                0
            }

        // NOTE: Incremental updates are dispatched only when copying/moving succeeds.
        val expectedIncrementalUpdates =
            if (expectedCopyOrMoveAttempts > 0) expectSuccessByUri.count(TestCase::expectSuccess)
            else 0

        val expectedInvocations =
            if (isFileOperationServiceProxyEnabled) {
                expectedCopyOrMoveAttempts +
                    expectedCreateTempDirAttempts +
                    expectedDeleteTempDirAttempts +
                    expectedPlaceholderUpdates +
                    expectedIncrementalUpdates
            } else {
                1
            }

        // Verify expected number of [executorService] interactions. If the count is greater than
        // expected, that implies there is a nested execution which could result in deadlock.
        verify(executorService, times(expectedInvocations)).execute(any())
        verifyNoMoreInteractions(executorService)

        // Verify placeholder creation.
        if (expectedPlaceholderCreations > 0) {
            expectSuccessByUri
                .filter { testCase ->
                    var extras = extrasByUri.getValue(testCase.uri)
                    if (!extras.createPlaceholder) return@filter false

                    val itemId = generatedItemIds.removeFirst()
                    extras = extras.copy(createPlaceholder = false, placeholderItemId = itemId)
                    extrasByUri[testCase.uri] = extras

                    return@filter true
                }
                .forEach { testCase ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get().keys).isEqualTo(setOf(testCase.uri))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(testCase.uri))
                    }
                }
        }

        // Verify placeholder updates.
        if (expectedPlaceholderUpdates > 0) {
            expectSuccessByUri
                .filter { testCase ->
                    val extras = extrasByUri.getValue(testCase.uri)
                    extras.placeholderItemId != ItemInfo.NO_ID
                }
                .forEach { testCase ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get().keys).isEqualTo(setOf(testCase.uri))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(testCase.uri))
                    }
                }
        }

        // Verify incremental updates.
        if (expectedIncrementalUpdates > 0) {
            expectSuccessByUri.filter(TestCase::expectSuccess).map(TestCase::uri).forEach { uri ->
                with(updates.removeFirst(HomeScreenFilesUpdate::isIncrementalUpdate)) {
                    val tempDirUri = tempDirUris.getValue(uri)
                    assertThat(isIncrementalUpdate).isTrue()
                    assertThat(filesByUri.get().keys).isEqualTo(setOf(tempDirUri))
                    assertThat(extras).isEqualTo(extrasByUri.getValue(uri))
                }
            }
        }

        // Verify placeholder removal.
        if (expectedCopyOrMoveAttempts > 0) {
            expectSuccessByUri
                .map(TestCase::uri)
                .filter { uri -> extrasByUri.getValue(uri).placeholderItemId != ItemInfo.NO_ID }
                .forEach { uri ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get()).isEqualTo(mapOf(uri to null))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(uri))
                    }
                }
        }

        // Verify extras propagation.
        if (!isFileOperationServiceProxyEnabled) {
            val contentObserver = captureContentObserver()
            expectSuccessByUri.filter(TestCase::expectSuccess).map(TestCase::uri).forEach { uri ->
                val mediaStoreUri = MediaStore.getMediaUri(context, uri)
                contentObserver.dispatchChange(false, mediaStoreUri, NOTIFY_UPDATE)
                orderedExecutorServiceRunnableList.executeAllAndClear()
                with(updates.removeFirst()) {
                    assertThat(isIncrementalUpdate).isTrue()
                    assertThat(extras).isEqualTo(extrasByUri.getValue(uri))
                }
            }
        }

        // Verify delete attempts.
        if (expectedDeleteTempDirAttempts > 0) {
            assertThat(tempDirs.size).isEqualTo(1)
            verify(tempDirs.first()).delete()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)
    fun testCopyOrMoveToHomeScreenWithMaxBatchSizeExceeded() {
        assertEquals(
            List(MAX_BATCH_SIZE + 1) { false },
            provider
                .copyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1).map { uri ->
                        uri to mock<HomeScreenFilesUpdate.Extras>()
                    },
                    relativeFolderPath = null,
                    metaState = null,
                )
                .map(CompletableFuture<Boolean>::get),
        )
        assertEquals(
            List(MAX_BATCH_SIZE + 1) { false },
            provider
                .copyOrMoveToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1).map { uri ->
                        uri to mock<HomeScreenFilesUpdate.Extras>()
                    },
                    "relativeFolderPath",
                    metaState = null,
                )
                .map(CompletableFuture<Boolean>::get),
        )
    }

    @Test
    fun testCanCopyToHomeScreen() {
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = false,
            perfMitigationsEnabled = false,
            supportedDestination = true,
        )
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = false,
            supportedDestination = true,
        )
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = false,
            supportedDestination = false,
        )
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = false,
            perfMitigationsEnabled = true,
            supportedDestination = true,
        )
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = true,
            supportedDestination = true,
        )
        testCanCopyToHomeScreen(
            fileOperationServiceProxyEnabled = true,
            perfMitigationsEnabled = true,
            supportedDestination = false,
        )
    }

    private fun testCanCopyToHomeScreen(
        fileOperationServiceProxyEnabled: Boolean,
        perfMitigationsEnabled: Boolean,
        supportedDestination: Boolean,
    ) {
        flagsRule.setFlags(perfMitigationsEnabled, FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)

        with(fileOperationServiceProxy) {
            whenever(isEnabled).thenReturn(fileOperationServiceProxyEnabled)
            whenever(isHomeScreenSupportedDestinationUntrusted(anyOrNull()))
                .thenReturn(supportedDestination)
        }

        val espUri = createExternalPrimaryStorageProviderUri("relativePath", "1")
        val usbUri = createExternalStorageProviderUri("usb", "relativePath", "2")
        val mediaStoreUri = createExternalPrimaryMediaStoreUri(3L)
        val contentUri = createTestUri(scheme = "content", id = "4")
        val webUri = createTestUri(scheme = "https", id = "5")

        // Case: Provider-level support.
        assertThat(provider.canCopyToHomeScreen()).isEqualTo(fileOperationServiceProxyEnabled)

        // Case: Absent/empty URI list.
        assertEquals(FALSE_EMPTY_BATCH, provider.canCopyToHomeScreen(mock(), null))
        assertEquals(FALSE_EMPTY_BATCH, provider.canCopyToHomeScreen(mock(), emptyList()))

        // Case: Unsupported URI list.
        assertThat(provider.canCopyToHomeScreen(mock(), listOf(webUri)))
            .isEqualTo(
                if (!supportedDestination) FALSE_UNSUPPORTED_DESTINATION
                else FALSE_UNSUPPORTED_SOURCE
            )

        // Case: Copyable URI list.
        assertThat(
                provider.canCopyToHomeScreen(
                    mock<ClipDescription>(),
                    listOf(espUri, usbUri, mediaStoreUri, contentUri),
                )
            )
            .isEqualTo(
                when {
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    fileOperationServiceProxyEnabled -> TRUE
                    else -> FALSE_UNSUPPORTED_SOURCE
                }
            )

        // Case: Max batch size URI list.
        assertThat(
                provider.canCopyToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE),
                )
            )
            .isEqualTo(
                when {
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    fileOperationServiceProxyEnabled -> TRUE
                    else -> FALSE_UNSUPPORTED_SOURCE
                }
            )

        // Case: Max batch size exceeded URI list.
        assertThat(
                provider.canCopyToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1),
                )
            )
            .isEqualTo(
                when {
                    perfMitigationsEnabled -> FALSE_MAX_BATCH_SIZE_EXCEEDED
                    !supportedDestination -> FALSE_UNSUPPORTED_DESTINATION
                    fileOperationServiceProxyEnabled -> TRUE
                    else -> FALSE_UNSUPPORTED_SOURCE
                }
            )
    }

    @Test
    fun testCopyToHomeScreen() {
        // Case: Copy to top-level directory succeeds.
        testCopyToHomeScreen(relativeFolderPath = null, expectSuccess = true)

        // Case: Copy to sub-directory succeeds.
        testCopyToHomeScreen(relativeFolderPath = "Folder", expectSuccess = true)

        // Case: Copy to top-level directory when temp directory creation fails.
        testCopyToHomeScreen(
            isTempDirCreationSuccessful = false,
            relativeFolderPath = null,
            expectSuccess = false,
        )

        // Case: Copy to sub-directory when temp directory creation fails.
        testCopyToHomeScreen(
            isTempDirCreationSuccessful = false,
            relativeFolderPath = "Folder",
            expectSuccess = false,
        )

        // Case: Copy to top-level directory when file operation service proxy is disabled.
        testCopyToHomeScreen(
            isFileOperationServiceProxyEnabled = false,
            relativeFolderPath = null,
            expectSuccess = false,
        )

        // Case: Copy to sub-directory when file operation service proxy is disabled.
        testCopyToHomeScreen(
            isFileOperationServiceProxyEnabled = false,
            relativeFolderPath = "Folder",
            expectSuccess = false,
        )

        // Case: Copy to top-level directory when file operation service proxy fails.
        testCopyToHomeScreen(
            isCopyToTempDirSuccessful = false,
            relativeFolderPath = null,
            expectSuccess = false,
        )

        // Case: Copy to sub-directory when file operation service proxy fails.
        testCopyToHomeScreen(
            isCopyToTempDirSuccessful = false,
            relativeFolderPath = "Folder",
            expectSuccess = false,
        )

        // Case: Copy to top-level directory when media store update fails.
        testCopyToHomeScreen(
            isMoveFromTempDirSuccessful = false,
            relativeFolderPath = null,
            expectSuccess = false,
        )

        // Case: Copy to sub-directory when media store update fails.
        testCopyToHomeScreen(
            isMoveFromTempDirSuccessful = false,
            relativeFolderPath = "Folder",
            expectSuccess = false,
        )

        // Case: Copy to top-level directory when including unsupported sources.
        testCopyToHomeScreen(
            includeUnsupportedSources = true,
            relativeFolderPath = null,
            expectSuccess = false,
        )

        // Case: Copy to sub-directory when including unsupported sources.
        testCopyToHomeScreen(
            includeUnsupportedSources = true,
            relativeFolderPath = "Folder",
            expectSuccess = false,
        )
    }

    private fun testCopyToHomeScreen(
        includeUnsupportedSources: Boolean = false,
        isFileOperationServiceProxyEnabled: Boolean = true,
        isCopyToTempDirSuccessful: Boolean = true,
        isMoveFromTempDirSuccessful: Boolean = true,
        isTempDirCreationSuccessful: Boolean = true,
        relativeFolderPath: String?,
        expectSuccess: Boolean,
    ) {
        val relativePath = "$HOME_SCREEN_FOLDER_RELATIVE_PATH${relativeFolderPath ?: ""}"

        // Mock file operation service proxy enablement.
        with(fileOperationServiceProxy) {
            whenever(isEnabled).thenReturn(isFileOperationServiceProxyEnabled)
            whenever(isHomeScreenSupportedDestinationUntrusted(anyOrNull())).thenReturn(true)
        }

        // Mock attempts to create temp directory.
        val tempDirs = mutableListOf<File>()
        val tempDirNames = mutableSetOf<String>()
        whenever(fileFactory.create(isTempDir())).thenAnswer { invocation ->
            mock<File> {
                    on { isDirectory } doReturn true
                    on { mkdirs() } doReturn isTempDirCreationSuccessful
                    on { name } doReturn File(invocation.getArgument<String>(0)).name
                }
                .also { tempDir ->
                    tempDirs.add(tempDir)
                    tempDirNames.add(tempDir.name)
                }
        }

        // Mock attempts to copy to temp directory.
        val tempDirUris = mutableMapOf<Uri, Uri>()
        whenever(
                fileOperationServiceProxy.copyOrMoveToHomeScreen(
                    eq(COPY),
                    any(),
                    argThat(tempDirNames::contains),
                    eq(relativeFolderPath ?: ""),
                    isNull(),
                )
            )
            .thenAnswer {
                val uriList = it.getArgument<List<Uri>>(1)
                List(uriList.size) { index ->
                    when (isCopyToTempDirSuccessful) {
                        false -> CompletableFuture.completedFuture<Uri>(null)
                        true -> {
                            val uri = uriList[index]
                            CompletableFuture.completedFuture(
                                tempDirUris.supplyIfAbsent(uri) {
                                    val id = System.identityHashCode(uri).toLong()
                                    createExternalPrimaryMediaStoreUri(id)
                                }
                            )
                        }
                    }
                }
            }

        // Mock attempts to resolve media store URIs.
        val mediaStoreUris = mutableMapOf<Uri, Uri>()
        mediaStore
            .whenever { MediaStore.getMediaUri(eq(context), any()) }
            .thenAnswer { invocation ->
                val uri = invocation.getArgument<Uri>(1)
                when {
                    uri.authority == MediaStore.AUTHORITY -> uri
                    else ->
                        mediaStoreUris.supplyIfAbsent(uri) {
                            val id = System.identityHashCode(uri).toLong()
                            createExternalPrimaryMediaStoreUri(id)
                        }
                }
            }

        // Mock attempts to query media store URIs.
        whenever(contentResolver.query(any(), any(), isNull(), isNull(), isNull(), isNull()))
            .thenAnswer { invocation ->
                val uri = invocation.getArgument<Uri>(0)
                val id = System.identityHashCode(uri).toLong()
                cursorOf(DISPLAY_NAME, MIME_TYPE, DATA).apply {
                    addRow(arrayOf("displayName$id", "mimeType$id", "data$id"))
                }
            }

        // Mock attempts to move from temp directory.
        whenever(
                contentResolver.update(
                    /*uri=*/ any(),
                    /*values=*/ any(),
                    /*where=*/ eq("$RELATIVE_PATH != ?"),
                    /*selectionArgs=*/ eq(arrayOf(relativePath)),
                )
            )
            .thenReturn(if (isMoveFromTempDirSuccessful) 1 else 0)

        // Init [provider].
        clearInvocations(context, contentResolver)
        provider = createProvider()
        clearInvocations(executorService)

        // Cache updates.
        val updates = mutableListOf<HomeScreenFilesUpdate>()
        val updatesStream = provider.updates.forEach(Runnable::run, updates::add)

        // NOTE: Only content URIs can be copied to home screen.
        data class TestCase(val uri: Uri, val expectAttempt: Boolean, val expectSuccess: Boolean)
        val expectAttempt =
            isFileOperationServiceProxyEnabled &&
                isTempDirCreationSuccessful &&
                !includeUnsupportedSources
        val expectSuccessByUri = buildList {
            addAll(
                listOf(
                    TestCase(createExternalPrimaryMediaStoreUri(1L), expectAttempt, expectSuccess),
                    TestCase(
                        createExternalPrimaryStorageProviderUri("path", "2"),
                        expectAttempt,
                        expectSuccess,
                    ),
                    TestCase(
                        createExternalStorageProviderUri("usb", "path", "3"),
                        expectAttempt,
                        expectSuccess,
                    ),
                    TestCase(
                        createTestUri(scheme = "content", id = "4"),
                        expectAttempt,
                        expectSuccess,
                    ),
                )
            )
            if (includeUnsupportedSources) {
                addAll(
                    listOf(
                        TestCase(
                            createTestUri(scheme = "file", id = "5"),
                            expectAttempt = false,
                            expectSuccess = false,
                        ),
                        TestCase(
                            createTestUri(scheme = "https", id = "6"),
                            expectAttempt = false,
                            expectSuccess = false,
                        ),
                    )
                )
            }
        }

        // Mock item ID generation.
        val nextItemId = AtomicInteger(1)
        val generatedItemIds = mutableListOf<Int>()
        whenever(modelDbController.generateNewItemId()).thenAnswer {
            nextItemId.getAndIncrement().also(generatedItemIds::add)
        }

        // Create extras for each URI.
        // Note: We explicitly test both with and without placeholders.
        val extrasByUri: MutableMap<Uri, HomeScreenFilesUpdate.Extras> =
            expectSuccessByUri
                .map(TestCase::uri)
                .distinct()
                .mapIndexed { index, uri ->
                    uri to
                        HomeScreenFilesUpdate.Extras.builder()
                            .createPlaceholder(index == 0)
                            .placeholderItemId(
                                if (index != 0 && index % 2 == 0) nextItemId.getAndIncrement()
                                else ItemInfo.NO_ID
                            )
                            .build()
                }
                .toMap()
                .toMutableMap()

        // Attempt to copy URIs to home screen.
        assertEquals(
            expectSuccessByUri.map(TestCase::expectSuccess),
            provider
                .copyToHomeScreen(
                    mock<ClipDescription>(),
                    expectSuccessByUri.map { it.uri to extrasByUri.getValue(it.uri) },
                    relativeFolderPath,
                )
                .map(CompletableFuture<Boolean>::get)
                .also { orderedExecutorServiceRunnableList.executeAllAndClear() },
        )

        // NOTE: Copies are only attempted when temp dir creation succeeds.
        val expectedCopyAttempts = expectSuccessByUri.count(TestCase::expectAttempt)

        // NOTE: Temp dir creation is only attempted when delegating to the file operation service
        // and the copy operation is supported for all sources.
        val expectedCreateTempDirAttempts =
            if (isFileOperationServiceProxyEnabled && !includeUnsupportedSources) 1 else 0

        // NOTE: Temp dir deletion is only attempted when temp dir creation succeeds.
        val expectedDeleteTempDirAttempts = if (expectedCopyAttempts > 0) 1 else 0

        // NOTE: Placeholder creation is triggered by extras.
        val expectedPlaceholderCreations =
            expectSuccessByUri
                .filter(TestCase::expectAttempt)
                .map(TestCase::uri)
                .map(extrasByUri::getValue)
                .count(HomeScreenFilesUpdate.Extras::createPlaceholder)

        // NOTE: Placeholder updates are triggered by extras.
        val expectedPlaceholderUpdates =
            expectSuccessByUri
                .filter(TestCase::expectAttempt)
                .map(TestCase::uri)
                .map(extrasByUri::getValue)
                .count { it.createPlaceholder || it.placeholderItemId != ItemInfo.NO_ID }

        // NOTE: Incremental updates are dispatched only when copying succeeds.
        val expectedIncrementalUpdates = expectSuccessByUri.count(TestCase::expectSuccess)

        val expectedInvocations =
            expectedCopyAttempts +
                expectedCreateTempDirAttempts +
                expectedDeleteTempDirAttempts +
                expectedPlaceholderUpdates +
                expectedIncrementalUpdates

        // Verify expected number of [executorService] interactions. If the count is greater than
        // expected, that implies there is a nested execution which could result in deadlock.
        verify(executorService, times(expectedInvocations)).execute(any())
        verifyNoMoreInteractions(executorService)

        // Verify placeholder creation.
        if (expectedPlaceholderCreations > 0) {
            expectSuccessByUri
                .filter { testCase ->
                    if (!testCase.expectAttempt) return@filter false
                    var extras = extrasByUri.getValue(testCase.uri)
                    if (!extras.createPlaceholder) return@filter false

                    val itemId = generatedItemIds.removeFirst()
                    extras = extras.copy(createPlaceholder = false, placeholderItemId = itemId)
                    extrasByUri[testCase.uri] = extras

                    return@filter true
                }
                .forEach { testCase ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get().keys).isEqualTo(setOf(testCase.uri))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(testCase.uri))
                    }
                }
        }

        // Verify placeholder updates.
        if (expectedPlaceholderUpdates > 0) {
            expectSuccessByUri
                .filter { testCase ->
                    if (!testCase.expectAttempt) return@filter false
                    val extras = extrasByUri.getValue(testCase.uri)
                    extras.placeholderItemId != ItemInfo.NO_ID
                }
                .forEach { testCase ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get().keys).isEqualTo(setOf(testCase.uri))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(testCase.uri))
                    }
                }
        }

        // Verify incremental updates.
        if (expectedIncrementalUpdates > 0) {
            expectSuccessByUri.filter(TestCase::expectSuccess).map(TestCase::uri).forEach { uri ->
                with(updates.removeFirst(HomeScreenFilesUpdate::isIncrementalUpdate)) {
                    val tempDirUri = tempDirUris.getValue(uri)
                    assertThat(isIncrementalUpdate).isTrue()
                    assertThat(filesByUri.get().keys).isEqualTo(setOf(tempDirUri))
                    assertThat(extras).isEqualTo(extrasByUri.getValue(uri))
                }
            }
        }

        // Verify placeholder removal.
        if (expectedCopyAttempts > 0) {
            expectSuccessByUri
                .filter(TestCase::expectAttempt)
                .map(TestCase::uri)
                .filter { uri -> extrasByUri.getValue(uri).placeholderItemId != ItemInfo.NO_ID }
                .forEach { uri ->
                    with(updates.removeFirst()) {
                        assertThat(isPlaceholderUpdate).isTrue()
                        assertThat(filesByUri.get()).isEqualTo(mapOf(uri to null))
                        assertThat(extras).isEqualTo(extrasByUri.getValue(uri))
                    }
                }
        }

        // Verify delete attempts.
        if (expectedDeleteTempDirAttempts > 0) {
            assertThat(tempDirs.size).isEqualTo(1)
            verify(tempDirs.first()).delete()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_PERF_MITIGATIONS)
    fun testCopyToHomeScreenWithMaxBatchSizeExceeded() {
        whenever(fileOperationServiceProxy.isEnabled).thenReturn(true)

        assertEquals(
            List(MAX_BATCH_SIZE + 1) { false },
            provider
                .copyToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1).map { uri ->
                        uri to mock<HomeScreenFilesUpdate.Extras>()
                    },
                    relativeFolderPath = null,
                )
                .map(CompletableFuture<Boolean>::get),
        )

        assertEquals(
            List(MAX_BATCH_SIZE + 1) { false },
            provider
                .copyToHomeScreen(
                    mock<ClipDescription>(),
                    createExternalPrimaryMediaStoreUriList(MAX_BATCH_SIZE + 1).map { uri ->
                        uri to mock<HomeScreenFilesUpdate.Extras>()
                    },
                    "relativeFolderPath",
                )
                .map(CompletableFuture<Boolean>::get),
        )
    }

    @Test
    fun testMoveToTrash() {
        testMoveToTrash(expectSuccess = true)
    }

    @Test
    fun testMoveToTrashWhenContentProviderThrowsException() {
        testMoveToTrash(contentProviderThrowsException = true, expectSuccess = false)
    }

    private fun testMoveToTrash(
        expectSuccess: Boolean,
        contentProviderThrowsException: Boolean = false,
    ) {
        val basePath = "${externalStorageDirectory.path}/Home screen"
        val filename = "file.png"
        val originalPath = "$basePath/$filename"
        val trashPath = "$basePath/.trash/$filename"

        // Mock attempts to move file to trash.
        mediaStore
            .whenever { MediaStore.trashFile(eq(contentResolver), eq(originalPath)) }
            .apply {
                when (contentProviderThrowsException) {
                    true -> thenThrow(RuntimeException())
                    false -> thenReturn(trashPath)
                }
            }

        // Attempt to move file to trash.
        assertThat(provider.moveToTrash(filename).get())
            .isEqualTo(if (expectSuccess) trashPath else null)
    }

    @Test
    fun testRestoreFromTrash() {
        testRestoreFromTrash(expectSuccess = true, expectExtrasPropagation = true)
    }

    @Test
    fun testRestoreFromTrashWhenContentProviderThrowsException() {
        testRestoreFromTrash(
            contentProviderThrowsException = true,
            expectSuccess = false,
            expectExtrasPropagation = false,
        )
    }

    @Test
    fun testRestoreFromTrashWhenQueryThrowsException() {
        testRestoreFromTrash(
            queryThrowsException = true,
            expectSuccess = true,
            expectExtrasPropagation = false,
        )
    }

    @Test
    fun testRestoreFromTrashWhenQueryReturnsEmptyCursor() {
        testRestoreFromTrash(
            queryReturnsEmptyCursor = true,
            expectSuccess = true,
            expectExtrasPropagation = false,
        )
    }

    @Test
    fun testRestoreFromTrashWhenQueryReturnsNullCursor() {
        testRestoreFromTrash(
            queryReturnsNullCursor = true,
            expectSuccess = true,
            expectExtrasPropagation = false,
        )
    }

    @Test
    fun testRestoreFromTrashWhenQueryReturnsNullRow() {
        testRestoreFromTrash(
            queryReturnsNullRow = true,
            expectSuccess = true,
            expectExtrasPropagation = false,
        )
    }

    private fun testRestoreFromTrash(
        expectSuccess: Boolean,
        expectExtrasPropagation: Boolean,
        contentProviderThrowsException: Boolean = false,
        queryThrowsException: Boolean = false,
        queryReturnsEmptyCursor: Boolean = false,
        queryReturnsNullCursor: Boolean = false,
        queryReturnsNullRow: Boolean = false,
    ) {
        val basePath = "${externalStorageDirectory.path}/Home screen"
        val filename = "file.png"
        val id = 1
        val originalPath = "$basePath/$filename"
        val trashPath = "$basePath/.trash/$filename"
        val uri = Uri.parse("content://media/external_primary/file/$id")

        // Mock attempts to restore file from trash.
        mediaStore
            .whenever {
                MediaStore.restoreFileFromTrash(eq(contentResolver), eq(trashPath), isNull())
            }
            .apply {
                when (contentProviderThrowsException) {
                    true -> thenThrow(RuntimeException())
                    false -> thenReturn(originalPath)
                }
            }

        // Mock attempts to resolve a media store URI.
        whenever(
                contentResolver.query(
                    eq(Uri.parse("content://media/external_primary/file")),
                    eq(arrayOf(_ID)),
                    eq("$DATA = ?"),
                    eq(arrayOf(originalPath)),
                    isNull(),
                )
            )
            .apply {
                when (queryThrowsException) {
                    true -> thenThrow(RuntimeException())
                    false ->
                        thenReturn(
                            when {
                                queryReturnsEmptyCursor -> cursorOf(_ID)
                                queryReturnsNullCursor -> null
                                queryReturnsNullRow -> cursorOf(_ID).apply { addRow(arrayOf(null)) }
                                else -> cursorOf(_ID).apply { addRow(arrayOf(id)) }
                            }
                        )
                }
            }

        // Attempt to restore file from trash.
        val extras = mock<HomeScreenFilesUpdate.Extras>()
        assertEquals(
            expectSuccess,
            provider
                .restoreFromTrash(trashPath, extras)
                .also { orderedExecutorServiceRunnableList.executeAllAndClear() }
                .get(),
        )

        // Cache updates.
        val updates = mutableListOf<HomeScreenFilesUpdate>()
        provider.updates.forEach(Runnable::run, updates::add)

        // Verify extras propagation.
        if (expectExtrasPropagation) {
            captureContentObserver().dispatchChange(false, uri, NOTIFY_INSERT)
            orderedExecutorServiceRunnableList.executeAllAndClear()
            assertEquals(1, updates.size)
            assertEquals(extras, updates[0].extras)
        }
    }

    @Test
    fun testDeletePermanently() {
        val uri = Uri.parse("content://media/external_primary/file/1")
        provider.deletePermanently(uri)

        verify(contentResolver, times(1))
            .delete(
                eq(uri),
                eq("$RELATIVE_PATH = ? AND $IS_TRASHED = ? AND $DISPLAY_NAME NOT LIKE ?"),
                eq(arrayOf(HOME_SCREEN_FOLDER_RELATIVE_PATH, "0", ".%")),
            )
    }

    @Test
    fun testQuery() {
        val basePath = "${externalStorageDirectory.path}/Home screen"
        val expectedUri = Uri.parse("content://media/external_primary/file")
        val expectedProjection = arrayOf(_ID, DISPLAY_NAME, MIME_TYPE, DATA)

        whenever(
                contentResolver.query(
                    eq(expectedUri),
                    eq(expectedProjection),
                    any(),
                    any(),
                    isNull(),
                    isNull(),
                )
            )
            .thenAnswer {
                MatrixCursor(expectedProjection).apply {
                    addRow(arrayOf("1", "test.png", "image/png", "$basePath/test.png"))
                    addRow(arrayOf("2", "subfolder", null, "$basePath/subfolder"))
                }
            }

        val result = provider.query().get()
        assertThat(result.size).isEqualTo(2)

        val uri1 = Uri.parse("content://media/external_primary/file/1")
        assertThat(result.containsKey(uri1)).isTrue()
        assertThat(result[uri1]!!.uri).isEqualTo(uri1)
        assertThat(result[uri1]!!.displayName).isEqualTo("test.png")
        assertThat(result[uri1]!!.mimeType).isEqualTo("image/png")

        val uri2 = Uri.parse("content://media/external_primary/file/2")
        assertThat(result.containsKey(uri2)).isTrue()
        assertThat(result[uri2]!!.uri).isEqualTo(uri2)
        assertThat(result[uri2]!!.displayName).isEqualTo("subfolder")
        assertThat(result[uri2]!!.mimeType).isNull()

        verify(contentResolver, times(1))
            .query(
                eq(expectedUri),
                eq(expectedProjection),
                eq("$RELATIVE_PATH = ? AND $IS_TRASHED = ? AND $DISPLAY_NAME NOT LIKE ?"),
                eq(arrayOf(HOME_SCREEN_FOLDER_RELATIVE_PATH, "0", ".%")),
                isNull(),
                isNull(),
            )
    }

    @Test
    fun testRenameWhenUriIsNotSupported() {
        createTestUri(id = "id").also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.png",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = false,
            )
        }
    }

    @Test
    fun testRenameWhenQueryingBackingFileFails() {
        testRename(
            usingBackingFile = null,
            usingName = "Renamed.png",
            usingUpdateResult = true,
            usingUri = createExternalPrimaryMediaStoreUri(1L),
            expectSuccess = false,
        )
    }

    @Test
    fun testRenameWhenUpdateFails() {
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.png",
                usingUpdateResult = false,
                usingUri = uri,
                expectSuccess = false,
            )
        }
    }

    @Test
    fun testRenameWhenUpdateSucceeds() {
        // Case: Rename file.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.png",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename file, adding extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original",
                        mimeType = MIMETYPE_UNKNOWN,
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.txt",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename file, changing extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.txt",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename file, removing extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename folder.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original",
                        mimeType = MIME_TYPE_DIR,
                        isDirectory = true,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename folder, adding extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original",
                        mimeType = MIME_TYPE_DIR,
                        isDirectory = true,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.dir",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename folder, changing extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.dir",
                        mimeType = MIME_TYPE_DIR,
                        isDirectory = true,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.folder",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename folder, keeping extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.dir",
                        mimeType = MIME_TYPE_DIR,
                        isDirectory = true,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.dir",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }

        // Case: Rename folder, removing extension.
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.dir",
                        mimeType = MIME_TYPE_DIR,
                        isDirectory = true,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed",
                usingUpdateResult = true,
                usingUri = uri,
                expectSuccess = true,
            )
        }
    }

    @Test
    fun testRenameWhenUpdateThrows() {
        createExternalPrimaryMediaStoreUri(1L).also { uri ->
            testRename(
                usingBackingFile =
                    HomeScreenFile(
                        uri = uri,
                        displayName = "Original.png",
                        mimeType = "image/png",
                        isDirectory = false,
                        user = Process.myUserHandle(),
                    ),
                usingName = "Renamed.png",
                usingUpdateResult = null,
                usingUri = uri,
                expectSuccess = false,
            )
        }
    }

    private fun testRename(
        usingBackingFile: HomeScreenFile?,
        usingName: String,
        usingUpdateResult: Boolean?,
        usingUri: Uri,
        expectSuccess: Boolean,
    ) {
        // Mock query result.
        whenever(
                context.contentResolver.query(
                    eq(usingUri),
                    /*projection=*/ eq(arrayOf(DISPLAY_NAME, MIME_TYPE, DATA)),
                    /*selection=*/ isNull(),
                    /*selectionArgs=*/ isNull(),
                    /*sortOrder=*/ isNull(),
                    /*cancellationSignal=*/ isNull(),
                )
            )
            .thenAnswer {
                cursorOf(DISPLAY_NAME, MIME_TYPE, DATA).apply {
                    if (usingBackingFile != null) {
                        val displayName = usingBackingFile.displayName
                        val mimeType = usingBackingFile.mimeType
                        val data = "$HOME_SCREEN_FOLDER_RELATIVE_PATH/$displayName"
                        addRow(arrayOf(displayName, mimeType, data))
                    }
                }
            }

        // Mock update result.
        whenever(
                context.contentResolver.update(
                    usingUri,
                    ContentValues().apply {
                        put(DISPLAY_NAME, usingName)
                        if (usingBackingFile?.isDirectory == true) {
                            put(MIME_TYPE, MIME_TYPE_DIR)
                        } else {
                            MimeTypeMap.getSingleton()
                                .getMimeTypeFromExtension(File(usingName).extension)
                                .run { put(MIME_TYPE, this ?: MIMETYPE_UNKNOWN) }
                        }
                    },
                    /*where=*/ "$RELATIVE_PATH == ?",
                    /*selectionArgs=*/ arrayOf(HOME_SCREEN_FOLDER_RELATIVE_PATH),
                )
            )
            .apply {
                when (usingUpdateResult) {
                    true -> thenReturn(1)
                    false -> thenReturn(0)
                    else -> thenThrow(RuntimeException())
                }
            }

        // Init [provider].
        clearInvocations(context, contentResolver)
        provider = createProvider()
        clearInvocations(executorService)

        // Perform rename.
        assertEquals(expectSuccess, provider.rename(usingUri, usingName).get())

        // Verify expected number of [executorService] interactions. If the count is greater than
        // expected, that implies there is a nested execution which could result in deadlock.
        verify(executorService, times(1)).execute(any())
        verifyNoMoreInteractions(executorService)
    }

    @Test
    fun testNotifiesUpdateCallback() {
        val expectedData = "/storage/emulated/0/Desktop/test.png"
        val expectedDisplayName = "NEW_test.png"
        val expectedMimeType = "image/png"
        val expectedUri = Uri.parse("content://media/external_primary/file/1")

        whenever(contentResolver.query(eq(expectedUri), any(), any(), any(), isNull(), isNull()))
            .thenAnswer {
                cursorOf(DISPLAY_NAME, MIME_TYPE, DATA).apply {
                    addRow(arrayOf(expectedDisplayName, expectedMimeType, expectedData))
                }
            }

        val callback = mock<(HomeScreenFilesUpdate) -> Unit>()
        val unregisterCallback = provider.updates.forEach(Runnable::run) { callback(it) }
        val underlyingContentObserver = captureContentObserver()

        // NOTE: File updates are run asynchronously via the ordered executor service.
        underlyingContentObserver.dispatchChange(false, expectedUri, NOTIFY_INSERT)
        verify(callback, never()).invoke(anyOrNull())

        val expectedIsDirectory = false
        val expectedUser = Process.myUserHandle()
        val expectedFile =
            HomeScreenFile(
                expectedUri,
                expectedDisplayName,
                expectedMimeType,
                expectedIsDirectory,
                expectedUser,
            )

        orderedExecutorServiceRunnableList.executeAllAndClear()
        verify(callback, times(1))
            .invoke(
                argThat {
                    filesByUri.get() == mapOf(expectedUri to expectedFile) &&
                        !isDelayedInit &&
                        user == expectedUser
                }
            )

        context.appComponent.daggerSingletonTracker.close()
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(contentResolver, times(1)).unregisterContentObserver(underlyingContentObserver)

        unregisterCallback.close()
    }

    private fun captureContentObserver() =
        argumentCaptor<ContentObserver>().let { contentObserver ->
            verify(contentResolver, times(1))
                .registerContentObserver(
                    eq(Uri.parse("content://media/external_primary/file")),
                    eq(true),
                    contentObserver.capture(),
                )
            contentObserver.firstValue
        }

    private fun cursorOf(vararg columnNames: String) = MatrixCursor(arrayOf(*columnNames))

    private fun createExternalPrimaryMediaStoreUri(id: Long) =
        MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY, id)

    private fun createExternalPrimaryMediaStoreUriList(size: Int) =
        List(size) { index -> createExternalPrimaryMediaStoreUri(id = index.toLong()) }

    private fun createExternalPrimaryStorageProviderUri(relativePath: String, displayName: String) =
        createExternalStorageProviderUri(
            DocumentsContract.EXTERNAL_STORAGE_PRIMARY_EMULATED_ROOT_ID,
            relativePath,
            displayName,
        )

    private fun createExternalStorageProviderUri(
        rootId: String,
        relativePath: String,
        displayName: String,
    ) =
        DocumentsContract.buildDocumentUri(
            /*authority=*/ EXTERNAL_STORAGE_PROVIDER_AUTHORITY,
            /*documentId=*/ "$rootId:$relativePath%3F$displayName",
        )

    private fun createFiles(
        fileCount: Int = 0,
        tempFileCount: Int = 0,
        emptyDirCount: Int = 0,
        emptyTempDirCount: Int = 0,
        populatedDirCount: Int = 0,
        populatedTempDirCount: Int = 0,
    ) =
        object {
            val fileList =
                List(fileCount) { index ->
                    mock<File> {
                        on { delete() } doReturn true
                        on { isDirectory } doReturn false
                        on { name } doReturn "file$index"
                    }
                }

            val tempFileList =
                List(tempFileCount) { index ->
                    mock<File> {
                        on { delete() } doReturn true
                        on { isDirectory } doReturn false
                        on { name } doReturn ".tmpfile$index"
                    }
                }

            val emptyDirList =
                List(emptyDirCount) { index ->
                    mock<File> {
                        on { delete() } doReturn true
                        on { isDirectory } doReturn true
                        on { name } doReturn "folder$index"
                    }
                }

            val emptyTempDirList =
                List(emptyTempDirCount) { index ->
                    mock<File> {
                        on { delete() } doReturn true
                        on { isDirectory } doReturn true
                        on { name } doReturn ".tmpfolder$index"
                    }
                }

            val populatedDirList =
                List(populatedDirCount) { index ->
                    mock<File> {
                        on { delete() } doReturn false
                        on { isDirectory } doReturn true
                        on { list() } doReturn arrayOf("child")
                        on { name } doReturn "folder$index"
                    }
                }

            val populatedTempDirList =
                List(populatedTempDirCount) { index ->
                    mock<File> {
                        on { delete() } doReturn false
                        on { isDirectory } doReturn true
                        on { list() } doReturn arrayOf("child")
                        on { name } doReturn ".tmpfolder$index"
                    }
                }

            val allList =
                fileList +
                    tempFileList +
                    emptyDirList +
                    emptyTempDirList +
                    populatedDirList +
                    populatedTempDirList
        }

    private fun createProvider() =
        HomeScreenFilesMediaStoreProvider(
            context,
            executorService,
            fileFactory,
            fileOperationServiceProxy,
            iconProvider,
            context.appComponent.daggerSingletonTracker,
            modelDbController,
            orderedExecutorService,
            { stats },
        )

    private fun createTestUri(scheme: String = ContentResolver.SCHEME_CONTENT, id: String) =
        "$scheme://test/path/$id".toUri()

    private fun initMocks() {
        doReturn(contentResolver).whenever(context).contentResolver
        whenever(fileFactory.create(any())).thenAnswer { File(it.getArgument<String>(0)) }
        whenever(fileOperationServiceProxy.isEnabled).thenReturn(false)

        initMockContentResolver()
        initMockEnvironment()
        initMockExecutorService()
        initMockOrderedExecutorService()
    }

    private fun initMockContentResolver() {
        whenever(
                contentResolver.query(
                    eq(Uri.parse("content://media/external_primary/file")),
                    /* projection= */ isNull(),
                    /* queryArgs= */ isNull(),
                    /* cancellationSignal= */ isNull(),
                )
            )
            .thenReturn(MatrixCursor(emptyArray()).apply { addRow(emptyArray()) })
    }

    private fun initMockEnvironment() {
        environment
            .whenever { Environment.getExternalStorageDirectory() }
            .thenReturn(externalStorageDirectory)
        environment
            .whenever { Environment.getExternalStorageState(eq(externalStorageDirectory)) }
            .thenAnswer { externalStorageDirectoryState.get() }
    }

    private fun initMockExecutorService() {
        whenever(executorService.execute(any())).thenAnswer { it.getArgument<Runnable>(0).run() }
        whenever(executorService.schedule(any(), any(), any())).thenAnswer {
            it.getArgument<Runnable>(0).run()
            mock<ScheduledFuture<*>>()
        }
    }

    private fun initMockOrderedExecutorService() {
        whenever(orderedExecutorService.execute(any())).thenAnswer {
            orderedExecutorServiceRunnableList.add(it.getArgument<Runnable>(0))
        }
    }

    private fun isTempDir() =
        argThat<String> {
            with(File(this)) {
                name.startsWith(".tmp") &&
                    parentFile == externalStorageDirectory.resolve(HOME_SCREEN_FOLDER_RELATIVE_PATH)
            }
        }

    private fun startsWith(prefix: String) = argThat<String> { startsWith(prefix) }

    private fun <T> MutableList<T>.removeFirst(predicate: Predicate<T>): T {
        for (i in 0 until size) {
            val item = get(i)
            if (predicate.test(item)) {
                removeAt(i)
                return item
            }
        }
        throw IllegalStateException()
    }

    private fun <K, V> MutableMap<K, V>.supplyIfAbsent(key: K, supplier: () -> V): V =
        when {
            containsKey(key) -> getValue(key)
            else -> {
                val value = supplier.invoke()
                put(key, value)
                value
            }
        }
}
