package com.android.launcher3.mx.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Ladies dial 1: Mother-of-Pearl Moonphase (珍珠贝母月相).
 * - Iridescent cream/blush/aqua mother-of-pearl dial plate with subtle wave shimmer
 * - White-gold pavé diamond-set bezel & domed pearl cabochon winding crown
 * - 6 o'clock recessed starlit moonphase aperture driven by live synodic lunar math
 * - Delicate Roman numerals at 12/3/9 and brilliant-cut diamond hour indices
 * - Rose-gold leaf (feuille) hour & minute hands + slim sweeping star-counterweight seconds hand
 */
internal class MotherOfPearlMoonphaseDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()

    private var cachedDial: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val dialBitmap = ensureDialCache(iw, ih, g)

        // 1. Soft grounded shadow & slender white-gold lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = true)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFFA49BB0.toInt(),
        )

        // 2. Fluted crown with luminescent pearl cabochon
        MxMechanicalClockCaseHelper.drawCabochonCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFFFFFFF.toInt(),
            midMetal = 0xFFD9C9C0.toInt(),
            darkMetal = 0xFF8C7A72.toInt(),
            cabochonLight = 0xFFFFF8F2.toInt(),
            cabochonDark = 0xFFD6C2BA.toInt(),
        )

        // 3. Mirror-polished white-gold conical bezel + pavé diamond ring
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFFFFFFF.toInt(), 0xFFB8AEBC.toInt(), 0xFFF5EEF2.toInt(),
                0xFF8D8394.toInt(), 0xFFFFFFFF.toInt(), 0xFFC7BAC8.toInt(),
                0xFFFFFFFF.toInt(),
            ),
            rimColor = 0xFF6B6272.toInt(),
            density = density,
        )
        MxMechanicalClockCaseHelper.drawDiamondBezelRing(
            canvas, g, count = 36, paint = paint,
            tiltX = state.tiltX, tiltY = state.tiltY,
            ringRatio = 0.935f, diamondRatio = 0.020f,
        )

        // 4. Cached iridescent mother-of-pearl plate + indices
        canvas.drawBitmap(dialBitmap, 0f, 0f, null)

        // 5. Dynamic tilt-reactive nacre iridescence sweep
        drawPearlIridescence(canvas, g, state)

        // 6. Live 6 o'clock recessed starlit moonphase aperture
        val phase = MxMechanicalClockMath.moonPhaseProgress(state.nowMs)
        MxMechanicalClockCaseHelper.drawMoonphaseDisc(
            canvas = canvas,
            cx = g.cx,
            cy = g.cy + g.dialR * 0.40f,
            radius = g.dialR * 0.255f,
            phaseProgress = phase,
            paint = paint,
            clipPath = clipPath,
            rimLight = 0xFFF5D8C7.toInt(),
            rimDark = 0xFF9C6D59.toInt(),
            skyTop = 0xFF10183B.toInt(),
            skyBottom = 0xFF283A7A.toInt(),
        )

        // 7. Subtle inner bezel shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 48)

        // 8. Rose-gold leaf (feuille) hour & minute hands
        val shadowDx = g.dialR * 0.018f - state.tiltX * g.dialR * 0.016f
        val shadowDy = g.dialR * 0.024f - state.tiltY * g.dialR * 0.015f
        MxMechanicalClockCaseHelper.drawLeafHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.50f,
            tail = g.dialR * 0.13f,
            halfWidth = g.dialR * 0.044f,
            shadowDx = shadowDx,
            shadowDy = shadowDy,
            paint = paint,
            path = path,
            lightColor = 0xFFFCE3D2.toInt(),
            darkColor = 0xFFB5725C.toInt(),
        )
        MxMechanicalClockCaseHelper.drawLeafHand(
            canvas, g.cx, g.cy, state.minuteAngleDeg,
            length = g.dialR * 0.74f,
            tail = g.dialR * 0.16f,
            halfWidth = g.dialR * 0.032f,
            shadowDx = shadowDx * 1.15f,
            shadowDy = shadowDy * 1.15f,
            paint = paint,
            path = path,
            lightColor = 0xFFFFEAE0.toInt(),
            darkColor = 0xFFA8644F.toInt(),
        )

        // Ultra-slim rose-gold seconds hand with tiny star counterweight
        drawStarSecondsHand(canvas, g, state.secondAngleDeg, shadowDx * 1.2f, shadowDy * 1.2f)

        // Central rose-gold pinion cap
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.012f, g.cy - g.dialR * 0.012f, g.dialR * 0.042f,
            intArrayOf(0xFFFFF1E8.toInt(), 0xFFD99A82.toInt(), 0xFF7D4838.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.038f, paint)
        paint.shader = null

        // 9. Soft sapphire dome reflection
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFFFFE6F2.toInt(),
            sheenStrength = 0.58f,
        )
    }

    private fun drawPearlIridescence(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        val ox = state.tiltX * g.dialR * 0.45f
        val oy = state.tiltY * g.dialR * 0.45f
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx + ox, g.cy + oy, g.dialR * 1.15f,
            intArrayOf(0x36FFFFFF, 0x24BFE8F5, 0x22F5CCE0, 0x00FFFFFF),
            floatArrayOf(0f, 0.35f, 0.65f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null
        canvas.restoreToCount(save)
    }

    private fun drawStarSecondsHand(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        angleDeg: Float,
        shadowDx: Float,
        shadowDy: Float,
    ) {
        val len = g.dialR * 0.80f
        val tail = g.dialR * 0.22f
        val stroke = max(1.1f, g.dialR * 0.011f)

        var save = canvas.save()
        canvas.translate(g.cx + shadowDx, g.cy + shadowDy)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0x3A000000
        canvas.drawLine(0f, tail, 0f, -len, paint)
        canvas.restoreToCount(save)

        save = canvas.save()
        canvas.translate(g.cx, g.cy)
        canvas.rotate(angleDeg)
        paint.color = 0xFFD9917A.toInt()
        canvas.drawLine(0f, tail, 0f, -len, paint)

        // Small 4-point star counterweight
        val sr = g.dialR * 0.036f
        val sy = tail * 0.68f
        path.reset()
        for (i in 0 until 8) {
            val r = if (i % 2 == 0) sr else sr * 0.35f
            val a = i * Math.PI / 4.0
            val px = (sin(a) * r).toFloat()
            val py = sy - (cos(a) * r).toFloat()
            if (i == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        path.close()
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE8A992.toInt()
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)
    }

    private fun ensureDialCache(
        w: Int,
        h: Int,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
    ): Bitmap {
        val existing = cachedDial
        if (existing != null && cachedW == w && cachedH == h) return existing
        existing?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        paintDialPlate(Canvas(bmp), g)
        cachedDial = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintDialPlate(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Base warm nacre gradient
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.25f, g.cy - g.dialR * 0.30f, g.dialR * 1.45f,
            intArrayOf(
                0xFFFFFCFA.toInt(),
                0xFFF8EEF2.toInt(),
                0xFFEAF2F6.toInt(),
                0xFFF1E3EA.toInt(),
            ),
            floatArrayOf(0f, 0.38f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Subtle iridescent sweep veins reminiscent of natural mother-of-pearl
        paint.shader = SweepGradient(
            g.cx, g.cy,
            intArrayOf(
                0x28F6D0E0, 0x22C5ECFA, 0x18FFFFFF, 0x26D9CBF5,
                0x20FFE5D4, 0x24C5ECFA, 0x28F6D0E0,
            ),
            null,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Delicate wavy nacre contour arcs
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.8f, g.dialR * 0.008f)
        for (i in 1..6) {
            val r = g.dialR * (0.20f + i * 0.13f)
            paint.color = if (i % 2 == 0) 0x22FFFFFF else 0x14B89EB5
            canvas.drawCircle(
                g.cx + sin(i * 1.2).toFloat() * g.dialR * 0.08f,
                g.cy + cos(i * 0.9).toFloat() * g.dialR * 0.06f,
                r,
                paint,
            )
        }

        // Fine rose-gold minute dot track
        paint.style = Paint.Style.FILL
        for (i in 0 until 60) {
            if (i % 5 == 0) continue
            val deg = i * 6f
            val px = MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.91f, deg)
            val py = MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.91f, deg)
            paint.color = 0x99B57D6A.toInt()
            canvas.drawCircle(px, py, max(0.8f, g.dialR * 0.008f), paint)
        }

        // Applied diamond indices at 1,2,4,5,7,8,10,11 and slender Roman numerals at 12,3,9
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.135f
        val fm = paint.fontMetrics
        val vOff = -(fm.ascent + fm.descent) * 0.5f
        for (hour in 1..12) {
            if (hour == 6) continue // open for moonphase aperture
            val deg = hour * 30f
            val r = g.dialR * 0.775f
            val hx = MxMechanicalClockMath.dialX(g.cx, r, deg)
            val hy = MxMechanicalClockMath.dialY(g.cy, r, deg)
            if (hour == 12 || hour == 3 || hour == 9) {
                val numeral = when (hour) {
                    12 -> "XII"
                    3 -> "III"
                    else -> "IX"
                }
                paint.style = Paint.Style.FILL
                paint.color = 0xFF7D5347.toInt()
                canvas.drawText(numeral, hx, hy + vOff, paint)
            } else {
                MxMechanicalClockCaseHelper.drawDiamondIndex(
                    canvas, hx, hy, g.dialR * 0.036f, paint, sparkle = 0.85f,
                )
            }
        }

        // Delicate recessed inner ring framing the indices
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.75f, g.dialR * 0.006f)
        paint.color = 0x55B8836F
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.655f, paint)

        // Subtle signature text
        paint.style = Paint.Style.FILL
        paint.textSize = g.dialR * 0.062f
        paint.letterSpacing = 0.18f
        paint.color = 0xFF9C7266.toInt()
        canvas.drawText("NACRE • GENÈVE", g.cx, g.cy - g.dialR * 0.25f, paint)
        paint.letterSpacing = 0f

        canvas.restoreToCount(save)
    }

    override fun release() {
        cachedDial?.recycle()
        cachedDial = null
        cachedW = 0
        cachedH = 0
    }
}
