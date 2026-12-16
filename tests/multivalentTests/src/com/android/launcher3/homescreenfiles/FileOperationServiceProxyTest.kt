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

import android.Manifest.permission.MANAGE_DOCUMENTS
import android.content.ClipDescription
import android.content.ContentResolver
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.database.MatrixCursor
import android.media.MediaScannerConnection
import android.media.MediaScannerConnection.OnScanCompletedListener
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Message
import android.os.Messenger
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns.DATA
import android.view.KeyEvent
import android.widget.Toast
import androidx.core.os.bundleOf
import androidx.core.os.persistableBundleOf
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.ARG_CALLBACK
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.ARG_FINAL_DESTINATION
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.ARG_META_STATE
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.ARG_URIS
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.AUTH
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.CB_ARG_CREATED_URIS_DST_LIST
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.CB_ARG_CREATED_URIS_SRC_LIST
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.CB_ARG_FAILED_URIS
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.CB_ARG_WARNING_MESSAGE
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.CB_MSG_FINISH
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.DOCS_UI_EXTRA_PREFIX
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.DOCS_UI_SUPPORTED_DESTINATION_AUTHORITY_EXTRA
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Companion.RET_SUCCESS
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY_OR_MOVE
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyP
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyRule
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.StaticMockRule
import com.android.launcher3.util.StaticMockRule.Companion.staticMockHelper
import com.android.launcher3.util.rule.setFlags
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.spy
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.isNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [FileOperationServiceProxy]. */
@RunWith(LauncherMultivalentJUnit::class)
class FileOperationServiceProxyTest {

    private val documentsContract = staticMockHelper<DocumentsContract>()
    private val mediaScannerConnection = staticMockHelper<MediaScannerConnection>()
    private val mediaStore = staticMockHelper<MediaStore>()
    private val toast = staticMockHelper<Toast>()

    @get:Rule(order = 1) val flags = SetFlagsRule()

    @get:Rule(order = 2)
    val mockito = StaticMockRule(documentsContract, mediaScannerConnection, mediaStore, toast)

    @get:Rule(order = 3)
    val lazyInitRule = lazyRule(lazyP(SandboxApplication::class.java) { spy(SandboxApplication()) })

    @Mock private lateinit var apiWrapper: ApiWrapper
    @Mock private lateinit var contentResolver: ContentResolver
    @Mock private lateinit var looperExecutor: LooperExecutor
    @Mock private lateinit var messengerFactory: MessengerFactory
    @Mock private lateinit var packageManager: PackageManager
    @Mock private lateinit var threadPoolExecutor: Executor
    @Mock private lateinit var uiExecutor: Executor

    private lateinit var app: SandboxApplication
    private lateinit var proxy: FileOperationServiceProxy

    @Before
    fun setUp() {
        app = lazyInitRule.get()
        initMocks()
        proxy = createProxy()
    }

    @Test
    fun testIsEnabled() {
        // Case: Content provider is absent.
        testIsEnabled(
            contentProviderVerified = null,
            featureFlagEnabled = true,
            expectEnabled = false,
        )

        // Case: Content provider is unverified.
        testIsEnabled(
            contentProviderVerified = false,
            featureFlagEnabled = true,
            expectEnabled = false,
        )

        // Case: Content provider is verified but feature flag is disabled.
        testIsEnabled(
            contentProviderVerified = true,
            featureFlagEnabled = false,
            expectEnabled = false,
        )

        // Case: Content provider is verified and feature flag is enabled.
        testIsEnabled(
            contentProviderVerified = true,
            featureFlagEnabled = true,
            expectEnabled = true,
        )
    }

    private fun testIsEnabled(
        contentProviderVerified: Boolean?,
        featureFlagEnabled: Boolean,
        expectEnabled: Boolean,
    ) {
        flags.setFlags(
            featureFlagEnabled,
            FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY,
        )

        whenever(packageManager.resolveContentProvider(AUTH, 0))
            .thenReturn(
                if (contentProviderVerified == null) null
                else mock<ProviderInfo>().apply { packageName = FILE_OPERATION_SERVICE_PKG_NAME }
            )

        whenever(packageManager.checkPermission(MANAGE_DOCUMENTS, FILE_OPERATION_SERVICE_PKG_NAME))
            .thenReturn(
                if (contentProviderVerified == true) PackageManager.PERMISSION_GRANTED
                else PackageManager.PERMISSION_DENIED
            )

        assertThat(createProxy().isEnabled).isEqualTo(expectEnabled)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY)
    fun testCopyToHomeScreen() {
        testCopyOrMoveToHomeScreen(method = COPY)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY)
    fun testCopyOrMoveToHomeScreen() {
        testCopyOrMoveToHomeScreen(method = COPY_OR_MOVE)
    }

