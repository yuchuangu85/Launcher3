package com.android.launcher3.mx.glass

import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.os.Build
import com.android.launcher3.mx.glass.MxGlassShaders.setGlassRect

/**
 * Colors and edge drawing shared by the glass folder panel and the glass folder icon, so both
 * surfaces read as the same material.
 */
internal class MxGlassMaterial(context: Context, private val surface: Surface) {

    enum class Surface { PANEL, ICON }

    private val density = context.resources.displayMetrics.density
    private val isDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    private val hairline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = density
    }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rimShader: RuntimeShader? =
        if (MxGlass.supportsShaders) MxGlassShaders.rim().also { rimPaint.shader = it } else null

    /** Blur radius, px, applied to whatever is behind the glass. */
    val blurRadius: Float = dp(if (surface == Surface.PANEL) 34f else 24f)

    /** Translucent body color drawn over the blurred backdrop. */
    fun tint(style: MxGlassStyle): Int {
        // LIQUID keeps the body clearer so the refraction and rim carry the look.
        val alpha = when {
            style == MxGlassStyle.LIQUID && surface == Surface.ICON -> 0x26
            style == MxGlassStyle.LIQUID -> 0x40
            surface == Surface.ICON -> 0x40
            else -> 0x66
        }
        val rgb = if (isDark) 0x1F1F23 else 0xFFFFFF
        return (alpha shl 24) or rgb
    }

    /**
     * Draws the edge of a rounded rect glass shape: a specular rim for LIQUID on API 33+, a
     * hairline otherwise.
     */
    fun drawEdge(
        canvas: Canvas, style: MxGlassStyle,
        left: Float, top: Float, right: Float, bottom: Float, cornerRadius: Float,
    ) {
        val shader = rimShader
        if (style == MxGlassStyle.LIQUID && shader != null && Build.VERSION.SDK_INT >= 33) {
            shader.setGlassRect(left, top, right, bottom, cornerRadius)
            shader.setFloatUniform("width", dp(if (surface == Surface.PANEL) 14f else 8f))
            shader.setFloatUniform("intensity", if (isDark) 0.7f else 1f)
            canvas.drawRoundRect(left, top, right, bottom, cornerRadius, cornerRadius, rimPaint)
        } else {
            hairline.color = if (isDark) 0x33FFFFFF else 0x59FFFFFF
            val inset = hairline.strokeWidth / 2
            canvas.drawRoundRect(
                left + inset, top + inset, right - inset, bottom - inset,
                cornerRadius, cornerRadius, hairline,
            )
        }
    }

    fun dp(value: Float): Float = value * density
}
