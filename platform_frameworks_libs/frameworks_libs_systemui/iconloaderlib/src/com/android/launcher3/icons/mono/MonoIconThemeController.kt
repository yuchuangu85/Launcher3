/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.icons.mono

import android.annotation.TargetApi
import android.content.Context
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Bitmap.Config.ALPHA_8
import android.graphics.Bitmap.Config.HARDWARE
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Shader.TileMode.CLAMP
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.AdaptiveIconDrawable.getExtraInsetFraction
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.DrawableWrapper
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.LayerDrawable
import android.os.Build
import androidx.core.graphics.withSave
import com.android.launcher3.BadgeProvider
import com.android.launcher3.Flags
import com.android.launcher3.icons.BaseIconFactory
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.ClockDrawableWrapper.ClockAnimationInfo
import com.android.launcher3.icons.GraphicsUtils.getColorMultipliedFilter
import com.android.launcher3.icons.IconThemeController
import com.android.launcher3.icons.MonochromeIconFactory
import com.android.launcher3.icons.SourceHint
import com.android.launcher3.icons.ThemedBitmap
import java.nio.ByteBuffer

@TargetApi(Build.VERSION_CODES.TIRAMISU)
class MonoIconThemeController(
    private val shouldForceThemeIcon: Boolean = false,
    private val colorProvider: (Context) -> ColorList = ThemedIconDelegate.Companion::getColors,
) : IconThemeController {

    override val themeID = "with-theme"

    override val badgeProvider: BadgeProvider = BadgeProvider.ColoredBadgeProvider(colorProvider)

    override fun createThemedBitmap(
        icon: AdaptiveIconDrawable,
        info: BitmapInfo,
        factory: BaseIconFactory,
        sourceHint: SourceHint?,
    ): ThemedBitmap {
        val currentDelegateFactory = info.delegateFactory
        if (currentDelegateFactory is ClockAnimationInfo) {
            val fullDrawable = currentDelegateFactory.baseDrawableState.newDrawable()
            val monoDrawable = (fullDrawable as? AdaptiveIconDrawable)?.monochrome?.mutate()

            if (monoDrawable is LayerDrawable) {
                return ClockThemedBitmap(
                    currentDelegateFactory.copy(
                        baseDrawableState = AdaptiveIconDrawable(null, monoDrawable).constantState!!
                    ),
                    colorProvider,
                )
            } else {
                return ThemedBitmap.NOT_SUPPORTED
            }
        }

        val mono = icon.monochrome
        if (mono != null) {
            return MonoThemedBitmap(
                InsetDrawable(mono, -getExtraInsetFraction()).toAlphaBitmap(factory.iconBitmapSize),
                colorProvider,
            )
        }

        if (Flags.forceMonochromeAppIcons() && shouldForceThemeIcon) {
            val monoFactory = MonochromeIconFactory(info.icon.width)
            val wrappedIcon = monoFactory.wrap(icon)
            return MonoThemedBitmap(
                wrappedIcon.toAlphaBitmap(factory.iconBitmapSize),
                colorProvider,
                monoFactory.luminanceDiff,
            )
        }

        return ThemedBitmap.NOT_SUPPORTED
    }

    private fun Drawable.toAlphaBitmap(size: Int): Bitmap {
        val result = Bitmap.createBitmap(size, size, ALPHA_8)
        setBounds(0, 0, size, size)
        draw(Canvas(result))
        return result
    }

    override fun decode(
        bytes: ByteArray,
        info: BitmapInfo,
        factory: BaseIconFactory,
        sourceHint: SourceHint,
    ): ThemedBitmap {
        val icon = info.icon
        val expectedSize = icon.height * icon.width

        return when (bytes.size) {
            expectedSize -> {
                MonoThemedBitmap(
                    ByteBuffer.wrap(bytes).readMonoBitmap(icon.width, icon.height),
                    colorProvider,
                )
            }
            (expectedSize + MonoThemedBitmap.DOUBLE_BYTE_SIZE) -> {
                val buffer = ByteBuffer.wrap(bytes)
                val monoBitmap = buffer.readMonoBitmap(icon.width, icon.height)
                val luminanceDelta = buffer.asDoubleBuffer().get()
                MonoThemedBitmap(monoBitmap, colorProvider, luminanceDelta)
            }
            else -> ThemedBitmap.NOT_SUPPORTED
        }
    }

    private fun ByteBuffer.readMonoBitmap(width: Int, height: Int): Bitmap {
        val monoBitmap = Bitmap.createBitmap(width, height, ALPHA_8)
        monoBitmap.copyPixelsFromBuffer(this)

        val hwMonoBitmap = monoBitmap.copy(HARDWARE, false /*isMutable*/)
        return hwMonoBitmap?.also { monoBitmap.recycle() } ?: monoBitmap
    }

    override fun createThemedAdaptiveIcon(
        context: Context,
        originalIcon: AdaptiveIconDrawable,
        info: BitmapInfo?,
    ): AdaptiveIconDrawable {

        originalIcon.mutate()
        originalIcon.monochrome?.let {
            val colors = colorProvider(context)
            // Do not scale down as the original drawable is already enlarged
            return@createThemedAdaptiveIcon AdaptiveIconDrawable(
                ColorDrawable(colors.iconBackgroundColor),
                TintedMonoDrawableWrapper(it, colors.iconForegroundColor),
            )
        }

        val themedBitmap = info?.themedBitmap as? MonoThemedBitmap ?: return originalIcon
        val colors = themedBitmap.getUpdatedColors(context)

        // Inject a previously generated monochrome icon
        // Use BitmapDrawable instead of FastBitmapDrawable so that the colorState is
        // preserved in constantState
        return AdaptiveIconDrawable(
            ColorDrawable(colors.iconBackgroundColor),
            ScaledMonoBitmapDrawable(themedBitmap.mono, colors.iconForegroundColor),
        )
    }

    /**
     * [DrawableWrapper] which a fixed tint. This allows any additional color filter to be
     * multiplied with the tint
     */
    private class TintedMonoDrawableWrapper(private val base: Drawable, private val tint: Int) :
        DrawableWrapper(base) {

        init {
            // Reset color filter so that the current tint gets applied
            colorFilter = null
        }

        override fun setColorFilter(colorFilter: ColorFilter?) {
            super.setColorFilter(getColorMultipliedFilter(tint, colorFilter))
        }

        override fun getConstantState(): ConstantState = MyConstantState(base.constantState!!, tint)

        private data class MyConstantState(val baseState: ConstantState, val tint: Int) :
            ConstantState() {
            override fun newDrawable() = TintedMonoDrawableWrapper(baseState.newDrawable(), tint)

            override fun newDrawable(res: Resources?) =
                TintedMonoDrawableWrapper(baseState.newDrawable(res), tint)

            override fun getChangingConfigurations(): Int = baseState.changingConfigurations
        }
    }

    /**
     * The generated mono bitmap is restricted to the visible region. But when drawing full adaptive
     * icon, the drawable might be drag outside the visible region to allow for parallax effect.
     * This drawable draws the bitmap by clamping the edge to that the edge pixel get repeated in
     * that case.
     */
    private class ScaledMonoBitmapDrawable(private val bitmap: Bitmap, private val tint: Int) :
        Drawable() {

        private val scale = 1f / (1f + 2 * getExtraInsetFraction())

        private val paint =
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
                color = tint
                shader = BitmapShader(bitmap, CLAMP, CLAMP)
            }

        override fun draw(canvas: Canvas) {
            val sizeX = bitmap.width.toFloat()
            val sizeY = bitmap.height.toFloat()
            val bounds = bounds
            canvas.withSave {
                canvas.clipRect(bounds)
                translate(bounds.left.toFloat(), bounds.top.toFloat())
                scale(bounds.width() / sizeX, bounds.height() / sizeY)

                canvas.scale(scale, scale, sizeX / 2, sizeY / 2)
                canvas.drawPaint(paint)
            }
        }

        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        override fun setAlpha(alpha: Int) {
            paint.alpha = alpha
        }

        override fun setColorFilter(filter: ColorFilter?) {
            paint.colorFilter = filter
        }

        override fun getConstantState(): ConstantState = MyConstantState(bitmap, tint)

        private data class MyConstantState(val bitmap: Bitmap, val tint: Int) : ConstantState() {
            override fun getChangingConfigurations(): Int = 0

            override fun newDrawable(): Drawable = ScaledMonoBitmapDrawable(bitmap, tint)
        }
    }
}