    private fun testCopyOrMoveToHomeScreen(method: Method) {
        // Case: File operation fails to enqueue.
        testCopyOrMoveToHomeScreen(
            method = method,
            isEnqueueSuccessful = false,
            expectSuccess = false,
        )

        // Case: File operation fails during execution.
        testCopyOrMoveToHomeScreen(
            method = method,
            isOperationSuccessful = false,
            expectSuccess = false,
        )

        // Case: URI is unsupported.
        testCopyOrMoveToHomeScreen(
            method = method,
            isDocumentUri = false,
            isMediaStoreUri = false,
            expectSuccess = false,
        )

        // Case: URI is Document URI.
        testCopyOrMoveToHomeScreen(
            method = method,
            isDocumentUri = true,
            isMediaStoreUri = false,
            expectSuccess = true,
        )

        // Case: URI is Media Store URI.
        testCopyOrMoveToHomeScreen(
            method = method,
            isDocumentUri = false,
            isMediaStoreUri = true,
            expectSuccess = true,
        )

        // Case: Media scan fails.
        testCopyOrMoveToHomeScreen(
            method = method,
            isMediaScanSuccessful = false,
            expectSuccess = true,
        )

        // Case: Meta state is propagated.
        testCopyOrMoveToHomeScreen(
            method = method,
            metaState = KeyEvent.META_CTRL_ON,
            expectSuccess = true,
        )
    }

