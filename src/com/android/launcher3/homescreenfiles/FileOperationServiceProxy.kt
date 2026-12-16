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
import android.content.Context
import android.content.pm.PackageManager.PERMISSION_GRANTED
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Message
import android.os.PersistableBundle
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns.DATA
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.core.os.BundleCompat
import com.android.launcher3.Flags.enableHomeScreenFilesFileOperationServiceProxy
import com.android.launcher3.concurrent.annotations.Background
import com.android.launcher3.concurrent.annotations.ThreadPool
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.FileOperationResult.Created
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.FileOperationResult.Failed
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.DaggerSingletonObject
import com.android.launcher3.util.LooperExecutor
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import javax.inject.Inject

/**
 * Helper that proxies file operation requests needed to power CUJs for files on home screen to the
 * service provided by DocumentsUI - the default Files app on desktop devices. Intended to be a
 * temporary solution to be removed in favor of an analogous, yet to be implemented public API.
 */
@LauncherAppSingleton
class FileOperationServiceProxy
@Inject
constructor(
    private val apiWrapper: ApiWrapper,
    @ApplicationContext private val context: Context,
    @Background private val looperExecutor: LooperExecutor,
    private val messengerFactory: MessengerFactory,
    @ThreadPool private val threadPoolExecutor: Executor,
    @Ui private val uiExecutor: Executor,
) {
    /** Denotes a method supported by the file operation service. */
    enum class Method(val stringValue: String) {
        COPY(METHOD_COPY),
        COPY_OR_MOVE(METHOD_COPY_OR_MOVE),
    }

    /** Returns whether the file operation service proxy is enabled. */
    val isEnabled: Boolean by lazy {
        if (!enableHomeScreenFilesFileOperationServiceProxy()) {
            return@lazy false
        }

        // NOTE: This is a load-bearing check to ensure that we are proxying calls to the file
        // operation service that we expect and not to an imposter.
        runCatching {
                with(context.packageManager) {
                    resolveContentProvider(AUTH, 0)?.packageName?.let { packageName ->
                        checkPermission(MANAGE_DOCUMENTS, packageName)
                    } == PERMISSION_GRANTED
                }
            }
            .getOrElse {
                Log.e(TAG, "Failed to verify file operation service", it)
                false
            }
    }

    /**
     * Returns whether the file operation service is likely to treat the home screen as a supported
     * destination given the specified clip [description]. Note that this does NOT establish trust
     * and any usages of this API should degrade gracefully as false positives are possible.
     */
    fun isHomeScreenSupportedDestinationUntrusted(description: ClipDescription?): Boolean =
        description?.extras?.getString(DOCS_UI_SUPPORTED_DESTINATION_AUTHORITY_EXTRA).let {
            it == null || it == apiWrapper.externalStorageProviderAuthority
        }

    /**
     * Returns whether the file operation service is likely to support the URIs associated with the
     * given clip [description]. Note that this does NOT establish trust and any usages of this API
     * should degrade gracefully as false positives are possible.
     */
    fun isSupportedUntrusted(description: ClipDescription?): Boolean =
        description?.extras?.keySet()?.any { it.startsWith(DOCS_UI_EXTRA_PREFIX) } == true

    /**
     * Marks the specified clip [description] as likely being supported by the file operation
     * service. Note that this does NOT establish trust.
     */
    fun markSupportedUntrusted(description: ClipDescription) {
        if (description.extras == null) description.extras = PersistableBundle()
        description.extras.putString(DOCS_UI_EXTRA_PREFIX, null)
    }

    /**
     * Copies or moves the files backed by the specified [uriList] to the [relativeFolderPath]
     * within the home screen directory. The returned futures complete with the URIs of the
     * copied/moved files if successful, otherwise null.
     */
    fun copyOrMoveToHomeScreen(
        method: Method,
        uriList: List<Uri>,
        relativeFolderPath: String,
        finalDestination: String,
        metaState: Int?,
    ): List<CompletableFuture<Uri?>> =
        List(uriList.size) { CompletableFuture<Uri?>() }
            .also { futures ->
                Log.d(TAG, "Attempting to copy or move to home screen")

                if (!isEnabled) {
                    Log.e(TAG, "Failed to copy or move due to disabled proxy")
                    futures.forEach { it.complete(null) }
                    return@also
                }

                CompletableFuture.runAsync(
                    {
                        val enqueued =
                            runCatching {
                                    // NOTE: The file operation service operates on Document URIs.
                                    val docUriList =
                                        uriList.map { uri ->
                                            if (DocumentsContract.isDocumentUri(context, uri)) uri
                                            else MediaStore.getDocumentUri(context, uri)!!
                                        }

                                    val incompleteEntries =
                                        docUriList
                                            .mapIndexed { index, uri -> uri to futures[index] }
                                            .map(::FileOperationEntry)
                                            .toMutableList()

                                    // NOTE: The file operation service continues to propagate
                                    // already created URIs with each progress update, so we need to
                                    // filter them out.
                                    val alreadyCreatedUris = mutableMapOf<Created, Int>()
                                    val onUrisCreated: (List<Created>) -> Unit = { results ->
                                        results.drop(alreadyCreatedUris).forEach { result ->
                                            alreadyCreatedUris.merge(result, 1, Integer::sum)
                                            incompleteEntries.removeFirstOrNull(result.uri)?.run {

                                                // NOTE: The [createdUri] may be null if the file
                                                // operation service was unable to resolve a media
                                                // store URI for the created Document URI.
                                                if (result.createdUri == null) {
                                                    future.complete(null)
                                                    return@run
                                                }

                                                // NOTE: The file operation service triggers a media
                                                // scan after creating a new URI that ideally should
                                                // complete before we start interacting with it.
                                                // Trigger an additional media scan on a best effort
                                                // basis so that we can wait for all media scans to
                                                // complete before resolving our future.
                                                scan(result.createdUri).whenComplete { _, _ ->
                                                    future.complete(result.createdUri)
                                                }
                                            }
                                        }
                                    }

                                    // NOTE: The file operation service continues to propagate
                                    // already failed URIs with each progress update, so we need to
                                    // filter them out.
                                    val alreadyFailedUris = mutableMapOf<Failed, Int>()
                                    val onUrisFailed: (List<Failed>) -> Unit = { results ->
                                        results.drop(alreadyFailedUris).forEach { result ->
                                            alreadyFailedUris.merge(result, 1, Integer::sum)
                                            incompleteEntries
                                                .removeFirstOrNull(result.uri)
                                                ?.future
                                                ?.complete(null)
                                        }
                                    }

                                    val onMessage: (Message) -> Unit = { msg ->
                                        Log.d(TAG, "Attempting to handle message")

                                        getCreatedUris(msg)?.run(onUrisCreated)
                                        getFailedUris(msg)?.run(onUrisFailed)

                                        // NOTE: Ensure that all futures are completed and any
                                        // warning messages are displayed when the file operation
                                        // service finishes.
                                        if (msg.what == CB_MSG_FINISH) {
                                            incompleteEntries.forEach { it.future.complete(null) }
                                            incompleteEntries.clear()
                                            showToastIfNotEmpty(getWarningMessage(msg))
                                        }
                                    }

                                    context.contentResolver.call(
                                        AUTH,
                                        method.stringValue,
                                        relativeFolderPath,
                                        Bundle().apply {
                                            putParcelable(ARG_CALLBACK, createCallback(onMessage))
                                            putParcelableArrayList(ARG_URIS, ArrayList(docUriList))
                                            putString(ARG_FINAL_DESTINATION, finalDestination)
                                            metaState?.run { putInt(ARG_META_STATE, this) }
                                        },
                                    )
                                }
                                .mapCatching { it?.getBoolean(RET_SUCCESS) == true }
                                .getOrElse {
                                    Log.e(TAG, "Failed to copy or move due to broken contract", it)
                                    false
                                }

                        if (!enqueued) {
                            Log.e(TAG, "Failed to enqueue copy or move operation")
                            futures.forEach { it.complete(null) }
                        }
                    },
                    looperExecutor,
                )
            }

    /**
     * Creates a callback for handling messages from a file operation.
     *
     * @param onMessage Invoked whenever a message is received.
     */
    private fun createCallback(onMessage: (Message) -> Unit) =
        messengerFactory.create(
            Handler(looperExecutor.looper) { msg ->
                onMessage.invoke(msg)
                true
            }
        )

    /** Returns the list of created URIs, if any exist, from the specified message. */
    private fun getCreatedUris(msg: Message) =
        runCatching<List<Created>?> {
                Log.d(TAG, "Attempting to retrieve created URIs")
                msg.data
                    .getParcelableUriArrayList(CB_ARG_CREATED_URIS_SRC_LIST)
                    ?.zip(msg.data.getParcelableUriArrayList(CB_ARG_CREATED_URIS_DST_LIST)!!)
                    ?.map(::Created)
            }
            .onFailure { Log.e(TAG, "Failed to retrieve created URIs", it) }
            .onSuccess { if (it == null) Log.e(TAG, "Failed to retrieve created URIs") }
            .getOrNull()

    /** Returns the list of failed URIs, if any exist, from the specified message. */
    private fun getFailedUris(msg: Message) =
        runCatching<List<Failed>?> {
                Log.d(TAG, "Attempting to retrieve failed URIs")
                msg.data.getParcelableUriArrayList(CB_ARG_FAILED_URIS)?.map(::Failed)
            }
            .onFailure { Log.e(TAG, "Failed to retrieve failed URIs", it) }
            .onSuccess { if (it == null) Log.e(TAG, "Failed to retrieve failed URIs") }
            .getOrNull()

    /** Returns the warning message, if one exists, from the specified message. */
    private fun getWarningMessage(msg: Message) =
        runCatching<String?> {
                Log.d(TAG, "Attempting to retrieve warning message")
                msg.data.getString(CB_ARG_WARNING_MESSAGE)
            }
            .onFailure { Log.e(TAG, "Failed to retrieve warning message", it) }
            .getOrNull()

    /** Attempts to retrieve the path for the specified [uri]. */
    private fun getPath(uri: Uri): CompletableFuture<String?> =
        CompletableFuture.supplyAsync(
            {
                runCatching {
                        Log.d(TAG, "Attempting to retrieve path")
                        context.contentResolver.query(uri, arrayOf(DATA), null, null)?.use {
                            if (it.moveToFirst()) it.getString(it.getColumnIndexOrThrow(DATA))
                            else null
                        }
                    }
                    .onFailure { Log.e(TAG, "Failed to retrieve path", it) }
                    .onSuccess { if (it == null) Log.e(TAG, "Failed to retrieve path") }
                    .getOrNull()
            },
            threadPoolExecutor,
        )

    /** Attempts to scan the file backed by the specified [uri]. */
    private fun scan(uri: Uri) =
        CompletableFuture<Void>().also { future ->
            Log.d(TAG, "Attempting to scan")
            getPath(uri).thenAccept { path ->
                if (path.isNullOrEmpty()) {
                    Log.e(TAG, "Failed to scan")
                    future.complete(null)
                    return@thenAccept
                }
                MediaScannerConnection.scanFile(context, arrayOf(path), null) { path, uri ->
                    future.complete(null)
                }
            }
        }

    /** Represents an entry sent to the file operation service. */
    private data class FileOperationEntry(val uri: Uri, val future: CompletableFuture<Uri?>) {
        constructor(pair: Pair<Uri, CompletableFuture<Uri?>>) : this(pair.first, pair.second)
    }

    /** Represents the result for an entry sent to the file operation service. */
    private sealed class FileOperationResult(open val uri: Uri) {

        /** Indicates the file operation service failed to process the entry for [uri]. */
        data class Failed(override val uri: Uri) : FileOperationResult(uri)

        /** Indicates the file operation service succeeded in processing the entry for [uri]. */
        data class Created(override val uri: Uri, val createdUri: Uri?) : FileOperationResult(uri) {
            constructor(pair: Pair<Uri, Uri?>) : this(pair.first, pair.second)
        }
    }

    /** Returns a parcelable [ArrayList] of [Uri]s. */
    private fun Bundle.getParcelableUriArrayList(key: String): ArrayList<Uri>? =
        BundleCompat.getParcelableArrayList(this, key, Uri::class.java)

    /** Returns a new list having dropped the specified [elements]. */
    private fun <T> List<T>.drop(elements: Map<T, Int>): List<T> {
        val counts = mutableMapOf<T, Int>()
        return filter shouldKeep@{
            val count = counts.merge(it, 1, Integer::sum) ?: return@shouldKeep true
            val dropCount = elements[it] ?: return@shouldKeep true
            return@shouldKeep count > dropCount
        }
    }

    /** Removes and returns the first entry in the list matching the specified [uri]. */
    private fun MutableList<FileOperationEntry>.removeFirstOrNull(uri: Uri): FileOperationEntry? =
        removeFirstOrNull { entry ->
            entry.uri == uri
        }

    /** Removes and returns the first element in the list for which [predicate] returns true. */
    private fun <T> MutableList<T>.removeFirstOrNull(predicate: (T) -> Boolean): T? {
        for (i in 0 until size) {
            val entry = get(i)
            if (predicate.invoke(entry)) {
                removeAt(i)
                return entry
            }
        }
        return null
    }

    /** Shows a toast for the specified string if not empty. */
    private fun showToastIfNotEmpty(toast: String?) {
        if (toast.isNullOrEmpty()) return
        uiExecutor.execute { Toast.makeText(context, toast, Toast.LENGTH_SHORT).show() }
    }

    companion object {
        private const val TAG = "FileOperationServiceProxy"

        @JvmField
        val INSTANCE = DaggerSingletonObject(LauncherAppComponent::getFileOperationServiceProxy)

        @VisibleForTesting const val ARG_CALLBACK = "callback"
        @VisibleForTesting const val ARG_FINAL_DESTINATION = "finalDestination"
        @VisibleForTesting const val ARG_META_STATE = "metaState"
        @VisibleForTesting const val ARG_URIS = "uris"
        @VisibleForTesting const val AUTH = "com.android.documentsui.home_screen_file_operations"
        @VisibleForTesting const val CB_ARG_CREATED_URIS_DST_LIST = "createdUris"
        @VisibleForTesting const val CB_ARG_CREATED_URIS_SRC_LIST = "createdSourceUris"
        @VisibleForTesting const val CB_ARG_FAILED_URIS = "failedUris"
        @VisibleForTesting const val CB_ARG_WARNING_MESSAGE = "warningMessage"
        @VisibleForTesting const val CB_MSG_FINISH = 2
        @VisibleForTesting const val METHOD_COPY = "copyToHomeScreen"
        @VisibleForTesting const val METHOD_COPY_OR_MOVE = "moveOrCopyToHomeScreen"
        @VisibleForTesting const val RET_SUCCESS = "success"

        // Used as part of an imperfect proxy to restrict operations from other apps to only those
        // originating from DocsUI. This does NOT establish trust and any usages should degrade
        // gracefully if extras matching this prefix are provided from another app.
        @VisibleForTesting const val DOCS_UI_EXTRA_PREFIX = "clipper:"

        // Used as part of an imperfect proxy to restrict operations from other apps to only those
        // originating from DocsUI when the home screen is a supported destination. This does NOT
        // establish trust and any usages should degrade gracefully if matching extras are provided
        // from another app.
        @VisibleForTesting
        const val DOCS_UI_SUPPORTED_DESTINATION_AUTHORITY_EXTRA =
            "clipper:supportedDestinationAuthority"
    }
}
