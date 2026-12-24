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
import kotlin.math.max

/**
 * Independent dial 2: Obsidian Skeleton (曜石全镂空).
 * - Brushed 18K rose-gold conical bezel & dark gunmetal lugs
 * - Vertical Côtes de Genève anthracite mainplate with deep skeletonized cutout
 * - 4 synchronized meshing gears (rose-gold, brass, rhodium, gunmetal) spanning the dial center
 * - Twin chamfered skeleton bridges with blued screws & ruby pivot jewels
 * - 6 o'clock exposed balance wheel & breathing hairspring
 * - 12 o'clock curved fan Power Reserve indicator (battery %)
 * - Sculpted rose-gold skeletonized hands with luminous tips & ruby-tipped seconds needle
 */
internal class ObsidianSkeletonDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()
    private val arcRect = RectF()

    private var cachedPlate: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val plateBitmap = ensurePlateCache(iw, ih, g)

        // 1. Grounded shadow & dark anthracite lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = false)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFD9A384.toInt(),
            darkColor = 0xFF4F3428.toInt(),
        )

        // 2. Rose-gold fluted crown
        MxMechanicalClockCaseHelper.drawWindingCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFF7D5C1.toInt(),
            midMetal = 0xFFC58768.toInt(),
            darkMetal = 0xFF5A3727.toInt(),
            accentRing = 0xFFFFBFA0.toInt(),
        )

        // 3. 18K rose-gold conical brushed bezel
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFF6D2BD.toInt(), 0xFF7B4D38.toInt(), 0xFFD99E7E.toInt(),
                0xFF3E2419.toInt(), 0xFFFFDFCD.toInt(), 0xFF7D4E39.toInt(),
                0xFFF6D2BD.toInt(),
            ),
            rimColor = 0xFF1F130E.toInt(),
            density = density,
        )

        // 4. Static cached dark Côtes de Genève perimeter & outer chapter ring
        canvas.drawBitmap(plateBitmap, 0f, 0f, null)

        // 5. Deep skeletonized openworked movement (4 meshing gears + balance wheel + bridges)
        drawSkeletonMovement(canvas, g, state)

        // 6. Live 12 o'clock fan Power Reserve indicator
        drawTopPowerReserve(canvas, g, state)

        // 7. Inner bezel shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 130)

        // 8. Sculpted rose-gold skeletonized hands
        val shadowDx = g.dialR * 0.024f - state.tiltX * g.dialR * 0.020f
        val shadowDy = g.dialR * 0.036f - state.tiltY * g.dialR * 0.018f
        drawSkeletonHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.50f, tail = g.dialR * 0.14f, halfW = g.dialR * 0.056f,
            shadowDx = shadowDx, shadowDy = shadowDy,
        )
        drawSkeletonHand(
            canvas, g.cx, g.cy, state.minuteAngleDeg,
            length = g.dialR * 0.76f, tail = g.dialR * 0.16f, halfW = g.dialR * 0.044f,
            shadowDx = shadowDx * 1.15f, shadowDy = shadowDy * 1.15f,
        )

        // Sweeping slender seconds hand with ruby indicator tip
        drawRubySecondsHand(canvas, g, state.secondAngleDeg, shadowDx * 1.35f, shadowDy * 1.35f)

        // Center pinion cap
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.015f, g.cy - g.dialR * 0.015f, g.dialR * 0.055f,
            intArrayOf(0xFFFFE5D6.toInt(), 0xFFB8785B.toInt(), 0xFF47281B.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.048f, paint)
        paint.shader = null
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx, g.cy, g.dialR * 0.020f, paint)

        // 9. Sapphire crystal overlay
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFFFFCFB3.toInt(),
            sheenStrength = 0.88f,
        )
    }

    private fun drawSkeletonMovement(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR * 0.78f, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Gear 1: large main barrel wheel (upper-left)
        val a1 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.4, 24, 24)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx - g.dialR * 0.28f, g.cy - g.dialR * 0.14f, g.dialR * 0.34f,
            teeth = 24, spokes = 6, angleDeg = a1,
            paint = paint, path = path,
            fillColor = 0xFF7D8596.toInt(),
            highlightColor = 0xFFCBD2DF.toInt(),
            shadowColor = 0x99000000.toInt(),
        )

        // Gear 2: rose-gold center wheel meshing with Gear 1
        val a2 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.4, 24, 18, phaseOffsetDeg = 10.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx + g.dialR * 0.20f, g.cy - g.dialR * 0.08f, g.dialR * 0.26f,
            teeth = 18, spokes = 5, angleDeg = a2,
            paint = paint, path = path,
            fillColor = 0xFFC88766.toInt(),
            highlightColor = 0xFFFAD6C2.toInt(),
            shadowColor = 0x99000000.toInt(),
        )

        // Gear 3: brass intermediate wheel (lower-right)
        val a3 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.4, 24, 14, phaseOffsetDeg = 5.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx + g.dialR * 0.34f, g.cy + g.dialR * 0.28f, g.dialR * 0.21f,
            teeth = 14, spokes = 4, angleDeg = a3,
            paint = paint, path = path,
            fillColor = 0xFFBFA15A.toInt(),
            highlightColor = 0xFFF3DE9F.toInt(),
            shadowColor = 0x99000000.toInt(),
        )

        // Gear 4: gunmetal escape pinion (lower-left)
        val a4 = MxMechanicalClockMath.gearAngleDeg(state.nowMs, 1.4, 24, 16, phaseOffsetDeg = 12.0)
        MxMechanicalClockCaseHelper.drawSpokedGear(
            canvas, g.cx - g.dialR * 0.34f, g.cy + g.dialR * 0.26f, g.dialR * 0.22f,
            teeth = 16, spokes = 5, angleDeg = a4,
            paint = paint, path = path,
            fillColor = 0xFF4D5462.toInt(),
            highlightColor = 0xFF9EA7B8.toInt(),
            shadowColor = 0x99000000.toInt(),
        )

        // Exposed 6 o'clock balance wheel + breathing hairspring
        val balAngle = MxMechanicalClockMath.balanceWheelAngleDeg(state.nowMs)
        val breath = MxMechanicalClockMath.hairspringBreathFactor(balAngle)
        MxMechanicalClockCaseHelper.drawBalanceWheelAndHairspring(
            canvas, g.cx, g.cy + g.dialR * 0.41f, g.dialR * 0.23f, balAngle, breath,
            paint = paint, path = path,
            rimColor = 0xFFD99A73.toInt(),
            rimHighlight = 0xFFFFE1CC.toInt(),
            hairspringColor = 0xFF6BA6FF.toInt(),
        )

        // Twin chamfered rose-gold skeletonized bridges spanning the movement
        drawChamferedBridge(
            canvas,
            x1 = g.cx - g.dialR * 0.72f, y1 = g.cy - g.dialR * 0.18f,
            x2 = g.cx + g.dialR * 0.72f, y2 = g.cy - g.dialR * 0.06f,
            thickness = g.dialR * 0.068f,
        )
        drawChamferedBridge(
            canvas,
            x1 = g.cx - g.dialR * 0.64f, y1 = g.cy + g.dialR * 0.40f,
            x2 = g.cx + g.dialR * 0.64f, y2 = g.cy + g.dialR * 0.42f,
            thickness = g.dialR * 0.056f,
        )

        // Ruby jewels & blued screws anchored on the gear pivots and bridges
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx - g.dialR * 0.28f, g.cy - g.dialR * 0.14f, g.dialR * 0.030f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx + g.dialR * 0.20f, g.cy - g.dialR * 0.08f, g.dialR * 0.028f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx + g.dialR * 0.34f, g.cy + g.dialR * 0.28f, g.dialR * 0.024f, paint)
        MxMechanicalClockCaseHelper.drawRubyJewel(canvas, g.cx - g.dialR * 0.34f, g.cy + g.dialR * 0.26f, g.dialR * 0.024f, paint)

        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, g.cx - g.dialR * 0.56f, g.cy - g.dialR * 0.16f, g.dialR * 0.028f, 22f, paint, blued = true)
        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, g.cx + g.dialR * 0.56f, g.cy - g.dialR * 0.08f, g.dialR * 0.028f, -35f, paint, blued = true)
        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, g.cx - g.dialR * 0.48f, g.cy + g.dialR * 0.40f, g.dialR * 0.025f, 70f, paint, blued = true)
        MxMechanicalClockCaseHelper.drawSlottedScrew(canvas, g.cx + g.dialR * 0.48f, g.cy + g.dialR * 0.42f, g.dialR * 0.025f, -15f, paint, blued = true)

        canvas.restoreToCount(save)
    }

    private fun drawChamferedBridge(
        canvas: Canvas,
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        thickness: Float,
    ) {
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND

        // Drop shadow
        paint.strokeWidth = thickness * 1.15f
        paint.color = 0x80000000.toInt()
        canvas.drawLine(x1, y1 + thickness * 0.28f, x2, y2 + thickness * 0.28f, paint)

        // Bridge metallic body
        paint.strokeWidth = thickness
        paint.shader = LinearGradient(
            x1, y1, x2, y2,
            intArrayOf(0xFF3E3533.toInt(), 0xFF6B5349.toInt(), 0xFF2E2827.toInt(), 0xFF7D5C4E.toInt()),
            floatArrayOf(0f, 0.35f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawLine(x1, y1, x2, y2, paint)
        paint.shader = null

        // Bright beveled centerline polish
        paint.strokeWidth = max(0.8f, thickness * 0.16f)
        paint.color = 0xAAF7D5C1.toInt()
        canvas.drawLine(x1, y1 - thickness * 0.25f, x2, y2 - thickness * 0.25f, paint)
    }

    private fun drawTopPowerReserve(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val py = g.cy - g.dialR * 0.44f
        val pr = g.dialR * 0.22f
        val frac = state.batteryPercent / 100f

        arcRect.set(g.cx - pr, py - pr * 0.72f, g.cx + pr, py + pr * 1.28f)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(2f, g.dialR * 0.022f)
        paint.color = 0x44FFFFFF
        canvas.drawArc(arcRect, 200f, 140f, false, paint)

        paint.color = when {
            state.batteryPercent <= 20 -> 0xFFFF5252.toInt()
            state.isCharging -> 0xFF69F0AE.toInt()
            else -> 0xFFF2B896.toInt()
        }
        canvas.drawArc(arcRect, 200f, 140f * frac, false, paint)

        paint.style = Paint.Style.FILL
        paint.color = 0xDDF7DFD0.toInt()
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.044f
        canvas.drawText("${state.batteryPercent}%", g.cx, py - pr * 0.20f, paint)
    }

    private fun drawSkeletonHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        length: Float,
        tail: Float,
        halfW: Float,
        shadowDx: Float,
        shadowDy: Float,
    ) {
        // Soft shadow
        var save = canvas.save()
        canvas.translate(cx + shadowDx, cy + shadowDy)
        canvas.rotate(angleDeg)
        buildSwordPath(path, length, tail, halfW)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1.6f, halfW * 0.45f)
        paint.color = 0x60000000
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)

        // Rose-gold hollow outer frame with subtle dark contrast halo
        save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        buildSwordPath(path, length, tail, halfW)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(2.2f, halfW * 0.62f)
        paint.color = 0xB8090B10.toInt()
        canvas.drawPath(path, paint)

        paint.strokeWidth = max(1.6f, halfW * 0.44f)
        paint.color = 0xFFFFD9C2.toInt()
        canvas.drawPath(path, paint)

        // Crisp luminous tip insert
        paint.style = Paint.Style.FILL
        paint.color = 0xFFFFFFFF.toInt()
        path.reset()
        path.moveTo(0f, -length * 0.96f)
        path.lineTo(halfW * 0.56f, -length * 0.54f)
        path.lineTo(-halfW * 0.56f, -length * 0.54f)
        path.close()
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)
    }

    private fun buildSwordPath(out: Path, length: Float, tail: Float, halfW: Float) {
        out.reset()
        out.moveTo(0f, -length)
        out.lineTo(halfW, -length * 0.18f)
        out.lineTo(halfW * 0.62f, tail)
        out.lineTo(-halfW * 0.62f, tail)
        out.lineTo(-halfW, -length * 0.18f)
        out.close()
    }

    private fun drawRubySecondsHand(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        angleDeg: Float,
        shadowDx: Float,
        shadowDy: Float,
    ) {
        val len = g.dialR * 0.85f
        val tail = g.dialR * 0.22f
        val strokeW = max(1.0f, g.dialR * 0.011f)

        var save = canvas.save()
        canvas.translate(g.cx + shadowDx, g.cy + shadowDy)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = strokeW * 1.1f
        paint.color = 0x55000000
        canvas.drawLine(0f, tail, 0f, -len, paint)
        canvas.restoreToCount(save)

        save = canvas.save()
        canvas.translate(g.cx, g.cy)
        canvas.rotate(angleDeg)
        paint.color = 0xFFF2C1A3.toInt()
        paint.strokeWidth = strokeW
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(0f, tail, 0f, -len, paint)
        paint.color = 0xFFFF2F6D.toInt()
        canvas.drawLine(0f, -len * 0.82f, 0f, -len, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFFF2C1A3.toInt()
        canvas.drawCircle(0f, tail * 0.72f, strokeW * 2.1f, paint)
        canvas.restoreToCount(save)
    }

    private fun ensurePlateCache(
        w: Int,
        h: Int,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
    ): Bitmap {
        val existing = cachedPlate
        if (existing != null && cachedW == w && cachedH == h) return existing
        existing?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        paintStaticPlate(c, g)
        cachedPlate = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintStaticPlate(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Deep charcoal Côtes de Genève background behind the skeletonized gears
        MxMechanicalClockCaseHelper.drawCotesDeGeneve(
            canvas, g.cx, g.cy, g.dialR,
            stripeCount = 11,
            baseColor = 0xFF0E1015.toInt(),
            highlightColor = 0xFF1D212B.toInt(),
            paint = paint,
        )

        // Outer suspended matte obsidian chapter ring
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.22f
        paint.color = 0xFF151820.toInt()
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.89f, paint)

        // Crisp inner rose-gold skeleton aperture lip
        paint.strokeWidth = max(1.2f, g.dialR * 0.015f)
        paint.color = 0xFFD9A080.toInt()
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.78f, paint)

        // Minute ticks & luminous applied indices on the outer chapter ring
        for (i in 0 until 60) {
            val deg = i * 6f
            val isHour = i % 5 == 0
            val outer = g.dialR * 0.96f
            val inner = if (isHour) g.dialR * 0.81f else g.dialR * 0.91f
            paint.strokeWidth = if (isHour) max(2.2f, g.dialR * 0.028f) else max(0.8f, g.dialR * 0.008f)
            paint.strokeCap = Paint.Cap.BUTT
            paint.color = if (isHour) 0xFFF5C9AE.toInt() else 0x88C8CEDB.toInt()
            canvas.drawLine(
                MxMechanicalClockMath.dialX(g.cx, inner, deg),
                MxMechanicalClockMath.dialY(g.cy, inner, deg),
                MxMechanicalClockMath.dialX(g.cx, outer, deg),
                MxMechanicalClockMath.dialY(g.cy, outer, deg),
                paint,
            )
            if (isHour) {
                paint.strokeWidth = max(1.0f, g.dialR * 0.010f)
                paint.color = 0xFFE6F8FF.toInt()
                canvas.drawLine(
                    MxMechanicalClockMath.dialX(g.cx, inner + g.dialR * 0.025f, deg),
                    MxMechanicalClockMath.dialY(g.cy, inner + g.dialR * 0.025f, deg),
                    MxMechanicalClockMath.dialX(g.cx, outer - g.dialR * 0.035f, deg),
                    MxMechanicalClockMath.dialY(g.cy, outer - g.dialR * 0.035f, deg),
                    paint,
                )
            }
        }

        // Subtle signature etched cleanly below 12 o'clock power reserve (zero collision with balance wheel)
        paint.style = Paint.Style.FILL
        paint.color = 0xBBF5C9AE.toInt()
        paint.textAlign = Paint.Align.CENTER
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.letterSpacing = 0.2f
        paint.textSize = g.dialR * 0.036f
        canvas.drawText("28,800 VPH", g.cx, g.cy - g.dialR * 0.66f, paint)
        paint.letterSpacing = 0f

        canvas.restoreToCount(save)
    }

    override fun release() {
        cachedPlate?.recycle()
        cachedPlate = null
        cachedW = 0
        cachedH = 0
    }
}
