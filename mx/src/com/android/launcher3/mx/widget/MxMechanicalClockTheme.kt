package com.android.launcher3.mx.widget

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.widget.Toast
import androidx.annotation.StringRes
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import java.util.Calendar
import java.util.concurrent.CopyOnWriteArraySet

/** Independent Haute Horlogerie dial designs for the standalone mechanical clock widget. */
enum class MxMechanicalClockTheme(
    val key: String,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
) {
    /** Deep sunburst midnight blue dial with 6 o'clock flying tourbillon and silver Dauphine hands. */
    MIDNIGHT(
        "midnight",
        R.string.mx_mechanical_clock_theme_midnight,
        R.string.mx_mechanical_clock_theme_midnight_summary,
    ),
    /** Openworked anthracite Côtes de Genève dial with rose-gold bridges and meshing gear train. */
    OBSIDIAN(
        "obsidian",
        R.string.mx_mechanical_clock_theme_obsidian,
        R.string.mx_mechanical_clock_theme_obsidian_summary,
    ),
    /** Grand feu ivory enamel dial with Roman numerals, railroad track, and blued Breguet hands. */
    IVORY(
        "ivory",
        R.string.mx_mechanical_clock_theme_ivory,
        R.string.mx_mechanical_clock_theme_ivory_summary,
    );

    fun next(): MxMechanicalClockTheme {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }

    companion object {
        @JvmStatic
        fun fromKey(key: String?): MxMechanicalClockTheme =
            entries.firstOrNull { it.key == key } ?: MIDNIGHT
    }
}

/** Live snapshot passed every frame to each independent mechanical dial renderer. */
internal data class MechanicalClockState(
    val nowMs: Long,
    val hour24: Int,
    val minute: Int,
    val second: Int,
    val millis: Int,
    val dayOfMonth: Int,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val tiltX: Float,
    val tiltY: Float,
    val pressScale: Float,
    val crownPress: Float, // 0..1 visual push animation when clicking the crown
) {
    val mechanicalSeconds: Float
        get() = MxMechanicalClockMath.mechanicalBeatSeconds(second, millis)

    val hourAngleDeg: Float
        get() = MxMechanicalClockMath.hourHandAngleDeg(hour24, minute, second)

    val minuteAngleDeg: Float
        get() = MxMechanicalClockMath.minuteHandAngleDeg(minute, mechanicalSeconds)

    val secondAngleDeg: Float
        get() = MxMechanicalClockMath.secondHandAngleDeg(mechanicalSeconds)

    companion object {
        fun capture(
            calendar: Calendar,
            nowMs: Long,
            batteryPercent: Int,
            isCharging: Boolean,
            tiltX: Float,
            tiltY: Float,
            pressScale: Float,
            crownPress: Float,
        ): MechanicalClockState {
            calendar.timeInMillis = nowMs
            return MechanicalClockState(
                nowMs = nowMs,
                hour24 = calendar.get(Calendar.HOUR_OF_DAY),
                minute = calendar.get(Calendar.MINUTE),
                second = calendar.get(Calendar.SECOND),
                millis = calendar.get(Calendar.MILLISECOND),
                dayOfMonth = calendar.get(Calendar.DAY_OF_MONTH),
                batteryPercent = batteryPercent.coerceIn(0, 100),
                isCharging = isCharging,
                tiltX = tiltX.coerceIn(-1f, 1f),
                tiltY = tiltY.coerceIn(-1f, 1f),
                pressScale = pressScale,
                crownPress = crownPress.coerceIn(0f, 1f),
            )
        }
    }
}

/** Contract implemented independently by each mechanical watch dial renderer. */
internal interface MechanicalDialRenderer {
    /** Interactive 3 o'clock winding crown bounds in widget coordinates (cycles dial theme). */
    val crownRect: RectF

    /** Draws the complete mechanical watch at the given size and state. */
    fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState)

    /** Releases any offscreen cached bitmaps when detached or replaced. */
    fun release()
}

/** Factory mapping each theme to its completely independent dial renderer class. */
internal object MxMechanicalDialRenderers {
    fun create(context: Context, theme: MxMechanicalClockTheme): MechanicalDialRenderer =
        when (theme) {
            MxMechanicalClockTheme.MIDNIGHT -> MidnightTourbillonDialRenderer(context)
            MxMechanicalClockTheme.OBSIDIAN -> ObsidianSkeletonDialRenderer(context)
            MxMechanicalClockTheme.IVORY -> IvoryEnamelDialRenderer(context)
        }
}

/** Persisted preference and change broadcaster shared by all mechanical clock widget instances. */
object MxMechanicalClockPrefs {
    @JvmField
    val THEME = LauncherPrefs.backedUpItem(
        "mx_mechanical_clock_theme",
        MxMechanicalClockTheme.MIDNIGHT.key,
    )

    @Volatile private var cachedTheme = MxMechanicalClockTheme.MIDNIGHT
    @Volatile private var initialized = false
    private var prefs: LauncherPrefs? = null
    private val listeners = CopyOnWriteArraySet<(MxMechanicalClockTheme) -> Unit>()

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == THEME.sharedPrefKey) {
            reload()
            val updated = cachedTheme
            MAIN_EXECUTOR.execute { listeners.forEach { it(updated) } }
        }
    }

    @JvmStatic
    fun getTheme(context: Context): MxMechanicalClockTheme {
        ensureInitialized(context)
        return cachedTheme
    }

    @JvmStatic
    fun setTheme(context: Context, theme: MxMechanicalClockTheme) {
        ensureInitialized(context)
        prefs?.put(THEME to theme.key)
    }

    @JvmStatic
    fun cycleTheme(context: Context): MxMechanicalClockTheme {
        val next = getTheme(context).next()
        setTheme(context, next)
        Toast.makeText(
            context,
            context.getString(
                R.string.mx_mechanical_clock_theme_switched,
                context.getString(next.labelRes),
            ),
            Toast.LENGTH_SHORT,
        ).show()
        return next
    }

    fun addListener(listener: (MxMechanicalClockTheme) -> Unit) {
        listeners.add(listener)
    }

    fun removeListener(listener: (MxMechanicalClockTheme) -> Unit) {
        listeners.remove(listener)
    }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = LauncherPrefs.get(context)
            prefs = p
            reload()
            p.addListener(prefListener, THEME)
            initialized = true
        }
    }

    private fun reload() {
        val p = prefs ?: return
        cachedTheme = MxMechanicalClockTheme.fromKey(p.get(THEME))
    }
}
