package com.android.launcher3.mx.effects

import android.content.Context
import androidx.annotation.StringRes
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.R
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/** Visual particle effects available when removing or uninstalling icons. */
enum class MxRemovalEffect(
    val key: String,
    @StringRes val label: Int,
    @StringRes val description: Int,
) {
    NONE(
        "none",
        R.string.mx_removal_effect_none,
        R.string.mx_removal_effect_none_desc,
    ),
    DISSOLVE(
        "dissolve",
        R.string.mx_removal_effect_dissolve,
        R.string.mx_removal_effect_dissolve_desc,
    ),
    FIREWORK(
        "firework",
        R.string.mx_removal_effect_firework,
        R.string.mx_removal_effect_firework_desc,
    ),
    VORTEX(
        "vortex",
        R.string.mx_removal_effect_vortex,
        R.string.mx_removal_effect_vortex_desc,
    ),
    SHATTER(
        "shatter",
        R.string.mx_removal_effect_shatter,
        R.string.mx_removal_effect_shatter_desc,
    ),
    STARDUST(
        "stardust",
        R.string.mx_removal_effect_stardust,
        R.string.mx_removal_effect_stardust_desc,
    );

    companion object {
        @JvmStatic
        fun fromKey(key: String?, fallback: MxRemovalEffect): MxRemovalEffect =
            entries.firstOrNull { it.key == key } ?: fallback
    }
}

/** Distinguishes removing a workspace shortcut from uninstalling an application. */
enum class MxRemovalAction(val defaultEffect: MxRemovalEffect) {
    DELETE(MxRemovalEffect.DISSOLVE),
    UNINSTALL(MxRemovalEffect.FIREWORK),
}

/** Persistent MX preferences for icon deletion and app uninstallation effects. */
object MxRemovalEffectPrefs {
    @JvmField
    val DELETE_EFFECT = LauncherPrefs.backedUpItem(
        "mx_delete_effect",
        MxRemovalAction.DELETE.defaultEffect.key,
    )

    @JvmField
    val UNINSTALL_EFFECT = LauncherPrefs.backedUpItem(
        "mx_uninstall_effect",
        MxRemovalAction.UNINSTALL.defaultEffect.key,
    )

    @JvmField
    val LAST_EDIT_ACTION = LauncherPrefs.backedUpItem(
        "mx_removal_last_action",
        MxRemovalAction.DELETE.name,
    )

    @JvmField
    val UNDO_REWIND = LauncherPrefs.backedUpItem(
        "mx_removal_undo_rewind",
        true,
    )

    @JvmStatic
    fun read(context: Context, action: MxRemovalAction): MxRemovalEffect =
        read(LauncherPrefs.get(context), action)

    @JvmStatic
    fun read(prefs: LauncherPrefs, action: MxRemovalAction): MxRemovalEffect = when (action) {
        MxRemovalAction.DELETE ->
            MxRemovalEffect.fromKey(prefs.get(DELETE_EFFECT), MxRemovalAction.DELETE.defaultEffect)
        MxRemovalAction.UNINSTALL ->
            MxRemovalEffect.fromKey(prefs.get(UNINSTALL_EFFECT), MxRemovalAction.UNINSTALL.defaultEffect)
    }

    @JvmStatic
    fun write(prefs: LauncherPrefs, action: MxRemovalAction, effect: MxRemovalEffect) {
        when (action) {
            MxRemovalAction.DELETE -> prefs.put(DELETE_EFFECT to effect.key)
            MxRemovalAction.UNINSTALL -> prefs.put(UNINSTALL_EFFECT to effect.key)
        }
    }

    @JvmStatic
    fun writeBoth(prefs: LauncherPrefs, effect: MxRemovalEffect) {
        prefs.put(DELETE_EFFECT to effect.key, UNINSTALL_EFFECT to effect.key)
    }

