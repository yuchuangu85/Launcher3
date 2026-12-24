package com.android.launcher3.mx.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Camera
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.text.format.DateFormat
import com.android.launcher3.R
import com.android.launcher3.mx.glass.MxGlass
import com.android.launcher3.mx.glass.MxGlassMaterial
import com.android.launcher3.mx.glass.MxGlassShaders
import com.android.launcher3.mx.glass.MxGlassShaders.setGlassRect
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal const val ALARM_RING_DETENT_DEGREES = 30f
internal const val ALARM_MINUTES_PER_DETENT = 5

/** Shared live state snapshot passed to every clock skin renderer each frame. */
internal data class ClockState(
    val hour24: Int,
    val minute: Int,
    val second: Int,
    val millis: Int,
    val is24Hour: Boolean,
    val batteryPercent: Int,
    val isCharging: Boolean,
    val dateLabel: String,
    val weekdayLabel: String,
    val tiltX: Float, // normalized -1..1
    val tiltY: Float, // normalized -1..1
    val hourFlipProgress: Float, // 0..1 (1 = settled)
    val minuteFlipProgress: Float, // 0..1 (1 = settled)
    val prevHourText: String,
    val prevMinuteText: String,
    val pressScale: Float,
    val yearLabel: String = "2026",
    val batteryTempC: Int = 28,
    val discFlipY: Float = 0f, // 0 = front weather clock, 1 = back alarm wheel
    val dragTiltDegY: Float = 0f, // horizontal touch-drag 3D coin tilt
    val alarmHour: Int = 7,
    val alarmMinute: Int = 30,
    val alarmDaysMask: Int = 0b0011111, // Mon..Fri active by default
    val alarmHourOffset: Float = 0f,
    val alarmMinuteOffset: Float = 0f,
) {
    val displayHour: Int
        get() = if (is24Hour) hour24 else ((hour24 % 12).let { if (it == 0) 12 else it })

    val hourText: String
        get() = "%02d".format(displayHour)

    val minuteText: String
        get() = "%02d".format(minute)

    val secondText: String
        get() = "%02d".format(second)

    val amPmLabel: String
        get() = if (hour24 < 12) "AM" else "PM"

    val smoothSeconds: Float
        get() = second + millis / 1000f

    val smoothMinutes: Float
        get() = minute + smoothSeconds / 60f

    companion object {
        fun capture(
            context: Context,
            calendar: Calendar,
            nowMs: Long,
            batteryPercent: Int,
            isCharging: Boolean,
            tiltX: Float,
            tiltY: Float,
            hourFlipProgress: Float,
            minuteFlipProgress: Float,
            prevHourText: String,
            prevMinuteText: String,
            pressScale: Float,
            batteryTempC: Int = 28,
            discFlipY: Float = 0f,
            dragTiltDegY: Float = 0f,
            alarmHour: Int = 7,
            alarmMinute: Int = 30,
            alarmDaysMask: Int = 0b0011111,
            alarmHourOffset: Float = 0f,
            alarmMinuteOffset: Float = 0f,
        ): ClockState {
            calendar.timeInMillis = nowMs
            val locale = Locale.getDefault()
            val dateFmt = DateFormat.getBestDateTimePattern(locale, "MMMd")
            val dayFmt = SimpleDateFormat("EEE", locale)
            return ClockState(
                hour24 = calendar.get(Calendar.HOUR_OF_DAY),
                minute = calendar.get(Calendar.MINUTE),
                second = calendar.get(Calendar.SECOND),
                millis = calendar.get(Calendar.MILLISECOND),
                is24Hour = DateFormat.is24HourFormat(context),
                batteryPercent = batteryPercent.coerceIn(0, 100),
                isCharging = isCharging,
                dateLabel = SimpleDateFormat(dateFmt, locale).format(calendar.time),
                weekdayLabel = dayFmt.format(calendar.time),
                tiltX = tiltX.coerceIn(-1f, 1f),
                tiltY = tiltY.coerceIn(-1f, 1f),
                hourFlipProgress = hourFlipProgress.coerceIn(0f, 1f),
                minuteFlipProgress = minuteFlipProgress.coerceIn(0f, 1f),
                prevHourText = prevHourText,
                prevMinuteText = prevMinuteText,
                pressScale = pressScale,
                yearLabel = calendar.get(Calendar.YEAR).toString(),
                batteryTempC = batteryTempC,
                discFlipY = discFlipY.coerceIn(0f, 1f),
                dragTiltDegY = dragTiltDegY.coerceIn(-55f, 55f),
                alarmHour = ((alarmHour % 24) + 24) % 24,
                alarmMinute = ((alarmMinute % 60) + 60) % 60,
                alarmDaysMask = alarmDaysMask,
                alarmHourOffset = alarmHourOffset,
                alarmMinuteOffset = alarmMinuteOffset,
            )
        }
    }
}

internal interface MxClockRenderer {
    /** Returns the hit rect of the subtle style-switch badge inside widget coordinates. */
    val styleBadgeRect: RectF
    /** Optional bottom-left Bell / Back flip button hit rect (used by TSF classic clock). */
    val actionButtonRect: RectF
        get() = EMPTY_RECT
    /** Maps a widget point to the dial plane while that face is visible. */
    fun mapDialTouch(point: FloatArray, alarmFace: Boolean): Boolean = false
    /** Monday-based day index, or -1 when the dial point is outside the weekday tabs. */
    fun alarmDayAt(x: Float, y: Float): Int = -1
    val alarmBarRect: RectF
        get() = EMPTY_RECT
    /** Center & radius of the interactive dial for rotary alarm gestures. */
    val dialCenterX: Float
        get() = 0f
    val dialCenterY: Float
        get() = 0f
    val dialRadius: Float
        get() = 0f
    fun draw(canvas: Canvas, width: Float, height: Float, state: ClockState)

    companion object {
        val EMPTY_RECT = RectF()
    }
}

internal object MxClockRenderers {
    fun create(context: Context, style: MxClockStyle): MxClockRenderer = when (style) {
        MxClockStyle.FLIP -> FlipClockRenderer(context)
        MxClockStyle.RING -> RingClockRenderer(context)
        MxClockStyle.LIQUID_GLASS -> LiquidGlassClockRenderer(context)
        MxClockStyle.SPHERE -> TsfClassicClockRenderer(context)
    }

    internal fun drawStyleBadge(
        canvas: Canvas,
        outRect: RectF,
        cx: Float,
        cy: Float,
        label: String,
        bgColor: Int,
        fgColor: Int,
        strokeColor: Int,
        density: Float,
        paint: Paint,
    ) {
        paint.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        paint.textSize = 10f * density
        paint.textAlign = Paint.Align.CENTER
        val textW = paint.measureText(label)
        val padH = 8f * density
        val h = 20f * density
        val w = max(44f * density, textW + padH * 2f)
        outRect.set(cx - w * 0.5f, cy - h * 0.5f, cx + w * 0.5f, cy + h * 0.5f)
        val r = h * 0.5f

        paint.style = Paint.Style.FILL
        paint.color = bgColor
        canvas.drawRoundRect(outRect, r, r, paint)

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 0.8f * density
        paint.color = strokeColor
        canvas.drawRoundRect(outRect, r, r, paint)

        paint.style = Paint.Style.FILL
        paint.color = fgColor
        val fm = paint.fontMetrics
        val baseline = outRect.centerY() - (fm.ascent + fm.descent) * 0.5f
        canvas.drawText(label, outRect.centerX(), baseline, paint)
    }
}

