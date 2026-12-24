package com.android.launcher3.mx.widget

import android.animation.ValueAnimator
import android.appwidget.AppWidgetProviderInfo
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Canvas
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.BatteryManager
import android.provider.AlarmClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.android.launcher3.mx.feedback.MxHapticFeedback
import com.android.launcher3.widget.LauncherAppWidgetHostView
import java.util.Calendar
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Interactive built-in TSF-style clock widget rendered directly as a Launcher View.
 * Supports 3D split-flap, concentric ring, liquid glass, and TSF Classic skins.
 */
class MxClockWidgetView(context: Context) : LauncherAppWidgetHostView(context) {

    private val calendar = Calendar.getInstance()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var style: MxClockStyle = MxClockPrefs.getStyle(context)
    private var renderer: MxClockRenderer = MxClockRenderers.create(context, style)

    private var batteryPercent = 100
    private var batteryTempC = 28
    private var isCharging = false

    private var tiltX = 0f
    private var tiltY = 0f
    private var targetTiltX = 0f
    private var targetTiltY = 0f

    // TSF Classic 3D flip (0 = front weather clock, 1 = back rotary alarm wheel) & coin drag tilt.
    private var isShowingAlarmFace = false
    private var discFlipY = 0f
    private var discFlipAnim: ValueAnimator? = null
    private var dragTiltDegY = 0f
    private var dragSpringAnim: ValueAnimator? = null
    private var alarmHour = 10
    private var alarmMinute = 45
    private var alarmDaysMask = 0b0011111
    private var downOnFlip = false
    private var downOnAlarmBar = false
    private var downOnAlarmDay = -1
    private var draggingAlarmRing = 0 // 0 = none, 1 = hour ring, 2 = minute ring
    private var lastRingAngle = 0f
    private var alarmHourOffset = 0f
    private var alarmMinuteOffset = 0f
    private var alarmRingSettle: ValueAnimator? = null
    private val dialTouchPoint = FloatArray(2)

    private var lastHourText = ""
    private var lastMinuteText = ""
    private var prevHourText = ""
    private var prevMinuteText = ""
    private var hourFlipProgress = 1f
    private var minuteFlipProgress = 1f
    private var hourFlipAnim: ValueAnimator? = null
    private var minuteFlipAnim: ValueAnimator? = null

    private var pressScale = 1f
    private var pressAnim: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var downOnBadge = false
    private var longPressTriggered = false

