package com.android.launcher3.mx.weather

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.annotation.WorkerThread
import com.android.launcher3.LauncherPrefs
import java.io.File
import java.io.IOException
import kotlin.math.max

/** Weather shown on the home screen overlay. Keys are persisted; do not rename them. */
enum class MxWeatherType(val key: String) {
    OFF("off"),
    SUN("sun"),
    CLOUDS("clouds"),
    RAIN("rain"),
    SNOW("snow"),
    FOG("fog");

    companion object {
        @JvmStatic
        fun fromKey(key: String?): MxWeatherType = entries.firstOrNull { it.key == key } ?: OFF
    }
}

/**
 * Settings and image storage for the home screen weather overlay.
 *
 * The weather shaders composite an image with the effect, but a standalone launcher is not granted
 * READ_WALLPAPER_INTERNAL. The user therefore picks the image in settings; the launcher keeps a
 * private copy and the overlay draws it, with the weather, over the workspace background only.
 * The system wallpaper is left unchanged.
 */
object MxWeather {

    private const val TAG = "MxWeather"
    private const val DIR = "mx_weather"
    private const val IMAGE_FILE = "image.png"

    @JvmField val TYPE = LauncherPrefs.backedUpItem("mx_weather_type", MxWeatherType.OFF.key)

    /** Bumped whenever a new image is saved so attached overlays reload it. */
    @JvmField val IMAGE_VERSION = LauncherPrefs.nonRestorableItem("mx_weather_image_version", 0L)

    /** The effects need API 34 (HardwareBufferRenderer, RuntimeShader input buffers). */
    @JvmStatic
    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE

    private fun imageFile(context: Context) = File(File(context.filesDir, DIR), IMAGE_FILE)

    @JvmStatic
    fun hasImage(context: Context): Boolean = imageFile(context).isFile

    /**
     * Loads the saved image scaled so its long side is at most [maxSide] pixels, or null when no
     * image has been picked or it cannot be decoded.
     */
    @JvmStatic
    @WorkerThread
    fun loadImage(context: Context, maxSide: Int = Int.MAX_VALUE): Bitmap? {
        val file = imageFile(context)
        if (!file.isFile) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: null.also { Log.w(TAG, "Could not decode $file") }
    }

    /**
     * Decodes [uri], scales it down to the screen size and saves the private copy. Returns false
     * when the image cannot be read or saved; the previous image is kept in that case.
     */
    @WorkerThread
    fun importImage(context: Context, uri: Uri): Boolean {
        val metrics = context.resources.displayMetrics
        val screenLong = max(metrics.widthPixels, metrics.heightPixels)
        val bitmap = try {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) {
                decoder, info, _ ->
                // Software bitmap: it is re-encoded below.
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longSide = max(info.size.width, info.size.height)
                if (longSide > screenLong) {
                    val scale = screenLong.toFloat() / longSide
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).toInt()),
                        max(1, (info.size.height * scale).toInt()),
                    )
                }
            }
        } catch (e: IOException) {
            Log.w(TAG, "Could not decode $uri", e)
            return false
        }

        val file = imageFile(context)
        val tmp = File(file.parentFile, "$IMAGE_FILE.tmp")
        try {
            file.parentFile?.mkdirs()
            tmp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            if (!tmp.renameTo(file)) throw IOException("rename failed")
        } catch (e: IOException) {
            Log.w(TAG, "Could not save weather image", e)
            tmp.delete()
            return false
        } finally {
            bitmap.recycle()
        }

        LauncherPrefs.get(context).put(IMAGE_VERSION to System.currentTimeMillis())
        return true
    }
}
