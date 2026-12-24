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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Independent dial 1: Midnight Tourbillon (午夜陀飞轮).
 * - Deep sunburst midnight navy dial with concentric guilloché chapter ring
 * - Applied faceted silver baton indices (double baton at 12 o'clock)
 * - 6 o'clock open-heart flying tourbillon with 60s rotating cage, arched bridge & balance wheel
 * - Synchronized rose-gold / brass gear train visible inside the movement well
 * - 9 o'clock arc Power Reserve gauge (battery %) & 3 o'clock beveled date window
 * - Faceted rhodium Dauphine hands & sweeping teardrop seconds hand
 */
internal class MidnightTourbillonDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()
    private val arcRect = RectF()

    private var cachedDial: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val dialBitmap = ensureDialCache(iw, ih, g)

        // 1. Grounded cast shadow & sculpted stainless steel lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = false)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFE9EEF7.toInt(),
            darkColor = 0xFF4C5566.toInt(),
        )

        // 2. Interactive winding crown at 3 o'clock
        MxMechanicalClockCaseHelper.drawWindingCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFF2F5FB.toInt(),
            midMetal = 0xFF9AA4B5.toInt(),
            darkMetal = 0xFF3E4654.toInt(),
            accentRing = 0xFF6BA6FF.toInt(),
        )

        // 3. Conical brushed stainless steel bezel
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFEAF0FA.toInt(), 0xFF5D6778.toInt(), 0xFFC5CEDE.toInt(),
                0xFF2B313C.toInt(), 0xFFF4F7FC.toInt(), 0xFF5A6374.toInt(),
                0xFFEAF0FA.toInt(),
            ),
            rimColor = 0xFF1A202C.toInt(),
            density = density,
        )

        // 4. Cached static sunburst & guilloché dial plate
        canvas.drawBitmap(dialBitmap, 0f, 0f, null)

        // 5. Live 6 o'clock flying tourbillon & meshing gear train
        drawTourbillonAperture(canvas, g, state)

        // 6. Live 9 o'clock power reserve needle (battery %)
        drawPowerReserveNeedle(canvas, g, state)

        // 7. Live 3 o'clock beveled date window
        MxMechanicalClockCaseHelper.drawDateWindow(
            canvas,
            cx = g.cx + g.dialR * 0.50f,
            cy = g.cy,
            w = g.dialR * 0.23f,
            h = g.dialR * 0.17f,
            dayOfMonth = state.dayOfMonth,
            paint = paint,
            bgColor = 0xFFF2F4F8.toInt(),
            textColor = 0xFF0E1B33.toInt(),
            frameLight = 0xFFE8EEF8.toInt(),
            frameDark = 0xFF4F5D75.toInt(),
        )

        // 8. Inner concave bezel depth shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 118)

        // 9. Hands with dynamic tilt-reactive cast shadow
        val shadowDx = g.dialR * 0.022f - state.tiltX * g.dialR * 0.020f
        val shadowDy = g.dialR * 0.032f - state.tiltY * g.dialR * 0.018f

        // Hour hand (high-contrast faceted silver Dauphine)
        MxMechanicalClockCaseHelper.drawDauphineHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.54f,
            tail = g.dialR * 0.14f,
            halfWidth = g.dialR * 0.060f,
            shadowDx = shadowDx * 1.1f,
            shadowDy = shadowDy * 1.1f,
            paint = paint,
            path = path,
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFF6B7B99.toInt(),
            lumeColor = 0xFFE6F6FF.toInt(),
        )

        // Minute hand (longer high-contrast faceted silver Dauphine)
        MxMechanicalClockCaseHelper.drawDauphineHand(
            canvas, g.cx, g.cy, state.minuteAngleDeg,
            length = g.dialR * 0.78f,
            tail = g.dialR * 0.16f,
            halfWidth = g.dialR * 0.046f,
            shadowDx = shadowDx * 1.25f,
            shadowDy = shadowDy * 1.25f,
            paint = paint,
            path = path,
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFF60708E.toInt(),
            lumeColor = 0xFFE6F6FF.toInt(),
        )

        // Central sweeping seconds hand (ice-silver with rose-gold teardrop counterweight)
        drawSecondsHand(canvas, g, state.secondAngleDeg, shadowDx * 1.35f, shadowDy * 1.35f)

        // Central polished pinion cap
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0xFF4C5970.toInt()
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.050f, paint)
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.015f, g.cy - g.dialR * 0.015f, g.dialR * 0.048f,
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFAEB9CC.toInt(), 0xFF3E4A60.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.038f, paint)
        paint.shader = null

        // 10. Anti-reflective sapphire crystal dome reflection
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFF5FA8FF.toInt(),
            sheenStrength = 1.0f,
        )
    }

    private fun drawTourbillonAperture(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val tx = g.cx
        val ty = g.cy + g.dialR * 0.42f
        val tr = g.dialR * 0.30f

        // Deep movement cavity
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(tx, ty, tr, Path.Direction.CW)
        canvas.clipPath(clipPath)

        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            tx, ty, tr * 1.1f,
            intArrayOf(0xFF1A2233.toInt(), 0xFF0A0E17.toInt(), 0xFF04060A.toInt()),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(tx, ty, tr, paint)
        paint.shader = null

        // Synchronized meshing gear train behind the tourbillon cage
        val g1Angle = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 2.0, 18, 18)
        val g2Angle = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 2.0, 18, 12, phaseOffsetDeg = 15.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, tx - tr * 0.56f, ty - tr * 0.32f, tr * 0.54f,
            teeth = 18, spokes = 5, angleDeg = g1Angle,
            paint = paint, path = path,
            fillColor = 0xFFC59B5F.toInt(),
            highlightColor = 0xFFF0D39A.toInt(),
            shadowColor = 0x88000000.toInt(),
        )
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, tx + tr * 0.55f, ty - tr * 0.25f, tr * 0.42f,
            teeth = 12, spokes = 4, angleDeg = g2Angle,
            paint = paint, path = path,
            fillColor = 0xFFB8866B.toInt(),
            highlightColor = 0xFFEEC4A8.toInt(),
            shadowColor = 0x88000000.toInt(),
        )
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, tx - tr * 0.56f, ty - tr * 0.32f, tr * 0.08f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, tx + tr * 0.55f, ty - tr * 0.25f, tr * 0.07f, paint)

        // Rotating 60-second flying tourbillon outer carriage
        val cageAngle = state.secondAngleDeg
        val cageSave = canvas.save()
        canvas.translate(tx, ty)
        canvas.rotate(cageAngle)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, tr * 0.055f)
        paint.color = 0xFFD9E2F2.toInt()
        canvas.drawCircle(0f, 0f, tr * 0.72f, paint)
        for (i in 0 until 3) {
            val a = i * (2.0 * PI / 3.0)
            canvas.drawLine(
                (cos(a) * tr * 0.14f).toFloat(),
                (sin(a) * tr * 0.14f).toFloat(),
                (cos(a) * tr * 0.72f).toFloat(),
                (sin(a) * tr * 0.72f).toFloat(),
                paint,
            )
        }
        canvas.restoreToCount(cageSave)

        // 28,800 vph oscillating balance wheel & breathing hairspring
        val balAngle = MxMechanicalClockMath.balanceWheelAngleDeg(state.nowMs)
        val breath = MxMechanicalClockMath.hairspringBreathFactor(balAngle)
        MxMechanicalClockCaseHelper.drawBalanceWheelAndHairspring(
            canvas, tx, ty, tr * 0.66f, balAngle, breath,
            paint = paint, path = path,
            rimColor = 0xFFD3A663.toInt(),
            rimHighlight = 0xFFFFE4A8.toInt(),
            hairspringColor = 0xFF7CB7FF.toInt(),
        )

        // Slim horizontal arched steel tourbillon bridge across the window
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            tx - tr, ty, tx + tr, ty,
            intArrayOf(0xFF6B778C.toInt(), 0xFFF2F6FC.toInt(), 0xFF98A6BD.toInt(), 0xFFF2F6FC.toInt(), 0xFF5D6A80.toInt()),
            floatArrayOf(0f, 0.25f, 0.5f, 0.75f, 1f),
            Shader.TileMode.CLAMP,
        )
        val bh = tr * 0.11f
        canvas.drawRoundRect(tx - tr * 1.02f, ty - bh * 0.5f, tx + tr * 1.02f, ty + bh * 0.5f, bh, bh, paint)
        paint.shader = null
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, tx, ty, tr * 0.105f, paint)
        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, tx - tr * 0.80f, ty, tr * 0.085f, 32f, paint, blued = true)
        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, tx + tr * 0.80f, ty, tr * 0.085f, -48f, paint, blued = true)

        canvas.restoreToCount(save)

        // Chamfered steel bezel ring framing the tourbillon window
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1.4f, g.dialR * 0.022f)
        paint.shader = SweepGradient(
            tx, ty,
            intArrayOf(0xFFF3F7FD.toInt(), 0xFF5B6880.toInt(), 0xFFD2DBE9.toInt(), 0xFF364156.toInt(), 0xFFF3F7FD.toInt()),
            null,
        )
        canvas.drawCircle(tx, ty, tr, paint)
        paint.shader = null
    }

    private fun drawPowerReserveNeedle(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val px = g.cx - g.dialR * 0.46f
        val py = g.cy
        val pr = g.dialR * 0.20f
        val angleDeg = MxMechanicalClockMath.powerReserveAngleDeg(state.batteryPercent, -120f, 120f)
        val needleColor = when {
            state.batteryPercent <= 20 -> 0xFFFF5E73.toInt()
            state.isCharging -> 0xFF69F0AE.toInt()
            else -> 0xFFE8EEF8.toInt()
        }

        val save = canvas.save()
        canvas.translate(px, py)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        path.reset()
        path.moveTo(0f, -pr * 0.82f)
        path.lineTo(pr * 0.08f, pr * 0.14f)
        path.lineTo(-pr * 0.08f, pr * 0.14f)
        path.close()
        paint.color = needleColor
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)

        paint.style = Paint.Style.FILL
        paint.color = 0xFFD9B277.toInt()
        canvas.drawCircle(px, py, pr * 0.12f, paint)
    }

    private fun drawSecondsHand(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        angleDeg: Float,
        shadowDx: Float,
        shadowDy: Float,
    ) {
        val len = g.dialR * 0.86f
        val tail = g.dialR * 0.22f
        val strokeW = max(1.1f, g.dialR * 0.012f)

        // Shadow
        var save = canvas.save()
        canvas.translate(g.cx + shadowDx, g.cy + shadowDy)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokeW * 1.1f
        paint.color = 0x50000000
        canvas.drawLine(0f, tail, 0f, -len, paint)
        canvas.restoreToCount(save)

        // Crisp sweeping needle with teardrop counterweight
        save = canvas.save()
        canvas.translate(g.cx, g.cy)
        canvas.rotate(angleDeg)
        paint.color = 0xFFE8B978.toInt()
        paint.strokeWidth = strokeW
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, tail, 0f, -len, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(0f, tail * 0.72f, strokeW * 2.2f, paint)
        paint.color = 0xFF0E1B33.toInt()
        canvas.drawCircle(0f, tail * 0.72f, strokeW * 0.9f, paint)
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
        val c = Canvas(bmp)
        paintDialPlate(c, g)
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

        // Sunburst midnight blue base gradient
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx, g.cy - g.dialR * 0.16f, g.dialR * 1.15f,
            intArrayOf(0xFF1A3463.toInt(), 0xFF0E1F42.toInt(), 0xFF070F22.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Sunburst radial metallic rays
        paint.style = Paint.Style.FILL
        paint.shader = SweepGradient(
            g.cx, g.cy,
            intArrayOf(
                0x14FFFFFF, 0x00000000, 0x2279A8FF, 0x00000000,
                0x18FFFFFF, 0x00000000, 0x2279A8FF, 0x00000000,
                0x14FFFFFF,
            ),
            null,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Concentric guilloché rings on the inner dial field
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.6f, g.dialR * 0.005f)
        paint.color = 0x1AFFFFFF
        var rr = g.dialR * 0.24f
        while (rr < g.dialR * 0.78f) {
            canvas.drawCircle(g.cx, g.cy, rr, paint)
            rr += g.dialR * 0.028f
        }

        // Outer chapter ring divider
        paint.strokeWidth = max(0.8f, g.dialR * 0.008f)
        paint.color = 0x44C7D6F0
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.945f, paint)
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.875f, paint)

        // Precision 60-minute / quarter-second ticks
        for (i in 0 until 120) {
            val deg = i * 3f
            val isHour = i % 10 == 0
            val isMinute = i % 2 == 0
            val outer = g.dialR * 0.94f
            val inner = when {
                isHour -> g.dialR * 0.875f
                isMinute -> g.dialR * 0.892f
                else -> g.dialR * 0.916f
            }
            paint.strokeWidth = when {
                isHour -> max(1.3f, g.dialR * 0.015f)
                isMinute -> max(0.8f, g.dialR * 0.007f)
                else -> max(0.5f, g.dialR * 0.004f)
            }
            paint.color = if (isHour) 0xFFEAF0FC.toInt() else if (isMinute) 0xBBCDD9F0.toInt() else 0x55A7B8D6
            canvas.drawLine(
                MxMechanicalClockMath.dialX(g.cx, inner, deg),
                MxMechanicalClockMath.dialY(g.cy, inner, deg),
                MxMechanicalClockMath.dialX(g.cx, outer, deg),
                MxMechanicalClockMath.dialY(g.cy, outer, deg),
                paint,
            )
        }

        // Applied faceted silver baton hour indices (double at 12, cleared at 6 for tourbillon)
        for (h in 0 until 12) {
            if (h == 6 || h == 3) continue // 6 = tourbillon, 3 = date aperture
            val deg = h * 30f
            val idxSave = canvas.save()
            canvas.translate(g.cx, g.cy)
            canvas.rotate(deg)
            val top = -g.dialR * 0.845f
            val bot = if (h == 9) -g.dialR * 0.72f else -g.dialR * 0.69f
            val hw = g.dialR * 0.022f
            if (h == 0) {
                drawFacetedBaton(canvas, -hw * 1.45f, top, bot, hw * 0.85f)
                drawFacetedBaton(canvas, hw * 1.45f, top, bot, hw * 0.85f)
            } else {
                drawFacetedBaton(canvas, 0f, top, bot, hw)
            }
            canvas.restoreToCount(idxSave)
        }

        // 9 o'clock power reserve sub-dial scale
        val px = g.cx - g.dialR * 0.46f
        val py = g.cy
        val pr = g.dialR * 0.20f
        paint.style = Paint.Style.FILL
        paint.color = 0x55060C1A
        canvas.drawCircle(px, py, pr * 1.06f, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.8f, g.dialR * 0.008f)
        paint.color = 0x66C7D6F0
        canvas.drawCircle(px, py, pr * 1.06f, paint)

        // Low reserve red warning arc
        arcRect.set(px - pr * 0.86f, py - pr * 0.86f, px + pr * 0.86f, py + pr * 0.86f)
        paint.strokeWidth = max(1.6f, pr * 0.14f)
        paint.color = 0xCCFF5E73.toInt()
        canvas.drawArc(arcRect, 150f, 48f, false, paint)
        paint.color = 0x55D4E1F7
        canvas.drawArc(arcRect, 198f, 192f, false, paint)

        for (t in 0..8) {
            val a = -120f + t * 30f
            paint.strokeWidth = if (t % 2 == 0) max(1f, pr * 0.06f) else max(0.6f, pr * 0.03f)
            paint.color = if (t <= 1) 0xFFFF6B7F.toInt() else 0xFFEAF0FA.toInt()
            canvas.drawLine(
                MxMechanicalClockMath.dialX(px, pr * 0.68f, a),
                MxMechanicalClockMath.dialY(py, pr * 0.68f, a),
                MxMechanicalClockMath.dialX(px, pr * 0.88f, a),
                MxMechanicalClockMath.dialY(py, pr * 0.88f, a),
                paint,
            )
        }
        paint.style = Paint.Style.FILL
        paint.color = 0xB8C7D6F0.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = pr * 0.24f
        canvas.drawText("PWR", px, py + pr * 0.62f, paint)

        // Refined dial signature at 12 o'clock
        paint.style = Paint.Style.FILL
        paint.color = 0xFFE9F0FC.toInt()
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.letterSpacing = 0.14f
        paint.textSize = g.dialR * 0.068f
        canvas.drawText("LAUNCHER MX", g.cx, g.cy - g.dialR * 0.36f, paint)

        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.letterSpacing = 0.18f
        paint.color = 0xB8B8C8E6.toInt()
        paint.textSize = g.dialR * 0.044f
        canvas.drawText("TOURBILLON", g.cx, g.cy - g.dialR * 0.28f, paint)
        paint.letterSpacing = 0f

        canvas.restoreToCount(save)
    }

    private fun drawFacetedBaton(canvas: Canvas, cx: Float, top: Float, bottom: Float, halfW: Float) {
        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        canvas.drawRect(cx - halfW + 1f, top + 1.5f, cx + halfW + 1f, bottom + 1.5f, paint)
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawRect(cx - halfW, top, cx, bottom, paint)
        paint.color = 0xFF9BA8C2.toInt()
        canvas.drawRect(cx, top, cx + halfW, bottom, paint)
    }

    override fun release() {
        cachedDial?.recycle()
        cachedDial = null
        cachedW = 0
        cachedH = 0
    }
}