// ---------------------------------------------------------------------------
// 1. FLIP (机械/拟物 3D 翻页时钟)
// ---------------------------------------------------------------------------
private class FlipClockRenderer(context: Context) : MxClockRenderer {
    override val styleBadgeRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val badgeLabel = context.getString(R.string.mx_clock_badge_flip)
    private val isDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val camera = Camera()
    private val flipMatrix = Matrix()
    private val rect = RectF()
    private val clipPath = Path()
    private val textBounds = Rect()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardTypeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val metaTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    override fun draw(canvas: Canvas, width: Float, height: Float, state: ClockState) {
        val pad = 8f * density
        val cardW = width - pad * 2f
        val cardH = height - pad * 2f
        if (cardW <= 20f || cardH <= 20f) return

        // Outer metallic/matte chassis frame.
        val shellRect = RectF(pad, pad, width - pad, height - pad)
        val shellRadius = min(cardW, cardH) * 0.16f

        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            shellRect.left, shellRect.top, shellRect.right, shellRect.bottom,
            if (isDark) intArrayOf(0xFF2C2E35.toInt(), 0xFF17181D.toInt())
            else intArrayOf(0xFFF3F4F8.toInt(), 0xFFDDE0E8.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(shellRect, shellRadius, shellRadius, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = if (isDark) 0x33FFFFFF else 0x80FFFFFF.toInt()
        canvas.drawRoundRect(shellRect, shellRadius, shellRadius, paint)

        // Two split-flap digits side by side (HH | MM).
        val innerPadX = cardW * 0.06f
        val innerTop = shellRect.top + cardH * 0.12f
        val footerH = max(24f * density, cardH * 0.20f)
        val flapH = (shellRect.bottom - footerH - innerTop).coerceAtLeast(36f * density)
        val gap = max(8f * density, cardW * 0.036f)
        val flapW = ((shellRect.width() - innerPadX * 2f - gap) * 0.5f).coerceAtLeast(30f * density)

        val leftX = shellRect.left + innerPadX
        val rightX = leftX + flapW + gap

        drawFlipCard(
            canvas, leftX, innerTop, flapW, flapH,
            oldText = state.prevHourText,
            newText = state.hourText,
            progress = state.hourFlipProgress,
            cornerBadge = if (state.is24Hour) null else state.amPmLabel,
        )
        drawFlipCard(
            canvas, rightX, innerTop, flapW, flapH,
            oldText = state.prevMinuteText,
            newText = state.minuteText,
            progress = state.minuteFlipProgress,
            cornerBadge = state.secondText,
        )

        // Subtle sweeping seconds hairline progress indicator between flaps and footer.
        val barTop = innerTop + flapH + 6f * density
        val barRect = RectF(leftX, barTop, rightX + flapW, barTop + 2.2f * density)
        paint.style = Paint.Style.FILL
        paint.color = if (isDark) 0x26FFFFFF else 0x1F000000
        canvas.drawRoundRect(barRect, 2f * density, 2f * density, paint)

        val secFrac = state.smoothSeconds / 60f
        paint.color = if (isDark) 0xFFFFB74D.toInt() else 0xFFEF6C00.toInt()
        canvas.drawRoundRect(
            barRect.left, barRect.top,
            barRect.left + barRect.width() * secFrac, barRect.bottom,
            2f * density, 2f * density, paint,
        )

        // Footer row: date + weekday + battery + style switch pill.
        val footerY = shellRect.bottom - footerH * 0.42f
        paint.typeface = metaTypeface
        paint.textSize = (11.5f * density).coerceAtMost(footerH * 0.42f)
        paint.textAlign = Paint.Align.LEFT
        paint.color = if (isDark) 0xD0FFFFFF.toInt() else 0xCC1E222B.toInt()
        val infoText = "${state.dateLabel}  ${state.weekdayLabel}  ·  ${state.batteryPercent}%"
        canvas.drawText(infoText, leftX, footerY + paint.textSize * 0.34f, paint)

        MxClockRenderers.drawStyleBadge(
            canvas = canvas,
            outRect = styleBadgeRect,
            cx = rightX + flapW - 26f * density,
            cy = footerY,
            label = badgeLabel,
            bgColor = if (isDark) 0x33FFFFFF else 0x1A000000,
            fgColor = if (isDark) 0xE6FFFFFF.toInt() else 0xD91E222B.toInt(),
            strokeColor = if (isDark) 0x33FFFFFF else 0x22000000,
            density = density,
            paint = paint,
        )
    }

    private fun drawFlipCard(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        oldText: String,
        newText: String,
        progress: Float,
        cornerBadge: String?,
    ) {
        val r = min(w, h) * 0.14f
        val midY = y + h * 0.5f
        val hingeGap = 1.6f * density
        val textSize = min(h * 0.72f, w * 0.62f)

        rect.set(x, y, x + w, y + h)

        // Soft drop shadow beneath each flap block.
        paint.style = Paint.Style.FILL
        paint.color = if (isDark) 0x66000000 else 0x29000000
        canvas.drawRoundRect(x, y + 3f * density, x + w, y + h + 3f * density, r, r, paint)

        // Background static halves: top shows new, bottom shows old until mid-flip.
        val topBgText = if (progress >= 0.01f) newText else oldText
        val bottomBgText = if (progress < 0.5f) oldText else newText
        drawHalf(canvas, x, y, w, h, r, topBgText, textSize, isTop = true, hingeGap, shade = 0f, cornerBadge)
        drawHalf(canvas, x, y, w, h, r, bottomBgText, textSize, isTop = false, hingeGap, shade = 0f, null)

        // Active 3D folding flap.
        if (progress in 0.001f..0.999f) {
            val save = canvas.save()
            camera.save()
            camera.setLocation(0f, 0f, -12f * density)
            if (progress < 0.5f) {
                val t = progress / 0.5f
                val angle = -90f * t
                camera.rotateX(angle)
                camera.getMatrix(flipMatrix)
                flipMatrix.preTranslate(-(x + w * 0.5f), -midY)
                flipMatrix.postTranslate(x + w * 0.5f, midY)
                canvas.concat(flipMatrix)
                drawHalf(canvas, x, y, w, h, r, oldText, textSize, isTop = true, hingeGap, shade = 0.48f * t, cornerBadge)
            } else {
                val t = (progress - 0.5f) / 0.5f
                val angle = 90f * (1f - t)
                camera.rotateX(angle)
                camera.getMatrix(flipMatrix)
                flipMatrix.preTranslate(-(x + w * 0.5f), -midY)
                flipMatrix.postTranslate(x + w * 0.5f, midY)
                canvas.concat(flipMatrix)
                drawHalf(canvas, x, y, w, h, r, newText, textSize, isTop = false, hingeGap, shade = 0.42f * (1f - t), null)
            }
            camera.restore()
            canvas.restoreToCount(save)
        }

        // Physical hinge bar and side pins.
        paint.style = Paint.Style.FILL
        paint.color = if (isDark) 0xFF0A0B0E.toInt() else 0x55000000
        canvas.drawRect(x, midY - hingeGap * 0.55f, x + w, midY + hingeGap * 0.55f, paint)
        val pinW = 3.5f * density
        val pinH = 10f * density
        paint.color = if (isDark) 0xFF565A66.toInt() else 0xFF8C92A0.toInt()
        canvas.drawRoundRect(x + 2f * density, midY - pinH * 0.5f, x + 2f * density + pinW, midY + pinH * 0.5f, 2f, 2f, paint)
        canvas.drawRoundRect(x + w - 2f * density - pinW, midY - pinH * 0.5f, x + w - 2f * density, midY + pinH * 0.5f, 2f, 2f, paint)
    }

    private fun drawHalf(
        canvas: Canvas,
        x: Float,
        y: Float,
        w: Float,
        h: Float,
        r: Float,
        text: String,
        textSize: Float,
        isTop: Boolean,
        hingeGap: Float,
        shade: Float,
        cornerBadge: String?,
    ) {
        val midY = y + h * 0.5f
        val save = canvas.save()
        if (isTop) {
            canvas.clipRect(x, y, x + w, midY - hingeGap * 0.4f)
        } else {
            canvas.clipRect(x, midY + hingeGap * 0.4f, x + w, y + h)
        }
        clipPath.reset()
        clipPath.addRoundRect(x, y, x + w, y + h, r, r, Path.Direction.CW)
        canvas.clipPath(clipPath)

        paint.style = Paint.Style.FILL
        paint.shader = if (isTop) {
            LinearGradient(
                x, y, x, midY,
                if (isDark) intArrayOf(0xFF333640.toInt(), 0xFF23252C.toInt())
                else intArrayOf(0xFFFFFFFF.toInt(), 0xFFECEFF4.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        } else {
            LinearGradient(
                x, midY, x, y + h,
                if (isDark) intArrayOf(0xFF1F2127.toInt(), 0xFF282B33.toInt())
                else intArrayOf(0xFFE5E9F0.toInt(), 0xFFF7F8FC.toInt()),
                null,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(x, y, x + w, y + h, paint)
        paint.shader = null

        // Centered bold split-flap digit.
        paint.typeface = cardTypeface
        paint.textSize = textSize
        paint.textAlign = Paint.Align.CENTER
        paint.color = if (isDark) 0xFFF5F6FA.toInt() else 0xFF1C2029.toInt()
        paint.getTextBounds(text, 0, text.length, textBounds)
        val baseline = midY - (textBounds.top + textBounds.bottom) * 0.5f
        canvas.drawText(text, x + w * 0.5f, baseline, paint)

        // Small AM/PM or seconds stamp in top-right corner of the card.
        if (cornerBadge != null && isTop) {
            paint.typeface = metaTypeface
            paint.textSize = max(9f * density, h * 0.11f)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = if (isDark) 0xB3FFB74D.toInt() else 0xCCEF6C00.toInt()
            canvas.drawText(cornerBadge, x + w - 8f * density, y + paint.textSize + 6f * density, paint)
        }

        // Dynamic perspective crease shading during flip.
        if (shade > 0.005f) {
            paint.color = Color.argb((shade * 255f).toInt().coerceIn(0, 200), 0, 0, 0)
            canvas.drawRect(x, y, x + w, y + h, paint)
        }
        canvas.restoreToCount(save)
    }
}

// ---------------------------------------------------------------------------
// 2. RING (TSF 3D 立体环形表盘 — 真实倾斜透视 + 分层视差 + 金属斜切表圈 + 曲面玻璃穹顶)
// ---------------------------------------------------------------------------
private class RingClockRenderer(context: Context) : MxClockRenderer {
    override val styleBadgeRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val badgeLabel = context.getString(R.string.mx_clock_badge_ring)
    private val isDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val arcRect = RectF()
    private val camera = Camera()
    private val tiltMatrix = Matrix()
    private val bezelMatrix = Matrix()
    private val clipPath = Path()
    private val timeTypeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
    private val boldTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    override fun draw(canvas: Canvas, width: Float, height: Float, state: ClockState) {
        val pad = 8f * density
        val usableW = width - pad * 2f
        val usableH = height - pad * 2f
        if (usableW <= 24f || usableH <= 24f) return

        val isWide = usableW > usableH * 1.38f
        val dialRadius = min(if (isWide) usableH else usableW, usableH) * 0.44f
        val cx = if (isWide) pad + dialRadius + usableW * 0.055f else width * 0.5f
        val cy = height * 0.5f

        val accent = if (isDark) 0xFF4FD8FF.toInt() else 0xFF0091EA.toInt()
        val accentHot = if (isDark) 0xFFD9F9FF.toInt() else 0xFF80D8FF.toInt()
        val batteryColor = when {
            state.batteryPercent <= 20 -> 0xFFFF5252.toInt()
            state.isCharging -> 0xFF69F0AE.toInt()
            else -> if (isDark) 0xFFFFCA28.toInt() else 0xFFFFA000.toInt()
        }

        // Subtle live 3D tilt angle driven by gravity/accelerometer.
        val rotY = (state.tiltX * 16f).coerceIn(-16f, 16f)
        val rotX = (state.tiltY * 14f).coerceIn(-14f, 14f)
        val px = state.tiltX * dialRadius * 0.055f
        val py = state.tiltY * dialRadius * 0.055f

        // 0. Grounded ambient cast shadow underneath the whole 3D watch body.
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx - px * 0.8f, cy + dialRadius * 0.14f - py * 0.4f, dialRadius * 1.18f,
            intArrayOf(
                if (isDark) 0xB8000000.toInt() else 0x55000000,
                if (isDark) 0x44000000 else 0x1E000000,
                0x00000000,
            ),
            floatArrayOf(0.58f, 0.82f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx - px * 0.8f, cy + dialRadius * 0.12f - py * 0.4f, dialRadius * 1.18f, paint)
        paint.shader = null

        // Apply real 3D perspective camera transform around dial center.
        val dialSave = canvas.save()
        camera.save()
        camera.setLocation(0f, 0f, -14f * density)
        camera.rotateX(rotX)
        camera.rotateY(rotY)
        camera.getMatrix(tiltMatrix)
        camera.restore()
        tiltMatrix.preTranslate(-cx, -cy)
        tiltMatrix.postTranslate(cx, cy)
        canvas.concat(tiltMatrix)

        // 1. Extruded lower side rim (gives physical cylinder thickness when tilted).
        val rimDepthX = -state.tiltX * 5.5f * density
        val rimDepthY = 4.5f * density - state.tiltY * 3.5f * density
        paint.style = Paint.Style.FILL
        paint.color = if (isDark) 0xFF0E1118.toInt() else 0xFF6B7384.toInt()
        canvas.drawCircle(cx + rimDepthX, cy + rimDepthY, dialRadius * 1.015f, paint)

        // 2. Brushed conical metallic outer bezel (SweepGradient).
        val sweepColors = if (isDark) {
            intArrayOf(
                0xFF6B7486.toInt(), 0xFF232733.toInt(), 0xFF4A5161.toInt(),
                0xFF14171F.toInt(), 0xFF838CA0.toInt(), 0xFF1F232E.toInt(),
                0xFF6B7486.toInt(),
            )
        } else {
            intArrayOf(
                0xFFFFFFFF.toInt(), 0xFF9EA6B8.toInt(), 0xFFE5EAF4.toInt(),
                0xFF7B8396.toInt(), 0xFFFFFFFF.toInt(), 0xFFA5AEBF.toInt(),
                0xFFFFFFFF.toInt(),
            )
        }
        val bezelShader = SweepGradient(cx, cy, sweepColors, null)
        bezelMatrix.setRotate(-35f + state.tiltX * 28f, cx, cy)
        bezelShader.setLocalMatrix(bezelMatrix)
        paint.shader = bezelShader
        canvas.drawCircle(cx, cy, dialRadius, paint)
        paint.shader = null

        // Outer top specular chamfer hairline.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.4f * density
        paint.color = if (isDark) 0x66FFFFFF else 0xCCFFFFFF.toInt()
        canvas.drawCircle(cx, cy, dialRadius - 0.8f * density, paint)

        // 3. Recessed inner dial well (multi-stop concave lighting).
        val wellR = dialRadius * 0.88f
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(
            cx + px * 0.6f, cy + dialRadius * 0.20f + py * 0.6f, wellR * 1.25f,
            if (isDark) intArrayOf(0xFF252D42.toInt(), 0xFF121622.toInt(), 0xFF090B11.toInt())
            else intArrayOf(0xFFFFFFFF.toInt(), 0xFFE6ECF7.toInt(), 0xFFC5CEDE.toInt()),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, wellR, paint)
        paint.shader = null

        // Inner concave wall shadow under the bezel lip.
        val clipSave = canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, wellR, Path.Direction.CW)
        canvas.clipPath(clipPath)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 8f * density
        paint.color = if (isDark) 0x88000000.toInt() else 0x3A000000
        canvas.drawCircle(cx + state.tiltX * 2f * density, cy + 3.5f * density, wellR + 1f * density, paint)
        canvas.restoreToCount(clipSave)

        // Crisp inner bevel step ring separating well from outer bezel.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = if (isDark) 0x55000000 else 0x55FFFFFF
        canvas.drawCircle(cx, cy, wellR, paint)

        // 4. Mid-plane carved groove & glowing 60fps sweeping second arc (parallax +0.35).
        val midX = cx + px * 0.35f
        val midY = cy + py * 0.35f
        val arcR = dialRadius * 0.81f
        val secondProgress = state.smoothSeconds / 60f
        val sweepAngle = secondProgress * 360f
        arcRect.set(midX - arcR, midY - arcR, midX + arcR, midY + arcR)

        // Engraved dark groove channel.
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = 5.2f * density
        paint.color = if (isDark) 0x99000000.toInt() else 0x26000000
        canvas.drawCircle(midX, midY, arcR, paint)

        // Soft glowing neon bloom under the active arc.
        paint.strokeWidth = 7.5f * density
        paint.color = Color.argb(if (isDark) 95 else 65, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawArc(arcRect, -90f, sweepAngle, false, paint)

        // Core crisp arc tube.
        paint.strokeWidth = 3.2f * density
        paint.color = accent
        canvas.drawArc(arcRect, -90f, sweepAngle, false, paint)

        // Glowing leading jewel dot on the arc tip.
        val tipAngle = Math.toRadians((sweepAngle - 90f).toDouble())
        val tx = midX + cos(tipAngle).toFloat() * arcR
        val ty = midY + sin(tipAngle).toFloat() * arcR
        paint.style = Paint.Style.FILL
        paint.color = Color.argb(120, Color.red(accent), Color.green(accent), Color.blue(accent))
        canvas.drawCircle(tx, ty, 7.5f * density, paint)
        paint.color = accent
        canvas.drawCircle(tx, ty, 4.4f * density, paint)
        paint.color = accentHot
        canvas.drawCircle(tx - 0.8f * density, ty - 0.8f * density, 2.0f * density, paint)

        // 5. Raised 3D engraved 60 tick marks with drop shadows.
        val tickOuter = dialRadius * 0.74f
        for (i in 0 until 60) {
            val angle = Math.toRadians((i * 6f - 90f).toDouble())
            val major = i % 5 == 0
            val tickInner = dialRadius * (if (major) 0.63f else 0.69f)
            val lit = i / 60f <= secondProgress
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()

            // Tick shadow on recessed dial floor.
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeWidth = (if (major) 2.6f else 1.3f) * density
            paint.color = if (isDark) 0x80000000.toInt() else 0x26000000
            canvas.drawLine(
                midX + cosA * tickInner - px * 0.18f, midY + sinA * tickInner + 1.5f * density,
                midX + cosA * tickOuter - px * 0.18f, midY + sinA * tickOuter + 1.5f * density,
                paint,
            )

            // Raised metallic or illuminated tick bar.
            paint.strokeWidth = (if (major) 2.2f else 1.1f) * density
            paint.color = when {
                lit -> accent
                isDark -> if (major) 0xAAFFFFFF.toInt() else 0x38FFFFFF
                else -> if (major) 0x991E2430.toInt() else 0x2A1E2430
            }
            canvas.drawLine(
                midX + cosA * tickInner, midY + sinA * tickInner,
                midX + cosA * tickOuter, midY + sinA * tickOuter,
                paint,
            )
        }

        // 6. Recessed inner sub-ring & battery gauge.
        val batR = dialRadius * 0.56f
        arcRect.set(midX - batR, midY - batR, midX + batR, midY + batR)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 3.2f * density
        paint.color = if (isDark) 0x44000000 else 0x1E000000
        canvas.drawArc(arcRect, 140f, -100f, false, paint)
        paint.color = batteryColor
        paint.strokeWidth = 2.6f * density
        canvas.drawArc(arcRect, 140f, -state.batteryPercent.toFloat(), false, paint)

        // 7. Floating elevated digital numerals casting a soft shadow onto the dial well.
        val textX = cx + px * 0.85f
        val textY = cy + py * 0.85f
        paint.style = Paint.Style.FILL
        paint.typeface = timeTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = dialRadius * 0.50f
        val timeText = "${state.hourText}:${state.minuteText}"
        val fm = paint.fontMetrics
        val baseline = textY - (fm.ascent + fm.descent) * 0.48f

        // Cast shadow offset opposite to tilt.
        paint.color = if (isDark) 0x99000000.toInt() else 0x38000000
        canvas.drawText(timeText, textX - px * 0.55f, baseline + 3.2f * density - py * 0.35f, paint)

        // Crisp illuminated foreground numerals.
        paint.color = if (isDark) Color.WHITE else 0xFF151922.toInt()
        canvas.drawText(timeText, textX, baseline, paint)

        paint.typeface = boldTypeface
        paint.textSize = dialRadius * 0.16f
        paint.color = accent
        canvas.drawText(state.secondText, textX, textY + dialRadius * 0.31f, paint)

        paint.textSize = dialRadius * 0.135f
        paint.color = batteryColor
        canvas.drawText("${state.batteryPercent}%", textX, textY + dialRadius * 0.48f, paint)

        // 8. Domed sapphire crystal glass specular crescent (glides opposite to tilt).
        val glassSave = canvas.save()
        clipPath.reset()
        clipPath.addCircle(cx, cy, wellR, Path.Direction.CW)
        canvas.clipPath(clipPath)
        val glareX = cx - wellR * 0.34f - px * 1.4f
        val glareY = cy - wellR * 0.40f - py * 1.4f
        paint.shader = RadialGradient(
            glareX, glareY, wellR * 0.92f,
            intArrayOf(
                if (isDark) 0x38FFFFFF else 0x70FFFFFF,
                if (isDark) 0x10FFFFFF else 0x1EFFFFFF,
                0x00FFFFFF,
            ),
            floatArrayOf(0f, 0.52f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(glareX, glareY, wellR * 0.92f, paint)
        paint.shader = null
        canvas.restoreToCount(glassSave)

        canvas.restoreToCount(dialSave)

        // Side telemetry panel on wide widgets (4x2 / 3x2).
        if (isWide) {
            val panelLeft = cx + dialRadius + usableW * 0.065f
            val panelRight = width - pad - 10f * density
            val panelMidY = height * 0.5f

            paint.textAlign = Paint.Align.LEFT
            paint.typeface = boldTypeface
            paint.textSize = (dialRadius * 0.28f).coerceIn(13f * density, 22f * density)
            paint.color = if (isDark) Color.WHITE else 0xFF181C26.toInt()
            canvas.drawText(state.weekdayLabel, panelLeft, panelMidY - dialRadius * 0.18f, paint)

            paint.textSize = (dialRadius * 0.22f).coerceIn(11f * density, 17f * density)
            paint.color = if (isDark) 0xB8FFFFFF.toInt() else 0xB8181C26.toInt()
            canvas.drawText(state.dateLabel, panelLeft, panelMidY + dialRadius * 0.12f, paint)

            MxClockRenderers.drawStyleBadge(
                canvas = canvas,
                outRect = styleBadgeRect,
                cx = min(panelLeft + 26f * density, panelRight - 26f * density),
                cy = panelMidY + dialRadius * 0.46f,
                label = badgeLabel,
                bgColor = if (isDark) 0x2E4FD8FF else 0x220091EA,
                fgColor = accent,
                strokeColor = if (isDark) 0x664FD8FF else 0x550091EA,
                density = density,
                paint = paint,
            )
        } else {
            MxClockRenderers.drawStyleBadge(
                canvas = canvas,
                outRect = styleBadgeRect,
                cx = cx,
                cy = cy - dialRadius * 0.42f,
                label = badgeLabel,
                bgColor = if (isDark) 0x2E4FD8FF else 0x220091EA,
                fgColor = accent,
                strokeColor = if (isDark) 0x664FD8FF else 0x550091EA,
                density = density,
                paint = paint,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// 3. LIQUID_GLASS (液态玻璃数字时钟 — 折射高光描边 + 陀螺仪视差光泽)
// ---------------------------------------------------------------------------
private class LiquidGlassClockRenderer(context: Context) : MxClockRenderer {
    override val styleBadgeRect = RectF()
    private val density = context.resources.displayMetrics.density
    private val badgeLabel = context.getString(R.string.mx_clock_badge_liquid)
    private val isDark = (context.resources.configuration.uiMode and
        Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    private val material = MxGlassMaterial(context, MxGlassMaterial.Surface.PANEL)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val slabRect = RectF()
    private val timeTypeface = Typeface.create("sans-serif-thin", Typeface.BOLD)
    private val metaTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

    private val rimShader = if (MxGlass.supportsShaders) MxGlassShaders.rim() else null
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { shader = rimShader }

    override fun draw(canvas: Canvas, width: Float, height: Float, state: ClockState) {
        val pad = 8f * density
        slabRect.set(pad, pad, width - pad, height - pad)
        val w = slabRect.width()
        val h = slabRect.height()
        if (w <= 24f || h <= 24f) return
        val radius = min(w, h) * 0.24f

        // Base translucent glass body.
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            slabRect.left, slabRect.top, slabRect.right, slabRect.bottom,
            if (isDark) intArrayOf(0x662C3348.toInt(), 0x4D171A26.toInt())
            else intArrayOf(0x88FFFFFF.toInt(), 0x55E3EAF6.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRoundRect(slabRect, radius, radius, paint)
        paint.shader = null

        // Live tilt-reactive specular sheen gliding inside the glass slab.
        val save = canvas.save()
        val clip = Path().apply { addRoundRect(slabRect, radius, radius, Path.Direction.CW) }
        canvas.clipPath(clip)
        val lightX = slabRect.centerX() + state.tiltX * w * 0.42f
        val lightY = slabRect.centerY() + state.tiltY * h * 0.42f
        paint.shader = RadialGradient(
            lightX, lightY, max(w, h) * 0.65f,
            intArrayOf(
                if (isDark) 0x55B3E5FC else 0x80FFFFFF.toInt(),
                0x00FFFFFF,
            ),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(slabRect, paint)
        paint.shader = null
        canvas.restoreToCount(save)

        // Liquid glass specular rim (AGSL on API 33+, crisp hairline fallback below).
        val shader = rimShader
        if (shader != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shader.setGlassRect(slabRect.left, slabRect.top, slabRect.right, slabRect.bottom, radius)
            shader.setFloatUniform("width", material.dp(14f))
            shader.setFloatUniform("intensity", if (isDark) 0.85f else 1.0f)
            canvas.drawRoundRect(slabRect, radius, radius, rimPaint)
        } else {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.2f * density
            paint.color = if (isDark) 0x55FFFFFF else 0x99FFFFFF.toInt()
            canvas.drawRoundRect(slabRect, radius, radius, paint)
        }

        // Oversized luminous time digits with subtle glass drop shadow.
        val timeText = "${state.hourText}:${state.minuteText}"
        paint.style = Paint.Style.FILL
        paint.typeface = timeTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = min(h * 0.52f, w * 0.25f)
        val fm = paint.fontMetrics
        val timeY = slabRect.centerY() - h * 0.05f - (fm.ascent + fm.descent) * 0.5f

        paint.color = if (isDark) 0x44000000 else 0x22000000
        canvas.drawText(timeText, slabRect.centerX() - state.tiltX * 3f * density, timeY + 2f * density, paint)

        paint.color = if (isDark) 0xF8FFFFFF.toInt() else 0xEB151822.toInt()
        canvas.drawText(timeText, slabRect.centerX(), timeY, paint)

        // Live orbiting seconds indicator dot along bottom edge of glass slab.
        val dotLineY = slabRect.bottom - max(10f * density, h * 0.08f)
        val lineLeft = slabRect.left + w * 0.14f
        val lineRight = slabRect.right - w * 0.14f
        val dotX = lineLeft + (lineRight - lineLeft) * (state.smoothSeconds / 60f)
        paint.color = if (isDark) 0x33FFFFFF else 0x26000000
        paint.strokeWidth = 2f * density
        paint.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(lineLeft, dotLineY, lineRight, dotLineY, paint)
        paint.color = if (isDark) 0xFF8BE9FD.toInt() else 0xFF0288D1.toInt()
        canvas.drawCircle(dotX, dotLineY, 3.2f * density, paint)

        // Date, weekday & battery caption.
        paint.typeface = metaTypeface
        paint.textSize = (12f * density).coerceAtMost(h * 0.14f)
        paint.textAlign = Paint.Align.CENTER
        paint.color = if (isDark) 0xD8FFFFFF.toInt() else 0xCC181C26.toInt()
        val meta = "${state.dateLabel}  ${state.weekdayLabel}  ·  ${state.batteryPercent}%"
        canvas.drawText(meta, slabRect.centerX(), dotLineY - 10f * density, paint)

        // Style pill at top-right corner inside the slab.
        MxClockRenderers.drawStyleBadge(
            canvas = canvas,
            outRect = styleBadgeRect,
            cx = slabRect.right - 34f * density,
            cy = slabRect.top + 20f * density,
            label = badgeLabel,
            bgColor = if (isDark) 0x33FFFFFF else 0x44FFFFFF,
            fgColor = if (isDark) 0xF0FFFFFF.toInt() else 0xDD151822.toInt(),
            strokeColor = if (isDark) 0x55FFFFFF else 0x80FFFFFF.toInt(),
            density = density,
            paint = paint,
        )
    }
}

// ---------------------------------------------------------------------------
// 4. TSF CLASSIC (还原 TSF Shell Weather Clock — 正视凸面球形表盘 + 挂线白云 + 发光太阳 + 翻转闹钟转盘)
// ---------------------------------------------------------------------------
private class TsfClassicClockRenderer(context: Context) : MxClockRenderer {
    override val styleBadgeRect = RectF()
    override val actionButtonRect = RectF()
    override val alarmBarRect = RectF()
    override var dialCenterX = 0f
        private set
    override var dialCenterY = 0f
        private set
    override var dialRadius = 0f
        private set

    private val density = context.resources.displayMetrics.density
    private val badgeLabel = context.getString(R.string.mx_clock_badge_sphere)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val arcRect = RectF()
    private val textBounds = Rect()
    private val camera = Camera()
    private val faceMatrix = Matrix()
    private val dialTouchMatrix = Matrix()
    private var dialTouchAvailable = false
    private var showingBack = false

    override fun mapDialTouch(point: FloatArray, alarmFace: Boolean): Boolean {
        if (!dialTouchAvailable || showingBack != alarmFace) return false
        dialTouchMatrix.mapPoints(point)
        return true
    }

    private val boldTypeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val mediumTypeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val dayLabels = arrayOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

    override fun draw(canvas: Canvas, width: Float, height: Float, state: ClockState) {
        dialTouchAvailable = false
        if (width <= 32f || height <= 32f) return

        val radius = min(width * 0.34f, height * 0.38f).coerceAtLeast(36f * density)
        val cx = width * 0.50f
        val cy = height * 0.56f
        dialCenterX = cx
        dialCenterY = cy
        dialRadius = radius

        // Both faces settle at 0° in their own orientation. Sensors move light, not the face.
        val flip = state.discFlipY
        showingBack = flip > 0.5f
        val yaw = (if (showingBack) flip - 1f else flip) * 180f + state.dragTiltDegY
        val parallax = sin(PI * flip).toFloat() + sin(Math.toRadians(state.dragTiltDegY.toDouble())).toFloat()
        val faceWidth = cos(Math.toRadians(yaw.toDouble())).toFloat()

        // 1. Background hanging paper-cut clouds (left-upper & right-middle).
        drawHangingCloud(
            canvas = canvas,
            cx = cx - radius * 1.12f - parallax * radius * 0.28f,
            cy = cy - radius * 0.42f,
            scale = radius * 0.0086f,
            topAnchorY = 0f,
        )
        drawHangingCloud(
            canvas = canvas,
            cx = cx + radius * 1.06f - parallax * radius * 0.22f,
            cy = cy - radius * 0.28f,
            scale = radius * 0.0074f,
            topAnchorY = 0f,
        )

        // 2. Soft grounded shadow behind the 3D disc.
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = RadialGradient(
            cx, cy + radius * 0.13f, radius * 1.16f,
            SHADOW_COLORS, SHADOW_STOPS, Shader.TileMode.CLAMP,
        )
        val shadowSave = canvas.save()
        canvas.scale(faceWidth.coerceAtLeast(0.08f), 1f, cx, cy)
        canvas.drawCircle(cx, cy + radius * 0.13f, radius * 1.16f, paint)
        canvas.restoreToCount(shadowSave)
        paint.shader = null

        // Never draw mirrored text near edge-on, or expose a flattened touch target mid-flip.
        if (faceWidth > 0.035f) {
            val faceSave = canvas.save()
            if (yaw != 0f) {
                camera.save()
                camera.setLocation(0f, 0f, -radius / 12f)
                camera.rotateY(yaw)
                camera.getMatrix(faceMatrix)
                camera.restore()
                faceMatrix.preTranslate(-cx, -cy)
                faceMatrix.postTranslate(cx, cy)
                canvas.concat(faceMatrix)
            } else {
                faceMatrix.reset()
            }
            dialTouchAvailable = faceWidth > 0.5f && faceMatrix.invert(dialTouchMatrix)
            if (showingBack) {
                drawBackAlarmFace(canvas, cx, cy, radius, state)
            } else {
                drawFrontFace(canvas, cx, cy, radius, state)
            }
            canvas.restoreToCount(faceSave)
        }

        // 5. Foreground glowing 3D Sun perched on the top edge (visible on front face).
        if (!showingBack) {
            val sunAlpha = (1f - (state.discFlipY / 0.45f)).coerceIn(0f, 1f)
            if (sunAlpha > 0.02f) {
                val sunCx = cx - radius * 0.52f + parallax * radius * 0.28f
                val sunCy = cy - radius * 0.97f
                val sunR = radius * 0.27f
                drawGlowingSun(canvas, sunCx, sunCy, sunR, state.smoothSeconds, sunAlpha)
            }
        }

        // 6. Foreground bottom-right hanging cloud overlapping the disc rim.
        drawHangingCloud(
            canvas = canvas,
            cx = cx + radius * 0.88f + parallax * radius * 0.31f,
            cy = cy + radius * 0.62f,
            scale = radius * 0.0078f,
            topAnchorY = 0f,
        )

        // 7. Bottom-left floating dark circular action button (Bell on front, Back arrow on rear).
        val btnR = (radius * 0.165f).coerceIn(13f * density, 22f * density)
        val btnCx = cx - radius * 0.88f
        val btnCy = cy + radius * 0.72f
        actionButtonRect.set(btnCx - btnR * 1.25f, btnCy - btnR * 1.25f, btnCx + btnR * 1.25f, btnCy + btnR * 1.25f)

        paint.style = Paint.Style.FILL
        paint.color = 0x55000000
        canvas.drawCircle(btnCx, btnCy + 2.5f * density, btnR, paint)
        paint.color = 0xFF282C30.toInt()
        canvas.drawCircle(btnCx, btnCy, btnR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.0f * density
        paint.color = 0x44FFFFFF
        canvas.drawCircle(btnCx, btnCy, btnR, paint)
        if (!showingBack) {
            drawBellIcon(canvas, btnCx, btnCy, btnR * 0.56f, 0xFFECEFF1.toInt())
        } else {
            drawBackArrowIcon(canvas, btnCx, btnCy, btnR * 0.52f, 0xFFECEFF1.toInt())
        }

        // 8. Subtle style-switch badge at top-right corner of the widget.
        MxClockRenderers.drawStyleBadge(
            canvas = canvas,
            outRect = styleBadgeRect,
            cx = width - 30f * density,
            cy = 18f * density,
            label = badgeLabel,
            bgColor = 0x6622262B,
            fgColor = 0xFFE6EDF3.toInt(),
            strokeColor = 0x55FFFFFF,
            density = density,
            paint = paint,
        )
    }

    private fun drawFrontFace(canvas: Canvas, cx: Float, cy: Float, r: Float, state: ClockState) {
        // Spherical falloff and an offset highlight give depth without slanting the dial.
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = RadialGradient(cx, cy, r, DOME_COLORS, DOME_STOPS, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r, paint)
        paint.shader = RadialGradient(
            cx + r * (-0.34f + state.tiltX * 0.13f),
            cy + r * (-0.42f + state.tiltY * 0.12f),
            r * 0.92f, HIGHLIGHT_COLORS, HIGHLIGHT_STOPS, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.974f, paint)
        paint.shader = null

        // A fine silver rim follows the circle; the content remains horizontal and undistorted.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = r * 0.035f
        paint.shader = LinearGradient(
            cx - r * 0.55f, cy - r, cx + r * 0.42f, cy + r,
            BEVEL_COLORS, null, Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.98f, paint)
        paint.shader = null

        val arcR = r * 0.945f
        arcRect.set(cx - arcR, cy - arcR, cx + arcR, cy + arcR)
        val secSweep = (state.smoothSeconds / 60f) * 260f + 45f
        paint.strokeCap = Paint.Cap.BUTT
        paint.strokeWidth = r * 0.042f
        paint.color = 0xFFDCE1E5.toInt()
        canvas.drawArc(arcRect, -45f, secSweep.coerceAtMost(215f), false, paint)
        // Secondary silver accent segment at top-right rim like screenshot 4.
        canvas.drawArc(arcRect, -62f, 24f, false, paint)

        // Subtle inner tick marks on outer bezel.
        paint.strokeWidth = 1.0f * density
        paint.color = 0x33FFFFFF
        for (i in 0 until 60) {
            val a = Math.toRadians((i * 6f - 90f).toDouble())
            val cosA = cos(a).toFloat()
            val sinA = sin(a).toFloat()
            val inner = r * (if (i % 5 == 0) 0.88f else 0.91f)
            canvas.drawLine(cx + cosA * inner, cy + sinA * inner, cx + cosA * r * 0.94f, cy + sinA * r * 0.94f, paint)
        }

        // Top temperature row: high (red), current (large white), low (cyan-blue).
        val curTemp = state.batteryTempC.coerceIn(10, 55)
        val highTemp = curTemp + 3
        val lowTemp = (curTemp - 5).coerceAtLeast(0)
        val tempY = cy - r * 0.42f

        paint.style = Paint.Style.FILL
        paint.typeface = boldTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = r * 0.25f
        paint.color = Color.WHITE
        canvas.drawText("${curTemp}°", cx, tempY, paint)

        paint.textSize = r * 0.165f
        paint.color = 0xFFFF4B3E.toInt()
        canvas.drawText("${highTemp}°", cx - r * 0.34f, tempY - r * 0.02f, paint)

        paint.color = 0xFF29B6F6.toInt()
        canvas.drawText("${lowTemp}°", cx + r * 0.34f, tempY - r * 0.02f, paint)

        // Location / live battery line (crisp white bold, centered).
        paint.typeface = mediumTypeface
        paint.textSize = r * 0.128f
        paint.color = 0xFFF0F4F8.toInt()
        val statusLabel = if (state.isCharging) "Charging · ${state.batteryPercent}%" else "Battery · ${state.batteryPercent}%"
        canvas.drawText(statusLabel, cx, cy - r * 0.21f, paint)

        // Subtle horizontal divider rule matching the screenshots.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.0f * density
        paint.color = 0x3AFFFFFF
        canvas.drawLine(cx - r * 0.68f, cy - r * 0.11f, cx + r * 0.68f, cy - r * 0.11f, paint)

        // Year centered right above the big time readout.
        paint.style = Paint.Style.FILL
        paint.typeface = mediumTypeface
        paint.textSize = r * 0.135f
        paint.color = 0xFFE2E6EA.toInt()
        val yearBaseline = cy + r * 0.04f
        canvas.drawText(state.yearLabel, cx, yearBaseline, paint)

        // Bold white time readout (`01:09`) + small `AM`/`PM`.
        val timeText = "${state.hourText}:${state.minuteText}"
        paint.typeface = boldTypeface
        paint.textSize = r * 0.42f
        paint.textAlign = Paint.Align.CENTER
        paint.color = 0xFFF2F5F7.toInt()
        paint.getTextBounds(timeText, 0, timeText.length, textBounds)
        // Keep the digit glyphs clear of the year even when font rounding changes their height.
        val timeBaseline = max(cy + r * 0.39f, yearBaseline + r * 0.05f - textBounds.top)
        canvas.drawText(timeText, cx - (if (state.is24Hour) 0f else r * 0.06f), timeBaseline, paint)

        if (!state.is24Hour) {
            paint.typeface = mediumTypeface
            paint.textSize = r * 0.125f
            paint.textAlign = Paint.Align.LEFT
            paint.color = 0xFFD5DADF.toInt()
            canvas.drawText(state.amPmLabel, cx + textBounds.width() * 0.47f, timeBaseline - r * 0.02f, paint)
        }

        // Weekday & date line at the bottom inside the disc.
        paint.typeface = mediumTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = r * 0.135f
        paint.color = 0xFFE4E8EC.toInt()
        canvas.drawText("${state.weekdayLabel}, ${state.dateLabel}", cx, cy + r * 0.62f, paint)
    }

    override fun alarmDayAt(x: Float, y: Float): Int {
        val dx = x - dialCenterX
        val dy = y - dialCenterY
        val distance = hypot(dx, dy)
        if (dialRadius <= 0f ||
            distance < dialRadius * DAY_TAB_INNER_RADIUS || distance > dialRadius * DAY_TAB_OUTER_RADIUS
        ) return -1

        val angle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
        val fromStart = (angle - DAY_TAB_START + 360f) % 360f
        val day = (fromStart / DAY_TAB_STEP).toInt()
        return if (day in dayLabels.indices && fromStart - day * DAY_TAB_STEP <= DAY_TAB_SPAN) day else -1
    }

    private fun drawBackAlarmFace(canvas: Canvas, cx: Float, cy: Float, r: Float, state: ClockState) {
        // The same radii and angles are used for drawing and hit-testing these tabs.
        val tabInnerR = r * DAY_TAB_INNER_RADIUS
        val tabOuterR = r * DAY_TAB_OUTER_RADIUS
        val tabSpan = DAY_TAB_SPAN

        for (d in dayLabels.indices) {
            val active = (state.alarmDaysMask and (1 shl d)) != 0
            val aStart = DAY_TAB_START + d * DAY_TAB_STEP
            val aMid = aStart + tabSpan * 0.5f

            arcRect.set(cx - tabOuterR, cy - tabOuterR, cx + tabOuterR, cy + tabOuterR)
            val tabPath = Path().apply {
                arcTo(arcRect, aStart, tabSpan, true)
                val inRect = RectF(cx - tabInnerR, cy - tabInnerR, cx + tabInnerR, cy + tabInnerR)
                arcTo(inRect, aStart + tabSpan, -tabSpan, false)
                close()
            }

            paint.style = Paint.Style.FILL
            paint.color = if (active) 0xFF2B3136.toInt() else 0xCC1E2226.toInt()
            canvas.drawPath(tabPath, paint)

            // Crisp electric-blue outer glow rim under active day tabs.
            if (active) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 2.4f * density
                paint.color = 0xFF3FA9F5.toInt()
                canvas.drawArc(arcRect, aStart, tabSpan, false, paint)
            }

            // Day label centered inside curved tab.
            val labelR = (tabInnerR + tabOuterR) * 0.5f
            val rad = Math.toRadians(aMid.toDouble())
            val lx = cx + cos(rad).toFloat() * labelR
            val ly = cy + sin(rad).toFloat() * labelR
            val tSave = canvas.save()
            canvas.rotate(aMid + 90f, lx, ly)
            paint.style = Paint.Style.FILL
            paint.typeface = mediumTypeface
            paint.textAlign = Paint.Align.CENTER
            paint.textSize = r * 0.105f
            paint.color = if (active) Color.WHITE else 0x99FFFFFF.toInt()
            canvas.drawText(dayLabels[d], lx, ly + paint.textSize * 0.34f, paint)
            canvas.restoreToCount(tSave)
        }

        // Matte charcoal rotary alarm wheel body.
        paint.style = Paint.Style.FILL
        paint.color = 0xFF262B2E.toInt()
        canvas.drawCircle(cx, cy, r, paint)

        // Rotate the complete outer scale as one piece, including the major and minor ticks.
        val minuteRing = canvas.save()
        val minuteDegrees = ALARM_RING_DETENT_DEGREES / ALARM_MINUTES_PER_DETENT
        canvas.rotate(-state.alarmMinute * minuteDegrees + state.alarmMinuteOffset, cx, cy)
        paint.style = Paint.Style.STROKE
        for (i in 0 until 60) {
            val a = Math.toRadians((i * minuteDegrees - 90f).toDouble())
            val major = i % ALARM_MINUTES_PER_DETENT == 0
            val inner = r * (if (major) 0.90f else 0.94f)
            paint.strokeWidth = (if (major) 1.5f else 0.9f) * density
            paint.color = if (major) 0xCCFFFFFF.toInt() else 0x55FFFFFF
            canvas.drawLine(cx + cos(a).toFloat() * inner, cy + sin(a).toFloat() * inner, cx + cos(a).toFloat() * r * 0.98f, cy + sin(a).toFloat() * r * 0.98f, paint)
        }

        // Outer ring: 5-minute numerals (00, 05, ..., 55) rotated radially.
        paint.style = Paint.Style.FILL
        paint.typeface = mediumTypeface
        paint.textAlign = Paint.Align.CENTER
        val minR = r * 0.78f
        paint.textSize = r * 0.115f
        for (i in 0 until 12) {
            val value = i * ALARM_MINUTES_PER_DETENT
            val angleDeg = i * ALARM_RING_DETENT_DEGREES - 90f
            val rad = Math.toRadians(angleDeg.toDouble())
            val mx = cx + cos(rad).toFloat() * minR
            val my = cy + sin(rad).toFloat() * minR
            val s = canvas.save()
            canvas.rotate(angleDeg + 90f, mx, my)
            paint.color = if (value == state.alarmMinute) 0xFF64B5F6.toInt() else 0xD8FFFFFF.toInt()
            canvas.drawText("%02d".format(value), mx, my + paint.textSize * 0.34f, paint)
            canvas.restoreToCount(s)
        }

        canvas.restoreToCount(minuteRing)

        // The inner plate is separate; its twelve ticks and labels rotate together.
        paint.color = 0xFF1B2025.toInt()
        canvas.drawCircle(cx, cy, r * 0.675f, paint)
        val hrR = r * 0.54f
        val selHour12 = (state.alarmHour % 12).let { if (it == 0) 12 else it }
        val hourRing = canvas.save()
        canvas.rotate(-(state.alarmHour % 12) * ALARM_RING_DETENT_DEGREES + state.alarmHourOffset, cx, cy)
        paint.textSize = r * 0.11f
        for (h in 1..12) {
            val angleDeg = h * ALARM_RING_DETENT_DEGREES - 90f
            val rad = Math.toRadians(angleDeg.toDouble())
            val dx = cos(rad).toFloat()
            val dy = sin(rad).toFloat()
            paint.color = 0x77C0CED9
            paint.strokeWidth = density
            canvas.drawLine(cx + dx * r * 0.62f, cy + dy * r * 0.62f, cx + dx * r * 0.66f, cy + dy * r * 0.66f, paint)
            val hx = cx + dx * hrR
            val hy = cy + dy * hrR
            val s = canvas.save()
            canvas.rotate(angleDeg + 90f, hx, hy)
            paint.color = if (h == selHour12) 0xFF64B5F6.toInt() else 0xB8FFFFFF.toInt()
            canvas.drawText("%02d".format(h), hx, hy + paint.textSize * 0.34f, paint)
            canvas.restoreToCount(s)
        }

        canvas.restoreToCount(hourRing)

        // Fixed index marks indicate the selected position on both turning scales.
        paint.color = 0xFF64B5F6.toInt()
        paint.strokeWidth = 1.4f * density
        canvas.drawLine(cx, cy - r * 0.89f, cx, cy - r * 0.86f, paint)
        canvas.drawLine(cx, cy - r * 0.72f, cx, cy - r * 0.69f, paint)

        // The readout, bell, and weekday tabs stay fixed while the scales turn.
        val barH = r * 0.28f
        alarmBarRect.set(cx + r * 0.14f, cy - barH * 0.5f, cx + r * 1.28f, cy + barH * 0.5f)
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(
            alarmBarRect.left, alarmBarRect.top, alarmBarRect.right, alarmBarRect.top,
            intArrayOf(0xD84FA3F7.toInt(), 0xEE2B7DE9.toInt(), 0xE61F5FAD.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawRect(alarmBarRect, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.0f * density
        paint.color = 0x7790CAF9
        canvas.drawRect(alarmBarRect, paint)

        val amPm = if (state.alarmHour < 12) "AM" else "PM"
        paint.style = Paint.Style.FILL
        paint.typeface = boldTypeface
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = barH * 0.62f
        paint.color = Color.WHITE
        val alarmText = "%02d : %02d".format(selHour12, state.alarmMinute)
        canvas.drawText(alarmText, alarmBarRect.left + alarmBarRect.width() * 0.44f, cy + paint.textSize * 0.34f, paint)

        paint.typeface = mediumTypeface
        paint.textSize = barH * 0.42f
        paint.color = 0xEEFFFFFF.toInt()
        canvas.drawText(amPm, alarmBarRect.right - barH * 0.58f, cy + paint.textSize * 0.34f, paint)

        // Elevated circular center hub with crisp white Bell icon.
        val hubR = r * 0.26f
        paint.color = 0x80000000.toInt()
        canvas.drawCircle(cx, cy + 2f * density, hubR, paint)
        paint.color = 0xFF31363A.toInt()
        canvas.drawCircle(cx, cy, hubR, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.2f * density
        paint.color = 0x44FFFFFF
        canvas.drawCircle(cx, cy, hubR, paint)
        drawBellIcon(canvas, cx, cy, hubR * 0.56f, 0xFFF5F7F9.toInt())
    }

    private fun drawGlowingSun(canvas: Canvas, cx: Float, cy: Float, r: Float, smoothSeconds: Float, alpha: Float) {
        val aInt = (alpha * 255f).toInt().coerceIn(0, 255)
        // Subtle radiant sunburst rays.
        paint.style = Paint.Style.STROKE
        paint.strokeCap = Paint.Cap.ROUND
        val rayCount = 36
        for (i in 0 until rayCount) {
            val ang = Math.toRadians((i * (360f / rayCount) + smoothSeconds * 6f).toDouble())
            val len = r * (if (i % 3 == 0) 1.56f else 1.36f)
            paint.strokeWidth = (if (i % 3 == 0) 1.5f else 0.9f) * density
            paint.color = Color.argb((aInt * (if (i % 3 == 0) 0.48f else 0.28f)).toInt(), 255, 240, 150)
            canvas.drawLine(
                cx + cos(ang).toFloat() * r * 0.92f,
                cy + sin(ang).toFloat() * r * 0.92f,
                cx + cos(ang).toFloat() * len,
                cy + sin(ang).toFloat() * len,
                paint,
            )
        }

        // The shader already carries the flip fade; don't multiply it by the last ray's alpha.
        paint.style = Paint.Style.FILL
        paint.color = Color.WHITE
        paint.shader = RadialGradient(
            cx, cy, r * 1.48f,
            intArrayOf(
                Color.argb(aInt, 255, 248, 175),
                Color.argb((aInt * 0.72f).toInt(), 255, 224, 96),
                Color.argb(0, 255, 210, 60),
            ),
            floatArrayOf(0.55f, 0.78f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 1.48f, paint)
        paint.shader = null

        // Inner warm orange 3D sun sphere.
        paint.shader = RadialGradient(
            cx - r * 0.16f, cy - r * 0.18f, r * 1.15f,
            intArrayOf(
                Color.argb(aInt, 255, 196, 61),
                Color.argb(aInt, 255, 136, 0),
                Color.argb(aInt, 255, 232, 102),
            ),
            floatArrayOf(0f, 0.72f, 1f),
            Shader.TileMode.CLAMP,
        )
        canvas.drawCircle(cx, cy, r * 0.96f, paint)
        paint.shader = null
    }

    private fun drawHangingCloud(canvas: Canvas, cx: Float, cy: Float, scale: Float, topAnchorY: Float) {
        // Thin vertical hanging string from top edge down to cloud crest.
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.1f * density
        paint.color = 0xAA3A3A3A.toInt()
        canvas.drawLine(cx, topAnchorY, cx, cy - 12f * scale, paint)

        // Paper-cut puffy cloud silhouette.
        path.reset()
        path.moveTo(cx - 28f * scale, cy + 12f * scale)
        path.lineTo(cx + 28f * scale, cy + 12f * scale)
        path.cubicTo(cx + 35f * scale, cy + 12f * scale, cx + 36f * scale, cy - 1f * scale, cx + 24f * scale, cy - 3f * scale)
        path.cubicTo(cx + 23f * scale, cy - 16f * scale, cx + 6f * scale, cy - 19f * scale, cx + 1f * scale, cy - 11f * scale)
        path.cubicTo(cx - 5f * scale, cy - 22f * scale, cx - 22f * scale, cy - 16f * scale, cx - 21f * scale, cy - 3f * scale)
        path.cubicTo(cx - 34f * scale, cy - 1f * scale, cx - 35f * scale, cy + 12f * scale, cx - 28f * scale, cy + 12f * scale)
        path.close()

        // Cast drop shadow behind the hanging cloud.
        val sh = canvas.save()
        canvas.translate(2.5f * density, 3.5f * density)
        paint.style = Paint.Style.FILL
        paint.color = 0x4D000000
        canvas.drawPath(path, paint)
        canvas.restoreToCount(sh)

        // Crisp paper-white cloud fill with gentle cool blue-gray underside gradient.
        paint.color = Color.WHITE
        paint.shader = LinearGradient(
            cx, cy - 20f * scale, cx, cy + 14f * scale,
            intArrayOf(0xFFF6FAFD.toInt(), 0xFFD9E6F2.toInt()),
            null,
            Shader.TileMode.CLAMP,
        )
        canvas.drawPath(path, paint)
        paint.shader = null

        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 1.0f * density
        paint.color = 0xFFFFFFFF.toInt()
        canvas.drawPath(path, paint)
    }

    private fun drawBellIcon(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        paint.style = Paint.Style.FILL
        paint.color = color
        path.reset()
        path.moveTo(cx - s * 0.78f, cy + s * 0.42f)
        path.lineTo(cx + s * 0.78f, cy + s * 0.42f)
        path.lineTo(cx + s * 0.56f, cy + s * 0.16f)
        path.cubicTo(cx + s * 0.56f, cy - s * 0.48f, cx + s * 0.25f, cy - s * 0.70f, cx, cy - s * 0.70f)
        path.cubicTo(cx - s * 0.25f, cy - s * 0.70f, cx - s * 0.56f, cy - s * 0.48f, cx - s * 0.56f, cy + s * 0.16f)
        path.close()
        canvas.drawPath(path, paint)
        canvas.drawCircle(cx, cy - s * 0.78f, s * 0.14f, paint)
        canvas.drawCircle(cx, cy + s * 0.58f, s * 0.20f, paint)
    }

    private fun drawBackArrowIcon(canvas: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = 2.1f * density
        paint.strokeCap = Paint.Cap.ROUND
        paint.strokeJoin = Paint.Join.ROUND
        paint.color = color
        path.reset()
        path.moveTo(cx - s * 0.55f, cy - s * 0.18f)
        path.lineTo(cx + s * 0.22f, cy - s * 0.18f)
        path.cubicTo(cx + s * 0.62f, cy - s * 0.18f, cx + s * 0.62f, cy + s * 0.46f, cx + s * 0.18f, cy + s * 0.46f)
        path.lineTo(cx - s * 0.35f, cy + s * 0.46f)
        canvas.drawPath(path, paint)
        path.reset()
        path.moveTo(cx - s * 0.25f, cy - s * 0.48f)
        path.lineTo(cx - s * 0.60f, cy - s * 0.18f)
        path.lineTo(cx - s * 0.25f, cy + s * 0.12f)
        canvas.drawPath(path, paint)
    }
    private companion object {
        const val DAY_TAB_INNER_RADIUS = 1f
        const val DAY_TAB_OUTER_RADIUS = 1.24f
        const val DAY_TAB_START = 178f
        const val DAY_TAB_SPAN = 24f
        const val DAY_TAB_STEP = DAY_TAB_SPAN + 2.6f

        val DOME_COLORS = intArrayOf(0xFF52606D.toInt(), 0xFF394550.toInt(), 0xFF242D36.toInt(), 0xFF10161D.toInt())
        val DOME_STOPS = floatArrayOf(0f, 0.50f, 0.83f, 1f)
        val HIGHLIGHT_COLORS = intArrayOf(0xA2C9ECFF.toInt(), 0x46A7C9E4, 0x00A7C9E4)
        val HIGHLIGHT_STOPS = floatArrayOf(0f, 0.32f, 1f)
        val BEVEL_COLORS = intArrayOf(0xFFD1E0EC.toInt(), 0xFF576777.toInt(), 0xFF26323F.toInt())
        val SHADOW_COLORS = intArrayOf(0x88000000.toInt(), 0x33000000, Color.TRANSPARENT)
        val SHADOW_STOPS = floatArrayOf(0.62f, 0.85f, 1f)
    }
}
