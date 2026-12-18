package com.android.launcher3.mx.weather

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.SizeF
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import androidx.annotation.RequiresApi
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherState
import com.android.launcher3.statemanager.StateManager.StateListener
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.views.BaseDragLayer
import com.android.wallpaper.weathereffects.graphics.WeatherEffect
import com.android.wallpaper.weathereffects.graphics.clouds.CloudsEffect
import com.android.wallpaper.weathereffects.graphics.clouds.CloudsEffectConfig
import com.android.wallpaper.weathereffects.graphics.fog.FogEffect
import com.android.wallpaper.weathereffects.graphics.fog.FogEffectConfig
import com.android.wallpaper.weathereffects.graphics.rain.RainEffect
import com.android.wallpaper.weathereffects.graphics.rain.RainEffectConfig
import com.android.wallpaper.weathereffects.graphics.snow.SnowEffect
import com.android.wallpaper.weathereffects.graphics.snow.SnowEffectConfig
import com.android.wallpaper.weathereffects.graphics.sun.SunEffect
import com.android.wallpaper.weathereffects.graphics.sun.SunEffectConfig
import kotlin.math.max

/**
 * Full-screen layer behind the workspace that draws the picked image with the selected weather.
 *
 * It only exists on API 34+ and only animates while the launcher is in [LauncherState.NORMAL] and
 * the window is visible; otherwise the frame loop stops and the last frame stays on screen.
 */
@SuppressLint("ViewConstructor")
@RequiresApi(34)
class MxWeatherView private constructor(private val launcher: Launcher) : View(launcher),
    Choreographer.FrameCallback {

    private val prefs = LauncherPrefs.get(launcher)
    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == MxWeather.TYPE.sharedPrefKey || key == MxWeather.IMAGE_VERSION.sharedPrefKey) {
            reload()
        }
    }
    private val stateListener = object : StateListener<LauncherState> {
        override fun onStateTransitionStart(toState: LauncherState) {
            inHomeState = false
            updateLoop()
        }

        override fun onStateTransitionComplete(finalState: LauncherState) {
            inHomeState = finalState == LauncherState.NORMAL
            updateLoop()
        }
    }

    private var effect: WeatherEffect? = null
    private var image: Bitmap? = null
    /** Transparent 1x1 foreground: no subject mask, so every weather layer covers the image. */
    private val emptyForeground = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    private var loadGeneration = 0
    private var inHomeState = true
    private var looping = false
    private var lastFrameNanos = 0L

    init {
        visibility = INVISIBLE
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        prefs.addListener(prefListener, MxWeather.TYPE, MxWeather.IMAGE_VERSION)
        launcher.stateManager.addStateListener(stateListener)
        inHomeState = launcher.stateManager.state == LauncherState.NORMAL
        reload()
    }

    override fun onDetachedFromWindow() {
        prefs.removeListener(prefListener, MxWeather.TYPE, MxWeather.IMAGE_VERSION)
        launcher.stateManager.removeStateListener(stateListener)
        loadGeneration++
        releaseEffect()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateLoop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            if (effect == null) createEffect() else effect?.resize(SizeF(w.toFloat(), h.toFloat()))
        }
    }

    /** Re-reads the weather type and image; decoding runs off the main thread. */
    private fun reload() {
        val generation = ++loadGeneration
        val type = MxWeatherType.fromKey(prefs.get(MxWeather.TYPE))
        if (type == MxWeatherType.OFF) {
            releaseEffect()
            return
        }
        val metrics = resources.displayMetrics
        val maxSide = max(metrics.widthPixels, metrics.heightPixels)
        UI_HELPER_EXECUTOR.execute {
            val bitmap = MxWeather.loadImage(context, maxSide)
            MAIN_EXECUTOR.execute {
                if (generation != loadGeneration || !isAttachedToWindow) {
                    bitmap?.recycle()
                    return@execute
                }
                releaseEffect()
                image = bitmap
                createEffect()
            }
        }
    }

    private fun createEffect() {
        val bitmap = image ?: return
        if (width <= 0 || height <= 0) return
        val type = MxWeatherType.fromKey(prefs.get(MxWeather.TYPE))
        val size = SizeF(width.toFloat(), height.toFloat())
        val assets = context.assets
        val density = resources.displayMetrics.density
        val fg = emptyForeground
        effect = when (type) {
            MxWeatherType.RAIN -> RainEffect(
                RainEffectConfig(assets, density), fg, bitmap,
                initialSurfaceSize = size, mainExecutor = context.mainExecutor,
                isPanAndZoomInExtendedWallpaperEffectsEnabled = false,
            )
            MxWeatherType.SNOW -> SnowEffect(
                SnowEffectConfig(assets, density), fg, bitmap,
                initialSurfaceSize = size, mainExecutor = context.mainExecutor,
                isPanAndZoomInExtendedWallpaperEffectsEnabled = false,
            )
            MxWeatherType.FOG -> FogEffect(
                FogEffectConfig(assets, density), fg, bitmap,
                initialSurfaceSize = size, isPanAndZoomInExtendedWallpaperEffectsEnabled = false,
            )
            MxWeatherType.CLOUDS -> CloudsEffect(
                CloudsEffectConfig(assets, density), fg, bitmap,
                initialSurfaceSize = size, isPanAndZoomInExtendedWallpaperEffectsEnabled = false,
            )
            MxWeatherType.SUN -> SunEffect(
                SunEffectConfig(assets, density), fg, bitmap,
                initialSurfaceSize = size, isPanAndZoomInExtendedWallpaperEffectsEnabled = false,
            )
            MxWeatherType.OFF -> null
        }
        visibility = if (effect != null) VISIBLE else INVISIBLE
        invalidate()
        updateLoop()
    }

    private fun releaseEffect() {
        effect?.release()
        effect = null
        image?.recycle()
        image = null
        visibility = INVISIBLE
        updateLoop()
    }

    private fun updateLoop() {
        val shouldLoop = effect != null && isAttachedToWindow && inHomeState &&
            windowVisibility == VISIBLE
        if (shouldLoop == looping) return
        looping = shouldLoop
        val choreographer = Choreographer.getInstance()
        if (shouldLoop) {
            lastFrameNanos = 0L
            choreographer.postFrameCallback(this)
        } else {
            choreographer.removeFrameCallback(this)
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!looping) return
        Choreographer.getInstance().postFrameCallback(this)
        val current = effect ?: return
        if (lastFrameNanos == 0L) lastFrameNanos = frameTimeNanos
        val deltaNanos = frameTimeNanos - lastFrameNanos
        // Cap at ~30fps: the shaders are full screen and the motion does not need more.
        if (deltaNanos != 0L && deltaNanos < FRAME_INTERVAL_NANOS) return
        lastFrameNanos = frameTimeNanos
        current.update(deltaNanos / 1_000_000L, frameTimeNanos)
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        effect?.draw(canvas)
    }

    companion object {
        private const val FRAME_INTERVAL_NANOS = 32_000_000L

        /**
         * Adds the overlay as the bottom-most child of [container] (the launcher DragLayer) so it
         * draws behind the workspace. It ignores the system bar insets so the image covers the
         * whole screen. No-op below API 34.
         */
        @JvmStatic
        fun attach(launcher: Launcher, container: BaseDragLayer<*>) {
            if (!MxWeather.isSupported) return
            // BaseDragLayer re-creates foreign LayoutParams (dropping ignoreInsets), so use its own.
            val lp = BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT,
            ).apply { ignoreInsets = true }
            container.addView(MxWeatherView(launcher), 0, lp)
        }
    }
}