    @JvmStatic
    fun readLastEditAction(prefs: LauncherPrefs): MxRemovalAction =
        MxRemovalAction.entries.firstOrNull { it.name == prefs.get(LAST_EDIT_ACTION) }
            ?: MxRemovalAction.DELETE

    @JvmStatic
    fun writeLastEditAction(prefs: LauncherPrefs, action: MxRemovalAction) {
        prefs.put(LAST_EDIT_ACTION to action.name)
    }

    @JvmStatic
    fun isUndoRewindEnabled(context: Context): Boolean =
        LauncherPrefs.get(context).get(UNDO_REWIND)

    @JvmStatic
    fun isUndoRewindEnabled(prefs: LauncherPrefs): Boolean =
        prefs.get(UNDO_REWIND)

    @JvmStatic
    fun setUndoRewindEnabled(prefs: LauncherPrefs, enabled: Boolean) {
        prefs.put(UNDO_REWIND to enabled)
    }
}

/**
 * Pure geometry, trajectory, aerodynamic drag, and color-luminance math for the firework effect.
 * Kept free of Android runtime calls so it can be verified directly on the host JVM.
 */
object MxFireworkMath {
    const val LAUNCH_END = 0.34f
    const val IGNITION_END = 0.11f

    data class LaunchPlan(
        val startX: Float,
        val startY: Float,
        val controlX: Float,
        val controlY: Float,
        val apexX: Float,
        val apexY: Float,
        val burstRadius: Float,
    )

    /**
     * Plans a firework launch trajectory from the icon's position to a burst point in the upper
     * sky, keeping the bloom inside the viewport for both full screens and compact preview cards.
     */
    fun planLaunch(
        iconCenterX: Float,
        iconCenterY: Float,
        iconSize: Float,
        viewportWidth: Float,
        viewportHeight: Float,
        density: Float,
        driftUnit: Float,
        fromTopDropTarget: Boolean,
    ): LaunchPlan {
        val safeW = max(viewportWidth, 1f)
        val safeH = max(viewportHeight, 1f)
        val safeDensity = max(density, 0.5f)
        val safeIcon = max(iconSize, 8f * safeDensity)
        val drift = driftUnit.coerceIn(-1f, 1f)

        val maxByViewport = min(safeW * 0.40f, safeH * 0.24f)
        val minBurst = min(safeW * 0.28f, max(safeIcon * 1.15f, 34f * safeDensity))
        val burstRadius = maxByViewport.coerceAtMost(185f * safeDensity).coerceAtLeast(minBurst)

        val marginX = min(burstRadius * 0.85f, safeW * 0.34f)
        val startX = iconCenterX.coerceIn(safeIcon * 0.5f, (safeW - safeIcon * 0.5f).coerceAtLeast(safeIcon * 0.5f))
        val startY = if (fromTopDropTarget && iconCenterY < safeH * 0.45f) {
            safeH * 0.68f
        } else {
            iconCenterY.coerceIn(safeIcon * 0.5f, (safeH - safeIcon * 0.5f).coerceAtLeast(safeIcon * 0.5f))
        }

        val maxHorizontalDrift = min(safeW * 0.10f, 34f * safeDensity)
        val apexX = (startX + drift * maxHorizontalDrift)
            .coerceIn(marginX, (safeW - marginX).coerceAtLeast(marginX))

        val minApexY = min(burstRadius * 0.86f, safeH * 0.34f)
        val preferredApexY = max(minApexY, safeH * 0.23f)
        val minRise = max(safeIcon * 1.35f, safeH * 0.16f)
        val apexY = if (startY > preferredApexY + safeH * 0.14f) {
            // Shoot up into the upper sky; lower icons travel a dramatic vertical arc.
            (preferredApexY + (startY - preferredApexY) * 0.06f).coerceIn(minApexY, startY - minRise * 0.6f)
        } else {
            // Even top-row icons visibly climb upward before bursting.
            val topFloor = max(burstRadius * 0.42f, safeH * 0.10f)
            (startY - minRise).coerceAtLeast(min(topFloor, startY * 0.55f))
        }

        val controlX = startX + (apexX - startX) * 0.28f + drift * burstRadius * 0.10f
        val controlY = startY + (apexY - startY) * 0.65f
        return LaunchPlan(
            startX = startX,
            startY = startY,
            controlX = controlX,
            controlY = controlY,
            apexX = apexX,
            apexY = apexY,
            burstRadius = burstRadius,
        )
    }

