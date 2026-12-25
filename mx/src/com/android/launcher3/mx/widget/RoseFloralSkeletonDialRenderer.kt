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
import kotlin.math.cos
import kotlin.math.sin

/**
 * Ladies dial 2: Rose Gold Floral Skeleton (玫瑰金花瓣镂空).
 * - Openworked warm rose-champagne movement well exposing meshing golden gears & ruby jewels
 * - Sculptural 8-petal rose-gold filigree bridge radiating from the center arbor
 * - 6 o'clock oscillating balance wheel and breathing concentric hairspring
 * - Outer mother-of-pearl chapter ring with teardrop petal hour markers
 * - Rose-gold conical bezel & deep sapphire cabochon crown
 */
internal class RoseFloralSkeletonDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()

    private var cachedFrame: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val frameBitmap = ensureFrameCache(iw, ih, g)

        // 1. Soft shadow
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = true)

        // 2. Rose-gold crown with sapphire cabochon accent
        MxMechanicalClockCaseHelper.drawCabochonCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFFFE4D6.toInt(),
            midMetal = 0xFFD99A82.toInt(),
            darkMetal = 0xFF8C4E3C.toInt(),
            cabochonLight = 0xFF69A8FF.toInt(),
            cabochonDark = 0xFF14357A.toInt(),
        )

        // 3. Conical polished rose-gold bezel
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFFFE8DC.toInt(), 0xFFB06D58.toInt(), 0xFFF5C9B6.toInt(),
                0xFF7D4535.toInt(), 0xFFFFE8DC.toInt(), 0xFFB87660.toInt(),
                0xFFFFE8DC.toInt(),
            ),
            rimColor = 0xFF6E3D2E.toInt(),
            density = density,
        )

        // 4. Live openworked movement layer (deep warm plate, gears, balance wheel)
        drawLiveMovement(canvas, g, state)

        // 5. Cached rose-gold floral petal filigree bridge + pearl chapter ring
        canvas.drawBitmap(frameBitmap, 0f, 0f, null)

        // 6. Inner concave shadow for sculptural depth
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 62)

        // 7. High-contrast rose-gold leaf hands
        val shadowDx = g.dialR * 0.022f - state.tiltX * g.dialR * 0.018f
        val shadowDy = g.dialR * 0.030f - state.tiltY * g.dialR * 0.016f
        MxMechanicalClockCaseHelper.drawLeafHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.51f,
            tail = g.dialR * 0.13f,
            halfWidth = g.dialR * 0.056f,
            shadowDx = shadowDx,
            shadowDy = shadowDy,
            paint = paint,
            path = path,
            lightColor = 0xFFFFF4EC.toInt(),
            darkColor = 0xFF8E4130.toInt(),
            outlineColor = 0xCC2A1410.toInt(),
            lumeColor = 0xFFFFF8F0.toInt(),
        )
        MxMechanicalClockCaseHelper.drawLeafHand(
            canvas, g.cx, g.cy, state.minuteAngleDeg,
            length = g.dialR * 0.75f,
            tail = g.dialR * 0.16f,
            halfWidth = g.dialR * 0.042f,
            shadowDx = shadowDx * 1.15f,
            shadowDy = shadowDy * 1.15f,
            paint = paint,
            path = path,
            lightColor = 0xFFFFF6EE.toInt(),
            darkColor = 0xFF853A2A.toInt(),
            outlineColor = 0xCC2A1410.toInt(),
            lumeColor = 0xFFFFF8F0.toInt(),
        )

        // Bright ivory central seconds hand for crisp contrast against dark skeleton plate
        var secSave = canvas.save()
        canvas.translate(g.cx + shadowDx * 1.2f, g.cy + shadowDy * 1.2f)
        canvas.rotate(state.secondAngleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.014f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = 0x55000000
        canvas.drawLine(0f, g.dialR * 0.20f, 0f, -g.dialR * 0.78f, paint)
        canvas.restoreToCount(secSave)

        secSave = canvas.save()
        canvas.translate(g.cx, g.cy)
        canvas.rotate(state.secondAngleDeg)
        paint.color = 0xFFFFF6EB.toInt()
        canvas.drawLine(0f, g.dialR * 0.20f, 0f, -g.dialR * 0.78f, paint)
        canvas.restoreToCount(secSave)

        // Central ruby-capped rose-gold pinion
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE8B09A.toInt()
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.046f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx, g.cy, g.dialR * 0.024f, paint)

        // 8. Sapphire dome reflection
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFFFFE5DC.toInt(),
            sheenStrength = 0.65f,
        )
    }

    private fun drawLiveMovement(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Deep plum-bronze openworked background plate so rose-gold gears & petals pop
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx, g.cy, g.dialR,
            intArrayOf(0xFF422C34.toInt(), 0xFF2B1C24.toInt(), 0xFF1D1219.toInt()),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Synchronized gear train in warm rose-gold & champagne brass
        val a1 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.2, 22, 22)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx - g.dialR * 0.28f, g.cy - g.dialR * 0.22f,
            g.dialR * 0.27f, 22, 5, a1,
            paint, path,
            fillColor = 0xFFD99A82.toInt(),
            highlightColor = 0xFFFFDFC7.toInt(),
            shadowColor = 0xFFA66C52.toInt(),
        )
        val a2 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.2, 22, 16, phaseOffsetDeg = 12.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx + g.dialR * 0.26f, g.cy - g.dialR * 0.20f,
            g.dialR * 0.22f, 16, 4, a2,
            paint, path,
            fillColor = 0xFFD6B98C.toInt(),
            highlightColor = 0xFFF2E2C9.toInt(),
            shadowColor = 0xFF9C8156.toInt(),
        )
        val a3 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.2, 22, 18, phaseOffsetDeg = 6.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx + g.dialR * 0.28f, g.cy + g.dialR * 0.20f,
            g.dialR * 0.20f, 18, 5, a3,
            paint, path,
            fillColor = 0xFFCC8D78.toInt(),
            highlightColor = 0xFFFFD8C8.toInt(),
            shadowColor = 0xFF995B4A.toInt(),
        )
        val a4 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.2, 22, 14, phaseOffsetDeg = 18.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx - g.dialR * 0.30f, g.cy + g.dialR * 0.16f,
            g.dialR * 0.18f, 14, 4, a4,
            paint, path,
            fillColor = 0xFFC2B5AE.toInt(),
            highlightColor = 0xFFEAE2DC.toInt(),
            shadowColor = 0xFF8C7E77.toInt(),
        )

        // Live 6 o'clock oscillating balance wheel and breathing hairspring
        val balAngle = MxMechanicalClockMath.balanceWheelAngleDeg(state.nowMs)
        val breath = MxMechanicalClockMath.hairspringBreathFactor(balAngle)
        MxMechanicalClockCaseHelper.drawBalanceWheelAndHairspring(
            canvas,
            cx = g.cx,
            cy = g.cy + g.dialR * 0.38f,
            radius = g.dialR * 0.23f,
            angleDeg = balAngle,
            breathFactor = breath,
            paint = paint,
            path = path,
            rimColor = 0xFFC98B63.toInt(),
            rimHighlight = 0xFFFFD3A8.toInt(),
            hairspringColor = 0xFF6DA6FF.toInt(),
        )

        // Exposed ruby pivot jewels
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx - g.dialR * 0.28f, g.cy - g.dialR * 0.22f, g.dialR * 0.036f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx + g.dialR * 0.26f, g.cy - g.dialR * 0.20f, g.dialR * 0.032f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx + g.dialR * 0.28f, g.cy + g.dialR * 0.20f, g.dialR * 0.030f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx - g.dialR * 0.30f, g.cy + g.dialR * 0.16f, g.dialR * 0.028f, paint)

        canvas.restoreToCount(save)
    }

    private fun ensureFrameCache(
        w: Int,
        h: Int,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
    ): Bitmap {
        val existing = cachedFrame
        if (existing != null && cachedW == w && cachedH == h) return existing
        existing?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        paintFloralFrame(Canvas(bmp), g)
        cachedFrame = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintFloralFrame(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // 8 sculptural rose-gold openwork floral petals radiating from center
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        val petalLen = g.dialR * 0.72f
        val petalW = g.dialR * 0.20f
        for (i in 0 until 8) {
            val deg = i * 45f
            val ps = canvas.save()
            canvas.translate(g.cx, g.cy)
            canvas.rotate(deg)
            path.reset()
            path.moveTo(0f, -g.dialR * 0.08f)
            path.cubicTo(-petalW, -petalLen * 0.40f, -petalW * 0.7f, -petalLen * 0.88f, 0f, -petalLen)
            path.cubicTo(petalW * 0.7f, -petalLen * 0.88f, petalW, -petalLen * 0.40f, 0f, -g.dialR * 0.08f)
            path.close()
            paint.strokeWidth = g.dialR * 0.026f
            paint.shader = LinearGradient(
                -petalW, 0f, petalW, -petalLen,
                intArrayOf(0xFFFFE5D6.toInt(), 0xFFD9947E.toInt(), 0xFF9C5B48.toInt()),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawPath(path, paint)
            paint.shader = null
            // Fine inner highlight filament
            paint.strokeWidth = g.dialR * 0.008f
            paint.color = 0x99FFF5EE.toInt()
            canvas.drawPath(path, paint)
            canvas.restoreToCount(ps)
        }

        // Outer mother-of-pearl chapter ring
        val innerR = g.dialR * 0.73f
        val midR = (innerR + g.dialR) * 0.5f
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR - innerR
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.2f, g.cy - g.dialR * 0.25f, g.dialR * 1.2f,
            intArrayOf(0xFFFFF8F5.toInt(), 0xFFF3E2E0.toInt(), 0xFFE6D4DA.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, midR, paint)
        paint.shader = null

        // Rose-gold inner rim collar separating chapter ring from skeleton well
        paint.strokeWidth = g.dialR * 0.024f
        paint.color = 0xFFD99780.toInt()
        canvas.drawCircle(g.cx, g.cy, innerR, paint)

        // Slotted rose-gold bridge screws at cardinal corners
        val screwAngles = floatArrayOf(45f, 135f, 225f, 315f)
        for ((idx, angle) in screwAngles.withIndex()) {
            val sx = MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.68f, angle)
            val sy = MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.68f, angle)
            MxMechanicalClockCaseHelper.drawSlottedScrew(
                canvas, sx, sy, g.dialR * 0.028f, angle + idx * 25f, paint, blued = false,
            )
        }

        // Teardrop / diamond hour indices around the pearl chapter ring
        for (hour in 1..12) {
            val deg = hour * 30f
            val r = g.dialR * 0.855f
            val ix = MxMechanicalClockMath.dialX(g.cx, r, deg)
            val iy = MxMechanicalClockMath.dialY(g.cy, r, deg)
            if (hour % 3 == 0) {
                val ps = canvas.save()
                canvas.translate(ix, iy)
                canvas.rotate(deg)
                path.reset()
                path.moveTo(0f, -g.dialR * 0.055f)
                path.lineTo(g.dialR * 0.026f, 0f)
                path.lineTo(0f, g.dialR * 0.045f)
                path.lineTo(-g.dialR * 0.026f, 0f)
                path.close()
                paint.style = Paint.Style.FILL
                paint.color = 0xFFD98F78.toInt()
                canvas.drawPath(path, paint)
                canvas.restoreToCount(ps)
            } else {
                MxMechanicalClockCaseHelper.drawDiamondIndex(
                    canvas, ix, iy, g.dialR * 0.029f, paint, sparkle = 0.85f,
                )
            }
        }

        // Tiny gold petal dots along the very outer perimeter
        paint.style = Paint.Style.FILL
        paint.color = 0x88B3725E.toInt()
        for (i in 0 until 60) {
            if (i % 5 == 0) continue
            val deg = i * 6f
            canvas.drawCircle(
                MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.945f, deg),
                MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.945f, deg),
                g.dialR * 0.007f,
                paint,
            )
        }

        canvas.restoreToCount(save)
    }

    override fun release() {
        cachedFrame?.recycle()
        cachedFrame = null
        cachedW = 0
        cachedH = 0
    }
}
