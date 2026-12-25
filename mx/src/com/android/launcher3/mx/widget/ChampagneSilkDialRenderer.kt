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
import android.graphics.Typeface
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Ladies dial 4: Champagne Silk Guilloché (香槟丝绸波纹).
 * - Warm champagne-gold sunray silk dial engraved with sinusoidal guilloché waves
 * - Slim diamond-accented champagne-gold bezel & warm citrine/pearl cabochon crown
 * - Diamond dot indices alternating with slender applied gold baton markers
 * - Recessed 6 o'clock mother-of-pearl small-seconds sub-dial with delicate gold frame
 * - 3 o'clock beveled ivory date window & champagne-gold teardrop leaf hands
 */
internal class ChampagneSilkDialRenderer(context: Context) : MechanicalDialRenderer {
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

        // 1. Soft shadow & warm champagne-gold lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = true)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFFFF1C7.toInt(),
            darkColor = 0xFF9E7B3B.toInt(),
        )

        // 2. Fluted champagne-gold crown with honey-pearl cabochon
        MxMechanicalClockCaseHelper.drawCabochonCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFFFF0C4.toInt(),
            midMetal = 0xFFD6B46A.toInt(),
            darkMetal = 0xFF8C6A2E.toInt(),
            cabochonLight = 0xFFFFF7E0.toInt(),
            cabochonDark = 0xFFCFA551.toInt(),
        )

        // 3. Conical champagne-gold bezel + delicate spaced diamond accents
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFFFF3D1.toInt(), 0xFFA6813E.toInt(), 0xFFF2D68F.toInt(),
                0xFF7D5D28.toInt(), 0xFFFFF5D9.toInt(), 0xFFB8924C.toInt(),
                0xFFFFF3D1.toInt(),
            ),
            rimColor = 0xFF6B4F1F.toInt(),
            density = density,
        )
        MxMechanicalClockCaseHelper.drawDiamondBezelRing(
            canvas, g, count = 24, paint = paint,
            tiltX = state.tiltX, tiltY = state.tiltY,
            ringRatio = 0.935f, diamondRatio = 0.019f,
        )

        // 4. Cached champagne silk guilloché plate
        canvas.drawBitmap(dialBitmap, 0f, 0f, null)

        // 5. Recessed 6 o'clock mother-of-pearl small-seconds sub-dial
        drawPearlSmallSeconds(canvas, g, state)

        // 6. Live 3 o'clock beveled ivory date window
        MxMechanicalClockCaseHelper.drawDateWindow(
            canvas,
            cx = g.cx + g.dialR * 0.46f,
            cy = g.cy,
            w = g.dialR * 0.215f,
            h = g.dialR * 0.16f,
            dayOfMonth = state.dayOfMonth,
            paint = paint,
            bgColor = 0xFFFFFBF0.toInt(),
            textColor = 0xFF4F3814.toInt(),
            frameLight = 0xFFFFEAB0.toInt(),
            frameDark = 0xFF9E7734.toInt(),
        )

        // 7. Inner bezel shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 52)

        // 8. Warm gold leaf hour & minute hands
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
            lightColor = 0xFFFFEAB0.toInt(),
            darkColor = 0xFF8C6322.toInt(),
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
            lightColor = 0xFFFFF0C4.toInt(),
            darkColor = 0xFF7E581D.toInt(),
        )

        // Central champagne-gold pinion boss
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.012f, g.cy - g.dialR * 0.012f, g.dialR * 0.042f,
            intArrayOf(0xFFFFF7DE.toInt(), 0xFFD4AC59.toInt(), 0xFF78551E.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.038f, paint)
        paint.shader = null

        // 9. Warm sapphire crystal reflection
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFFFFF2CF.toInt(),
            sheenStrength = 0.60f,
        )
    }

    private fun drawPearlSmallSeconds(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val sx = g.cx
        val sy = g.cy + g.dialR * 0.40f
        val sr = g.dialR * 0.24f

        // Gold outer rim ring
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            sx - sr, sy - sr, sx + sr, sy + sr,
            intArrayOf(0xFF9C7634.toInt(), 0xFFFFEAB0.toInt(), 0xFF9C7634.toInt()),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(sx, sy, sr * 1.07f, paint)
        paint.shader = null

        // Recessed mother-of-pearl sub-dial disc
        paint.shader = RadialGradient(
            sx - sr * 0.25f, sy - sr * 0.25f, sr * 1.3f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFF7F0EB.toInt(), 0xFFE6DCE2.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(sx, sy, sr, paint)
        paint.shader = null

        // Fine sub-seconds ticks
        paint.style = Paint.Style.STROKE
        for (i in 0 until 24) {
            val deg = i * 15f
            val major = i % 6 == 0
            paint.strokeWidth = max(0.7f, sr * if (major) 0.045f else 0.025f)
            paint.color = if (major) 0xFF8C6625.toInt() else 0x889E7A3B.toInt()
            canvas.drawLine(
                MxMechanicalClockMath.dialX(sx, sr * if (major) 0.78f else 0.85f, deg),
                MxMechanicalClockMath.dialY(sy, sr * if (major) 0.78f else 0.85f, deg),
                MxMechanicalClockMath.dialX(sx, sr * 0.94f, deg),
                MxMechanicalClockMath.dialY(sy, sr * 0.94f, deg),
                paint,
            )
        }

        // Small seconds needle (sweeping at mechanical beat)
        val save = canvas.save()
        canvas.translate(sx, sy)
        canvas.rotate(state.secondAngleDeg)
        paint.strokeWidth = max(1.1f, sr * 0.048f)
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFF8E631E.toInt()
        canvas.drawLine(0f, sr * 0.22f, 0f, -sr * 0.80f, paint)
        canvas.restoreToCount(save)

        paint.style = Paint.Style.FILL
        paint.color = 0xFFD9AE57.toInt()
        canvas.drawCircle(sx, sy, sr * 0.085f, paint)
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
        paintSilkDial(Canvas(bmp), g)
        cachedDial = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintSilkDial(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Warm champagne silk base gradient
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.18f, g.cy - g.dialR * 0.22f, g.dialR * 1.35f,
            intArrayOf(
                0xFFFFF8E6.toInt(),
                0xFFF3E0B8.toInt(),
                0xFFE0C289.toInt(),
                0xFFCBA665.toInt(),
            ),
            floatArrayOf(0f, 0.40f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Concentric sinusoidal silk guilloché wave rings
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.75f, g.dialR * 0.007f)
        val rings = 12
        val steps = 72
        for (rIdx in 1..rings) {
            val baseR = g.dialR * (0.14f + rIdx * 0.068f)
            val amp = g.dialR * 0.014f
            path.reset()
            for (s in 0..steps) {
                val theta = (s.toDouble() / steps) * Math.PI * 2.0
                val wave = sin(theta * 12.0 + rIdx * 0.55) * amp
                val rad = baseR + wave.toFloat()
                val px = g.cx + (cos(theta) * rad).toFloat()
                val py = g.cy + (sin(theta) * rad).toFloat()
                if (s == 0) path.moveTo(px, py) else path.lineTo(px, py)
            }
            path.close()
            paint.color = if (rIdx % 2 == 0) 0x26FFFFFF else 0x1E8F6A29
            canvas.drawPath(path, paint)
        }

        // Minute track dashes
        paint.strokeWidth = max(0.7f, g.dialR * 0.007f)
        for (i in 0 until 60) {
            if (i % 5 == 0) continue
            val deg = i * 6f
            paint.color = 0x888F6A29.toInt()
            canvas.drawLine(
                MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.905f, deg),
                MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.905f, deg),
                MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.945f, deg),
                MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.945f, deg),
                paint,
            )
        }

        // Alternating diamond dots and slender gold baton markers (skip 3 for date, 6 for small seconds)
        for (hour in 1..12) {
            if (hour == 3 || hour == 6) continue
            val deg = hour * 30f
            val r = g.dialR * 0.785f
            val hx = MxMechanicalClockMath.dialX(g.cx, r, deg)
            val hy = MxMechanicalClockMath.dialY(g.cy, r, deg)
            if (hour == 12 || hour == 9) {
                val bs = canvas.save()
                canvas.translate(hx, hy)
                canvas.rotate(deg)
                paint.style = Paint.Style.FILL
                paint.color = 0xFF9C7228.toInt()
                if (hour == 12) {
                    canvas.drawRoundRect(-g.dialR * 0.030f, -g.dialR * 0.068f, -g.dialR * 0.008f, g.dialR * 0.068f, 4f, 4f, paint)
                    canvas.drawRoundRect(g.dialR * 0.008f, -g.dialR * 0.068f, g.dialR * 0.030f, g.dialR * 0.068f, 4f, 4f, paint)
                } else {
                    canvas.drawRoundRect(-g.dialR * 0.016f, -g.dialR * 0.062f, g.dialR * 0.016f, g.dialR * 0.062f, 4f, 4f, paint)
                }
                canvas.restoreToCount(bs)
            } else {
                MxMechanicalClockCaseHelper.drawDiamondIndex(
                    canvas, hx, hy, g.dialR * 0.032f, paint, sparkle = 0.85f,
                )
            }
        }

        // Delicate brand signature
        paint.style = Paint.Style.FILL
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.060f
        paint.letterSpacing = 0.18f
        paint.color = 0xFF8C6625.toInt()
        canvas.drawText("SOIE • GENÈVE", g.cx, g.cy - g.dialR * 0.25f, paint)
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