    private var receiversRegistered = false
    private var sensorRegistered = false
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val tiltSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val styleListener: (MxClockStyle) -> Unit = { updated ->
        if (updated != style) {
            style = updated
            renderer = MxClockRenderers.create(context, updated)
            updateSensorRegistration()
            invalidate()
        }
    }

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            if (level >= 0 && scale > 0) {
                batteryPercent = ((level * 100f) / scale).toInt().coerceIn(0, 100)
            }
            val tempTenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1)
            if (tempTenths > 0) {
                batteryTempC = (tempTenths / 10f).roundToInt()
            }
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            invalidate()
        }
    }

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            targetTiltX = (-event.values[0] / 9.81f).coerceIn(-1f, 1f)
            targetTiltY = (event.values[1] / 9.81f).coerceIn(-1f, 1f)
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!shouldAnimate()) return
            // Smooth low-pass tilt interpolation for liquid glass sheen.
            tiltX += (targetTiltX - tiltX) * 0.14f
            tiltY += (targetTiltY - tiltY) * 0.14f
            invalidate()
            postInvalidateOnAnimation()
            postDelayed(this, FRAME_INTERVAL_MS)
        }
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isLongClickable = true
        val initial = captureState()
        lastHourText = initial.hourText
        lastMinuteText = initial.minuteText
        prevHourText = lastHourText
        prevMinuteText = lastMinuteText
    }

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        removeAllViews()
        setWillNotDraw(false)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MxClockPrefs.addListener(styleListener)
        registerBatteryReceiver()
        updateSensorRegistration()
        syncClockTicker()
    }

    override fun onDetachedFromWindow() {
        MxClockPrefs.removeListener(styleListener)
        unregisterBatteryReceiver()
        unregisterSensor()
        stopTicker()
        hourFlipAnim?.cancel()
        minuteFlipAnim?.cancel()
        pressAnim?.cancel()
        discFlipAnim?.cancel()
        dragSpringAnim?.cancel()
        resetAlarmRingMotion()
        draggingAlarmRing = 0
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        updateSensorRegistration()
        syncClockTicker()
    }

    override fun onDraw(canvas: Canvas) {
        val state = captureState()
        checkFlipTransitions(state)
        val drawState = state.copy(
            hourFlipProgress = hourFlipProgress,
            minuteFlipProgress = minuteFlipProgress,
            prevHourText = prevHourText,
            prevMinuteText = prevMinuteText,
        )
        val checkpoint = canvas.save()
        if (pressScale != 1f) {
            canvas.scale(pressScale, pressScale, width * 0.5f, height * 0.5f)
        }
        renderer.draw(canvas, width.toFloat(), height.toFloat(), drawState)
        canvas.restoreToCount(checkpoint)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                moved = false
                longPressTriggered = false
                downOnBadge = renderer.styleBadgeRect.contains(ev.x, ev.y)
                val isTsf = style == MxClockStyle.SPHERE
                val onDial = isTsf && mapDialTouch(ev, isShowingAlarmFace)
                val distance = if (onDial) {
                    hypot(dialTouchPoint[0] - renderer.dialCenterX, dialTouchPoint[1] - renderer.dialCenterY)
                } else {
                    Float.POSITIVE_INFINITY
                }
                val r = renderer.dialRadius
                downOnFlip = isTsf && (renderer.actionButtonRect.contains(ev.x, ev.y) ||
                    (!isShowingAlarmFace && distance <= r))
                val onAlarmFace = isShowingAlarmFace && onDial
                downOnAlarmBar = onAlarmFace && (distance <= r * 0.26f ||
                    renderer.alarmBarRect.contains(dialTouchPoint[0], dialTouchPoint[1]))
                downOnAlarmDay = if (onAlarmFace && !downOnBadge && !downOnFlip && !downOnAlarmBar) {
                    renderer.alarmDayAt(dialTouchPoint[0], dialTouchPoint[1])
                } else {
                    -1
                }
                draggingAlarmRing = 0
                dragSpringAnim?.cancel()

                if (onAlarmFace && !downOnBadge && !downOnFlip && !downOnAlarmBar && downOnAlarmDay < 0 &&
                    distance in (r * 0.34f)..(r * 0.96f)) {
                    resetAlarmRingMotion()
                    draggingAlarmRing = if (distance >= r * 0.66f) 2 else 1
                    lastRingAngle = alarmTouchAngle()
                    parent?.requestDisallowInterceptTouchEvent(true)
                    return true
                }
                animatePress(0.96f)
            }
            MotionEvent.ACTION_MOVE -> {
                if (draggingAlarmRing != 0) {
                    rotateAlarmRing(ev)
                    return true
                }
                val dx = ev.x - downX
                val dy = ev.y - downY
                if (hypot(dx, dy) > touchSlop) {
                    moved = true
                    animatePress(1f)
                    if (style == MxClockStyle.SPHERE && !isShowingAlarmFace && kotlin.math.abs(dx) > kotlin.math.abs(dy) * 1.2f) {
                        dragTiltDegY = (dx / (width.coerceAtLeast(1) * 0.5f) * 42f).coerceIn(-46f, 46f)
                        parent?.requestDisallowInterceptTouchEvent(true)
                        invalidate()
                        return true
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                animatePress(1f)
                if (draggingAlarmRing != 0) {
                    rotateAlarmRing(ev)
                    settleAlarmRing()
                    draggingAlarmRing = 0
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (dragTiltDegY != 0f) {
                    springBackTilt()
                    parent?.requestDisallowInterceptTouchEvent(false)
                    return true
                }
                if (!moved && !longPressTriggered) {
                    when {
                        downOnFlip -> {
                            MxHapticFeedback.folderOpened(context)
                            toggleAlarmFace()
                        }
                        downOnAlarmBar -> {
                            MxHapticFeedback.iconPlaced(context)
                            openSetAlarm()
                        }
                        downOnAlarmDay >= 0 -> {
                            if (isShowingAlarmFace && mapDialTouch(ev, alarmFace = true) &&
                                renderer.alarmDayAt(dialTouchPoint[0], dialTouchPoint[1]) == downOnAlarmDay
                            ) {
                                alarmDaysMask = alarmDaysMask xor (1 shl downOnAlarmDay)
                                MxHapticFeedback.page(context)
                                invalidate()
                            }
                        }
                        downOnBadge -> {
                            MxHapticFeedback.folderOpened(context)
                            MxClockPrefs.cycleStyle(context)
                        }
                        else -> {
                            MxHapticFeedback.iconPlaced(context)
                            MxClockPrefs.openClockApp(context)
                        }
                    }
                    performClick()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                animatePress(1f)
                if (draggingAlarmRing != 0) settleAlarmRing()
                draggingAlarmRing = 0
                if (dragTiltDegY != 0f) {
                    springBackTilt()
                }
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun mapDialTouch(event: MotionEvent, alarmFace: Boolean): Boolean {
        // Undo the press animation before mapping the point back into the dial plane.
        val cx = width * 0.5f
        val cy = height * 0.5f
        dialTouchPoint[0] = cx + (event.x - cx) / pressScale
        dialTouchPoint[1] = cy + (event.y - cy) / pressScale
        return renderer.mapDialTouch(dialTouchPoint, alarmFace)
    }

    private fun alarmTouchAngle(): Float = Math.toDegrees(
        atan2(
            (dialTouchPoint[1] - renderer.dialCenterY).toDouble(),
            (dialTouchPoint[0] - renderer.dialCenterX).toDouble(),
        ),
    ).toFloat()

    private fun rotateAlarmRing(event: MotionEvent) {
        if (!mapDialTouch(event, alarmFace = true)) return
        val angle = alarmTouchAngle()
        // Wrap deltas across the seam so crossing ±180° doesn't turn the ring a full revolution.
        val delta = (angle - lastRingAngle + 180f).mod(360f) - 180f
        lastRingAngle = angle
        val minuteRing = draggingAlarmRing == 2
        val offset = delta + if (minuteRing) alarmMinuteOffset else alarmHourOffset
        val steps = (offset / ALARM_RING_DETENT_DEGREES).roundToInt()
        val remainder = offset - steps * ALARM_RING_DETENT_DEGREES
        // The printed scale increases clockwise. A clockwise turn brings smaller values to the index.
        if (minuteRing) {
            alarmMinute = (alarmMinute - steps * ALARM_MINUTES_PER_DETENT).mod(60)
            alarmMinuteOffset = remainder
        } else {
            alarmHour = (alarmHour - steps).mod(24)
            alarmHourOffset = remainder
        }
        if (steps != 0) MxHapticFeedback.page(context)
        invalidate()
    }

    private fun settleAlarmRing() {
        val minuteRing = draggingAlarmRing == 2
        val offset = if (minuteRing) alarmMinuteOffset else alarmHourOffset
        if (offset == 0f) return
        alarmRingSettle = ValueAnimator.ofFloat(offset, 0f).apply {
            duration = 150L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                val value = it.animatedValue as Float
                if (minuteRing) alarmMinuteOffset = value else alarmHourOffset = value
                invalidate()
            }
            start()
        }
    }

    private fun resetAlarmRingMotion() {
        alarmRingSettle?.cancel()
        alarmRingSettle = null
        alarmHourOffset = 0f
        alarmMinuteOffset = 0f
    }

    private fun toggleAlarmFace() {
        isShowingAlarmFace = !isShowingAlarmFace
        val target = if (isShowingAlarmFace) 1f else 0f
        dragSpringAnim?.cancel()
        dragTiltDegY = 0f
        discFlipAnim?.cancel()
        discFlipAnim = ValueAnimator.ofFloat(discFlipY, target).apply {
            duration = 560L
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                discFlipY = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun springBackTilt() {
        dragSpringAnim?.cancel()
        dragSpringAnim = ValueAnimator.ofFloat(dragTiltDegY, 0f).apply {
            duration = 420L
            interpolator = OvershootInterpolator(1.6f)
            addUpdateListener {
                dragTiltDegY = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun openSetAlarm() {
        val weekdays = ArrayList<Int>(7)
        // The dial uses Monday-first indices; Calendar's Sunday is 1 (not 8).
        for (day in 0 until 7) {
            if (alarmDaysMask and (1 shl day) != 0) {
                weekdays.add(if (day == 6) Calendar.SUNDAY else Calendar.MONDAY + day)
            }
        }
        val intent = Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, alarmHour)
            .putExtra(AlarmClock.EXTRA_MINUTES, alarmMinute)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (weekdays.isNotEmpty()) intent.putIntegerArrayListExtra(AlarmClock.EXTRA_DAYS, weekdays)
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            MxClockPrefs.openClockApp(context)
        }
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun performLongClick(): Boolean {
        longPressTriggered = true
        animatePress(1f)
        return super.performLongClick()
    }

    private fun animatePress(target: Float) {
        pressAnim?.cancel()
        pressAnim = ValueAnimator.ofFloat(pressScale, target).apply {
            duration = if (target < 1f) 110L else 220L
            interpolator = if (target < 1f) DecelerateInterpolator() else OvershootInterpolator(2.2f)
            addUpdateListener {
                pressScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun captureState(): ClockState = ClockState.capture(
        context = context,
        calendar = calendar,
        nowMs = System.currentTimeMillis(),
        batteryPercent = batteryPercent,
        isCharging = isCharging,
        tiltX = tiltX,
        tiltY = tiltY,
        hourFlipProgress = hourFlipProgress,
        minuteFlipProgress = minuteFlipProgress,
        prevHourText = prevHourText,
        prevMinuteText = prevMinuteText,
        pressScale = pressScale,
        batteryTempC = batteryTempC,
        discFlipY = discFlipY,
        dragTiltDegY = dragTiltDegY,
        alarmHour = alarmHour,
        alarmMinute = alarmMinute,
        alarmDaysMask = alarmDaysMask,
        alarmHourOffset = alarmHourOffset,
        alarmMinuteOffset = alarmMinuteOffset,
    )

    private fun checkFlipTransitions(state: ClockState) {
        if (state.hourText != lastHourText) {
            prevHourText = lastHourText
            lastHourText = state.hourText
            startHourFlip()
        }
        if (state.minuteText != lastMinuteText) {
            prevMinuteText = lastMinuteText
            lastMinuteText = state.minuteText
            startMinuteFlip()
        }
    }

    private fun startHourFlip() {
        hourFlipAnim?.cancel()
        hourFlipProgress = 0f
        hourFlipAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FLIP_DURATION_MS
            interpolator = DecelerateInterpolator(1.3f)
            addUpdateListener {
                hourFlipProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun startMinuteFlip() {
        minuteFlipAnim?.cancel()
        minuteFlipProgress = 0f
        minuteFlipAnim = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = FLIP_DURATION_MS
            interpolator = DecelerateInterpolator(1.3f)
            addUpdateListener {
                minuteFlipProgress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun registerBatteryReceiver() {
        if (receiversRegistered) return
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        val sticky = context.registerReceiver(batteryReceiver, filter)
        if (sticky != null) {
            batteryReceiver.onReceive(context, sticky)
        }
        receiversRegistered = true
    }

    private fun unregisterBatteryReceiver() {
        if (!receiversRegistered) return
        try {
            context.unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        receiversRegistered = false
    }

    private fun updateSensorRegistration() {
        val wantSensor = isAttachedToWindow && windowVisibility == View.VISIBLE &&
            (style == MxClockStyle.LIQUID_GLASS ||
                style == MxClockStyle.RING ||
                style == MxClockStyle.SPHERE) &&
            tiltSensor != null
        if (wantSensor && !sensorRegistered) {
            sensorManager?.registerListener(sensorListener, tiltSensor, SensorManager.SENSOR_DELAY_UI)
            sensorRegistered = true
        } else if (!wantSensor && sensorRegistered) {
            unregisterSensor()
        }
    }

    private fun unregisterSensor() {
        if (!sensorRegistered) return
        sensorManager?.unregisterListener(sensorListener)
        sensorRegistered = false
    }

    private fun shouldAnimate(): Boolean =
        isAttachedToWindow && windowVisibility == View.VISIBLE

    private fun syncClockTicker() {
        removeCallbacks(ticker)
        if (shouldAnimate()) {
            post(ticker)
        }
    }

    private fun stopTicker() {
        removeCallbacks(ticker)
    }

    companion object {
        private const val FRAME_INTERVAL_MS = 16L
        private const val FLIP_DURATION_MS = 520L
    }
}
