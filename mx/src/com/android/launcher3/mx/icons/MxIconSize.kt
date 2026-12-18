package com.android.launcher3.mx.icons

import com.android.launcher3.LauncherPrefs
import com.android.launcher3.responsive.CalculatedCellSpec
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * User-chosen icon size as a percentage of the grid's predefined icon size.
 *
 * The scale applies to the icon only; labels keep their size. Upstream cell fitting still
 * shrinks icons that would not fit their cell, so large values are capped by the grid.
 */
object MxIconSize {

    const val MIN_PERCENT = 70
    const val MAX_PERCENT = 130
    const val STEP_PERCENT = 5
    const val DEFAULT_PERCENT = 100

    @JvmField val ICON_SIZE = LauncherPrefs.backedUpItem("mx_icon_size", DEFAULT_PERCENT)

    fun sanitize(percent: Int): Int {
        val clamped = percent.coerceIn(MIN_PERCENT, MAX_PERCENT)
        return MIN_PERCENT +
            ((clamped - MIN_PERCENT).toFloat() / STEP_PERCENT).roundToInt() * STEP_PERCENT
    }

    @JvmStatic
    fun read(prefs: LauncherPrefs): Int = sanitize(prefs.get(ICON_SIZE))

    fun write(prefs: LauncherPrefs, percent: Int) {
        prefs.put(ICON_SIZE to sanitize(percent))
    }

    /**
     * Bitmap resolution for [percent]: the predefined size up to 100%, and the size needed for
     * [MAX_PERCENT] above it.
     *
     * Only two levels exist because every change here invalidates the icon cache and reloads the
     * whole home screen, which shows as a flash when returning from settings. Steps within
     * either range now only rebuild the device profile.
     */
    @JvmStatic
    fun bitmapSize(iconBitmapSize: Int, percent: Int): Int {
        return if (percent > DEFAULT_PERCENT) ceil(iconBitmapSize * MAX_PERCENT / 100f).toInt()
        else iconBitmapSize
    }

    /** Scales the icon of a calculated workspace or All Apps cell spec. */
    fun scale(spec: CalculatedCellSpec, percent: Int): CalculatedCellSpec {
        if (percent == DEFAULT_PERCENT) return spec
        return spec.copy(iconSize = (spec.iconSize * percent / 100f).roundToInt())
    }
}
