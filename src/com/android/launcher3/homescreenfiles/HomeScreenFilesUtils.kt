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

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract.Document.MIME_TYPE_DIR
import android.util.Log
import android.widget.Toast
import androidx.annotation.StringRes
import com.android.launcher3.Flags.enableHomeScreenFilesCopyPaste
import com.android.launcher3.Flags.enableHomeScreenFilesTrashing
import com.android.launcher3.Flags.showFilesOnHomeScreen
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FILE
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FILE_SYSTEM_FOLDER
import com.android.launcher3.R
import com.android.launcher3.Workspace
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_MAX_BATCH_SIZE_EXCEEDED
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider.CanCopyOrMoveToHomeScreen.FALSE_UNSUPPORTED_DESTINATION
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils.Companion.LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_PASTE_MAX_BATCH_SIZE_EXCEEDED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_PASTE_UNSUPPORTED_DESTINATION
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_HOME_SCREEN_FILES_PASTE_UNSUPPORTED_UNSPECIFIED
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.util.ClipboardUtil
import com.android.launcher3.util.PluralMessageFormat
import com.android.launcher3.util.runOnFirstFailure
import com.android.launcher3.views.ActivityContext
import com.android.providers.media.flags.Flags.enableTrashAndRestoreByFilePathApi

