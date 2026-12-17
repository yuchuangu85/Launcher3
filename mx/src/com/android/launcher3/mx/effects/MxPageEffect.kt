package com.android.launcher3.mx.effects

import androidx.annotation.StringRes
import com.android.launcher3.R
import kotlin.math.abs
import kotlin.math.tan

/** Home screen page transition styles, as offered by MIUI, ColorOS and EMUI launchers. */
enum class MxPageEffect(val key: String, @StringRes val label: Int) {
    CLASSIC("classic", R.string.mx_page_effect_classic),
    CUBE("cube", R.string.mx_page_effect_cube),
    FLIP("flip", R.string.mx_page_effect_flip),
    ROTATE("rotate", R.string.mx_page_effect_rotate),
    CASCADE("cascade", R.string.mx_page_effect_cascade),
    FADE("fade", R.string.mx_page_effect_fade),
    WAVE("wave", R.string.mx_page_effect_wave);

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

/**
 * Pure transform math shared by the workspace and the settings previews.
 *
 * `progress` follows PagedView.getScrollProgress: 0 when the page is centered, positive when the
 * page sits left of the screen center (leaving when swiping to the next page), negative when it
 * sits to the right. `stride` is the scroll distance between two pages.
 */
object MxPageTransforms {

    private const val ROTATE_DEGREES = 12.5f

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
