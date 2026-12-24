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
 * Independent dial 3: Ivory Enamel (象牙大明火 · 宝玑经典).
 * - Warm grand feu cream-ivory enamel dial with subtle concentric gloss sheen
 * - Classic Roman numeral ring & authentic double railroad minute track (Chemin de fer)
 * - Heated blued-steel Breguet pomme (open moon-tip) hour & minute hands
 * - Recessed 6 o'clock Small Seconds sub-dial with fine circular guilloché & escapement jewel
 * - 12 o'clock symmetrical Power Reserve sector (battery %) & 3 o'clock enamel date window
 * - 4 blued-steel slotted dial anchor screws
 */
internal class IvoryEnamelDialRenderer(context: Context) : MechanicalDialRenderer {
    override val crownRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val clipPath = Path()
    private val matrix = Matrix()
    private val arcRect = RectF()

    private var cachedEnamel: Bitmap? = null
    private var cachedW = 0
    private var cachedH = 0

    override fun draw(canvas: Canvas, width: Float, height: Float, state: MechanicalClockState) {
        val g = MxMechanicalClockCaseHelper.computeGeometry(width, height, density)
        val iw = width.toInt().coerceAtLeast(1)
        val ih = height.toInt().coerceAtLeast(1)
        val dialBitmap = ensureDialCache(iw, ih, g)

        // 1. Grounded soft shadow & polished steel lugs
        MxMechanicalClockCaseHelper.drawCaseShadow(canvas, g, state, paint, isLightDial = true)
        MxMechanicalClockCaseHelper.drawLugs(
            canvas, g, paint, path,
            lightColor = 0xFFFFFFFF.toInt(),
            darkColor = 0xFF7D8594.toInt(),
        )

        // 2. Classic fluted silver crown
        MxMechanicalClockCaseHelper.drawWindingCrown(
            canvas, g, state, crownRect, paint,
            lightMetal = 0xFFFFFFFF.toInt(),
            midMetal = 0xFFB8C0CE.toInt(),
            darkMetal = 0xFF5D6575.toInt(),
            accentRing = 0xFF1F4E9A.toInt(),
        )

        // 3. Mirror-brushed steel conical bezel
        MxMechanicalClockCaseHelper.drawConicalBezel(
            canvas, g, state, paint, matrix,
            sweepColors = intArrayOf(
                0xFFFFFFFF.toInt(), 0xFF8B93A3.toInt(), 0xFFE6ECF5.toInt(),
                0xFF666E7D.toInt(), 0xFFFFFFFF.toInt(), 0xFF949CAD.toInt(),
                0xFFFFFFFF.toInt(),
            ),
            rimColor = 0xFF4F5664.toInt(),
            density = density,
        )

        // 4. Cached grand feu ivory enamel dial
        canvas.drawBitmap(dialBitmap, 0f, 0f, null)

        // 5. Recessed 6 o'clock Small Seconds sub-dial with live blued needle & jewel tick
        drawSmallSecondsSubDial(canvas, g, state)

        // 6. Symmetrical 12 o'clock Power Reserve fan needle
        drawPowerReserveNeedle(canvas, g, state)

        // 7. 3 o'clock beveled enamel date window
        MxMechanicalClockCaseHelper.drawDateWindow(
            canvas,
            cx = g.cx + g.dialR * 0.45f,
            cy = g.cy,
            w = g.dialR * 0.22f,
            h = g.dialR * 0.165f,
            dayOfMonth = state.dayOfMonth,
            paint = paint,
            bgColor = 0xFFFCFAF4.toInt(),
            textColor = 0xFF1A2438.toInt(),
            frameLight = 0xFFD9C08B.toInt(),
            frameDark = 0xFF7B663B.toInt(),
        )

        // 8. Soft inner bezel depth shadow
        MxMechanicalClockCaseHelper.drawDialInnerShadow(canvas, g, state, paint, clipPath, 68)

        // 9. Authentic blued-steel Breguet pomme (moon-tip) hour & minute hands
        val shadowDx = g.dialR * 0.020f - state.tiltX * g.dialR * 0.018f
        val shadowDy = g.dialR * 0.028f - state.tiltY * g.dialR * 0.016f
        drawBreguetHand(
            canvas, g.cx, g.cy, state.hourAngleDeg,
            length = g.dialR * 0.52f,
            tail = g.dialR * 0.14f,
            width = max(2.0f, g.dialR * 0.028f),
            ringRadius = g.dialR * 0.056f,
            shadowDx = shadowDx,
            shadowDy = shadowDy,
        )
        drawBreguetHand(
            canvas, g.cx, g.cy, state.minuteAngleDeg,
            length = g.dialR * 0.76f,
            tail = g.dialR * 0.16f,
            width = max(1.6f, g.dialR * 0.022f),
            ringRadius = g.dialR * 0.048f,
            shadowDx = shadowDx * 1.15f,
            shadowDy = shadowDy * 1.15f,
        )

        // Blued-steel central pinion boss
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.014f, g.cy - g.dialR * 0.014f, g.dialR * 0.048f,
            intArrayOf(0xFF70ACFF.toInt(), 0xFF173D7D.toInt(), 0xFF0A1B3B.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.042f, paint)
        paint.shader = null

        // 10. Subtle sapphire dome glare
        MxMechanicalClockCaseHelper.drawSapphireCrystal(
            canvas, g, state, paint, clipPath,
            tintColor = 0xFFB8D6FF.toInt(),
            sheenStrength = 0.65f,
        )
    }