/** Other utility methods related to managing files on the home screen. */
class HomeScreenFilesUtils {
    companion object {
        private const val TAG = "HomeScreenFilesUtils"

        const val LAUNCH_INTENT_DEFAULT_FLAGS =
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION

        // NOTE: This extra is persisted; do not change without ensuring backwards compatibility.
        const val LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER = "EXTRA_IS_PLACEHOLDER"

        /** Returns `true` if the feature to show files on the home screen is enabled. */
        @JvmStatic
        val isFeatureEnabled: Boolean by lazy {
            showFilesOnHomeScreen() &&
                runCatching(Environment::isExternalStorageManager).getOrElse { exception ->
                    Log.e(TAG, "Failed to check external storage manager", exception)
                    false
                }
        }

        /** Returns whether an [itemType] represents a file system item. */
        @JvmStatic
        fun isFileSystemItemType(itemType: Int?): Boolean =
            itemType == ITEM_TYPE_FILE_SYSTEM_FILE || itemType == ITEM_TYPE_FILE_SYSTEM_FOLDER

        /** Returns `true` if the "Move to trash" feature is enabled. */
        fun isTrashingEnabled() =
            enableHomeScreenFilesTrashing() && enableTrashAndRestoreByFilePathApi()

        /** Returns the appropriate item type for the given [homeScreenFile]. */
        fun buildItemType(homeScreenFile: HomeScreenFile) =
            if (homeScreenFile.isDirectory) {
                ITEM_TYPE_FILE_SYSTEM_FOLDER
            } else {
                ITEM_TYPE_FILE_SYSTEM_FILE
            }

        /**
         * Creates an [Intent] to open [homeScreenFile] in the app associated with its MIME type.
         */
        @JvmStatic
        @JvmOverloads
        fun buildLaunchIntent(uri: Uri, homeScreenFile: HomeScreenFile? = null) =
            Intent(Intent.ACTION_VIEW).apply {
                addFlags(LAUNCH_INTENT_DEFAULT_FLAGS)
                setDataAndType(
                    uri,
                    if (homeScreenFile?.isDirectory == true) MIME_TYPE_DIR
                    else homeScreenFile?.mimeType,
                )
            }

        /** Copies a given [file] to the clipboard, returning success/failure. */
        @JvmStatic
        fun copyToClipboard(context: Context, file: HomeScreenFile): Boolean {
            val mimeType = if (file.isDirectory) MIME_TYPE_DIR else file.mimeType
            val clip = ClipData("", arrayOf(mimeType), ClipData.Item(file.uri))
            FileOperationServiceProxy.INSTANCE[context].markSupportedUntrusted(clip.description)
            return ClipboardUtil.copyToClipboard(context, clip)
        }

        /** Returns whether files can be pasted from the clipboard to the given context/item. */
        @JvmStatic
        @JvmOverloads
        fun canPasteFromClipboard(context: Context, itemInfo: ItemInfo? = null): Boolean =
            when {
                !enableHomeScreenFilesCopyPaste() -> {
                    Log.i(TAG, "Paste not supported by feature flag")
                    false
                }
                itemInfo?.isDisabled == true -> {
                    Log.e(TAG, "Paste not supported for disabled items")
                    false
                }
                itemInfo?.isFileSystemFolderItem() == false -> {
                    Log.i(TAG, "Paste not supported for non-file system folder items")
                    false
                }
                !FileOperationServiceProxy.INSTANCE[context].isSupportedUntrusted(
                    ClipboardUtil.getClipDescription(context)
                ) -> {
                    Log.i(TAG, "Paste not supported by file operation service proxy")
                    false
                }
                !HomeScreenFilesProvider.INSTANCE[context].canCopyToHomeScreen() -> {
                    Log.i(TAG, "Paste not supported by home screen files provider")
                    false
                }
                ClipboardUtil.clipboardHasContentUri(context) != true -> {
                    Log.i(TAG, "Paste not supported for clipboard contents")
                    false
                }
                else -> true
            }

        /** Attempts to paste files from the clipboard to the given context/item. */
        @JvmStatic
        @JvmOverloads
        fun pasteFromClipboard(activityContext: ActivityContext, item: ItemInfo? = null): Boolean {
            if (item?.isFileSystemFolderItem() == false) {
                Log.e(TAG, "Cannot paste due to unsupported item")
                showToast(activityContext, R.string.something_went_wrong)
                return false
            }

            val context = activityContext.asContext()
            val contentUriList = ClipboardUtil.getContentUriListFromClipboard(context)
            if (contentUriList.isNullOrEmpty()) {
                Log.e(TAG, "Cannot paste due to null or empty content URI list")
                showToast(activityContext, R.string.something_went_wrong)
                return false
            }

            val clipDescription = ClipboardUtil.getClipDescription(context)
            val provider = HomeScreenFilesProvider.INSTANCE[context]
            val canCopyToHomeScreen = provider.canCopyToHomeScreen(clipDescription, contentUriList)

            // TODO(b/530390325): Make error logging easier to scale.
            if (!canCopyToHomeScreen.allowed) {
                val log: String
                val toast: String
                val event: StatsLogManager.EventEnum
                if (canCopyToHomeScreen == FALSE_MAX_BATCH_SIZE_EXCEEDED) {
                    log = "Cannot paste due to max batch size exceeded"
                    toast =
                        PluralMessageFormat.getIcuPluralString(
                            context,
                            R.string.home_screen_files_paste_max_batch_size_exceeded,
                            HomeScreenFilesProvider.MAX_BATCH_SIZE,
                        )
                    event = LAUNCHER_HOME_SCREEN_FILES_PASTE_MAX_BATCH_SIZE_EXCEEDED
                } else if (canCopyToHomeScreen == FALSE_UNSUPPORTED_DESTINATION) {
                    log = "Cannot paste due to unsupported destination"
                    toast =
                        context.getString(R.string.home_screen_files_paste_unsupported_destination)
                    event = LAUNCHER_HOME_SCREEN_FILES_PASTE_UNSUPPORTED_DESTINATION
                } else {
                    log = "Cannot paste due to unspecified reason"
                    toast = context.getString(R.string.something_went_wrong)
                    event = LAUNCHER_HOME_SCREEN_FILES_PASTE_UNSUPPORTED_UNSPECIFIED
                }

                Log.e(TAG, log)
                showToast(activityContext, toast)
                activityContext.statsLogManager.logger().log(event)
                return false
            }

            val launcher = context as? Launcher
            val currentScreenId = launcher?.currentScreenId ?: Workspace.FIRST_SCREEN_ID

            // NOTE: This causes the launcher to auto-scroll to the new file once created
            // provided that no further touch interaction occurs during the async operation.
            launcher?.resetLastTouchUpTime()

            // NOTE: Placeholders are only created when pasting to the top-level directory.
            val extras =
                HomeScreenFilesUpdate.Extras.builder()
                    .createPlaceholder(item == null)
                    .findSpaceStartingFrom(WorkspaceItemCoordinates(currentScreenId))
                    .build()

            provider
                .copyToHomeScreen(
                    clipDescription,
                    contentUriList.map { uri -> uri to extras },
                    relativeFolderPath = item?.homeScreenFile?.displayName,
                )
                .runOnFirstFailure { showToast(activityContext, R.string.something_went_wrong) }

            return true
        }
    }
}

