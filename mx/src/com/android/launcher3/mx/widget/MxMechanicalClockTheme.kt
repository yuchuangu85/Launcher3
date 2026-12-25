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

/** Separate mechanical watch collections exposed as independent widgets. */
enum class MxMechanicalClockCategory(
    val key: String,
    @StringRes val labelRes: Int,
) {
    CLASSIC("classic", R.string.mx_mechanical_clock_category_classic),
    LADIES("ladies", R.string.mx_mechanical_clock_category_ladies),
}

/** Independent Haute Horlogerie dial designs for mechanical clock widgets. */
enum class MxMechanicalClockTheme(
    val key: String,
    val category: MxMechanicalClockCategory,
    @StringRes val labelRes: Int,
    @StringRes val summaryRes: Int,
) {
    /** Deep sunburst midnight blue dial with 6 o'clock flying tourbillon and silver Dauphine hands. */
    MIDNIGHT(
        "midnight",
        MxMechanicalClockCategory.CLASSIC,
        R.string.mx_mechanical_clock_theme_midnight,
        R.string.mx_mechanical_clock_theme_midnight_summary,
    ),
    /** Openworked anthracite Côtes de Genève dial with rose-gold bridges and meshing gear train. */
    OBSIDIAN(
        "obsidian",
        MxMechanicalClockCategory.CLASSIC,
        R.string.mx_mechanical_clock_theme_obsidian,
        R.string.mx_mechanical_clock_theme_obsidian_summary,
    ),
    /** Grand feu ivory enamel dial with Roman numerals, railroad track, and blued Breguet hands. */
    IVORY(
        "ivory",
        MxMechanicalClockCategory.CLASSIC,
        R.string.mx_mechanical_clock_theme_ivory,
        R.string.mx_mechanical_clock_theme_ivory_summary,
    ),
    /** Iridescent mother-of-pearl dial with starlit moonphase aperture and diamond indices. */
    MOTHER_OF_PEARL(
        "mother_of_pearl",
        MxMechanicalClockCategory.LADIES,
        R.string.mx_mechanical_clock_theme_mother_of_pearl,
        R.string.mx_mechanical_clock_theme_mother_of_pearl_summary,
    ),
    /** Openworked rose-gold floral petal bridges with live meshing gears and balance wheel. */
    ROSE_FLORAL(
        "rose_floral",
        MxMechanicalClockCategory.LADIES,
        R.string.mx_mechanical_clock_theme_rose_floral,
        R.string.mx_mechanical_clock_theme_rose_floral_summary,
    ),
    /** Deep midnight aventurine glass dial with constellations and crescent seconds hand. */
    AVENTURINE(
        "aventurine",
        MxMechanicalClockCategory.LADIES,
        R.string.mx_mechanical_clock_theme_aventurine,
        R.string.mx_mechanical_clock_theme_aventurine_summary,
    ),
    /** Warm champagne silk guilloché dial with mother-of-pearl small-seconds sub-dial. */
    CHAMPAGNE_SILK(
        "champagne_silk",
        MxMechanicalClockCategory.LADIES,
        R.string.mx_mechanical_clock_theme_champagne_silk,
        R.string.mx_mechanical_clock_theme_champagne_silk_summary,
    );

    fun next(): MxMechanicalClockTheme {
        val group = byCategory(category)
        val idx = group.indexOf(this)
        return group[(idx + 1) % group.size]
    }

    companion object {
        @JvmStatic
        fun byCategory(category: MxMechanicalClockCategory): List<MxMechanicalClockTheme> =
            entries.filter { it.category == category }

        @JvmStatic
        fun defaultFor(category: MxMechanicalClockCategory): MxMechanicalClockTheme =
            when (category) {
                MxMechanicalClockCategory.CLASSIC -> MIDNIGHT
                MxMechanicalClockCategory.LADIES -> MOTHER_OF_PEARL
            }

        @JvmStatic
        @JvmOverloads
        fun fromKey(
            key: String?,
            category: MxMechanicalClockCategory = MxMechanicalClockCategory.CLASSIC,
        ): MxMechanicalClockTheme =
            entries.firstOrNull { it.key == key && it.category == category }
                ?: defaultFor(category)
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
            MxMechanicalClockTheme.MOTHER_OF_PEARL -> MotherOfPearlMoonphaseDialRenderer(context)
            MxMechanicalClockTheme.ROSE_FLORAL -> RoseFloralSkeletonDialRenderer(context)
            MxMechanicalClockTheme.AVENTURINE -> AventurineStarlightDialRenderer(context)
            MxMechanicalClockTheme.CHAMPAGNE_SILK -> ChampagneSilkDialRenderer(context)
        }
}