    private fun testCopyOrMoveToHomeScreen(
        method: Method,
        metaState: Int? = null,
        isDocumentUri: Boolean = true,
        isEnqueueSuccessful: Boolean = true,
        isMediaScanSuccessful: Boolean = true,
        isMediaStoreUri: Boolean = true,
        isOperationSuccessful: Boolean = true,
        expectSuccess: Boolean,
    ) {
        val uri = mock<Uri>()
        val createdUri = mock<Uri>()
        val documentUri = if (isDocumentUri) uri else mock()
        val relativeFolderPath = "relativeFolderPath"
        val finalDestination = "finalDestination"
        val warningMessage = "warningMessage"

        // Mock messenger factory.
        val handler = argumentCaptor<Handler>()
        val messenger = mock<Messenger>()
        whenever(messengerFactory.create(handler.capture())).thenReturn(messenger)

        // Mock content provider.
        whenever(
                contentResolver.call(
                    eq(AUTH),
                    eq(method.stringValue),
                    eq(relativeFolderPath),
                    extrasEq(finalDestination, messenger, metaState, listOf(documentUri)),
                )
            )
            .thenAnswer { bundleOf(RET_SUCCESS to isEnqueueSuccessful) }

        // Mock documents contract.
        documentsContract
            .whenever { DocumentsContract.isDocumentUri(eq(app), eq(uri)) }
            .thenReturn(isDocumentUri)

        // Mock media scan dependencies.
        whenever(contentResolver.query(any(), eq(arrayOf(DATA)), isNull(), isNull())).thenAnswer {
            when (isMediaScanSuccessful) {
                true -> MatrixCursor(arrayOf(DATA)).apply { addRow(arrayOf("absolutePath")) }
                false -> MatrixCursor(null)
            }
        }

        // Mock media store.
        mediaStore
            .whenever { MediaStore.getDocumentUri(eq(app), eq(uri)) }
            .let {
                if (isMediaStoreUri) it.thenReturn(documentUri)
                else it.thenThrow(RuntimeException())
            }

        // Attempt to copy or move to home screen.
        val future =
            proxy
                .copyOrMoveToHomeScreen(
                    method,
                    listOf(uri),
                    relativeFolderPath,
                    finalDestination,
                    metaState,
                )
                .first()

        // Mock file operation result.
        if (isEnqueueSuccessful) {
            handler.allValues.firstOrNull()?.run {
                dispatchMessageImpl(
                    Message.obtain().apply {
                        val createdUriDstOrNull = createdUri.takeIf { isOperationSuccessful }
                        val createdUriSrcOrNull = documentUri.takeIf { isOperationSuccessful }
                        val failedUriOrNull = documentUri.takeIf { !isOperationSuccessful }
                        val warningMessageOrNull = warningMessage.takeIf { !isOperationSuccessful }
                        setWhat(CB_MSG_FINISH)
                        data =
                            bundleOf(
                                CB_ARG_CREATED_URIS_DST_LIST to arrayListOf(createdUriDstOrNull),
                                CB_ARG_CREATED_URIS_SRC_LIST to arrayListOf(createdUriSrcOrNull),
                                CB_ARG_FAILED_URIS to arrayListOf(failedUriOrNull),
                                CB_ARG_WARNING_MESSAGE to warningMessageOrNull,
                            )
                    }
                )
            }
        }

        // Verify success/failure.
        assertThat(future.get()).isEqualTo(if (expectSuccess) createdUri else null)

        // Verify warning message.
        if (isEnqueueSuccessful && !isOperationSuccessful) {
            val warningMessageToast = mock<Toast>()
            toast
                .whenever { Toast.makeText(app, warningMessage, Toast.LENGTH_SHORT) }
                .thenReturn(warningMessageToast)

            val warningMessageToastTask = argumentCaptor<Runnable>()
            verify(uiExecutor).execute(warningMessageToastTask.capture())
            warningMessageToastTask.firstValue.run()

            verify(warningMessageToast).show()
        }
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY)
    fun testCopyBatchToHomeScreen() {
        testCopyOrMoveBatchToHomeScreen(method = COPY, isMediaScanSuccessful = false)
        testCopyOrMoveBatchToHomeScreen(method = COPY, isMediaScanSuccessful = true)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_SCREEN_FILES_FILE_OPERATION_SERVICE_PROXY)
    fun testCopyOrMoveBatchToHomeScreen() {
        testCopyOrMoveBatchToHomeScreen(method = COPY_OR_MOVE, isMediaScanSuccessful = false)
        testCopyOrMoveBatchToHomeScreen(method = COPY_OR_MOVE, isMediaScanSuccessful = true)
    }

