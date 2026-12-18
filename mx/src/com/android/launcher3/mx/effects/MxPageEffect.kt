package com.android.launcher3.mx.effects

import androidx.annotation.StringRes
import com.android.launcher3.R
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Home screen page transition styles, as offered by MIUI, ColorOS and EMUI launchers. */
enum class MxPageEffect(val key: String, @StringRes val label: Int) {
    CLASSIC("classic", R.string.mx_page_effect_classic),
    CUBE("cube", R.string.mx_page_effect_cube),
    FLIP("flip", R.string.mx_page_effect_flip),
    ROTATE("rotate", R.string.mx_page_effect_rotate),
    CASCADE("cascade", R.string.mx_page_effect_cascade),
    FADE("fade", R.string.mx_page_effect_fade),
    WAVE("wave", R.string.mx_page_effect_wave),
    CYLINDER("cylinder", R.string.mx_page_effect_cylinder),
    SPHERE("sphere", R.string.mx_page_effect_sphere),
    CAROUSEL("carousel", R.string.mx_page_effect_carousel),
    PAPER_CURL("paper_curl", R.string.mx_page_effect_paper_curl),
    BLINDS("blinds", R.string.mx_page_effect_blinds),
    CARD_SHUFFLE("card_shuffle", R.string.mx_page_effect_card_shuffle);

    internal val usesSurfaceProjection: Boolean
        get() = this == CYLINDER || this == SPHERE || this == PAPER_CURL || this == BLINDS

    companion object {
        fun fromKey(key: String?): MxPageEffect = entries.firstOrNull { it.key == key } ?: CLASSIC
    }
}

/** Transform for one page. Pivots are in pixels relative to the page's top-left corner. */
data class PageTransform(
    val translationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotation: Float = 0f,
    val scale: Float = 1f,
    val alpha: Float = 1f,
    val pivotX: Float,
    val pivotY: Float,
) {
    val isIdentity: Boolean
        get() = translationX == 0f && rotationY == 0f && rotation == 0f && scale == 1f &&
            alpha == 1f
}

data class CylinderFrame(
    val bend: Float,
    val halfAngle: Float,
    val depth: Float,
    val edgeProjection: Float,
    val pageBoundary: Float,
)

data class SphereLens(
    val radiusX: Float,
    val radiusY: Float,
    val edgeProjection: Float,
    val latitudeLimit: Float,
)

data class PaperCurlFrame(
    val hinge: Float,
    val radius: Float,
    val skew: Float,
    val strength: Float,
)

/**
 * Pure transform math shared by the workspace and the settings previews.
 *
 * `progress` follows PagedView.getScrollProgress: 0 when the page is centered, positive when the
 * page sits left of the screen center (leaving when swiping to the next page), negative when it
 * sits to the right. `stride` is the scroll distance between two pages.
 */
object MxPageTransforms {

    private const val ROTATE_DEGREES = 12.5f
    private const val CAROUSEL_MAX_TILT = 16f
    private const val CARD_TILT = 14f
    private const val CARD_UNDER_TILT = 0.4f
    private const val CARD_UNDER_SLIDE = 0.25f
    private const val CARD_SHRINK = 0.12f
    private const val CYLINDER_HALF_ANGLE = 1.08f
    private const val CYLINDER_DEPTH = 0.78f
    private const val CYLINDER_FLAT_FRACTION = 1f / 32f
    internal const val BLINDS_MAX_SLATS = 7
    private const val BLINDS_STAGGER = 0.36f

    internal fun isSurfaceActive(effect: MxPageEffect, progress: Float): Boolean = when (effect) {
        MxPageEffect.PAPER_CURL, MxPageEffect.BLINDS -> abs(progress) > 0f && abs(progress) < 1f
        MxPageEffect.CYLINDER, MxPageEffect.SPHERE -> isRoundSurfaceActive(progress)
        else -> false
    }

    private fun isRoundSurfaceActive(progress: Float): Boolean {
        val distance = abs(progress)
        return distance > CYLINDER_FLAT_FRACTION && distance < 1f - CYLINDER_FLAT_FRACTION
    }