/** Creates a [HomeScreenFile] from [ItemInfo]. */
val ItemInfo.homeScreenFile: HomeScreenFile?
    get() {
        return if (isFileSystemItem()) {
            HomeScreenFile(
                uri = requireNotNull(requireNotNull(intent).data),
                displayName = title?.toString() ?: "",
                mimeType = requireNotNull(intent).type,
                isDirectory = itemType == ITEM_TYPE_FILE_SYSTEM_FOLDER,
                user = user,
            )
        } else null
    }

/** Returns whether an [ItemInfo] represents a file system item. */
fun ItemInfo.isFileSystemItem(): Boolean = HomeScreenFilesUtils.isFileSystemItemType(itemType)

/** Returns whether an [ItemInfo] represents a file system folder. */
fun ItemInfo.isFileSystemFolderItem(): Boolean = itemType == ITEM_TYPE_FILE_SYSTEM_FOLDER

/** Returns whether an [ItemInfoWithIcon] represents a file system item placeholder. */
fun ItemInfoWithIcon.isFileSystemItemPlaceholder(): Boolean =
    when {
        !isFileSystemItem() -> false
        intent?.extras?.getBoolean(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER) == true -> true
        runtimeStatusFlags and FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER != 0 -> true
        else -> false
    }

/** Sets whether an [ItemInfoWithIcon] represents a file system item placeholder. */
fun ItemInfoWithIcon.setFileSystemItemPlaceholder(value: Boolean) {
    if (!isFileSystemItem()) {
        return
    }
    if (value) {
        intent?.putExtra(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER, true)
        runtimeStatusFlags = runtimeStatusFlags or FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER
    } else {
        intent?.removeExtra(LAUNCH_INTENT_EXTRA_IS_PLACEHOLDER)
        runtimeStatusFlags = runtimeStatusFlags and FLAG_DISABLED_FILE_SYSTEM_ITEM_PLACEHOLDER.inv()
    }
}

/** Returns whether an [ItemInfoWithIcon] represents a file system item that is ready. */
fun ItemInfoWithIcon.isFileSystemItemReady(): Boolean =
    isFileSystemItem() && runtimeStatusFlags and FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY == 0

/** Sets whether an [ItemInfoWithIcon] represents a file system item that is ready. */
fun ItemInfoWithIcon.setFileSystemItemReady(value: Boolean) {
    if (!isFileSystemItem()) {
        return
    }
    runtimeStatusFlags =
        if (value) runtimeStatusFlags and FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY.inv()
        else runtimeStatusFlags or FLAG_DISABLED_FILE_SYSTEM_ITEM_NOT_READY
}

/** Returns the ID of the currently displayed screen. */
private val Launcher.currentScreenId
    get() = workspace.run { getScreenIdForPageIndex(currentPage) }

/** Shows a toast with the specified context/resId. */
private fun showToast(activityContext: ActivityContext, @StringRes resId: Int) {
    showToast(activityContext, activityContext.asContext().getString(resId))
}

/** Shows a toast with the specified context/message. */
private fun showToast(activityContext: ActivityContext, message: CharSequence) {
    activityContext.uiExecutor.post {
        Toast.makeText(activityContext.asContext(), message, Toast.LENGTH_SHORT).show()
    }
}
