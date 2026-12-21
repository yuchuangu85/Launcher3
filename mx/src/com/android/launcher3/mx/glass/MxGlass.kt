package com.android.launcher3.mx.glass

import android.content.Context
import android.graphics.Canvas
import android.os.Build
import android.view.View
import android.view.WindowManager
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.util.Collections
import java.util.WeakHashMap

/** Folder material. Keys are persisted; do not rename them. */
enum class MxGlassStyle(val key: String) {
    /** Upstream folder look; every MX glass path is skipped. */
    NATIVE("native"),
    /** Blurred backdrop, translucent tint and a hairline edge. */
    FROSTED("frosted"),
    /** Frosted plus edge refraction and a specular rim (refraction needs API 33). */
    LIQUID("liquid");

    companion object {
        @JvmStatic
        fun fromKey(key: String?): MxGlassStyle = entries.firstOrNull { it.key == key } ?: NATIVE
    }
}

/**
 * Cached folder glass preference. Read on every folder and folder icon draw, so the value is kept
 * in memory and refreshed by a preference listener instead of being read from disk per frame.
 */
object MxGlass {

    @JvmField val STYLE = LauncherPrefs.backedUpItem("mx_folder_glass", MxGlassStyle.NATIVE.key)

    /** RuntimeShader (refraction and rim) is API 33; below that LIQUID draws like FROSTED. */
    @JvmStatic
    val supportsShaders: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    @Volatile private var style = MxGlassStyle.NATIVE
    @Volatile private var initialized = false
    private var prefs: LauncherPrefs? = null

    /** Views that drew glass, invalidated when the style changes. */
    private val drawnViews: MutableSet<View> = Collections.newSetFromMap(WeakHashMap())

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == STYLE.sharedPrefKey) {
            reload()
            MAIN_EXECUTOR.execute { drawnViews.toList().forEach(View::invalidate) }
        }
    }

    @JvmStatic
    fun style(context: Context): MxGlassStyle {
        ensureInitialized(context)
        return style
    }

    /**
     * Whether a cross-window blur region can be drawn on [canvas]. The regions need a hardware
     * canvas (drag previews and snapshots record in software) and window blur enabled by the
     * system. Uses the public WindowManager API: the injected window blur state is pinned to false
     * in this standalone build because its hidden listener API is unavailable.
     */
    internal fun canBlurBehindWindow(context: Context, canvas: Canvas): Boolean =
        canvas.isHardwareAccelerated && isWindowBlurAvailable(context)

    internal fun isWindowBlurAvailable(context: Context): Boolean =
        context.getSystemService(WindowManager::class.java)?.isCrossWindowBlurEnabled == true

    /** Remembers [view] so a style change repaints it. Main thread only. */
    internal fun trackDrawn(view: View) {
        drawnViews.add(view)
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = LauncherPrefs.get(context)
            prefs = p
            reload()
            p.addListener(prefListener, STYLE)
            initialized = true
        }
    }

    private fun reload() {
        val p = prefs ?: return
        style = MxGlassStyle.fromKey(p.get(STYLE))
    }
}
