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

import android.content.Context
import android.graphics.Bitmap.Config
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Build.VERSION.SDK_INT
import android.os.Build.VERSION_CODES.TIRAMISU
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.drawable.toDrawable
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.OnIDPChangeListener
import com.android.launcher3.R
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.BitmapInfo.Companion.LOW_RES_INFO
import com.android.launcher3.icons.FastBitmapDrawable
import com.android.launcher3.icons.FastBitmapDrawableDelegate
import com.android.launcher3.icons.FastBitmapDrawableDelegate.Companion.drawShaderInBounds
import com.android.launcher3.icons.GraphicsUtils
import com.android.launcher3.icons.GraphicsUtils.resize
import com.android.launcher3.icons.GraphicsUtils.resizeToContentSize
import com.android.launcher3.icons.IconShape
import com.android.launcher3.util.DaggerSingletonTracker
import javax.inject.Inject

/** Icon provider interface for home screen files/folders. */
interface HomeScreenFilesIconProvider {
    /** Cached icon to be used for folders. */
    val folderIcon: BitmapInfo

    /** Creates a file icon for the specified [mimeType]. */
    fun createFileIcon(iconFactory: BaseIconFactory, mimeType: String): BitmapInfo
}

/** No-op icon provider for home screen files/folders. */
class HomeScreenFilesNoOpIconProvider : HomeScreenFilesIconProvider {
    override val folderIcon = LOW_RES_INFO

    override fun createFileIcon(iconFactory: BaseIconFactory, mimeType: String) = LOW_RES_INFO
}