    private fun testCopyOrMoveBatchToHomeScreen(method: Method, isMediaScanSuccessful: Boolean) {
        data class TestCase(
            val documentUri: Uri,
            val expectSuccess: Boolean,
            val isDropped: Boolean = false,
        ) {
            val expectedUri: Uri? = if (expectSuccess) mock() else null
        }

        // Define test cases.
        val testCases =
            with(mock<Uri>()) {
                listOf(
                    // Test success/failure of unique URIs.
                    TestCase(mock(), expectSuccess = true),
                    TestCase(mock(), expectSuccess = false),
                    TestCase(mock(), expectSuccess = true),
                    TestCase(mock(), expectSuccess = false),

                    // Test success/failure of duplicate URIs.
                    TestCase(this, expectSuccess = true),
                    TestCase(this, expectSuccess = false),
                    TestCase(this, expectSuccess = true),
                    TestCase(this, expectSuccess = false),

                    // Test failure of dropped URIs.
                    // NOTE: Dropped URIs must be at the end of the list.
                    TestCase(mock(), expectSuccess = false, isDropped = true),
                    TestCase(this, expectSuccess = false, isDropped = true),
                )
            }

        // Cache arguments.
        val documentUris = testCases.map(TestCase::documentUri)
        val relativeFolderPath = "relativeFolderPath"
        val finalDestination = "finalDestination"
        val metaState = KeyEvent.META_CTRL_ON

        // Mock messenger factory.
        val handler = argumentCaptor<Handler>()
        val messenger = mock<Messenger>()
        whenever(messengerFactory.create(handler.capture())).thenReturn(messenger)

        // Mock content provider.
        whenever(
                contentResolver.call(
                    eq(AUTH),
                    eq(method.stringValue),
                    eq(relativeFolderPath),
                    extrasEq(finalDestination, messenger, metaState, documentUris),
                )
            )
            .thenAnswer { bundleOf(RET_SUCCESS to true) }

        // Mock documents contract.
        documentsContract
            .whenever { DocumentsContract.isDocumentUri(eq(app), any()) }
            .thenAnswer { documentUris.contains(it.getArgument<Uri>(1)) }

        // Mock media scan dependencies.
        whenever(contentResolver.query(any(), eq(arrayOf(DATA)), isNull(), isNull())).thenAnswer {
            when (isMediaScanSuccessful) {
                true -> MatrixCursor(arrayOf(DATA)).apply { addRow(arrayOf("absolutePath")) }
                false -> MatrixCursor(null)
            }
        }

        // Attempt to copy or move batch to home screen.
        val futures =
            proxy.copyOrMoveToHomeScreen(
                method,
                documentUris,
                relativeFolderPath,
                finalDestination,
                metaState,
            )

        // Mock file operation result.
        // NOTE: Lists are pre-populated to verify unexpected results are ignored.
        val createdUrisDstList = ArrayList<Uri>().apply { add(mock()) }
        val createdUrisSrcList = ArrayList<Uri>().apply { add(mock()) }
        val failedUris = ArrayList<Uri>().apply { add(mock()) }
        val notifyFileOperationResult = { what: Int ->
            handler.allValues.firstOrNull()?.run {
                dispatchMessageImpl(
                    Message.obtain().apply {
                        setWhat(what)
                        data =
                            bundleOf(
                                CB_ARG_CREATED_URIS_DST_LIST to createdUrisDstList,
                                CB_ARG_CREATED_URIS_SRC_LIST to createdUrisSrcList,
                                CB_ARG_FAILED_URIS to failedUris,
                            )
                    }
                )
            }
        }

        // Verify success/failure before finish.
        // NOTE: Futures do not complete until file operation results are received.
        futures.forEachIndexed { index, future ->
            assertThat(future.isDone).isFalse()

            // Append some unexpected results to verify they are ignored.
            createdUrisDstList.add(mock())
            createdUrisSrcList.add(mock())
            failedUris.add(mock())

            val testCase = testCases[index]
            if (!testCase.isDropped) {
                when {
                    testCase.expectSuccess -> {
                        createdUrisDstList.add(testCase.expectedUri!!)
                        createdUrisSrcList.add(testCase.documentUri)
                    }
                    else -> failedUris.add(testCase.documentUri)
                }
                notifyFileOperationResult(0)
                assertThat(future.isDone).isTrue()
                assertThat(future.get()).isEqualTo(testCase.expectedUri)
            }
        }

        // Verify failure after finish.
        // NOTE: Futures do not complete until file operation finish is received.
        val droppedTestCases = testCases.withIndex().filter { it.value.isDropped }
        val droppedFutures = droppedTestCases.map { futures[it.index] }
        assertThat(droppedFutures.any(CompletableFuture<Uri?>::isDone)).isFalse()
        notifyFileOperationResult(CB_MSG_FINISH)
        droppedFutures.forEach { future ->
            assertThat(future.isDone).isTrue()
            assertThat(future.get()).isNull()
        }
    }

    @Test
    fun testIsHomeScreenSupportedDestinationUntrusted() {
        // Case: [null] description.
        assertTrue(proxy.isHomeScreenSupportedDestinationUntrusted(null))

        // Case: description without extras.
        val description = ClipDescription("label", arrayOf("mimeType"))
        assertTrue(proxy.isHomeScreenSupportedDestinationUntrusted(description))

        // Case: description without supported destination authority extra.
        description.extras = persistableBundleOf("key" to "value")
        assertTrue(proxy.isHomeScreenSupportedDestinationUntrusted(description))

        // Case: description with supported destination authority extra.
        description.extras.putString(
            DOCS_UI_SUPPORTED_DESTINATION_AUTHORITY_EXTRA,
            EXTERNAL_STORAGE_PROVIDER_AUTH,
        )
        assertTrue(proxy.isHomeScreenSupportedDestinationUntrusted(description))

        // Case: description with unsupported destination authority extra.
        description.extras.putString(DOCS_UI_SUPPORTED_DESTINATION_AUTHORITY_EXTRA, "")
        assertFalse(proxy.isHomeScreenSupportedDestinationUntrusted(description))
    }