    private fun drawSmallSecondsSubDial(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val sx = g.cx
        val sy = g.cy + g.dialR * 0.40f
        val sr = g.dialR * 0.25f

        // Blued-steel small seconds hand sweeping at 8 beats/sec with crisp counterweight
        val save = canvas.save()
        canvas.translate(sx, sy)
        canvas.rotate(state.secondAngleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(1.2f, sr * 0.046f)
        paint.color = 0x33000000
        canvas.drawLine(sr * 0.03f, sr * 0.26f, sr * 0.03f, -sr * 0.85f, paint)
        paint.color = 0xFF163D80.toInt()
        canvas.drawLine(0f, sr * 0.24f, 0f, -sr * 0.86f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(0f, sr * 0.22f, sr * 0.072f, paint)
        canvas.restoreToCount(save)

        // Polished gold center boss
        paint.style = Paint.Style.FILL
        paint.color = 0xFF163D80.toInt()
        canvas.drawCircle(sx, sy, sr * 0.095f, paint)
        paint.color = 0xFFD4B574.toInt()
        canvas.drawCircle(sx, sy, sr * 0.055f, paint)
    }

    private fun drawPowerReserveNeedle(
        canvas: Canvas,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
        state: MechanicalClockState,
    ) {
        val px = g.cx
        val py = g.cy - g.dialR * 0.34f
        val pr = g.dialR * 0.20f
        val angleDeg = MxMechanicalClockMath.powerReserveAngleDeg(state.batteryPercent, -60f, 60f)

        val save = canvas.save()
        canvas.translate(px, py)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = max(1.1f, pr * 0.055f)
        paint.color = when {
            state.batteryPercent <= 20 -> 0xFFC62828.toInt()
            state.isCharging -> 0xFF1B8A5A.toInt()
            else -> 0xFF163D80.toInt()
        }
        canvas.drawLine(0f, 0f, 0f, -pr * 0.90f, paint)
        canvas.restoreToCount(save)

        paint.style = Paint.Style.FILL
        paint.color = 0xFF163D80.toInt()
        canvas.drawCircle(px, py, pr * 0.085f, paint)
    }

    private fun drawBreguetHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        length: Float,
        tail: Float,
        width: Float,
        ringRadius: Float,
        shadowDx: Float,
        shadowDy: Float,
    ) {
        val ringY = -length * 0.66f

        // Grounded soft shadow
        var save = canvas.save()
        canvas.translate(cx + shadowDx, cy + shadowDy)
        canvas.rotate(angleDeg)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = width * 1.1f
        paint.color = 0x35000000
        canvas.drawLine(0f, tail, 0f, ringY + ringRadius, paint)
        canvas.drawCircle(0f, ringY, ringRadius, paint)
        canvas.drawLine(0f, ringY - ringRadius, 0f, -length, paint)
        canvas.restoreToCount(save)

        // Heated blued-steel body
        save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        paint.color = 0xFF163E85.toInt()
        paint.strokeWidth = width
        canvas.drawLine(0f, tail, 0f, ringY + ringRadius, paint)
        paint.strokeWidth = width * 0.85f
        canvas.drawCircle(0f, ringY, ringRadius, paint)
        paint.strokeWidth = width * 0.72f
        canvas.drawLine(0f, ringY - ringRadius, 0f, -length, paint)

        // Subtle metallic blue highlight sheen along shaft
        paint.color = 0x806BA6FF.toInt()
        paint.strokeWidth = max(0.6f, width * 0.25f)
        canvas.drawLine(-width * 0.22f, tail * 0.6f, -width * 0.22f, ringY + ringRadius, paint)
        canvas.restoreToCount(save)
    }

    private fun ensureDialCache(
        w: Int,
        h: Int,
        g: MxMechanicalClockCaseHelper.CaseGeometry,
    ): Bitmap {
        val existing = cachedEnamel
        if (existing != null && cachedW == w && cachedH == h) return existing
        existing?.recycle()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        paintEnamelPlate(c, g)
        cachedEnamel = bmp
        cachedW = w
        cachedH = h
        return bmp
    }

    private fun paintEnamelPlate(canvas: Canvas, g: MxMechanicalClockCaseHelper.CaseGeometry) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Grand feu cream-ivory enamel radial base
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.15f, g.cy - g.dialR * 0.20f, g.dialR * 1.25f,
            intArrayOf(0xFFFFFDF8.toInt(), 0xFFF5EFE2.toInt(), 0xFFE3D8C3.toInt()),
            floatArrayOf(0f, 0.62f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Double railroad minute track (Chemin de fer)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.8f, g.dialR * 0.008f)
        paint.color = 0xFF232C3F.toInt()
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.945f, paint)
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.890f, paint)

        for (i in 0 until 60) {
            val deg = i * 6f
            val isHour = i % 5 == 0
            paint.strokeWidth = if (isHour) max(1.4f, g.dialR * 0.015f) else max(0.65f, g.dialR * 0.006f)
            paint.color = 0xFF1A2233.toInt()
            canvas.drawLine(
                MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.892f, deg),
                MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.892f, deg),
                MxMechanicalClockMath.dialX(g.cx, g.dialR * 0.943f, deg),
                MxMechanicalClockMath.dialY(g.cy, g.dialR * 0.943f, deg),
                paint,
            )
        }

        // Classic Roman numerals around the dial
        val numerals = arrayOf("XII", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X", "XI")
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1A2233.toInt()
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.118f
        val fm = paint.fontMetrics
        val vCenterOffset = -(fm.ascent + fm.descent) * 0.5f
        for (h in numerals.indices) {
            if (h == 3 || h == 6) continue // 3 = date aperture, 6 = small seconds
            val deg = h * 30f
            val r = g.dialR * 0.77f
            val nx = MxMechanicalClockMath.dialX(g.cx, r, deg)
            val ny = MxMechanicalClockMath.dialY(g.cy, r, deg) + vCenterOffset
            canvas.drawText(numerals[h], nx, ny, paint)
        }

        // 12 o'clock symmetrical Power Reserve arc track
        val px = g.cx
        val py = g.cy - g.dialR * 0.34f
        val pr = g.dialR * 0.20f
        arcRect.set(px - pr, py - pr, px + pr, py + pr)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1.0f, g.dialR * 0.009f)
        paint.color = 0xFF1A2233.toInt()
        canvas.drawArc(arcRect, 210f, 120f, false, paint)
        paint.strokeWidth = max(2.2f, g.dialR * 0.020f)
        paint.color = 0xFFC62828.toInt()
        canvas.drawArc(arcRect, 210f, 24f, false, paint)
        paint.style = Paint.Style.FILL
        paint.color = 0xFF232C3F.toInt()
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        paint.textSize = g.dialR * 0.046f
        canvas.drawText("Réserve", px, py + g.dialR * 0.060f, paint)

        // Recessed 6 o'clock Small Seconds sub-dial guilloché base
        val sx = g.cx
        val sy = g.cy + g.dialR * 0.40f
        val sr = g.dialR * 0.25f
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            sx, sy - sr, sx, sy + sr,
            intArrayOf(0xFFE7DEC9.toInt(), 0xFFFAF6EC.toInt()),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(sx, sy, sr, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.5f, g.dialR * 0.004f)
        paint.color = 0x387A6E57
        var cr = sr * 0.22f
        while (cr < sr * 0.80f) {
            canvas.drawCircle(sx, sy, cr, paint)
            cr += sr * 0.095f
        }
        paint.strokeWidth = max(0.9f, g.dialR * 0.009f)
        paint.color = 0xFF232C3F.toInt()
        canvas.drawCircle(sx, sy, sr, paint)
        for (i in 0 until 60) {
            val deg = i * 6f
            val major = i % 5 == 0
            paint.strokeWidth = if (major) max(1.1f, sr * 0.036f) else max(0.55f, sr * 0.016f)
            canvas.drawLine(
                MxMechanicalClockMath.dialX(sx, sr * if (major) 0.78f else 0.86f, deg),
                MxMechanicalClockMath.dialY(sy, sr * if (major) 0.78f else 0.86f, deg),
                MxMechanicalClockMath.dialX(sx, sr * 0.95f, deg),
                MxMechanicalClockMath.dialY(sy, sr * 0.95f, deg),
                paint,
            )
        }
        // Crisp 60 / 15 / 30 / 45 sub-dial numerals
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1A2233.toInt()
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.NORMAL)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = sr * 0.20f
        val subFm = paint.fontMetrics
        val subV = -(subFm.ascent + subFm.descent) * 0.5f
        canvas.drawText("60", sx, sy - sr * 0.58f + subV, paint)
        canvas.drawText("15", sx + sr * 0.58f, sy + subV, paint)
        canvas.drawText("30", sx, sy + sr * 0.58f + subV, paint)
        canvas.drawText("45", sx - sr * 0.58f, sy + subV, paint)

        // 4 subtle blued-steel slotted dial anchor screws
        val screwR = g.dialR * 0.024f
        val screwDist = g.dialR * 0.59f
        for (angle in floatArrayOf(45f, 135f, 225f, 315f)) {
            MxMechanicalClockCaseHelper.drawSlottedScrew(
                canvas,
                MxMechanicalClockMath.dialX(g.cx, screwDist, angle),
                MxMechanicalClockMath.dialY(g.cy, screwDist, angle),
                screwR,
                angle + 25f,
                paint,
                blued = true,
            )
        }

        // Classic watchmaker signature
        paint.style = Paint.Style.FILL
        paint.color = 0xFF1A2233.toInt()
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = g.dialR * 0.068f
        canvas.drawText("Launcher MX", g.cx, g.cy - g.dialR * 0.12f, paint)

        canvas.restoreToCount(save)
    }

    override fun release() {
        cachedEnamel?.recycle()
        cachedEnamel = null
        cachedW = 0
        cachedH = 0
    }
}