    fun compute(
        effect: MxPageEffect,
        progress: Float,
        width: Float,
        height: Float,
        stride: Float,
    ): PageTransform {
        val p = progress.coerceIn(-1f, 1f)
        val centerX = width / 2
        val centerY = height / 2
        if (p == 0f) return PageTransform(pivotX = centerX, pivotY = centerY)
        return when (effect) {
            // Pages slide normally; WAVE moves the icons instead, see [waveOffset].
            MxPageEffect.CLASSIC, MxPageEffect.WAVE ->
                PageTransform(pivotX = centerX, pivotY = centerY)

            // Pages are faces of a cube turning around their shared edge.
            MxPageEffect.CUBE -> PageTransform(
                rotationY = -90f * p,
                pivotX = if (p > 0) width else 0f,
                pivotY = centerY,
            )

            // Preserve native slide. Tilt peaks at mid-swipe and vanishes at either end.
            MxPageEffect.CAROUSEL -> PageTransform(
                rotationY = -CAROUSEL_MAX_TILT * (4f * p * (1f - abs(p))),
                pivotX = centerX,
                pivotY = centerY,
            )

            MxPageEffect.CYLINDER, MxPageEffect.SPHERE, MxPageEffect.PAPER_CURL, MxPageEffect.BLINDS -> {
                // Keep both moving page containers centered so they share one projection viewport.
                PageTransform(
                    translationX = if (isSurfaceActive(effect, p)) stride * p else 0f,
                    alpha = if (abs(p) < 1f) 1f else 0f,
                    pivotX = centerX,
                    pivotY = centerY,
                )
            }

            // Cutting a deck: the left card swings off around its bottom edge while the right
            // card rises from underneath, travelling only a quarter of the swipe.
            MxPageEffect.CARD_SHUFFLE -> {
                val d = abs(p)
                PageTransform(
                    translationX = if (p < 0) stride * p * (1f - CARD_UNDER_SLIDE) else 0f,
                    rotation = if (p > 0) -CARD_TILT * d else CARD_TILT * CARD_UNDER_TILT * d,
                    scale = 1f - CARD_SHRINK * d,
                    alpha = 1f - d,
                    pivotX = centerX,
                    pivotY = height,
                )
            }

            // The page stays in place and turns over like a card; the back half is hidden.
            MxPageEffect.FLIP -> PageTransform(
                translationX = stride * p,
                rotationY = -180f * p,
                alpha = if (abs(p) <= 0.5f) 1f else 0f,
                pivotX = centerX,
                pivotY = centerY,
            )

            // Pages swing along an arc around a point far below the screen.
            MxPageEffect.ROTATE -> PageTransform(
                rotation = -ROTATE_DEGREES * p,
                pivotX = centerX,
                pivotY = centerX / tan(Math.toRadians(ROTATE_DEGREES / 2.0)).toFloat(),
            )

            // The leaving page stays behind, shrinking and fading out while the next slides over.
            // Pages are transparent icon grids, so a covered page must reach zero alpha.
            MxPageEffect.CASCADE ->
                if (p > 0) {
                    PageTransform(
                        translationX = stride * p,
                        scale = 1f - 0.2f * p,
                        alpha = 1f - p,
                        pivotX = centerX,
                        pivotY = centerY,
                    )
                } else {
                    PageTransform(pivotX = centerX, pivotY = centerY)
                }

            // Pages stay in place and cross-fade with a slight zoom out.
            MxPageEffect.FADE -> PageTransform(
                translationX = stride * p,
                scale = 1f - 0.12f * abs(p),
                alpha = 1f - abs(p),
                pivotX = centerX,
                pivotY = centerY,
            )
        }
    }

