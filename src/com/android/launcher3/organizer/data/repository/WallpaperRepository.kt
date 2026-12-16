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

package com.android.launcher3.organizer.data.repository

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.annotation.WorkerThread
import androidx.core.graphics.drawable.toBitmap
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.organizer.OrganizerScope
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "WallpaperRepository"
private const val DEFAULT_DOWNSAMPLE_FACTOR = 2

/** Repository for observing user home screen wallpaper previews. */
interface WallpaperRepository {
    /** The observable wallpaper preview state flow. */
    val wallpaper: StateFlow<Bitmap?>

    /** Refreshes the current system/home wallpaper preview. */
    @WorkerThread suspend fun refreshWallpaper(downsampleFactor: Int = DEFAULT_DOWNSAMPLE_FACTOR)
}

/** Default implementation of [WallpaperRepository]. */
@OrganizerScope
class WallpaperRepositoryImpl
@Inject
constructor(@ApplicationContext private val context: Context) : WallpaperRepository {

    private val _wallpaper = MutableStateFlow<Bitmap?>(null)
    override val wallpaper: StateFlow<Bitmap?> = _wallpaper.asStateFlow()

    @WorkerThread
    override suspend fun refreshWallpaper(downsampleFactor: Int) {
        _wallpaper.value =
            try {
                val drawable = WallpaperManager.getInstance(context)?.drawable
                if (drawable == null) {
                    null
                } else {
                    val factor = downsampleFactor.coerceAtLeast(1)
                    val targetWidth = (drawable.intrinsicWidth / factor).coerceAtLeast(1)
                    val targetHeight = (drawable.intrinsicHeight / factor).coerceAtLeast(1)
                    drawable.toBitmap(targetWidth, targetHeight)
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to retrieve wallpaper", e)
                null
            }
    }
}