/** Persisted preference and change broadcaster isolated per mechanical clock category. */
object MxMechanicalClockPrefs {
    @JvmField
    val THEME = LauncherPrefs.backedUpItem(
        "mx_mechanical_clock_theme",
        MxMechanicalClockTheme.MIDNIGHT.key,
    )

    @JvmField
    val LADIES_THEME = LauncherPrefs.backedUpItem(
        "mx_ladies_mechanical_clock_theme",
        MxMechanicalClockTheme.MOTHER_OF_PEARL.key,
    )

    @Volatile private var cachedClassicTheme = MxMechanicalClockTheme.MIDNIGHT
    @Volatile private var cachedLadiesTheme = MxMechanicalClockTheme.MOTHER_OF_PEARL
    @Volatile private var initialized = false
    private var prefs: LauncherPrefs? = null
    private val classicListeners = CopyOnWriteArraySet<(MxMechanicalClockTheme) -> Unit>()
    private val ladiesListeners = CopyOnWriteArraySet<(MxMechanicalClockTheme) -> Unit>()

    private val prefListener = LauncherPrefChangeListener { key ->
        when (key) {
            THEME.sharedPrefKey -> {
                reloadClassic()
                val updated = cachedClassicTheme
                MAIN_EXECUTOR.execute { classicListeners.forEach { it(updated) } }
            }
            LADIES_THEME.sharedPrefKey -> {
                reloadLadies()
                val updated = cachedLadiesTheme
                MAIN_EXECUTOR.execute { ladiesListeners.forEach { it(updated) } }
            }
        }
    }

    @JvmStatic
    @JvmOverloads
    fun getTheme(
        context: Context,
        category: MxMechanicalClockCategory = MxMechanicalClockCategory.CLASSIC,
    ): MxMechanicalClockTheme {
        ensureInitialized(context)
        return when (category) {
            MxMechanicalClockCategory.CLASSIC -> cachedClassicTheme
            MxMechanicalClockCategory.LADIES -> cachedLadiesTheme
        }
    }

    @JvmStatic
    fun setTheme(context: Context, theme: MxMechanicalClockTheme) {
        ensureInitialized(context)
        val item = when (theme.category) {
            MxMechanicalClockCategory.CLASSIC -> THEME
            MxMechanicalClockCategory.LADIES -> LADIES_THEME
        }
        prefs?.put(item to theme.key)
    }

    @JvmStatic
    @JvmOverloads
    fun cycleTheme(
        context: Context,
        category: MxMechanicalClockCategory = MxMechanicalClockCategory.CLASSIC,
    ): MxMechanicalClockTheme {
        val next = getTheme(context, category).next()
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
        classicListeners.add(listener)
    }

    fun removeListener(listener: (MxMechanicalClockTheme) -> Unit) {
        classicListeners.remove(listener)
    }

    fun addListener(
        category: MxMechanicalClockCategory,
        listener: (MxMechanicalClockTheme) -> Unit,
    ) {
        listenersFor(category).add(listener)
    }

    fun removeListener(
        category: MxMechanicalClockCategory,
        listener: (MxMechanicalClockTheme) -> Unit,
    ) {
        listenersFor(category).remove(listener)
    }

    private fun listenersFor(
        category: MxMechanicalClockCategory,
    ): CopyOnWriteArraySet<(MxMechanicalClockTheme) -> Unit> =
        when (category) {
            MxMechanicalClockCategory.CLASSIC -> classicListeners
            MxMechanicalClockCategory.LADIES -> ladiesListeners
        }

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = LauncherPrefs.get(context)
            prefs = p
            reloadClassic()
            reloadLadies()
            p.addListener(prefListener, THEME, LADIES_THEME)
            initialized = true
        }
    }

    private fun reloadClassic() {
        val p = prefs ?: return
        cachedClassicTheme = MxMechanicalClockTheme.fromKey(
            p.get(THEME),
            MxMechanicalClockCategory.CLASSIC,
        )
    }

    private fun reloadLadies() {
        val p = prefs ?: return
        cachedLadiesTheme = MxMechanicalClockTheme.fromKey(
            p.get(LADIES_THEME),
            MxMechanicalClockCategory.LADIES,
        )
    }
}