/** Icon provider for home screen files/folders. */
@LauncherAppSingleton
class HomeScreenFilesIconProviderImpl
@Inject
constructor(
    @ApplicationContext private val context: Context,
    @LauncherAppSingleton private val idp: InvariantDeviceProfile,
    @LauncherAppSingleton private val lifecycle: DaggerSingletonTracker,
    @LauncherAppSingleton private val themeManager: ThemeManager,
) : HomeScreenFilesIconProvider {
    override var folderIcon: BitmapInfo = createFolderIcon()
        private set

    init {
        val listener = OnIDPChangeListener { folderIcon = createFolderIcon() }
        idp.addOnChangeListener(listener)
        lifecycle.addCloseable { idp.removeOnChangeListener(listener) }
    }

    // NOTE: We need to provide an [icon] other than [BitmapInfo.LOW_RES_ICON] in order to use our
    // custom delegate factory. Otherwise [PlaceholderDelegateFactory] will be used when creating
    // new drawables.
    @WorkerThread
    override fun createFileIcon(iconFactory: BaseIconFactory, mimeType: String) =
        runCatching {
                BitmapInfo(
                    icon = ALPHA_BITMAP,
                    color = Color.TRANSPARENT,
                    delegateFactory =
                        FileIconDelegateFactory(
                            context.contentResolver
                                .getTypeInfo(mimeType)
                                .icon
                                .loadDrawable(context)!!
                                .constantState!!
                        ),
                )
            }
            .getOrElse {
                Log.e(TAG, "Unable to load file icon", it)
                LOW_RES_INFO
            }

    // NOTE: We need to provide an [icon] other than [BitmapInfo.LOW_RES_ICON] in order to use our
    // custom delegate factory. Otherwise [PlaceholderDelegateFactory] will be used when creating
    // new drawables.
    private fun createFolderIcon() =
        BitmapInfo(
            icon = ALPHA_BITMAP,
            color = Color.TRANSPARENT,
            defaultIconShape = createFolderIconShape(),
            delegateFactory = FolderIconDelegateFactory(),
        )

    private fun createFolderIconShape(): IconShape {
        val res = context.resources
        val data = res.getString(R.string.home_screen_files_folder_icon_path_data)
        val size = res.getInteger(R.integer.home_screen_files_folder_icon_path_intrinsic_size)
        val path = PathParser.createPathFromPathData(data).resize(size, idp.iconBitmapSize)
        return GraphicsUtils.generateIconShape(idp.iconBitmapSize, path)
    }

    /** Delegate factory for drawing file icons. */
    private inner class FileIconDelegateFactory(private val icon: Drawable.ConstantState) :
        FastBitmapDrawableDelegate.DelegateFactory {

        override fun newDelegate(
            bitmapInfo: BitmapInfo,
            iconShape: IconShape,
            paint: Paint,
            host: FastBitmapDrawable,
        ): FastBitmapDrawableDelegate = FileIconDelegate(icon, iconShape)
    }

    /** Delegate for drawing file icons. */
    @VisibleForTesting
    inner class FileIconDelegate(icon: Drawable.ConstantState, iconShape: IconShape) :
        FastBitmapDrawableDelegate {

        private val icon =
            createAdaptiveIcon(
                    context.getColor(R.color.home_screen_files_file_icon_bg_color),
                    InsetDrawable(icon.newDrawable(context.resources), FILE_ICON_INSETS),
                )
                .createThemed()
                .apply { setBounds(0, 0, iconShape.pathSize, iconShape.pathSize) }

        override fun drawContent(
            info: BitmapInfo,
            iconShape: IconShape,
            canvas: Canvas,
            bounds: Rect,
            paint: Paint,
        ) {
            canvas.drawBitmap(iconShape.shadowLayer, null, bounds, paint)
            canvas.resizeToContentSize(bounds, iconShape.pathSize.toFloat()) {
                clipPath(iconShape.path)
                icon.background.draw(this)
                icon.foreground.draw(this)
            }
        }

        override fun setAlpha(alpha: Int) {
            icon.alpha = alpha
        }

        override fun updateFilter(filter: ColorFilter?) {
            icon.colorFilter = filter
        }

        private fun createAdaptiveIcon(backgroundColor: Int, foreground: Drawable) =
            InsetDrawable(foreground, getAdaptiveIconExtraInsets()).let { icon ->
                if (SDK_INT < TIRAMISU) AdaptiveIconDrawable(backgroundColor.toDrawable(), icon)
                else AdaptiveIconDrawable(backgroundColor.toDrawable(), icon, icon)
            }

        private fun getAdaptiveIconExtraInsets(): Float {
            val extraInsetsFraction = AdaptiveIconDrawable.getExtraInsetFraction()
            return extraInsetsFraction / (1.0f + 2.0f * extraInsetsFraction)
        }

        private fun AdaptiveIconDrawable.createThemed() =
            themeManager.themeController?.createThemedAdaptiveIcon(context, this, null) ?: this
    }

    /** Delegate factory for drawing folder icons. */
    private inner class FolderIconDelegateFactory : FastBitmapDrawableDelegate.DelegateFactory {

        override fun newDelegate(
            bitmapInfo: BitmapInfo,
            iconShape: IconShape,
            paint: Paint,
            host: FastBitmapDrawable,
        ): FastBitmapDrawableDelegate = FolderIconDelegate(paint)
    }

    /** Delegate for drawing folder icons. */
    @VisibleForTesting
    inner class FolderIconDelegate(paint: Paint) : FastBitmapDrawableDelegate {

        init {
            paint.color = context.getColor(R.color.home_screen_files_folder_icon_color)
        }

        override fun drawContent(
            info: BitmapInfo,
            iconShape: IconShape,
            canvas: Canvas,
            bounds: Rect,
            paint: Paint,
        ) {
            canvas.drawShaderInBounds(bounds, info.defaultIconShape, paint, null)
        }
    }

    companion object {
        private val ALPHA_BITMAP = createBitmap(1, 1, Config.ALPHA_8)
        private const val FILE_ICON_INSETS = 9.0f / 48.0f
        private const val TAG = "HomeScreenFilesIconProvider"
    }
}