    /** High initial thrust smoothly decelerating toward the apex under gravity. */
    fun launchEase(s: Float): Float {
        val clamped = s.coerceIn(0f, 1f)
        return 1f - (1f - clamped).pow(2.15f)
    }

    /** Brief downward mortar recoil right before blast-off (0 at start and after 0.16). */
    fun launchRecoilOffset(s: Float, maxRecoilPx: Float): Float {
        if (s <= 0f || s >= 0.16f) return 0f
        return sin((s / 0.16f) * PI).toFloat() * maxRecoilPx
    }

    fun bezierX(plan: LaunchPlan, u: Float): Float {
        val t = u.coerceIn(0f, 1f)
        val inv = 1f - t
        return inv * inv * plan.startX + 2f * inv * t * plan.controlX + t * t * plan.apexX
    }

    fun bezierY(plan: LaunchPlan, u: Float): Float {
        val t = u.coerceIn(0f, 1f)
        val inv = 1f - t
        return inv * inv * plan.startY + 2f * inv * t * plan.controlY + t * t * plan.apexY
    }

    /** Normalized aerodynamic drag curve: explosive burst start, silky sky deceleration. */
    fun dragDisplacement(t: Float, drag: Float = 3.4f): Float {
        val clamped = t.coerceIn(0f, 1f)
        if (drag <= 0.001f) return clamped
        val denom = 1f - exp(-drag)
        return ((1f - exp(-drag * clamped)) / denom).coerceIn(0f, 1f)
    }

    /**
     * Lifts sampled icon colors into radiant, legible firework hues so dark or desaturated app
     * icons still burst into crisp, luminous sparks on both light and dark wallpapers.
     */
    fun enhanceFireworkColor(argb: Int): Int {
        val r = ((argb ushr 16) and 0xFF) / 255f
        val g = ((argb ushr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC

        val sat = if (maxC <= 0.0001f) 0f else delta / maxC
        if (delta < 0.06f || sat < 0.14f) {
            // Monochrome / neutral icons become warm golden-champagne or luminous ice-silver.
            return if (maxC < 0.35f) 0xFFFFD166.toInt() else 0xFF8BE9FD.toInt()
        }

        val hue = when {
            delta <= 0.0001f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }.let { if (it < 0f) it + 360f else it }

        val boostedSat = sat.coerceIn(0.68f, 0.96f)
        val boostedVal = maxC.coerceIn(0.84f, 1.0f)
        return hsvToArgb(hue, boostedSat, boostedVal)
    }

    /** Produces a brighter white-hot tip tint from a firework ray color. */
    fun hotCoreColor(argb: Int, mixWhite: Float = 0.72f): Int {
        val t = mixWhite.coerceIn(0f, 1f)
        val r = ((argb ushr 16) and 0xFF)
        val g = ((argb ushr 8) and 0xFF)
        val b = (argb and 0xFF)
        val nr = (r + (255 - r) * t).roundToInt().coerceIn(0, 255)
        val ng = (g + (255 - g) * t).roundToInt().coerceIn(0, 255)
        val nb = (b + (255 - b) * t).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (nr shl 16) or (ng shl 8) or nb
    }

    internal fun hsvToArgb(hue: Float, sat: Float, value: Float): Int {
        val h = ((hue % 360f) + 360f) % 360f
        val c = value * sat
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = value - c
        val (rf, gf, bf) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((rf + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((gf + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((bf + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