    @Test
    fun testIsSupportedUnsafe() {
        // Case: [null] description.
        assertFalse(proxy.isSupportedUntrusted(null))

        // Case: description without extras.
        val description = ClipDescription("label", arrayOf("mimeType"))
        assertFalse(proxy.isSupportedUntrusted(description))

        // Case: description without DocsUI prefixed extras.
        description.extras = persistableBundleOf("key" to "value")
        assertFalse(proxy.isSupportedUntrusted(description))

        // Case: description with DocsUI prefixed extras.
        description.extras.putString(DOCS_UI_EXTRA_PREFIX, "value")
        assertTrue(proxy.isSupportedUntrusted(description))
    }

    @Test
    fun testMarkSupportedUnsafe() {
        // Verify state before marking description.
        val description = ClipDescription("label", arrayOf("mimeType"))
        assertFalse(proxy.isSupportedUntrusted(description))

        // Verify state after marking description.
        proxy.markSupportedUntrusted(description)
        assertTrue(proxy.isSupportedUntrusted(description))
    }

    private fun createProxy() =
        FileOperationServiceProxy(
            apiWrapper,
            app,
            looperExecutor,
            messengerFactory,
            threadPoolExecutor,
            uiExecutor,
        )

    private fun extrasEq(
        finalDestination: String,
        messenger: Messenger,
        metaState: Int?,
        uris: List<Uri>,
    ) =
        argThat<Bundle> {
            getParcelable(ARG_CALLBACK, Messenger::class.java) == messenger &&
                getParcelableArrayList(ARG_URIS, Uri::class.java) == uris &&
                getString(ARG_FINAL_DESTINATION) == finalDestination &&
                when (metaState) {
                    null -> !containsKey(ARG_META_STATE)
                    else -> getInt(ARG_META_STATE) == metaState
                }
        }

    private fun initMocks() {
        initMockApiWrapper()
        initMockApp()
        initMockLooperExecutor()
        initMockMediaScannerConnection()
        initMockPackageManager()
        initMockThreadPoolExecutor()
    }

    private fun initMockApiWrapper() {
        whenever(apiWrapper.externalStorageProviderAuthority)
            .thenReturn(EXTERNAL_STORAGE_PROVIDER_AUTH)
    }

    private fun initMockApp() {
        whenever(app.contentResolver).thenReturn(contentResolver)
        whenever(app.packageManager).thenReturn(packageManager)
    }

    private fun initMockLooperExecutor() {
        whenever(looperExecutor.looper).thenReturn(mock())
        whenever(looperExecutor.execute(any())).thenAnswer { it.getArgument<Runnable>(0).run() }
    }

    private fun initMockMediaScannerConnection() {
        mediaScannerConnection
            .whenever { MediaScannerConnection.scanFile(eq(app), any(), isNull(), any()) }
            .thenAnswer { invocation ->
                val pathList = invocation.getArgument<Array<String>>(1)
                val listener = invocation.getArgument<OnScanCompletedListener>(3)
                pathList.forEach { path -> listener.onScanCompleted(path, mock<Uri>()) }
            }
    }

    private fun initMockPackageManager() {
        val providerInfo = mock<ProviderInfo>()
        providerInfo.packageName = FILE_OPERATION_SERVICE_PKG_NAME
        whenever(packageManager.resolveContentProvider(AUTH, 0)).thenReturn(providerInfo)
        whenever(packageManager.checkPermission(MANAGE_DOCUMENTS, FILE_OPERATION_SERVICE_PKG_NAME))
            .thenReturn(PackageManager.PERMISSION_GRANTED)
    }

    private fun initMockThreadPoolExecutor() {
        whenever(threadPoolExecutor.execute(any())).thenAnswer { it.getArgument<Runnable>(0).run() }
    }

    companion object {
        private const val EXTERNAL_STORAGE_PROVIDER_AUTH = "EXTERNAL_STORAGE_PROVIDER_AUTH"
        private const val FILE_OPERATION_SERVICE_PKG_NAME = "FILE_OPERATION_SERVICE_PKG_NAME"
    }
}
