package com.android.launcher3.mx.widget

import android.graphics.Canvas
import android.graphics.Color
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
import kotlin.math.min
import kotlin.math.sin

/**
 * Reusable physical horological drawing primitives (watch case, lugs, fluted crown,
 * sapphire crystal dome reflection, spoked gears, balance wheel/hairspring, ruby jewels,
 * slotted screws, and beveled date window frame).
 *
 * Each watch dial renderer remains completely independent in its own layout, texture,
 * indices, bridges, complications, and hand geometry.
 */
internal object MxMechanicalClockCaseHelper {

    data class CaseGeometry(
        val cx: Float,
        val cy: Float,
        val outerR: Float,
        val bezelInnerR: Float,
        val dialR: Float,
    )

    fun computeGeometry(width: Float, height: Float, density: Float): CaseGeometry {
        val pad = 10f * density
        // Leave comfortable room on the right for the 3 o'clock crown and top/bottom for lugs & shadow.
        val crownAllowance = 0.14f
        val maxRByW = (width - pad * 2f) / (2f + crownAllowance)
        val maxRByH = (height - pad * 2f) / 2.26f
        val outerR = max(24f, min(maxRByW, maxRByH))
        val cx = width * 0.5f - outerR * (crownAllowance * 0.32f)
        val cy = height * 0.5f
        return CaseGeometry(
            cx = cx,
            cy = cy,
            outerR = outerR,
            bezelInnerR = outerR * 0.875f,
            dialR = outerR * 0.855f,
        )
    }

    /** Soft grounded ambient shadow beneath the watch case, offset slightly by tilt. */
    fun drawCaseShadow(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        paint: Paint,
        isLightDial: Boolean,
    ) {
        val ox = -state.tiltX * g.outerR * 0.045f
        val oy = g.outerR * 0.065f - state.tiltY * g.outerR * 0.035f
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            g.cx + ox, g.cy + oy, g.outerR * 1.18f,
            intArrayOf(
                if (isLightDial) 0x7A000000 else 0xB8000000.toInt(),
                if (isLightDial) 0x2E000000 else 0x4C000000,
                0x00000000,
            ),
            floatArrayOf(0.68f, 0.86f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx + ox, g.cy + oy, g.outerR * 1.18f, paint)
        paint.shader = null
    }

    /** Sculpted brushed metallic lugs extending symmetrically at 12 & 6 o'clock. */
    fun drawLugs(
        canvas: Canvas,
        g: CaseGeometry,
        paint: Paint,
        path: Path,
        lightColor: Int,
        darkColor: Int,
    ) {
        val lugHalfW = g.outerR * 0.44f
        val lugTipHalfW = g.outerR * 0.34f
        val lugTop = g.cy - g.outerR * 1.045f
        val lugBase = g.cy - g.outerR * 0.78f

        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            g.cx - lugHalfW, g.cy, g.cx + lugHalfW, g.cy,
            intArrayOf(darkColor, lightColor, darkColor, lightColor, darkColor),
            floatArrayOf(0f, 0.22f, 0.5f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )

        // Top pair of lugs
        drawLugPair(canvas, g.cx, lugBase, lugTop, lugHalfW, lugTipHalfW, paint, path)
        // Bottom pair of lugs (mirrored)
        val botBase = g.cy + g.outerR * 0.78f
        val botTip = g.cy + g.outerR * 1.045f
        drawLugPair(canvas, g.cx, botBase, botTip, lugHalfW, lugTipHalfW, paint, path)
        paint.shader = null
    }

    private fun drawLugPair(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        tipY: Float,
        baseHalfW: Float,
        tipHalfW: Float,
        paint: Paint,
        path: Path,
    ) {
        val innerRatio = 0.62f
        for (side in intArrayOf(-1, 1)) {
            path.reset()
            path.moveTo(cx + side * baseHalfW * innerRatio, baseY)
            path.lineTo(cx + side * baseHalfW, baseY)
            path.lineTo(cx + side * tipHalfW, tipY)
            path.lineTo(cx + side * tipHalfW * innerRatio, tipY)
            path.close()
            canvas.drawPath(path, paint)
        }
    }

