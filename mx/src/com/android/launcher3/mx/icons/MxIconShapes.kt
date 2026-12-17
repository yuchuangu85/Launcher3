package com.android.launcher3.mx.icons

import android.graphics.Path
import androidx.core.graphics.PathParser
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.SvgPathParser
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.toPath
import com.android.launcher3.R
import com.android.launcher3.shapes.IconShapeModel
import com.android.launcher3.shapes.ShapesProvider
import java.math.BigDecimal
import kotlin.math.roundToInt

/** Includes the system mask without duplicating the launcher shape catalog. */
object MxIconShapes {
    const val SYSTEM_KEY = ""
    private const val ROUNDNESS_PREFIX = "mx_roundness:"
    private const val ROUNDNESS_PERCENT = 100

    val options: List<IconShapeModel> =
        listOf(IconShapeModel(SYSTEM_KEY, R.string.mx_icon_shape_system, "")) +
            ShapesProvider.iconShapes

    private val square = options.firstOrNull { it.key == ShapesProvider.SQUARE_KEY }
    private val circle = options.first { it.key == ShapesProvider.CIRCLE_KEY }
    val supportsRoundness: Boolean get() = square != null

    private val roundnessMorph by lazy {
        val start = RoundedPolygon(
            SvgPathParser.parseFeatures(requireNotNull(square).pathString),
            centerX = 50f,
            centerY = 50f,
        )
        Morph(start, RoundedPolygon.circle(radius = 50f, centerX = 50f, centerY = 50f))
    }

    fun resolve(key: String?): IconShapeModel = findOverride(key) ?: options.first()

    /** Null leaves the system mask and folder fallback to ThemeManager. */
    fun findOverride(key: String?): IconShapeModel? {
        if (key.isNullOrEmpty()) return null
        options.firstOrNull { it.key == key }?.let { return it }
        val percent = customPercent(key) ?: return null
        val from = requireNotNull(square)
        val progress = percent.toFloat() / ROUNDNESS_PERCENT
        return IconShapeModel(
            key = "$ROUNDNESS_PREFIX$percent",
            titleId = R.string.mx_icon_shape_roundness,
            pathString = roundnessPathData(progress),
            folderRadiusRatio = from.folderRadiusRatio +
                (circle.folderRadiusRatio - from.folderRadiusRatio) * progress,
            shapeRadius = from.shapeRadius + (circle.shapeRadius - from.shapeRadius) * progress,
        )
    }

    fun roundnessForKey(key: String?): Float? = when {
        !supportsRoundness -> null
        key == ShapesProvider.SQUARE_KEY -> 0f
        key == ShapesProvider.CIRCLE_KEY -> 1f
        else -> customPercent(key)?.let { it.toFloat() / ROUNDNESS_PERCENT }
    }

    fun isCustomRoundness(key: String?): Boolean = customPercent(key) != null

    fun keyForRoundness(progress: Float): String {
        if (!supportsRoundness || !progress.isFinite()) return SYSTEM_KEY
        return when (val percent = (progress.coerceIn(0f, 1f) * ROUNDNESS_PERCENT).roundToInt()) {
            0 -> ShapesProvider.SQUARE_KEY
            ROUNDNESS_PERCENT -> ShapesProvider.CIRCLE_KEY
            else -> "$ROUNDNESS_PREFIX$percent"
        }
    }

    fun roundnessPreviewPath(progress: Float): Path = when {
        !progress.isFinite() || !supportsRoundness || progress >= 1f ->
            requireNotNull(PathParser.createPathFromPathData(circle.pathString))
        progress <= 0f ->
            requireNotNull(PathParser.createPathFromPathData(requireNotNull(square).pathString))
        else -> roundnessMorph.toPath(progress)
    }

    private fun customPercent(key: String?): Int? {
        if (!supportsRoundness || key == null || !key.startsWith(ROUNDNESS_PREFIX)) return null
        return key.removePrefix(ROUNDNESS_PREFIX).toIntOrNull()
            ?.takeIf { it in 1 until ROUNDNESS_PERCENT }
    }

    private fun roundnessPathData(progress: Float): String {
        val cubics = roundnessMorph.asCubics(progress)
        return buildString {
            fun point(x: Float, y: Float) {
                // The path parser treats letters as commands; never emit scientific notation.
                append(" ").append(BigDecimal(x.toString()).toPlainString())
                append(" ").append(BigDecimal(y.toString()).toPlainString())
            }
            append("M")
            point(cubics.first().anchor0X, cubics.first().anchor0Y)
            for (curve in cubics) {
                append(" C")
                point(curve.control0X, curve.control0Y)
                point(curve.control1X, curve.control1Y)
                point(curve.anchor1X, curve.anchor1Y)
            }
            append(" Z")
        }
    }
}
