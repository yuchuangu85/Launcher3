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
import android.content.ContentResolver.NOTIFY_DELETE
import android.content.ContentResolver.NOTIFY_INSERT
import android.content.ContentResolver.NOTIFY_UPDATE
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.database.Cursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.Environment
import android.os.Process
import android.os.UserHandle
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.provider.DocumentsContract.EXTERNAL_STORAGE_PRIMARY_EMULATED_ROOT_ID
import android.provider.MediaStore
import android.provider.MediaStore.Files.FileColumns.DATA
import android.provider.MediaStore.Files.FileColumns.DISPLAY_NAME
import android.provider.MediaStore.Files.FileColumns.IS_TRASHED
import android.provider.MediaStore.Files.FileColumns.MIME_TYPE
import android.provider.MediaStore.Files.FileColumns.RELATIVE_PATH
import android.provider.MediaStore.Files.FileColumns._ID
import android.provider.MediaStore.Files.getContentUri
import android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.annotation.WorkerThread
import androidx.core.database.getStringOrNull
import com.android.launcher3.Flags.enableHomeScreenFilesPerfMitigations
import com.android.launcher3.R
import com.android.launcher3.concurrent.annotations.Background
import com.android.launcher3.concurrent.annotations.ThreadPool
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy.Method.COPY_OR_MOVE
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.Companion.HOME_SCREEN_FOLDER_RELATIVE_PATH
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.Companion.MAX_BATCH_SIZE
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CopyOrMoveToHomeScreenResult.COMPLETE_SUCCESS
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CopyOrMoveToHomeScreenResult.FAILURE_DUE_TO_FILE_OPERATION_SERVICE_PROXY
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CopyOrMoveToHomeScreenResult.FAILURE_DUE_TO_TEMP_DIR
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CopyOrMoveToHomeScreenResult.PARTIAL_SUCCESS
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CreateNewFolderResult
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CreateNewFolderResult.FAILURE_DUE_TO_MEDIA_STORE_INSERT
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CreateNewFolderResult.FAILURE_DUE_TO_MEDIA_STORE_QUERY
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CreateNewFolderResult.FAILURE_DUE_TO_MKDIRS
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.CreateNewFolderResult.FAILURE_DUE_TO_UNMET_PRECONDITIONS
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.RenameResult.FAILURE_DUE_TO_BACKING_FILE_QUERY
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.RenameResult.FAILURE_DUE_TO_EXCEPTION
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.RenameResult.FAILURE_DUE_TO_MEDIA_PROVIDER
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.RenameResult.FAILURE_DUE_TO_UNSUPPORTED_URI
import com.android.launcher3.homescreenfiles.HomeScreenFilesStats.RenameResult.SUCCESS
import com.android.launcher3.model.ModelDbController
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.MutableListenableStream
import com.android.launcher3.util.SafeCloseable
import dagger.Lazy
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletableFuture.runAsync
import java.util.concurrent.CompletableFuture.supplyAsync
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/** MediaStore-based implementation of [HomeScreenFilesProvider]. */
class HomeScreenFilesMediaStoreProvider
@AssistedInject
constructor(
    @ApplicationContext private val context: Context,
    @ThreadPool private val executorService: ScheduledExecutorService,
    private val fileFactory: FileFactory,
    private val fileOperationServiceProxy: FileOperationServiceProxy,
    override val iconProvider: HomeScreenFilesIconProvider,
    lifecycle: DaggerSingletonTracker,
    private val modelDbController: ModelDbController,
    @Background private val orderedExecutorService: ExecutorService,
    stats: Lazy<HomeScreenFilesStats>,
) : HomeScreenFilesProvider {
    // Future that completes when the provider is ready to service requests.
    private val isReadyFuture = CompletableFuture<Void>()

    // Used to update the launcher model in response to media store changes.
    private val observer: ContentObserver

    // Used to update the launcher model in response to file updates.
    override val updates = MutableListenableStream<HomeScreenFilesUpdate>()

    // Cache of URIs for which changes should be ignored. The key is the URI to be ignored while the
    // value is the count of requests that have been made to ignore the URI.
    private val ignoredUris = ConcurrentHashMap<Uri, Int>()

    // Cache of extras to be applied during the next scheduled update task for a given URI. Extras
    // inform the task of special behaviors/properties to apply when updating the launcher model.
    private val inProgressChangeExtras = ConcurrentHashMap<Uri, HomeScreenFilesUpdate.Extras>()

    // Tracks URI movements originating from calls to [#moveToHomeScreen()]. This allows us to:
    // (1) Disallow overlapping attempts to move a given URI, and
    // (2) Reconcile media store URIs with URI aliases from other content provider authorities.
    private val inProgressMoveToHomeScreenUriAliases = ConcurrentHashMap<Uri, Uri>()

    // Used to log stats.
    private val stats by lazy(stats::get)

    init {
        runAsync(::maybeMarkReady, executorService)

        observer =
            object : ContentObserver(null) {
                override fun onChange(selfChange: Boolean, uri: Uri?, flags: Int) {
                    Log.d(
                        TAG,
                        when (flags) {
                            flags or NOTIFY_DELETE -> "Observed URI deletion from media store"
                            flags or NOTIFY_INSERT -> "Observed URI insertion from media store"
                            flags or NOTIFY_UPDATE -> "Observed URI update from media store"
                            else -> "Observed unspecified URI change from media store"
                        },
                    )

                    if (selfChange || uri == null) {
                        return
                    }

                    if (!isReadyFuture.isDone) {
                        runAsync(::maybeMarkReady, executorService)
                    }

                    if (!uri.hasIdSegment()) {
                        return
                    }

                    if (isIgnoring(uri)) {
                        Log.d(TAG, "Ignoring URI before enqueue")
                        return
                    }

                    // NOTE: We use the ordered executor service when dispatching file updates to
                    // afford code in this class which triggers an update the opportunity to cache
                    // in-progress change extras before the update is processed. This is important
                    // for user journeys like "create new folder" or "restore from trash" which rely
                    // on in-progress change extras to influence the placement of workspace items.
                    runAsync(
                        {
                            if (isIgnoring(uri)) {
                                Log.d(TAG, "Ignoring URI before dispatch")
                                return@runAsync
                            }

                            val cancellationSignal = CancellationSignal()
                            val uriAlias = inProgressMoveToHomeScreenUriAliases.remove(uri)

                            Log.d(TAG, "Dispatching incremental update")
                            updates.dispatchValue(
                                HomeScreenFilesUpdate.createIncrementalUpdate(
                                    uri,
                                    supplyAsync(
                                        {
                                            if (cancellationSignal.cancelIf(isIgnoring(uri))) {
                                                Log.d(TAG, "Ignoring URI before query")
                                                return@supplyAsync null
                                            }
                                            query(uri).takeUnless {
                                                cancellationSignal.cancelIf(isIgnoring(uri)).also {
                                                    if (it) Log.d(TAG, "Ignoring URI after query")
                                                }
                                            }
                                        },
                                        executorService,
                                    ),
                                    Process.myUserHandle(),
                                    inProgressChangeExtras.remove(uri)
                                        ?: uriAlias?.run(inProgressChangeExtras::remove)
                                        ?: HomeScreenFilesUpdate.Extras.Default,
                                    cancellationSignal,
                                )
                            )
                        },
                        orderedExecutorService,
                    )
                }
            }

        val uri = getContentUri(VOLUME_EXTERNAL_PRIMARY)
        context.contentResolver.registerContentObserver(uri, true, observer)
        lifecycle.addCloseable { context.contentResolver.unregisterContentObserver(observer) }

        // NOTE: If launcher crashes or otherwise shuts down while delegating copies/moves to the
        // file operation service, temporary directories may have been created but not cleaned up.
        // To prevent irrecoverable data loss, only empty directories are deleted.
        onReady().whenComplete { result, throwable -> deleteAllTempDirsIfEmpty() }
    }

    private fun isReady() =
        isReadyFuture.isDone &&
            !isReadyFuture.isCancelled &&
            !isReadyFuture.isCompletedExceptionally

    // NOTE: Even when the external storage directory is mounted the media provider may not yet be
    // ready to service requests. We attempt to ping the media provider a few times with exponential
    // backoff to confirm readiness.
    @WorkerThread
    private fun maybeMarkReady(attempt: Int = 0) {
        if (attempt !in 0..4) return
        if (isReadyFuture.isDone) return
        if (!isExternalStorageDirectoryMounted()) return

        Log.d(TAG, "Attempting to mark media store readiness (attempt #$attempt)")

        val isReady =
            runCatching {
                    context.contentResolver
                        .query(
                            getContentUri(VOLUME_EXTERNAL_PRIMARY),
                            /* projection= */ null,
                            /* queryArgs= */ null,
                            /* cancellationSignal= */ null,
                        )!!
                        .use(Cursor::moveToFirst)
                }
                .onFailure { Log.e(TAG, "Failed to ping $VOLUME_EXTERNAL_PRIMARY", it) }
                .getOrDefault(false)

        if (!isReady) {
            Log.w(TAG, "Failed to confirm $VOLUME_EXTERNAL_PRIMARY readiness")
            executorService.schedule(
                { maybeMarkReady(attempt + 1) },
                1L shl attempt,
                TimeUnit.SECONDS,
            )
            return
        }

        synchronized(isReadyFuture) {
            if (!isReadyFuture.isDone) {
                isReadyFuture.complete(null)
            }
        }
    }

    override fun onReady(): CompletableFuture<Void> =
        isReadyFuture.thenRunAsync({}, executorService)

    override fun canCreateNewFolder(): Boolean = isReady()

    override fun createNewFolder(extras: HomeScreenFilesUpdate.Extras): CompletableFuture<Boolean> {
        Log.d(TAG, "Attempting to create new folder")
        stats.logCreateNewFolderAttempt()

        if (!canCreateNewFolder()) {
            Log.e(TAG, "Unable to create folder due to unmet preconditions")
            stats.logCreateNewFolderResult(FAILURE_DUE_TO_UNMET_PRECONDITIONS)
            return CompletableFuture.completedFuture(false)
        }

        return supplyAsync(
                {
                    // NOTE: The media provider will create a disambiguated folder name if needed so
                    // as to ensure uniqueness (e.g. "New folder" -> "New folder (1)").
                    context.contentResolver
                        .insert(
                            getContentUri(VOLUME_EXTERNAL_PRIMARY),
                            ContentValues().apply {
                                val displayName = R.string.default_new_folder_name
                                put(DISPLAY_NAME, context.getString(displayName))
                                put(MIME_TYPE, MIME_TYPE_DIR)
                                put(RELATIVE_PATH, HOME_SCREEN_FOLDER_RELATIVE_PATH)
                            },
                        )
                        ?.also { uri ->
                            // Cache extras to be applied during the next scheduled update task for
                            // [uri]. These will be used when adding the new folder to the launcher
                            // model.
                            inProgressChangeExtras[uri] = extras
                        }
                },
                // NOTE: We use the ordered executor service when creating a new folder to ensure
                // that we cache in-progress change extras before the insertion has been processed
                // and dispatched. This is important as in-progress change extras are what allow us
                // to influence the placement of created workspace items.
                orderedExecutorService,
            )
            .thenApplyAsync(
                { uri ->
                    if (uri == null) {
                        Log.e(
                            TAG,
                            "Unable to create new folder due to failure to insert into media store",
                        )
                        stats.logCreateNewFolderResult(FAILURE_DUE_TO_MEDIA_STORE_INSERT)
                        return@thenApplyAsync false
                    }

                    context.contentResolver.query(uri, arrayOf(DATA), null, null).use { c ->
                        if (c == null || !c.moveToFirst()) {
                            Log.e(
                                TAG,
                                "Unable to create new folder due to failure to query media store",
                            )
                            stats.logCreateNewFolderResult(FAILURE_DUE_TO_MEDIA_STORE_QUERY)
                            return@use false
                        }

                        // NOTE: Insertion into the media store doesn't guarantee the creation of
                        // the new folder on the file system because it is empty. To ensure new
                        // folder creation, we must do so explicitly using file system operations.
                        val folder = fileFactory.create(c.getString(c.getColumnIndexOrThrow(DATA)))
                        if (!folder.exists() && !folder.mkdirs()) {
                            Log.e(TAG, "Unable to create new folder due to 'File#mkdirs()' failure")
                            stats.logCreateNewFolderResult(FAILURE_DUE_TO_MKDIRS)
                            return@use false
                        }

                        stats.logCreateNewFolderResult(CreateNewFolderResult.SUCCESS)
                        return@use true
                    }
                },
                executorService,
            )
            .exceptionally { throwable ->
                Log.e(TAG, "Unable to create new folder due to exception.", throwable)
                return@exceptionally false
            }
    }

    override fun canCopyOrMoveToHomeScreen(
        clipDescription: ClipDescription?,
        uriList: List<Uri>?,
    ): CanCopyOrMoveToHomeScreen = canCopyOrMoveToHomeScreen(COPY_OR_MOVE, clipDescription, uriList)

    private fun canCopyOrMoveToHomeScreen(
        method: Method,
        clipDescription: ClipDescription?,
        uriList: List<Uri>?,
    ): CanCopyOrMoveToHomeScreen =
        when {
            uriList.isNullOrEmpty() -> CanCopyOrMoveToHomeScreen.FALSE_EMPTY_BATCH
            enableHomeScreenFilesPerfMitigations() && uriList.size > MAX_BATCH_SIZE ->
                CanCopyOrMoveToHomeScreen.FALSE_MAX_BATCH_SIZE_EXCEEDED
            !fileOperationServiceProxy.isHomeScreenSupportedDestinationUntrusted(clipDescription) ->
                CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_DESTINATION
            when (method) {
                COPY -> uriList.all(::canCopyToHomeScreen)
                COPY_OR_MOVE -> uriList.all(::canCopyOrMoveToHomeScreen)
            } -> CanCopyOrMoveToHomeScreen.TRUE
            else -> CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_SOURCE
        }

    private fun canCopyOrMoveToHomeScreen(uri: Uri) =
        canCopyToHomeScreen(uri) || canMoveToHomeScreen(uri)

    /** NOTE: Currently only URIs which can be resolved by the media store are supported. */
    private fun canMoveToHomeScreen(uri: Uri): Boolean =
        isExternalPrimaryStorageProviderUri(uri) || isExternalPrimaryMediaStoreUri(uri)

    override fun copyOrMoveToHomeScreen(
        clipDescription: ClipDescription?,
        uriList: List<Pair<Uri, HomeScreenFilesUpdate.Extras>>,
        relativeFolderPath: String?,
        metaState: Int?,
    ): List<CompletableFuture<Boolean>> =
        if (canCopyToHomeScreen()) {
            copyOrMoveToHomeScreen(
                COPY_OR_MOVE,
                clipDescription,
                uriList,
                relativeFolderPath,
                metaState,
            )
        } else {
            List(uriList.size) { CompletableFuture<Boolean>() }
                .also { futures ->
                    Log.d(TAG, "Attempting to copy or move batch to home screen")
                    if (uriList.isEmpty()) {
                        return@also
                    }
                    if (enableHomeScreenFilesPerfMitigations() && uriList.size > MAX_BATCH_SIZE) {
                        futures.forEach { it.complete(false) }
                        return@also
                    }
                    runAsync(
                        {
                            // NOTE: Execute file copy/move operations sequentially for consistency
                            // with the [android.content.Context.FileService] that we will be
                            // migrating to. This also prevents us from starving the
                            // [executorService] thread pool which is used to fetch the file
                            // metadata needed for updating the launcher model.
                            uriList.forEachIndexed { i, (uri, extras) ->
                                with(futures[i]) {
                                    when {
                                        canMoveToHomeScreen(uri) ->
                                            complete(
                                                moveToHomeScreen(uri, extras, relativeFolderPath)
                                            )

                                        else -> complete(false)
                                    }
                                }
                            }
                        },
                        executorService,
                    )
                }
        }

    private fun copyOrMoveToHomeScreen(
        method: Method,
        clipDescription: ClipDescription?,
        uriList: List<Pair<Uri, HomeScreenFilesUpdate.Extras>>,
        relativeFolderPath: String?,
        metaState: Int? = null,
    ): List<CompletableFuture<Boolean>> =
        List(uriList.size) { CompletableFuture<Boolean>() }
            .also { futures ->
                Log.d(TAG, "Attempting to copy or move batch to home screen")
                stats.logCopyOrMoveToHomeScreenAttempt(method, batchSize = futures.size)

                val (uris, extras) = uriList.unzip()

                // Immediately reject operation if not allowed.
                val canCopyOrMove = canCopyOrMoveToHomeScreen(method, clipDescription, uris)
                if (!canCopyOrMove.allowed) {
                    stats.logCopyOrMoveToHomeScreenFailure(method, canCopyOrMove)
                    futures.forEach { it.complete(false) }
                    return@also
                }

                data class Entry(
                    val uri: Uri,
                    val extras: HomeScreenFilesUpdate.Extras,
                    val future: CompletableFuture<Boolean>,
                    val user: UserHandle = Process.myUserHandle(),
                )

                // Cache entries.
                val entryList: List<Entry> =
                    futures.mapIndexed { index, future ->
                        Entry(uris[index], extras[index], future)
                    }

                runAsync(
                    {
                        // NOTE: Files are first copied or moved to a temporary directory before
                        // being moved to their final destination to facilitate caching of extras
                        // which are used during home screen files updates.
                        val tempDir = createTempDir()
                        if (tempDir == null) {
                            stats.logCopyOrMoveToHomeScreenResult(method, FAILURE_DUE_TO_TEMP_DIR)
                            entryList.forEach { it.future.complete(false) }
                            return@runAsync
                        }

                        // Log result and clean up the temp directory once all attempts resolve.
                        CompletableFuture.allOf(*futures.toTypedArray())
                            .whenCompleteAsync(
                                { result, throwable ->
                                    var hasAnyFailure = false
                                    var hasAnySuccess = false

                                    // Determine success/failure.
                                    for (i in 0 until futures.size) {
                                        if (futures[i].getNow(false)) hasAnySuccess = true
                                        else hasAnyFailure = true
                                        if (hasAnyFailure && hasAnySuccess) break
                                    }

                                    // Log result.
                                    stats.logCopyOrMoveToHomeScreenResult(
                                        method,
                                        when {
                                            hasAnyFailure && hasAnySuccess -> PARTIAL_SUCCESS
                                            hasAnySuccess -> COMPLETE_SUCCESS
                                            else -> FAILURE_DUE_TO_FILE_OPERATION_SERVICE_PROXY
                                        },
                                    )

                                    // Delete temporary directory.
                                    // NOTE: To prevent irrecoverable data loss, only empty
                                    // directories are deleted.
                                    deleteTempDirIfEmpty(tempDir)
                                },
                                executorService,
                            )

                        // Create/update placeholders as needed.
                        val entryList =
                            entryList.map { entry ->
                                entry
                                    .copy(
                                        extras =
                                            createPlaceholderIfNecessary(
                                                entry.uri,
                                                entry.extras,
                                                entry.user,
                                            )
                                    )
                                    .also { entry ->
                                        updatePlaceholderIfNecessary(
                                            entry.uri,
                                            entry.extras,
                                            entry.user,
                                        )
                                    }
                            }

                        // Delegate operation fulfillment to the file operation service.
                        fileOperationServiceProxy
                            .copyOrMoveToHomeScreen(
                                method,
                                entryList.map(Entry::uri),
                                relativeFolderPath = tempDir.name,
                                finalDestination = relativeFolderPath ?: "",
                                metaState,
                            )
                            .forEachIndexed { index, it ->
                                val entry = entryList[index]
                                val uri = entry.uri
                                val extras = entry.extras
                                val future = entry.future
                                val user = entry.user
                                it.thenApplyAsync(
                                        { tempUri ->
                                            when {
                                                tempUri == null -> {
                                                    Log.e(TAG, "Failed to copy or move to temp dir")
                                                    false
                                                }
                                                // NOTE: We ignore changes to [tempUri] while it is
                                                // being moved to avoid consuming [extras] while the
                                                // file is in transition. If we did not do so, the
                                                // [extras] might be consumed prematurely, resulting
                                                // in the moved file being added as a new workspace
                                                // item instead of replacing any previously created
                                                // placeholder.
                                                ignore(tempUri).use {
                                                    moveToHomeScreen(
                                                        tempUri,
                                                        HomeScreenFilesUpdate.Extras.Default,
                                                        relativeFolderPath,
                                                    )
                                                } -> {
                                                    inProgressChangeExtras[tempUri] = extras
                                                    observer.onChange(false, tempUri, NOTIFY_UPDATE)
                                                    true
                                                }
                                                else -> {
                                                    Log.e(TAG, "Failed to move from temp dir")
                                                    inProgressChangeExtras.remove(tempUri)
                                                    false
                                                }
                                            }
                                        },
                                        executorService,
                                    )
                                    .thenComplete(future)
                                    .thenRunAsyncIf(
                                        extras.placeholderItemId != ItemInfo.NO_ID,
                                        {
                                            // Remove any lingering placeholders that were orphaned
                                            // during the copy/move operation. This can happen if
                                            // the timing of file operation service events and media
                                            // store events differs from what is expected.
                                            deletePlaceholderIfNecessary(
                                                uri = uri,
                                                extras = extras,
                                                user = user,
                                            )
                                        },
                                        // NOTE: We use the ordered executor service when removing
                                        // placeholders to allow media store the opportunity to
                                        // finalize any placeholders prior to their removal.
                                        orderedExecutorService,
                                    )
                            }
                    },
                    executorService,
                )
            }

    override fun canCopyToHomeScreen(): Boolean = fileOperationServiceProxy.isEnabled

    override fun canCopyToHomeScreen(
        clipDescription: ClipDescription?,
        uriList: List<Uri>?,
    ): CanCopyOrMoveToHomeScreen = canCopyOrMoveToHomeScreen(COPY, clipDescription, uriList)

    private fun canCopyToHomeScreen(uri: Uri): Boolean = canCopyToHomeScreen() && isContentUri(uri)

    override fun copyToHomeScreen(
        clipDescription: ClipDescription?,
        uriList: List<Pair<Uri, HomeScreenFilesUpdate.Extras>>,
        relativeFolderPath: String?,
    ): List<CompletableFuture<Boolean>> =
        copyOrMoveToHomeScreen(COPY, clipDescription, uriList, relativeFolderPath)

    @WorkerThread
    private fun createPlaceholderIfNecessary(
        uri: Uri,
        extras: HomeScreenFilesUpdate.Extras,
        user: UserHandle,
    ): HomeScreenFilesUpdate.Extras =
        if (extras.createPlaceholder) {
            extras
                .copy(
                    createPlaceholder = false,
                    placeholderItemId = modelDbController.generateNewItemId(),
                )
                .also { extras ->
                    updates.dispatchValue(
                        HomeScreenFilesUpdate.createPlaceholderUpdate(
                            uri = uri,
                            file =
                                HomeScreenFile(
                                    uri = uri,
                                    displayName = "",
                                    isDirectory = false,
                                    mimeType = null,
                                    user = user,
                                ),
                            extras = extras,
                            user = user,
                        )
                    )
                }
        } else {
            extras
        }

    private fun deletePlaceholderIfNecessary(
        uri: Uri,
        extras: HomeScreenFilesUpdate.Extras,
        user: UserHandle,
    ) {
        if (extras.placeholderItemId != ItemInfo.NO_ID) {
            updates.dispatchValue(
                HomeScreenFilesUpdate.createPlaceholderUpdate(
                    uri = uri,
                    file = null,
                    extras = extras,
                    user = user,
                )
            )
        }
    }

    private fun updatePlaceholderIfNecessary(
        uri: Uri,
        extras: HomeScreenFilesUpdate.Extras,
        user: UserHandle,
    ) {
        if (extras.placeholderItemId != ItemInfo.NO_ID) {
            supplyAsync({ query(uri, null, null) }, executorService).thenAccept { file ->
                if (file != null) {
                    updates.dispatchValue(
                        HomeScreenFilesUpdate.createPlaceholderUpdate(
                            uri = uri,
                            file = file,
                            extras = extras,
                            user = user,
                        )
                    )
                }
            }
        }
    }

    @WorkerThread
    private fun createTempDir() =
        runCatching {
                Log.d(TAG, "Attempting to create temp dir")
                Environment.getExternalStorageDirectory()
                    .resolve(HOME_SCREEN_FOLDER_RELATIVE_PATH)
                    .resolve(".tmp${UUID.randomUUID()}")
                    .absolutePath
                    .let(fileFactory::create)
                    .takeIf(File::mkdirs)
            }
            .onFailure { Log.e(TAG, "Failed to create temp dir", it) }
            .onSuccess { result -> if (result == null) Log.e(TAG, "Failed to create temp dir") }
            .getOrNull()

    private fun deleteAllTempDirsIfEmpty() =
        supplyAsync(
            {
                Log.d(TAG, "Attempting to delete all temp dirs (if empty)")

                val path =
                    Environment.getExternalStorageDirectory()
                        .resolve(HOME_SCREEN_FOLDER_RELATIVE_PATH)
                        .absolutePath

                runCatching {
                        fileFactory
                            .create(path)
                            .listFiles { it.name.startsWith(".tmp") }
                            ?.filter(File::isDirectory)
                            ?.forEach(::deleteTempDirIfEmpty)
                    }
                    .onFailure { Log.e(TAG, "Failed to delete all temp dirs", it) }
                    .getOrDefault(false)
            },
            executorService,
        )

    @WorkerThread
    private fun deleteTempDirIfEmpty(tempDir: File) =
        runCatching {
                Log.d(TAG, "Attempting to delete temp dir (if empty)")

                if (!tempDir.isDirectory) return@runCatching false
                if (!tempDir.name.startsWith(".tmp")) return@runCatching false

                // NOTE: Deletion will fail if [tempDir] is not empty.
                tempDir.delete()
            }
            .onFailure { Log.e(TAG, "Failed to delete temp dir", it) }
            .onSuccess { result -> if (!result) Log.e(TAG, "Failed to delete temp dir") }
            .getOrDefault(false)

    @WorkerThread
    private fun moveToHomeScreen(
        uri: Uri,
        extras: HomeScreenFilesUpdate.Extras,
        relativeFolderPath: String?,
    ): Boolean {
        Log.d(TAG, "Attempting to move to home screen")
        val mediaUri = getExternalPrimaryMediaStoreUri(context, uri)
        if (mediaUri == null) {
            Log.e(
                TAG,
                "Unable to move to '$HOME_SCREEN_FOLDER_RELATIVE_PATH' due to unsupported URI",
            )
            return false
        }

        // NOTE: Overlapping move attempts for a given URI are disallowed.
        if (inProgressMoveToHomeScreenUriAliases.putIfAbsent(mediaUri, uri) != null) {
            Log.e(
                TAG,
                "Unable to move to '$HOME_SCREEN_FOLDER_RELATIVE_PATH' due to overlapping attempt",
            )
            return false
        }

        // Cache extras to be applied during the next scheduled update task for [mediaUri]. These
        // will be used when adding the new file to the launcher model.
        inProgressChangeExtras[mediaUri] = extras

        var success = false
        try {
            val file = query(mediaUri, selection = null, selectionArgs = null)
            if (file == null) {
                Log.e(
                    TAG,
                    "Unable to move to '$HOME_SCREEN_FOLDER_RELATIVE_PATH' due to inability to " +
                        "query the backing file.",
                )
            } else {
                // NOTE: The selection criteria below prevents moving a URI to a path it already
                // occupies; MediaProvider has additional protections to prevent recursive moves.
                val relativePath = "$HOME_SCREEN_FOLDER_RELATIVE_PATH${relativeFolderPath ?: ""}"
                success =
                    (context.contentResolver.update(
                        /*uri=*/ mediaUri,
                        /*values=*/ ContentValues().apply {
                            put(RELATIVE_PATH, relativePath)
                            if (file.isDirectory) {
                                put(MIME_TYPE, MIME_TYPE_DIR)
                            }
                        },
                        /*where=*/ "$RELATIVE_PATH != ?",
                        /*selectionArgs=*/ arrayOf(relativePath),
                    ) == 1)
                if (!success) {
                    Log.e(
                        TAG,
                        "Unable to move to '$HOME_SCREEN_FOLDER_RELATIVE_PATH' possibly due to " +
                            "unmet selection criteria or the media provider itself enforcing " +
                            "additional unmet conditions",
                    )
                }
            }
        } catch (e: RuntimeException) {
            Log.e(TAG, "Unable to move to '$HOME_SCREEN_FOLDER_RELATIVE_PATH' due to exception", e)
        } finally {
            if (!success) {
                inProgressChangeExtras.remove(mediaUri)
                inProgressMoveToHomeScreenUriAliases.remove(mediaUri)
            }
        }
        return success
    }

    override fun deletePermanently(uri: Uri) {
        Log.d(TAG, "Attempting to delete permanently")
        runAsync(
                {
                    context.contentResolver.delete(
                        uri,
                        QUERY_DEFAULT_SELECTION,
                        QUERY_DEFAULT_SELECTION_ARGS,
                    )
                },
                executorService,
            )
            .exceptionally {
                Log.e(TAG, "Unable to permanently delete a single file or folder", it)
                null
            }
    }

    override fun moveToTrash(name: String): CompletableFuture<String?> {
        Log.d(TAG, "Attempting to move to trash")
        return supplyAsync(
                {
                    val path =
                        Environment.getExternalStorageDirectory()
                            .resolve(HOME_SCREEN_FOLDER_RELATIVE_PATH)
                            .resolve(name)
                            .absolutePath

                    MediaStore.trashFile(context.contentResolver, path)
                },
                executorService,
            )
            .exceptionally {
                Log.e(TAG, "Unable to move a single file or folder to trash", it)
                null
            }
    }

    override fun restoreFromTrash(
        trashPath: String,
        extras: HomeScreenFilesUpdate.Extras,
    ): CompletableFuture<Boolean> {
        Log.d(TAG, "Attempting to restore from trash")
        return supplyAsync(
                {
                    // Call on MediaStore to restore the trashed file, attempting to cache extras
                    // to be applied during the next scheduled update task for the restored URI.
                    // These will be used when restoring the trashed file to the launcher model.
                    MediaStore.restoreFileFromTrash(context.contentResolver, trashPath, null)
                        .also { restoredPath ->
                            query(restoredPath)?.let { uri -> inProgressChangeExtras[uri] = extras }
                        }
                        .let(String::isNotEmpty)
                },
                orderedExecutorService,
            )
            .exceptionally {
                Log.e(TAG, "Unable to restore a single file or folder from trash", it)
                false
            }
    }

    /** Returns all file items presented in [HOME_SCREEN_FOLDER_RELATIVE_PATH]. */
    override fun query(): CompletableFuture<Map<Uri, HomeScreenFile>> {
        Log.d(TAG, "Attempting to query all files on home screen")
        return supplyAsync(
            {
                val result = mutableMapOf<Uri, HomeScreenFile>()
                try {
                    context.contentResolver
                        .query(
                            getContentUri(VOLUME_EXTERNAL_PRIMARY),
                            arrayOf(_ID).plus(QUERY_DEFAULT_PROJECTION),
                            QUERY_DEFAULT_SELECTION,
                            QUERY_DEFAULT_SELECTION_ARGS,
                            null,
                            null,
                        )
                        ?.use {
                            val idCol = it.getColumnIndex(_ID)
                            val displayNameCol = it.getColumnIndex(DISPLAY_NAME)
                            val mimeTypeCol = it.getColumnIndex(MIME_TYPE)
                            val dataCol = it.getColumnIndex(DATA)
                            val user = Process.myUserHandle()

                            while (it.moveToNext()) {
                                val id = it.getLong(idCol)
                                val uri = getContentUri(VOLUME_EXTERNAL_PRIMARY, id)
                                val mimeType = it.getStringOrNull(mimeTypeCol)
                                result[uri] =
                                    HomeScreenFile(
                                        uri = uri,
                                        displayName = it.getString(displayNameCol),
                                        mimeType = mimeType,
                                        isDirectory = isDirectory(it.getString(dataCol), mimeType),
                                        user = user,
                                    )
                            }
                        }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to query '$HOME_SCREEN_FOLDER_RELATIVE_PATH'", e)
                }
                result
            },
            executorService,
        )
    }

    /** Queries a single file by its URI. */
    @WorkerThread
    private fun query(
        uri: Uri,
        selection: String? = QUERY_DEFAULT_SELECTION,
        selectionArgs: Array<String>? = QUERY_DEFAULT_SELECTION_ARGS,
    ): HomeScreenFile? {
        Log.d(TAG, "Attempting to query single file by its URI")
        if (!isExternalPrimaryMediaStoreUri(uri)) {
            return runCatching {
                    val mimeType = context.contentResolver.getType(uri)
                    HomeScreenFile(
                        uri = uri,
                        displayName =
                            context.contentResolver
                                .query(uri, arrayOf(DISPLAY_NAME), null, null)
                                ?.useAndMoveToFirst { it.getStringOrThrow(DISPLAY_NAME) } ?: "",
                        isDirectory = mimeType == MIME_TYPE_DIR,
                        mimeType = mimeType,
                        user = Process.myUserHandle(),
                    )
                }
                .getOrElse {
                    Log.e(TAG, "Unable to query a single file by its URI", it)
                    null
                }
        }
        return runCatching {
                context.contentResolver
                    .query(uri, QUERY_DEFAULT_PROJECTION, selection, selectionArgs, null, null)
                    ?.useAndMoveToFirst {
                        val mimeType = it.getStringOrNull(MIME_TYPE)
                        HomeScreenFile(
                            uri = uri,
                            displayName = it.getStringOrThrow(DISPLAY_NAME),
                            mimeType = mimeType,
                            isDirectory = isDirectory(it.getStringOrThrow(DATA), mimeType),
                            user = Process.myUserHandle(),
                        )
                    }
            }
            .getOrElse {
                Log.e(TAG, "Unable to query a single file by its URI", it)
                null
            }
    }

    /** Queries a single file from MediaStore by its path. */
    private fun query(filePath: String): Uri? {
        try {
            Log.d(TAG, "Attempting to query single file by its path")
            context.contentResolver
                .query(
                    getContentUri(VOLUME_EXTERNAL_PRIMARY),
                    arrayOf(_ID),
                    "$DATA = ?",
                    arrayOf(filePath),
                    /* sortOrder= */ null,
                )
                ?.use {
                    if (it.moveToFirst()) {
                        val idColumn = it.getColumnIndexOrThrow(_ID)
                        val id = it.getLong(idColumn)
                        return getContentUri(VOLUME_EXTERNAL_PRIMARY, id)
                    } else {
                        Log.w(TAG, "File path not found in MediaStore.")
                        return null
                    }
                }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to query MediaStore for file path.", e)
            return null
        }
        return null
    }

    override fun rename(uri: Uri, name: String): CompletableFuture<Boolean> =
        supplyAsync(
            {
                Log.d(TAG, "Attempting to rename")
                stats.logRenameAttempt()

                val mediaStoreUri = getExternalPrimaryMediaStoreUri(context, uri)
                if (mediaStoreUri == null) {
                    Log.e(TAG, "Unable to rename due to unsupported URI")
                    stats.logRenameResult(FAILURE_DUE_TO_UNSUPPORTED_URI)
                    return@supplyAsync false
                }

                var success = false

                try {
                    val file = query(mediaStoreUri, null, null)
                    if (file == null) {
                        Log.e(TAG, "Unable to rename due to inability to query the backing file")
                        stats.logRenameResult(FAILURE_DUE_TO_BACKING_FILE_QUERY)
                    } else {
                        success =
                            context.contentResolver.update(
                                /*uri=*/ mediaStoreUri,
                                /*values=*/ ContentValues().apply {
                                    // NOTE: The media provider performs its own sanitization/
                                    // validation of the [DISPLAY_NAME] column.
                                    put(DISPLAY_NAME, name)
                                    if (file.isDirectory) {
                                        put(MIME_TYPE, MIME_TYPE_DIR)
                                    } else {
                                        MimeTypeMap.getSingleton()
                                            .getMimeTypeFromExtension(File(name).extension)
                                            .run { put(MIME_TYPE, this ?: MIMETYPE_UNKNOWN) }
                                    }
                                },
                                /*where=*/ "$RELATIVE_PATH == ?",
                                /*selectionArgs=*/ arrayOf(HOME_SCREEN_FOLDER_RELATIVE_PATH),
                            ) == 1
                        if (success) {
                            stats.logRenameResult(SUCCESS)
                        } else {
                            Log.e(
                                TAG,
                                "Unable to rename possibly due to unmet selection criteria or " +
                                    "the media provider itself enforcing additional unmet " +
                                    "conditions",
                            )
                            stats.logRenameResult(FAILURE_DUE_TO_MEDIA_PROVIDER)
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Unable to rename due to exception", e)
                    stats.logRenameResult(FAILURE_DUE_TO_EXCEPTION)
                }

                return@supplyAsync success
            },
            executorService,
        )

    /** Ignores changes for the specified [uri] until the returned object is closed. */
    private fun ignore(uri: Uri) =
        object : SafeCloseable {
            init {
                ignoredUris.merge(uri, 1, Integer::sum)
            }

            override fun close() {
                ignoredUris.computeIfPresent(uri) { _, count -> if (count > 1) count - 1 else null }
            }
        }

    /** Returns whether changes to the specified [uri] are currently being ignored. */
    private fun isIgnoring(uri: Uri) = ignoredUris.getOrDefault(uri, 0) > 0

    /** Returns whether a file is a directory based on [absolutePath] and [mimeType]. */
    private fun isDirectory(absolutePath: String, mimeType: String?): Boolean =
        fileFactory.create(absolutePath).let { file ->
            (file.exists() && file.isDirectory) || mimeType == MIME_TYPE_DIR
        }

    companion object {
        private const val TAG = "HomeScreenFilesMediaStoreProvider"
        private const val MEDIA_STORE_VALUE_FALSE = "0"
        private const val MEDIA_STORE_VALUE_HIDDEN_DISPLAY_NAME = ".%"
        private val QUERY_DEFAULT_PROJECTION = arrayOf(DISPLAY_NAME, MIME_TYPE, DATA)
        private const val QUERY_DEFAULT_SELECTION =
            "$RELATIVE_PATH = ? AND $IS_TRASHED = ? AND $DISPLAY_NAME NOT LIKE ?"
        private val QUERY_DEFAULT_SELECTION_ARGS =
            arrayOf(
                HOME_SCREEN_FOLDER_RELATIVE_PATH,
                MEDIA_STORE_VALUE_FALSE,
                MEDIA_STORE_VALUE_HIDDEN_DISPLAY_NAME,
            )

        private fun getExternalPrimaryMediaStoreUri(context: Context, uri: Uri): Uri? {
            if (isExternalPrimaryMediaStoreUri(uri)) {
                return uri
            }
            try {
                val mediaUri = MediaStore.getMediaUri(context, uri)
                when {
                    mediaUri == null -> {
                        Log.e(
                            TAG,
                            "Unable to get external primary media store URI due to null media URI",
                        )
                        return null
                    }
                    isExternalPrimaryMediaStoreUri(mediaUri) -> {
                        return mediaUri
                    }
                    else -> {
                        Log.e(
                            TAG,
                            "Unable to get external primary media store URI due to unsupported " +
                                "media URI volume",
                        )
                        return null
                    }
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "Unable to get external primary media store URI due to exception", e)
                return null
            }
        }

        private fun isContentUri(uri: Uri?) = uri?.scheme == ContentResolver.SCHEME_CONTENT

        private fun isExternalPrimaryMediaStoreUri(uri: Uri) =
            isContentUri(uri) &&
                uri.authority == MediaStore.AUTHORITY &&
                runCatching { MediaStore.getVolumeName(uri) == VOLUME_EXTERNAL_PRIMARY }
                    .getOrDefault(false)

        private fun isExternalPrimaryStorageProviderUri(uri: Uri?) =
            isContentUri(uri) &&
                uri?.authority == DocumentsContract.EXTERNAL_STORAGE_PROVIDER_AUTHORITY &&
                runCatching { DocumentsContract.getDocumentId(uri) }
                    .map { it?.startsWith("$EXTERNAL_STORAGE_PRIMARY_EMULATED_ROOT_ID:") == true }
                    .getOrDefault(false)

        private fun isExternalStorageDirectoryMounted() =
            Environment.getExternalStorageState(Environment.getExternalStorageDirectory()) ==
                Environment.MEDIA_MOUNTED

        private fun CancellationSignal.cancelIf(condition: Boolean): Boolean =
            condition.also { if (condition) cancel() }

        private fun <T> CompletableFuture<T>.thenComplete(other: CompletableFuture<T>) =
            whenComplete { result, throwable ->
                when {
                    throwable != null -> other.completeExceptionally(throwable)
                    else -> other.complete(result)
                }
            }

        private fun <T> CompletableFuture<T>.thenRunAsyncIf(
            condition: Boolean,
            runnable: () -> Unit,
            executorService: ExecutorService,
        ) = if (condition) thenRunAsync(runnable, executorService) else thenRun {}

        private fun Cursor.getStringOrNull(columnName: String) =
            getStringOrNull(getColumnIndex(columnName))

        private fun Cursor.getStringOrThrow(columnName: String) =
            getString(getColumnIndexOrThrow(columnName))

        private fun <T> Cursor.useAndMoveToFirst(block: (Cursor) -> T?): T? = use {
            if (it.moveToFirst()) block.invoke(it) else null
        }

        private fun Uri.hasIdSegment(): Boolean =
            runCatching { ContentUris.parseId(this) != -1L }.getOrDefault(false)
    }

    @AssistedFactory
    interface Factory {
        fun create(): HomeScreenFilesMediaStoreProvider
    }
}
