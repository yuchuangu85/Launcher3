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

package com.android.launcher3.util

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.util.Log

/** Clipboard related utilities. */
object ClipboardUtil {

    private const val TAG = "ClipboardUtil"

    /**
     * Returns whether the clipboard contains any content URIs as indicated by the primary clip
     * description. Note that this method does not access the clipboard's primary clip data as that
     * would result in user-visible clipboard access UX.
     */
    @JvmStatic
    fun clipboardHasContentUri(context: Context): Boolean? =
        getClipDescription(context)?.run(ApiWrapper.INSTANCE[context]::hasContentUri)

    /** Returns the current clip description from the clipboard. */
    @JvmStatic
    fun getClipDescription(context: Context): ClipDescription? =
        runCatching {
                context.getSystemService(ClipboardManager::class.java)?.primaryClipDescription
            }
            .getOrElse {
                Log.e(TAG, "Failed to retrieve clip description from clipboard", it)
                null
            }

    /** Returns all content URIs currently on the clipboard. */
    @JvmStatic
    fun getContentUriListFromClipboard(context: Context): List<Uri>? =
        runCatching {
                context.getSystemService(ClipboardManager::class.java)?.primaryClip?.run {
                    buildList {
                        (0 until itemCount)
                            .mapNotNull(::getItemAt)
                            .mapNotNull(ClipData.Item::getUri)
                            .filter { it.scheme == ContentResolver.SCHEME_CONTENT }
                            .forEach(::add)
                    }
                }
            }
            .getOrElse {
                Log.e(TAG, "Failed to retrieve content URI list from clipboard", it)
                null
            }

    /** Copies the given [clip] to the clipboard, returning success/failure. */
    @JvmStatic
    fun copyToClipboard(context: Context, clip: ClipData): Boolean =
        runCatching {
                val manager = context.getSystemService(ClipboardManager::class.java) ?: return false
                manager.setPrimaryClip(clip)
                true
            }
            .getOrElse {
                Log.e(TAG, "Failed to copy to clipboard", it)
                false
            }
}
