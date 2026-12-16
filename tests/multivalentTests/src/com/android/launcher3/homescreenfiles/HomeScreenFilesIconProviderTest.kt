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

import android.content.ContentResolver
import android.content.ContentResolver.MimeTypeInfo
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.OnIDPChangeListener
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.homescreenfiles.HomeScreenFilesIconProviderImpl.FileIconDelegate
import com.android.launcher3.homescreenfiles.HomeScreenFilesIconProviderImpl.FolderIconDelegate
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.IconShape
import com.android.launcher3.testutil.rule.TestRules.overrideApplicationInActivity
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.SandboxApplication
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

/** Tests for [HomeScreenFilesIconProvider]. */
@RunWith(AndroidJUnit4::class)
class HomeScreenFilesIconProviderTest {
    @get:Rule val mockito = MockitoJUnit.rule()
    @get:Rule val app = spy(SandboxApplication().withModelDependency())
    @get:Rule val appOverride = overrideApplicationInActivity(app, mockito)

    @Mock private lateinit var contentResolver: ContentResolver
    @Mock private lateinit var iconFactory: BaseIconFactory
    @Mock private lateinit var idp: InvariantDeviceProfile
    @Mock private lateinit var lifecycle: DaggerSingletonTracker
    @Mock private lateinit var themeManager: ThemeManager

    private lateinit var provider: HomeScreenFilesIconProviderImpl

    @Before
    fun setUp() {
        idp.iconBitmapSize = 24
        whenever(app.contentResolver).thenReturn(contentResolver)
        provider = HomeScreenFilesIconProviderImpl(app, idp, lifecycle, themeManager)
    }

    @Test
    fun testCreateFileIcon() {
        testCreateFileIcon(expectSuccess = true)
    }

    @Test
    fun testCreateFileIconWhenLoadingConstantStateFails() {
        testCreateFileIcon(expectSuccess = false, loadingConstantStateSucceeds = false)
    }

    @Test
    fun testCreateFileIconWhenLoadingDrawableFails() {
        testCreateFileIcon(expectSuccess = false, loadingDrawableSucceeds = false)
    }

    @Test
    fun testCreateFileIconWhenLoadingIconFails() {
        testCreateFileIcon(expectSuccess = false, loadingIconSucceeds = false)
    }

    @Test
    fun testCreateFileIconWhenLoadingTypeInfoFails() {
        testCreateFileIcon(expectSuccess = false, loadingTypeInfoSucceeds = false)
    }

    private fun testCreateFileIcon(
        expectSuccess: Boolean,
        loadingConstantStateSucceeds: Boolean = true,
        loadingDrawableSucceeds: Boolean = true,
        loadingIconSucceeds: Boolean = true,
        loadingTypeInfoSucceeds: Boolean = true,
    ) {
        // Mock loading type info.
        val typeInfo = mock<MimeTypeInfo>()
        whenever(contentResolver.getTypeInfo(any())).apply {
            if (loadingTypeInfoSucceeds) thenReturn(typeInfo)
            else thenThrow(RuntimeException("Failed to load type info"))
        }

        // Mock loading icon.
        val icon = mock<Icon>()
        whenever(typeInfo.icon).apply {
            if (loadingIconSucceeds) thenReturn(icon)
            else thenThrow(RuntimeException("Failed to load icon"))
        }

        // Mock loading drawable.
        val drawable = mock<Drawable>()
        whenever(icon.loadDrawable(any())).apply {
            if (loadingDrawableSucceeds) thenReturn(drawable)
            else thenThrow(RuntimeException("Failed to load drawable"))
        }

        // Mock loading constant state.
        val constantState = mock<Drawable.ConstantState>()
        whenever(constantState.newDrawable(any())).thenReturn(mock())
        whenever(drawable.constantState).apply {
            if (loadingConstantStateSucceeds) thenReturn(constantState)
            else thenThrow(RuntimeException("Failed to load constant state"))
        }

        // Attempt to create file icon.
        val result = provider.createFileIcon(iconFactory, mimeType = "image/png")

        // If successful, the created file icon should paint using the [FileIconDelegate].
        if (expectSuccess) assertTrue(result.newIcon(app, 0).delegate is FileIconDelegate)
        else assertThat(result).isSameInstanceAs(BitmapInfo.LOW_RES_INFO)
    }

    @Test
    fun testFolderIcon() {
        // The same folder icon should be reused across all home screen folder instances.
        assertThat(provider.folderIcon).isSameInstanceAs(provider.folderIcon)

        // The icon should have a custom shape and should paint using the [FolderIconDelegate].
        // Theming is not supported for the folder icon.
        assertThat(provider.folderIcon.defaultIconShape).isNotEqualTo(IconShape.EMPTY)
        assertTrue(provider.folderIcon.newIcon(app, 0).delegate is FolderIconDelegate)
        assertThat(provider.folderIcon.themedBitmap).isNull()

        // The icon's custom shape is dependent on the [idp] and should update dynamically.
        assertThat(provider.folderIcon.defaultIconShape.pathSize).isEqualTo(idp.iconBitmapSize)
        idp.iconBitmapSize *= 2
        val listener = argumentCaptor<OnIDPChangeListener>()
        verify(idp).addOnChangeListener(listener.capture())
        listener.firstValue.onIdpChanged(/* modelPropertiesChanged= */ true)
        assertThat(provider.folderIcon.defaultIconShape.pathSize).isEqualTo(idp.iconBitmapSize)

        // The listener registered to handle changes to [idp] should be cleaned up.
        val closeable = argumentCaptor<SafeCloseable>()
        verify(lifecycle).addCloseable(closeable.capture())
        closeable.firstValue.close()
        verify(idp).removeOnChangeListener(listener.firstValue)
    }
}