    /** Shared equatorial projection for Cylinder and Sphere, identical on both pages. */
    fun cylinderFrame(progress: Float): CylinderFrame? {
        val distance = abs(progress)
        if (!isRoundSurfaceActive(progress)) return null
        val ramp = ((minOf(distance, 1f - distance) - CYLINDER_FLAT_FRACTION) /
            (0.5f - CYLINDER_FLAT_FRACTION)).coerceIn(0f, 1f)
        // Advance the early bend without losing the zero slope at either end.
        val easedRamp = ramp + 0.75f * ramp * (1f - ramp)
        val bend = easedRamp * easedRamp * (3f - 2f * easedRamp)
        val halfAngle = CYLINDER_HALF_ANGLE * bend
        val depth = CYLINDER_DEPTH * bend
        if (halfAngle == 0f) return null
        fun project(angle: Float) = sin(angle) / (1f + depth * (1f - cos(angle)))
        val edge = project(halfAngle)
        val boundaryAngle = halfAngle * (if (progress > 0f) 1f - 2f * progress else -1f - 2f * progress)
        val boundary = project(boundaryAngle) / edge
        return CylinderFrame(bend, halfAngle, depth, edge, boundary)
    }

    /** The left sheet curls away, revealing the right page. Reverse paging unwinds the same curl. */
    fun paperCurlFrame(progress: Float): PaperCurlFrame? {
        if (!isSurfaceActive(MxPageEffect.PAPER_CURL, progress)) return null
        // Derive the left page remaining fraction from either side of the pair.
        val remaining = if (progress > 0f) 1f - progress else -progress
        val strength = 4f * remaining * (1f - remaining)
        return PaperCurlFrame(remaining, 0.15f * strength, 0.14f * strength, strength)
    }

    /** Each neighboring page uses the same slat timing; the rightmost slat starts first. */
    fun blindsSlatProgress(progress: Float, slat: Int, slatCount: Int): Float {
        val turn = if (progress < 0f) 1f + progress else progress
        if (slatCount <= 1) return turn.coerceIn(0f, 1f)
        val delay = BLINDS_STAGGER * (1f - slat.toFloat() / (slatCount - 1))
        return ((turn - delay) / (1f - BLINDS_STAGGER)).coerceIn(0f, 1f)
    }

    fun blindsGutter(leftEnd: Float, rightStart: Float): Float =
        if (rightStart >= leftEnd) (leftEnd + rightStart) * 0.5f else Float.NaN

    fun excludeBlindsCutsInside(candidates: FloatArray, left: Float, right: Float) {
        for (i in candidates.indices) {
            if (candidates[i] > left && candidates[i] < right) candidates[i] = Float.NaN
        }
    }

    fun sphereLens(frame: CylinderFrame, width: Float, height: Float, stride: Float): SphereLens {
        val ramp = (frame.bend / 0.9f).coerceIn(0f, 1f)
        val roundness = ramp * ramp * (3f - 2f * ramp)
        val limbBlend = roundness * roundness
        fun blend(from: Float, to: Float) = from + (to - from) * roundness
        val radius = minOf(width, height, stride) * 0.5f
        // Match native paging at low bend, then use one pixel radius and the true sphere limb.
        val limb = 1f / sqrt(1f + 2f * frame.depth)
        val latitudeAtLimb = acos(frame.depth / (1f + frame.depth))
        return SphereLens(
            radiusX = blend(stride * 0.5f, radius),
            radiusY = blend(height * 0.5f, radius),
            edgeProjection = frame.edgeProjection + (limb - frame.edgeProjection) * limbBlend,
            latitudeLimit = frame.halfAngle + (latitudeAtLimb - frame.halfAngle) * limbBlend,
        )
    }

    /**
     * Horizontal lag for an item in [MxPageEffect.WAVE]: lower rows trail the page further, so
     * the icons follow the finger like a wave. `rowFraction` is 0 at the top and 1 at the bottom.
     */
    fun waveOffset(progress: Float, stride: Float, rowFraction: Float): Float {
        val p = progress.coerceIn(-1f, 1f)
        return stride * p * 0.35f * rowFraction.coerceIn(0f, 1f)
    }

    /** Offset of the first or last page while pulled past the edge; `pull` is 0..1. */
    fun bounceOffset(pull: Float, width: Float): Float = width * 0.35f * pull.coerceIn(0f, 1f)
}
