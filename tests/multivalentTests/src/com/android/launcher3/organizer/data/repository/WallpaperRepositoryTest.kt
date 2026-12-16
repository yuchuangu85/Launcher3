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
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class WallpaperRepositoryTest {

    private val mockContext: Context = mock()
    private val mockWallpaperManager: WallpaperManager = mock()
    private lateinit var repository: WallpaperRepository

    @Before
    fun setUp() {
        whenever(mockContext.getSystemService(Context.WALLPAPER_SERVICE))
            .thenReturn(mockWallpaperManager)
        whenever(mockContext.getSystemService(WallpaperManager::class.java))
            .thenReturn(mockWallpaperManager)
        repository = WallpaperRepositoryImpl(mockContext)
    }

    @Test
    fun wallpaper_initialState_isNull() = runTest {
        assertThat(repository.wallpaper.value).isNull()
    }

    @Test
    fun refreshWallpaper_whenBitmapDrawable_emitsDownsampledBitmap() = runTest {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        whenever(mockWallpaperManager.drawable)
            .thenReturn(BitmapDrawable(Resources.getSystem(), bitmap))

        repository.refreshWallpaper()

        val result = repository.wallpaper.value
        assertThat(result).isNotNull()
        assertThat(result!!.width).isEqualTo(50)
        assertThat(result.height).isEqualTo(50)
    }

    @Test
    fun refreshWallpaper_withCustomDownsampleFactor_scalesCorrectly() = runTest {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        whenever(mockWallpaperManager.drawable)
            .thenReturn(BitmapDrawable(Resources.getSystem(), bitmap))

        repository.refreshWallpaper(downsampleFactor = 4)

        val result = repository.wallpaper.value
        assertThat(result).isNotNull()
        assertThat(result!!.width).isEqualTo(25)
        assertThat(result.height).isEqualTo(25)
    }

    @Test
    fun refreshWallpaper_whenDownsampleFactorZeroOrNegative_coercesToOne() = runTest {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        whenever(mockWallpaperManager.drawable)
            .thenReturn(BitmapDrawable(Resources.getSystem(), bitmap))

        repository.refreshWallpaper(downsampleFactor = 0)

        val result = repository.wallpaper.value
        assertThat(result).isNotNull()
        assertThat(result!!.width).isEqualTo(100)
        assertThat(result.height).isEqualTo(100)
    }

    @Test
    fun refreshWallpaper_whenNonBitmapDrawable_emitsConvertedBitmap() = runTest {
        whenever(mockWallpaperManager.drawable)
            .thenReturn(ColorDrawable(android.graphics.Color.BLUE))

        repository.refreshWallpaper()

        assertThat(repository.wallpaper.value).isNotNull()
    }

    @Test
    fun refreshWallpaper_whenWallpaperNull_emitsNull() = runTest {
        whenever(mockWallpaperManager.drawable).thenReturn(null)

        repository.refreshWallpaper()

        assertThat(repository.wallpaper.value).isNull()
    }

    @Test
    fun refreshWallpaper_whenWallpaperRemoved_updatesStateFromBitmapToNull() = runTest {
        val bitmap = Bitmap.createBitmap(100, 100, Bitmap.Config.ARGB_8888)
        whenever(mockWallpaperManager.drawable)
            .thenReturn(BitmapDrawable(Resources.getSystem(), bitmap))

        repository.refreshWallpaper()
        assertThat(repository.wallpaper.value).isNotNull()

        whenever(mockWallpaperManager.drawable).thenReturn(null)
        repository.refreshWallpaper()
        assertThat(repository.wallpaper.value).isNull()
    }

    @Test
    fun refreshWallpaper_whenWallpaperServiceUnavailable_emitsNull() = runTest {
        whenever(mockContext.getSystemService(Context.WALLPAPER_SERVICE)).thenReturn(null)
        whenever(mockContext.getSystemService(WallpaperManager::class.java)).thenReturn(null)

        repository.refreshWallpaper()

        assertThat(repository.wallpaper.value).isNull()
    }

    @Test
    fun refreshWallpaper_whenSecurityExceptionThrown_emitsNullGracefully() = runTest {
        whenever(mockWallpaperManager.drawable).doThrow(SecurityException("Permission denied"))

        repository.refreshWallpaper()

        assertThat(repository.wallpaper.value).isNull()
    }

    @Test
    fun refreshWallpaper_whenOutOfMemoryErrorThrown_emitsNullGracefully() = runTest {
        whenever(mockWallpaperManager.drawable).doThrow(OutOfMemoryError("Out of memory"))

        repository.refreshWallpaper()

        assertThat(repository.wallpaper.value).isNull()
    }
}
