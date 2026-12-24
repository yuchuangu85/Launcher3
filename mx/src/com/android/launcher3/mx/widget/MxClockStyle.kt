package com.android.launcher3.mx.widget

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import androidx.annotation.StringRes
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.util.concurrent.CopyOnWriteArraySet

/** Visual skins for the built-in MX TSF-style clock widget. Keys are persisted; do not rename. */
enum class MxClockStyle(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
) {
    /** 3D split-flap mechanical clock with hinge crease and perspective flip animation. */
    FLIP(
        "flip",
        R.string.mx_clock_style_flip,
        R.string.mx_clock_style_flip_summary,
    ),
    /** Multi-layer concentric ring dial with sweeping 60fps second arc & battery ring. */
    RING(
        "ring",
        R.string.mx_clock_style_ring,
        R.string.mx_clock_style_ring_summary,
    ),
    /** Translucent liquid glass slab with tilt-reactive specular highlight. */
    LIQUID_GLASS(
        "liquid_glass",
        R.string.mx_clock_style_liquid,
        R.string.mx_clock_style_liquid_summary,
    ),
    /** Front-facing TSF-style domed clock that flips to a rotary alarm dial. */
    SPHERE(
        "sphere",
        R.string.mx_clock_style_sphere,
        R.string.mx_clock_style_sphere_summary,
    );

    fun next(): MxClockStyle {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        @JvmStatic
        fun fromKey(key: String?): MxClockStyle =
            entries.firstOrNull { it.key == key } ?: FLIP
    }
}

/** Cached preference and change broadcaster shared by all MX clock widget instances. */
object MxClockPrefs {
    @JvmField
    val STYLE = LauncherPrefs.backedUpItem("mx_clock_widget_style", MxClockStyle.FLIP.key)

    @Volatile private var cachedStyle = MxClockStyle.FLIP
    @Volatile private var initialized = false
    private var prefs: LauncherPrefs? = null
    private val listeners = CopyOnWriteArraySet<(MxClockStyle) -> Unit>()

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == STYLE.sharedPrefKey) {
            reload()
            val updated = cachedStyle
            MAIN_EXECUTOR.execute { listeners.forEach { it(updated) } }
        }
    }

    @JvmStatic
    fun getStyle(context: Context): MxClockStyle {
        ensureInitialized(context)
        return cachedStyle
    }

    @JvmStatic
    fun setStyle(context: Context, style: MxClockStyle) {
        ensureInitialized(context)
        prefs?.put(STYLE to style.key)
    }

    @JvmStatic
    fun cycleStyle(context: Context): MxClockStyle {
        val next = getStyle(context).next()
        setStyle(context, next)
        Toast.makeText(
            context,
            context.getString(R.string.mx_clock_style_switched, context.getString(next.labelRes)),
            Toast.LENGTH_SHORT,
        ).show()
        return next
    }

    fun addListener(listener: (MxClockStyle) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (MxClockStyle) -> Unit) {
        listeners.remove(listener)
    }

    fun openClockApp(context: Context) {
        val intents = arrayOf(
            Intent(AlarmClock.ACTION_SHOW_ALARMS),
            Intent(AlarmClock.ACTION_SHOW_TIMERS),
        )
        for (intent in intents) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                context.startActivity(intent)
                return
            } catch (_: ActivityNotFoundException) {
                // Try fallback.
            } catch (_: SecurityException) {
                // Try fallback.
            }
        }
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
        cachedStyle = MxClockStyle.fromKey(p.get(STYLE))
    }
}
