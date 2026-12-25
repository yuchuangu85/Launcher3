package com.android.launcher3.mx.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import java.util.Random
import kotlin.math.sin

/**
 * Ladies dial 3: Aventurine Starlight (星空砂金石).
 * - Deep midnight-indigo aventurine glass dial sprinkled with deterministic metallic star flecks
 * - Delicate silver constellation lines & diamond point hour markers
 * - Tilt-reactive twinkling starlight highlights
 * - Fine pavé diamond-set white-gold bezel & deep sapphire cabochon crown
 * - 6 o'clock recessed starlit moonphase aperture & 9 o'clock slim power reserve arc
 * - Rhodium leaf hands + thin seconds hand with golden crescent-moon counterweight
 */
internal class AventurineStarlightDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()
    private val arcRect = RectF()

    private var cachedSky: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val skyBitmap = ensureSkyCache(iw, ih, g)

        // 1. Deep shadow & polished white-gold lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = false)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFF2F6FF.toInt(),
            darkColor = 0xFF4D5C78.toInt(),
        )

        // 2. Crown with deep midnight sapphire cabochon
        MxMechanicalClockCaseHelper.drawCabochonCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFF5F8FF.toInt(),
            midMetal = 0xFFAAB8D1.toInt(),
            darkMetal = 0xFF45526B.toInt(),
            cabochonLight = 0xFF5D9CFF.toInt(),
            cabochonDark = 0xFF0A1D52.toInt(),
        )

        // 3. Silver-white conical bezel + pavé diamond halo
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFFFFFFF.toInt(), 0xFF6B7C9C.toInt(), 0xFFDCE6F7.toInt(),
                0xFF394661.toInt(), 0xFFFFFFFF.toInt(), 0xFF7B8CAD.toInt(),
                0xFFFFFFFF.toInt(),
            ),
            rimColor = 0xFF1D273D.toInt(),
            density = density,
        )
        MxMechanicalClockCaseHelper.drawDiamondBezelRing(
            canvas, g, count = 40, paint = paint,
            tiltX = state.tiltX, tiltY = state.tiltY,
            ringRatio = 0.935f, diamondRatio = 0.019f,
        )

        // 4. Cached aventurine glass starfield & constellation plate
        canvas.drawBitmap(skyBitmap, 0f, 0f, null)

        // 5. Subtle animated twinkling bright stars reacting to time & tilt
        drawTwinklingStars(canvas, g, state)

        // 6. Live 6 o'clock recessed moonphase aperture
        val phase = MxMechanicalClockMath.moonPhaseProgress(state.nowMs)
        MxMechanicalClockCaseHelper.drawMoonphaseDisc(
            canvas = canvas,
            cx = g.cx,
            cy = g.cy + g.dialR * 0.41f,
            radius = g.dialR * 0.235f,
            phaseProgress = phase,
            paint = paint,
            clipPath = clipPath,
            rimLight = 0xFFE6EEFF.toInt(),
            rimDark = 0xFF4F6288.toInt(),
            skyTop = 0xFF050A1F.toInt(),
            skyBottom = 0xFF132254.toInt(),
        )

        // 7. Live 9 o'clock slim power reserve indicator needle
        drawPowerReserveArcNeedle(canvas, g, state)

        // 8. Inner concave depth shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 108)

        // 9. Rhodium-silver leaf hands
        val shadowDx = g.dialR * 0.018f - state.tiltX * g.dialR * 0.016f
        val shadowDy = g.dialR * 0.025f - state.tiltY * g.dialR * 0.015f
        MxMechanicalClockCaseHelper.drawLeafHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.50f,
            tail = g.dialR * 0.13f,
            halfWidth = g.dialR * 0.044f,
            shadowDx = shadowDx,
            shadowDy = shadowDy,
            paint = paint,
            path = path,
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFF8CA0C4.toInt(),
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
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFF7E92B8.toInt(),
        )

        // Thin sweeping seconds hand with golden crescent-moon tip
        drawCrescentSecondsHand(canvas, g, state.secondAngleDeg)

        // Central star-glint pinion cap
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.012f, g.cy - g.dialR * 0.012f, g.dialR * 0.042f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFAABCE0.toInt(), 0xFF3E4D6B.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.038f, paint)
        paint.shader = null

        // 10. Anti-reflective sapphire dome glare
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFF7EB4FF.toInt(),
            sheenStrength = 0.85f,
        )
    }

    private fun drawTwinklingStars(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val t = state.nowMs / 1000.0
        val stars = floatArrayOf(
            -0.46f, -0.34f, 0.42f, -0.38f, -0.22f, -0.52f,
            0.52f, -0.05f, -0.56f, 0.14f, 0.36f, 0.34f,
        )
        paint.reset()
        paint.isAntiAlias = true
        for (i in stars.indices step 2) {
            val sx = g.cx + stars[i] * g.dialR
            val sy = g.cy + stars[i + 1] * g.dialR
            val twinkle = 0.4f + 0.6f * sin(t * 2.1 + i * 1.3 + state.tiltX * 3.0).toFloat().let { (it + 1f) * 0.5f }
            val alpha = (90 + 165 * twinkle).toInt().coerceIn(0, 255)
            val arm = g.dialR * (0.022f + 0.018f * twinkle)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = g.dialR * 0.006f
            paint.color = Color.argb(alpha, 235, 244, 255)
            canvas.drawLine(sx - arm, sy, sx + arm, sy, paint)
            canvas.drawLine(sx, sy - arm, sx, sy + arm, paint)
            paint.style = Paint.Style.FILL
            canvas.drawCircle(sx, sy, g.dialR * 0.009f, paint)
        }
    }

    private fun drawPowerReserveArcNeedle(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val px = g.cx - g.dialR * 0.45f
        val py = g.cy
        val pr = g.dialR * 0.17f

        // Fine silver reserve arc
        arcRect.set(px - pr, py - pr, px + pr, py + pr)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.010f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0x55C8D8F5
        canvas.drawArc(arcRect, 125f, 110f, false, paint)

        val sweep = (state.batteryPercent.coerceIn(0, 100) / 100f) * 110f
        paint.color = if (state.isCharging) 0xFF7AD7FF.toInt() else 0xFFFFDC85.toInt()
        canvas.drawArc(arcRect, 125f, sweep, false, paint)

        // Tiny gold needle
        val angleDeg = MxMechanicalClockMath.powerReserveAngleDeg(state.batteryPercent, -145f, -35f)
        val save = canvas.save()
        canvas.translate(px, py)
        canvas.rotate(angleDeg)
        paint.strokeWidth = g.dialR * 0.009f
        paint.color = 0xFFFFEAB0.toInt()
        canvas.drawLine(0f, pr * 0.18f, 0f, -pr * 0.85f, paint)
        canvas.restoreToCount(save)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFE29A.toInt()
        canvas.drawCircle(px, py, g.dialR * 0.018f, paint)
    }

    private fun drawCrescentSecondsHand(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        angleDeg: Float,
    ) {
        val save = canvas.save()
        canvas.translate(g.cx, g.cy)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.010f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0xFFE8EEF9.toInt()
        canvas.drawLine(0f, g.dialR * 0.22f, 0f, -g.dialR * 0.78f, paint)

        // Golden crescent moon counterweight near the tail
        val my = g.dialR * 0.16f
        val mr = g.dialR * 0.036f
        paint.style = Paint.Style.FILL
        paint.color = 0xFFF2CF75.toInt()
        canvas.drawCircle(0f, my, mr, paint)
        paint.color = 0xFF0A1432.toInt()
        canvas.drawCircle(mr * 0.38f, my - mr * 0.12f, mr * 0.82f, paint)
        canvas.restoreToCount(save)
    }

    private fun ensureSkyCache(
        w: Int,
        h: Int,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
    ): Bitmap {
        val existing = cachedSky
        if (existing != null && cachedW == w && cachedH == h) return existing
        existing?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        paintAventurinePlate(Canvas(bmp), g)
        cachedSky = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintAventurinePlate(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Deep midnight aventurine glass gradient
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.22f, g.cy - g.dialR * 0.28f, g.dialR * 1.35f,
            intArrayOf(
                0xFF15275E.toInt(),
                0xFF0A1436.toInt(),
                0xFF050A1F.toInt(),
            ),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Deterministic copper-gold & silver aventurine micro-flecks
        val rng = Random(20261225L)
        for (i in 0 until 240) {
            val angle = rng.nextDouble() * Math.PI * 2.0
            val dist = kotlin.math.sqrt(rng.nextDouble()) * g.dialR * 0.96
            val sx = g.cx + (kotlin.math.cos(angle) * dist).toFloat()
            val sy = g.cy + (sin(angle) * dist).toFloat()
            val sr = g.dialR * (0.003f + rng.nextFloat() * 0.009f)
            val tint = rng.nextInt(3)
            paint.color = when (tint) {
                0 -> Color.argb(120 + rng.nextInt(135), 255, 255, 255)
                1 -> Color.argb(110 + rng.nextInt(125), 182, 212, 255)
                else -> Color.argb(110 + rng.nextInt(120), 250, 220, 148)
            }
            canvas.drawCircle(sx, sy, sr, paint)
        }

        // Delicate constellation linework in the upper sky
        val pts = floatArrayOf(
            -0.46f, -0.34f, -0.22f, -0.52f,
            0.05f, -0.46f, 0.24f, -0.30f, 0.42f, -0.38f,
        )
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.005f
        paint.color = 0x55C8DCFF
        path.reset()
        path.moveTo(g.cx + pts[0] * g.dialR, g.cy + pts[1] * g.dialR)
        for (i in 2 until pts.size step 2) {
            path.lineTo(g.cx + pts[i] * g.dialR, g.cy + pts[i + 1] * g.dialR)
        }
        canvas.drawPath(path, paint)

        // Starlight diamond hour indices (skip 6 for moonphase)
        for (hour in 1..12) {
            if (hour == 6) continue
            val deg = hour * 30f
            val r = g.dialR * 0.80f
            val hx = MxMechanicalClockMath.dialX(g.cx, r, deg)
            val hy = MxMechanicalClockMath.dialY(g.cy, r, deg)
            if (hour == 12) {
                paint.style = Paint.Style.FILL
                paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
                paint.textAlign = Paint.Align.CENTER
                paint.textSize = g.dialR * 0.13f
                paint.color = 0xFFF2F6FF.toInt()
                val fm = paint.fontMetrics
                canvas.drawText("XII", hx, hy - (fm.ascent + fm.descent) * 0.5f, paint)
            } else {
                MxMechanicalClockCaseHelper.drawDiamondIndex(
                    canvas, hx, hy,
                    if (hour % 3 == 0) g.dialR * 0.036f else g.dialR * 0.026f,
                    paint, sparkle = 0.9f,
                )
            }
        }

        // Subtle signature arc text
        paint.style = Paint.Style.FILL
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.056f
        paint.letterSpacing = 0.2f
        paint.color = 0xB8DCE8FF.toInt()
        canvas.drawText("CÉLESTE", g.cx, g.cy - g.dialR * 0.24f, paint)
        paint.letterSpacing = 0f

        canvas.restoreToCount(save)
    }

    override fun release() {
        cachedSky?.recycle()
        cachedSky = null
        cachedW = 0
        cachedH = 0
    }
}