    /** Interactive fluted winding crown at 3 o'clock. Populates [outRect] for hit-testing. */
    fun drawWindingCrown(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        outRect: RectF,
        paint: Paint,
        lightMetal: Int,
        midMetal: Int,
        darkMetal: Int,
        accentRing: Int,
    ) {
        val push = state.crownPress * g.outerR * 0.024f
        val crownW = g.outerR * 0.115f
        val crownH = g.outerR * 0.23f
        val left = g.cx + g.outerR * 0.96f - push
        val right = left + crownW
        val top = g.cy - crownH * 0.5f
        val bottom = g.cy + crownH * 0.5f
        val r = crownW * 0.34f

        // Generous hit rect for comfortable thumb tapping.
        val hitPad = g.outerR * 0.10f
        outRect.set(left - hitPad * 0.4f, top - hitPad, right + hitPad, bottom + hitPad)

        // Crown tube collar
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = darkMetal
        canvas.drawRoundRect(
            left - g.outerR * 0.03f,
            g.cy - crownH * 0.30f,
            left + crownW * 0.3f,
            g.cy + crownH * 0.30f,
            r * 0.5f,
            r * 0.5f,
            paint,
        )

        // Metallic fluted crown body
        paint.shader = LinearGradient(
            left, top, left, bottom,
            intArrayOf(darkMetal, lightMetal, midMetal, darkMetal, lightMetal, darkMetal),
            floatArrayOf(0f, 0.18f, 0.42f, 0.65f, 0.84f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint)
        paint.shader = null

        // Knurled/fluted ridges across the crown
        val grooves = 7
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, g.outerR * 0.010f)
        for (i in 1 until grooves) {
            val gy = top + (crownH * i) / grooves
            paint.color = Color.argb(120, 0, 0, 0)
            canvas.drawLine(left + crownW * 0.14f, gy, right - crownW * 0.12f, gy, paint)
            paint.color = Color.argb(95, 255, 255, 255)
            canvas.drawLine(left + crownW * 0.14f, gy + paint.strokeWidth, right - crownW * 0.12f, gy + paint.strokeWidth, paint)
        }

        // Subtle outer accent cap rim
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, g.outerR * 0.012f)
        paint.color = accentRing
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint)
    }

    /** Conical brushed metallic outer bezel with dynamic SweepGradient light response. */
    fun drawConicalBezel(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        paint: Paint,
        matrix: Matrix,
        sweepColors: IntArray,
        rimColor: Int,
        density: Float,
    ) {
        // Extruded thin lower side wall for physical depth
        val sideOx = -state.tiltX * 3.5f * density
        val sideOy = 3.2f * density - state.tiltY * 2.5f * density
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = rimColor
        canvas.drawCircle(g.cx + sideOx, g.cy + sideOy, g.outerR * 1.006f, paint)

        // Primary brushed conical bezel
        val sweep = SweepGradient(g.cx, g.cy, sweepColors, null)
        matrix.setRotate(-38f + state.tiltX * 32f + state.tiltY * 14f, g.cx, g.cy)
        sweep.setLocalMatrix(matrix)
        paint.shader = sweep
        canvas.drawCircle(g.cx, g.cy, g.outerR, paint)
        paint.shader = null

        // Outer polished chamfer hairline
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1.0f, 1.3f * density)
        paint.color = 0x80FFFFFF.toInt()
        canvas.drawCircle(g.cx, g.cy, g.outerR - paint.strokeWidth * 0.6f, paint)

        // Mid bezel stepped groove
        paint.strokeWidth = max(0.8f, 1.1f * density)
        paint.color = 0x55000000
        canvas.drawCircle(g.cx, g.cy, g.bezelInnerR + g.outerR * 0.015f, paint)

        // Inner concave rehaut ring
        val rehautColors = sweepColors.reversedArray()
        val rehautSweep = SweepGradient(g.cx, g.cy, rehautColors, null)
        matrix.setRotate(140f + state.tiltX * 26f, g.cx, g.cy)
        rehautSweep.setLocalMatrix(matrix)
        paint.style = Paint.Style.FILL
        paint.shader = rehautSweep
        canvas.drawCircle(g.cx, g.cy, g.bezelInnerR, paint)
        paint.shader = null

        // Crisp bevel highlight at the inner lip of the rehaut
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.9f, 1.0f * density)
        paint.color = 0x55FFFFFF
        canvas.drawCircle(g.cx, g.cy, g.bezelInnerR, paint)
    }

    /** Inner dial well depth shadow cast under the bezel lip. */
    fun drawDialInnerShadow(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        paint: Paint,
        clipPath: Path,
        strengthAlpha: Int = 110,
    ) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.outerR * 0.055f
        paint.color = Color.argb(strengthAlpha, 0, 0, 0)
        canvas.drawCircle(
            g.cx + state.tiltX * g.outerR * 0.018f,
            g.cy + g.outerR * 0.024f + state.tiltY * g.outerR * 0.018f,
            g.dialR + g.outerR * 0.008f,
            paint,
        )
        canvas.restoreToCount(save)
    }

    /** Subtle sapphire crystal dome reflection + blue anti-reflective edge sheen. */
    fun drawSapphireCrystal(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        paint: Paint,
        clipPath: Path,
        tintColor: Int,
        sheenStrength: Float = 1f,
    ) {
        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(g.cx, g.cy, g.dialR, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Diagonal drifting specular band reacting to tilt
        val shiftX = state.tiltX * g.dialR * 0.45f
        val shiftY = state.tiltY * g.dialR * 0.45f
        val topAlpha = (44 * sheenStrength).toInt().coerceIn(0, 90)
        val midAlpha = (18 * sheenStrength).toInt().coerceIn(0, 60)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            g.cx - g.dialR * 0.85f + shiftX,
            g.cy - g.dialR * 0.85f + shiftY,
            g.cx + g.dialR * 0.70f + shiftX,
            g.cy + g.dialR * 0.70f + shiftY,
            intArrayOf(
                Color.argb(topAlpha, 255, 255, 255),
                Color.argb(midAlpha, Color.red(tintColor), Color.green(tintColor), Color.blue(tintColor)),
                0x00FFFFFF,
                Color.argb((topAlpha * 0.42f).toInt(), 255, 255, 255),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.24f, 0.46f, 0.54f, 0.72f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Subtle curved top crescent dome glint
        paint.shader = RadialGradient(
            g.cx - g.dialR * 0.26f + shiftX * 0.4f,
            g.cy - g.dialR * 0.52f + shiftY * 0.4f,
            g.dialR * 0.88f,
            intArrayOf(
                Color.argb((42 * sheenStrength).toInt().coerceIn(0, 80), 255, 255, 255),
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR, paint)
        paint.shader = null

        // Anti-reflective sapphire edge halo
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = g.dialR * 0.025f
        paint.color = Color.argb(
            (38 * sheenStrength).toInt().coerceIn(0, 80),
            Color.red(tintColor),
            Color.green(tintColor),
            Color.blue(tintColor),
        )
        canvas.drawCircle(g.cx, g.cy, g.dialR * 0.985f, paint)
        canvas.restoreToCount(save)
    }

    /** Draws a precision spoked gear with trapezoidal teeth and beveled rim. */
    fun drawSpokedGear(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        outerR: Float,
        teeth: Int,
        spokes: Int,
        angleDeg: Float,
        paint: Paint,
        path: Path,
        fillColor: Int,
        highlightColor: Int,
        shadowColor: Int,
    ) {
        val rootR = outerR * 0.86f
        val rimInnerR = outerR * 0.68f
        val hubR = outerR * 0.24f

        val save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)

        // Outer toothed body
        path.reset()
        path.fillType = Path.FillType.EVEN_ODD
        val step = (2.0 * PI) / teeth
        for (i in 0 until teeth) {
            val a0 = i * step
            val a1 = a0 + step * 0.18
            val a2 = a0 + step * 0.36
            val a3 = a0 + step * 0.60
            val a4 = a0 + step * 0.78
            if (i == 0) {
                path.moveTo((cos(a0) * rootR).toFloat(), (sin(a0) * rootR).toFloat())
            } else {
                path.lineTo((cos(a0) * rootR).toFloat(), (sin(a0) * rootR).toFloat())
            }
            path.lineTo((cos(a1) * outerR).toFloat(), (sin(a1) * outerR).toFloat())
            path.lineTo((cos(a2) * outerR).toFloat(), (sin(a2) * outerR).toFloat())
            path.lineTo((cos(a3) * rootR).toFloat(), (sin(a3) * rootR).toFloat())
            path.lineTo((cos(a4) * rootR).toFloat(), (sin(a4) * rootR).toFloat())
        }
        path.close()

        // Cut out spoke windows using even-odd fill
        if (spokes >= 3) {
            val spokeStep = (2.0 * PI) / spokes
            val gapPad = spokeStep * 0.13
            for (s in 0 until spokes) {
                val startA = s * spokeStep + gapPad
                val endA = (s + 1) * spokeStep - gapPad
                val segs = 6
                for (k in 0..segs) {
                    val a = startA + (endA - startA) * k / segs
                    val x = (cos(a) * rimInnerR).toFloat()
                    val y = (sin(a) * rimInnerR).toFloat()
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                for (k in segs downTo 0) {
                    val a = startA + (endA - startA) * k / segs
                    val x = (cos(a) * hubR).toFloat()
                    val y = (sin(a) * hubR).toFloat()
                    path.lineTo(x, y)
                }
                path.close()
            }
        }

        // Subtle cast shadow under the gear
        canvas.save()
        canvas.translate(outerR * 0.03f, outerR * 0.045f)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = shadowColor
        canvas.drawPath(path, paint)
        canvas.restore()

        // Metallic gear body gradient
        paint.shader = LinearGradient(
            -outerR, -outerR, outerR, outerR,
            intArrayOf(highlightColor, fillColor, highlightColor, fillColor),
            floatArrayOf(0f, 0.35f, 0.68f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        // Crisp tooth outline highlight
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.6f, outerR * 0.022f)
        paint.color = Color.argb(110, 0, 0, 0)
        canvas.drawPath(path, paint)

        canvas.restoreToCount(save)
    }

    /** Synthetic ruby pivot jewel bearing with bright specular dot. */
    fun drawRubyJewel(canvas: Canvas, cx: Float, cy: Float, r: Float, paint: Paint) {
        // Steel/gold chaton collar
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0xFFD9C08B.toInt()
        canvas.drawCircle(cx, cy, r * 1.38f, paint)

        // Deep faceted ruby body
        paint.shader = RadialGradient(
            cx - r * 0.25f, cy - r * 0.25f, r * 1.2f,
            intArrayOf(0xFFFF6B9E.toInt(), 0xFFD10D4F.toInt(), 0xFF6B0222.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // Tiny bright reflection dot
        paint.color = 0xCCFFFFFF.toInt()
        canvas.drawCircle(cx - r * 0.28f, cy - r * 0.28f, r * 0.24f, paint)

        // Pivot steel pin
        paint.color = 0xFFE2E6EC.toInt()
        canvas.drawCircle(cx, cy, r * 0.26f, paint)
    }

    /** Precision slotted horological screw (blued steel or polished steel). */
    fun drawSlottedScrew(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        slotAngleDeg: Float,
        paint: Paint,
        blued: Boolean = true,
    ) {
        val base = if (blued) 0xFF1F4E9A.toInt() else 0xFFC8CFD9.toInt()
        val hi = if (blued) 0xFF6BA6FF.toInt() else 0xFFFFFFFF.toInt()
        val dark = if (blued) 0xFF0A1D42.toInt() else 0xFF5A6270.toInt()

        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0x66000000
        canvas.drawCircle(cx, cy, r * 1.18f, paint)

        paint.shader = LinearGradient(
            cx - r, cy - r, cx + r, cy + r,
            intArrayOf(hi, base, dark),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        val save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(slotAngleDeg)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.8f, r * 0.34f)
        paint.color = 0xCC06090F.toInt()
        canvas.drawLine(-r * 0.85f, 0f, r * 0.85f, 0f, paint)
        canvas.restoreToCount(save)
    }

    /** Live oscillating Swiss balance wheel + breathing Archimedean hairspring. */
    fun drawBalanceWheelAndHairspring(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        angleDeg: Float,
        breathFactor: Float,
        paint: Paint,
        path: Path,
        rimColor: Int,
        rimHighlight: Int,
        hairspringColor: Int,
    ) {
        // Breathing concentric hairspring spiral
        path.reset()
        val turns = 4.2f
        val steps = 72
        val maxSpringR = radius * 0.56f * breathFactor.coerceIn(0.8f, 1.18f)
        val minSpringR = radius * 0.14f
        val rotRad = Math.toRadians(angleDeg.toDouble() * 0.25)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val theta = rotRad + t * turns * 2.0 * PI
            val r = minSpringR + (maxSpringR - minSpringR) * t
            val x = cx + (cos(theta) * r).toFloat()
            val y = cy + (sin(theta) * r).toFloat()
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.65f, radius * 0.028f)
        paint.color = hairspringColor
        canvas.drawPath(path, paint)

        // Oscillating weighted balance wheel rim & cross-bar
        val save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.12f
        paint.color = 0x55000000
        canvas.drawCircle(radius * 0.02f, radius * 0.03f, radius * 0.88f, paint)

        paint.shader = SweepGradient(
            0f, 0f,
            intArrayOf(rimHighlight, rimColor, rimHighlight, rimColor, rimHighlight),
            null,
        )
        canvas.drawCircle(0f, 0f, radius * 0.88f, paint)
        paint.shader = null

        // Cross bar
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.075f
        paint.color = rimHighlight
        canvas.drawLine(-radius * 0.88f, 0f, radius * 0.88f, 0f, paint)

        // Micro poise screws around the rim
        paint.style = Paint.Style.FILL
        paint.color = rimHighlight
        val screwCount = 8
        for (i in 0 until screwCount) {
            val a = i * (2.0 * PI / screwCount)
            val sx = (cos(a) * radius * 0.96f).toFloat()
            val sy = (sin(a) * radius * 0.96f).toFloat()
            canvas.drawCircle(sx, sy, radius * 0.048f, paint)
        }

        canvas.restoreToCount(save)

        // Central ruby shock jewel
        drawRubyJewel(canvas, cx, cy, radius * 0.15f, paint)
    }

    /** Beveled rectangular date window frame with crisp serif numeral. */
    fun drawDateWindow(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        w: Float,
        h: Float,
        dayOfMonth: Int,
        paint: Paint,
        bgColor: Int,
        textColor: Int,
        frameLight: Int,
        frameDark: Int,
    ) {
        val left = cx - w * 0.5f
        val top = cy - h * 0.5f
        val right = cx + w * 0.5f
        val bottom = cy + h * 0.5f
        val r = h * 0.12f

        // Outer beveled frame
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            left, top, right, bottom,
            intArrayOf(frameLight, frameDark, frameLight),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(
            left - h * 0.08f,
            top - h * 0.08f,
            right + h * 0.08f,
            bottom + h * 0.08f,
            r * 1.3f,
            r * 1.3f,
            paint,
        )
        paint.shader = null

        // Recessed aperture well
        paint.color = bgColor
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint)

        // Inner top shadow lip
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(1f, h * 0.07f)
        paint.color = 0x55000000
        canvas.drawRoundRect(left, top, right, bottom, r, r, paint)

        // Date numeral
        paint.style = Paint.Style.FILL
        paint.color = textColor
        paint.typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD)
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = h * 0.72f
        val fm = paint.fontMetrics
        val baseline = cy - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(dayOfMonth.toString(), cx, baseline, paint)
    }

    /** Dual-faceted Dauphine hand (bright left facet, dark right facet) with dynamic tilt shadow. */
    fun drawDauphineHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        length: Float,
        tail: Float,
        halfWidth: Float,
        shadowDx: Float,
        shadowDy: Float,
        paint: Paint,
        path: Path,
        lightColor: Int,
        darkColor: Int,
        lumeColor: Int? = null,
    ) {
        // Grounded soft shadow on dial plane
        var save = canvas.save()
        canvas.translate(cx + shadowDx, cy + shadowDy)
        canvas.rotate(angleDeg)
        path.reset()
        path.moveTo(0f, -length)
        path.lineTo(halfWidth, 0f)
        path.lineTo(0f, tail)
        path.lineTo(-halfWidth, 0f)
        path.close()
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0x60000000
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)

        // Left bright facet + right dark facet
        save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)

        path.reset()
        path.moveTo(0f, -length)
        path.lineTo(0f, tail)
        path.lineTo(-halfWidth, 0f)
        path.close()
        paint.color = lightColor
        canvas.drawPath(path, paint)

        path.reset()
        path.moveTo(0f, -length)
        path.lineTo(halfWidth, 0f)
        path.lineTo(0f, tail)
        path.close()
        paint.color = darkColor
        canvas.drawPath(path, paint)

        if (lumeColor != null) {
            paint.color = lumeColor
            paint.style = Paint.Style.FILL
            canvas.drawLine(0f, -length * 0.25f, 0f, -length * 0.72f, paint.apply {
                style = Paint.Style.STROKE
                strokeWidth = max(1f, halfWidth * 0.42f)
                strokeCap = Paint.Cap.ROUND
            })
        }

        canvas.restoreToCount(save)
    }

    /** Draws subtle vertical Côtes de Genève (Geneva stripes) clipped inside the current canvas clip. */
    fun drawCotesDeGeneve(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        stripeCount: Int,
        baseColor: Int,
        highlightColor: Int,
        paint: Paint,
    ) {
        val stripeW = (r * 2f) / stripeCount
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        for (i in 0 until stripeCount) {
            val left = cx - r + i * stripeW
            val right = left + stripeW
            paint.shader = LinearGradient(
                left, cy, right, cy,
                intArrayOf(baseColor, highlightColor, baseColor),
                floatArrayOf(0f, 0.35f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(left, cy - r, right + 0.5f, cy + r, paint)
        }
        paint.shader = null
    }

    /** Draws a pavé ring of tiny brilliant-cut diamonds set around the bezel. */
    fun drawDiamondBezelRing(
        canvas: Canvas,
        g: CaseGeometry,
        count: Int,
        paint: Paint,
        tiltX: Float = 0f,
        tiltY: Float = 0f,
        ringRatio: Float = 0.935f,
        diamondRatio: Float = 0.021f,
    ) {
        val ringR = g.outerR * ringRatio
        val dr = g.outerR * diamondRatio
        for (i in 0 until count) {
            val deg = (i * 360f) / count
            val dx = MxMechanicalClockMath.dialX(g.cx, ringR, deg)
            val dy = MxMechanicalClockMath.dialY(g.cy, ringR, deg)
            // Subtle tilt-reactive sparkle per stone
            val sparkle = 0.55f + 0.45f * sin(Math.toRadians((deg + tiltX * 95f + tiltY * 65f).toDouble())).toFloat()
            drawDiamondIndex(canvas, dx, dy, dr, paint, sparkle)
        }
    }

    /** Draws a single faceted brilliant-cut diamond stone in a delicate metal bezel seat. */
    fun drawDiamondIndex(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        paint: Paint,
        sparkle: Float = 0.8f,
    ) {
        val s = sparkle.coerceIn(0.25f, 1f)
        // Outer setting seat
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0x553B4250
        canvas.drawCircle(cx, cy + r * 0.14f, r * 1.18f, paint)

        // Stone base gradient
        paint.shader = RadialGradient(
            cx - r * 0.32f, cy - r * 0.32f, r * 1.35f,
            intArrayOf(
                0xFFFFFFFF.toInt(),
                0xFFEAF3FF.toInt(),
                0xFFB5C7E0.toInt(),
                0xFF6B7D99.toInt(),
            ),
            floatArrayOf(0f, 0.42f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = null

        // Tiny internal facet glint
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.55f, r * 0.16f)
        paint.color = Color.argb((120 + 130 * s).toInt().coerceIn(0, 255), 255, 255, 255)
        canvas.drawLine(cx - r * 0.48f, cy, cx + r * 0.48f, cy, paint)
        canvas.drawLine(cx, cy - r * 0.48f, cx, cy + r * 0.48f, paint)
    }

    /** Draws a fluted winding crown tipped with a domed gemstone cabochon (pearl/sapphire/etc.). */
    fun drawCabochonCrown(
        canvas: Canvas,
        g: CaseGeometry,
        state: MechanicalClockState,
        crownRectOut: RectF,
        paint: Paint,
        lightMetal: Int,
        midMetal: Int,
        darkMetal: Int,
        cabochonLight: Int,
        cabochonDark: Int,
    ) {
        drawWindingCrown(
            canvas = canvas,
            g = g,
            state = state,
            outRect = crownRectOut,
            paint = paint,
            lightMetal = lightMetal,
            midMetal = midMetal,
            darkMetal = darkMetal,
            accentRing = cabochonDark,
        )
        val push = state.crownPress * g.outerR * 0.025f
        val tipX = g.cx + g.outerR * 1.132f - push
        val tipY = g.cy
        val cr = g.outerR * 0.068f
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            tipX - cr * 0.3f, tipY - cr * 0.3f, cr * 1.4f,
            intArrayOf(0xFFFFFFFF.toInt(), cabochonLight, cabochonDark),
            floatArrayOf(0f, 0.42f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(tipX, tipY, cr, paint)
        paint.shader = null
    }

    /** Draws a graceful tapered leaf (feuille) watch hand with soft tilt-reactive shadow. */
    fun drawLeafHand(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        angleDeg: Float,
        length: Float,
        tail: Float,
        halfWidth: Float,
        shadowDx: Float,
        shadowDy: Float,
        paint: Paint,
        path: Path,
        lightColor: Int,
        darkColor: Int,
    ) {
        fun buildLeafPath(p: Path) {
            p.reset()
            p.moveTo(0f, tail)
            p.cubicTo(-halfWidth * 0.7f, 0f, -halfWidth, -length * 0.36f, 0f, -length)
            p.cubicTo(halfWidth, -length * 0.36f, halfWidth * 0.7f, 0f, 0f, tail)
            p.close()
        }

        // Cast shadow
        var save = canvas.save()
        canvas.translate(cx + shadowDx, cy + shadowDy)
        canvas.rotate(angleDeg)
        buildLeafPath(path)
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.color = 0x48000000
        canvas.drawPath(path, paint)
        canvas.restoreToCount(save)

        // Two-tone contoured leaf body
        save = canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        buildLeafPath(path)
        paint.shader = LinearGradient(
            -halfWidth, 0f, halfWidth, 0f,
            intArrayOf(lightColor, lightColor, darkColor),
            floatArrayOf(0f, 0.46f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null
        // Fine central spine highlight
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(0.6f, halfWidth * 0.14f)
        paint.color = 0x66FFFFFF
        canvas.drawLine(0f, -length * 0.85f, 0f, tail * 0.45f, paint)
        canvas.restoreToCount(save)
    }

    /**
     * Draws a recessed starlit moonphase aperture whose lunar disc reflects [phaseProgress]
     * in [0, 1) (0 = new moon, 0.5 = full moon).
     */
    fun drawMoonphaseDisc(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radius: Float,
        phaseProgress: Float,
        paint: Paint,
        clipPath: Path,
        rimLight: Int,
        rimDark: Int,
        skyTop: Int = 0xFF0A1432.toInt(),
        skyBottom: Int = 0xFF1A2D66.toInt(),
    ) {
        // Beveled outer aperture bezel
        paint.reset()
        paint.isAntiAlias = true
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            cx - radius, cy - radius, cx + radius, cy + radius,
            intArrayOf(rimDark, rimLight, rimDark),
            floatArrayOf(0f, 0.5f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius * 1.09f, paint)
        paint.shader = null

        val save = canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        // Night sky gradient
        paint.shader = LinearGradient(
            cx, cy - radius, cx, cy + radius,
            skyTop, skyBottom,
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, radius, paint)
        paint.shader = null

        // Tiny scattered stars
        paint.color = 0xE6FFF4D6.toInt()
        val starCoords = floatArrayOf(
            -0.55f, -0.45f, 0.48f, -0.52f, -0.62f, 0.18f,
            0.58f, 0.24f, 0.12f, -0.68f, -0.22f, 0.56f, 0.30f, 0.52f,
        )
        for (i in starCoords.indices step 2) {
            val sx = cx + starCoords[i] * radius
            val sy = cy + starCoords[i + 1] * radius
            canvas.drawCircle(sx, sy, radius * if (i % 4 == 0) 0.048f else 0.032f, paint)
        }

        // Golden moon sphere
        val moonR = radius * 0.46f
        val moonCy = cy - radius * 0.02f
        paint.shader = RadialGradient(
            cx - moonR * 0.28f, moonCy - moonR * 0.28f, moonR * 1.35f,
            intArrayOf(0xFFFFF6D6.toInt(), 0xFFEBC86D.toInt(), 0xFFB88A2E.toInt()),
            floatArrayOf(0f, 0.58f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, moonCy, moonR, paint)
        paint.shader = null

        // Shadow mask offset driven by normalized lunar phase (0 = new, 0.5 = full)
        val p = ((phaseProgress % 1f) + 1f) % 1f
        val shadowOffset = when {
            p < 0.5f -> (p / 0.5f) * (moonR * 2.08f) // waxing: shadow slides right
            else -> -((1f - p) / 0.5f) * (moonR * 2.08f) // waning: shadow slides in from left
        }
        paint.color = skyTop
        canvas.drawCircle(cx + shadowOffset, moonCy, moonR * 1.03f, paint)

        // Subtle inner shadow ring for recessed depth
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = radius * 0.12f
        paint.color = 0x55000000
        canvas.drawCircle(cx, cy, radius * 0.96f, paint)

        canvas.restoreToCount(save)
    }
}
