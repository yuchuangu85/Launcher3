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
import android.os.PowerManager
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import com.android.launcher3.mx.feedback.MxHapticFeedback
import com.android.launcher3.widget.LauncherAppWidgetHostView
import java.util.Calendar
import kotlin.math.hypot

/**
 * Interactive standalone mechanical watch widget rendered at 60fps.
 * Hosts independent horological dial renderers scoped to [category]
 * (Classic: Midnight Tourbillon, Obsidian Skeleton, Ivory Enamel;
 *  Ladies: Mother-of-Pearl Moonphase, Rose Gold Floral Skeleton, Aventurine Starlight, Champagne Silk).
 */
class MxMechanicalClockWidgetView @JvmOverloads constructor(
    context: Context,
    val category: MxMechanicalClockCategory = MxMechanicalClockCategory.CLASSIC,
) : LauncherAppWidgetHostView(context) {

    private val calendar = Calendar.getInstance()
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var theme: MxMechanicalClockTheme = MxMechanicalClockPrefs.getTheme(context, category)
    private var renderer: MechanicalDialRenderer = MxMechanicalDialRenderers.create(context, theme)

    private var batteryPercent = 100
    private var isCharging = false

    private var tiltX = 0f
    private var tiltY = 0f
    private var targetTiltX = 0f
    private var targetTiltY = 0f

    private var pressScale = 1f
    private var pressAnim: ValueAnimator? = null
    private var crownPress = 0f
    private var crownAnim: ValueAnimator? = null

    private var downX = 0f
    private var downY = 0f
    private var moved = false
    private var downOnCrown = false
    private var longPressTriggered = false

    private var batteryRegistered = false
    private var screenReceiverRegistered = false
    private var sensorRegistered = false
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private var isScreenInteractive = powerManager?.isInteractive != false
    private var isAggregatedVisible = false
    private var hasFocus = true
    private val sensorManager = context.getSystemService(SensorManager::class.java)
    private val tiltSensor: Sensor? =
        sensorManager?.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sensorManager?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    private val themeListener: (MxMechanicalClockTheme) -> Unit = { updated ->
        if (updated != theme) {
            theme = updated
            renderer.release()
            renderer = MxMechanicalDialRenderers.create(context, updated)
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
            val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            invalidate()
        }
    }

    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, intent: Intent) {
            isScreenInteractive = when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> false
                Intent.ACTION_SCREEN_ON -> true
                else -> powerManager?.isInteractive != false
            }
            refreshActiveState()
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
            tiltX = MxMechanicalClockMath.smoothTilt(tiltX, targetTiltX, 0.14f)
            tiltY = MxMechanicalClockMath.smoothTilt(tiltY, targetTiltY, 0.14f)
            invalidate()
            postDelayed(this, FRAME_INTERVAL_MS)
        }
    }

    init {
        setWillNotDraw(false)
        clipChildren = false
        clipToPadding = false
        isClickable = true
        isLongClickable = true
    }

    override fun setAppWidget(appWidgetId: Int, info: AppWidgetProviderInfo?) {
        super.setAppWidget(appWidgetId, info)
        removeAllViews()
        setWillNotDraw(false)
        invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        MxMechanicalClockPrefs.addListener(category, themeListener)
        isScreenInteractive = powerManager?.isInteractive != false
        isAggregatedVisible = windowVisibility == View.VISIBLE && isShown
        hasFocus = hasWindowFocus()
        registerBatteryReceiver()
        registerScreenStateReceiver()
        refreshActiveState()
    }

    override fun onDetachedFromWindow() {
        MxMechanicalClockPrefs.removeListener(category, themeListener)
        unregisterBatteryReceiver()
        unregisterScreenStateReceiver()
        unregisterSensor()
        stopTicker()
        pressAnim?.cancel()
        crownAnim?.cancel()
        renderer.release()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        refreshActiveState()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        isAggregatedVisible = isVisible
        refreshActiveState()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        hasFocus = hasWindowFocus
        refreshActiveState()
    }

    override fun onScreenStateChanged(screenState: Int) {
        super.onScreenStateChanged(screenState)
        isScreenInteractive = (screenState == View.SCREEN_STATE_ON)
        refreshActiveState()
    }

    override fun onDraw(canvas: Canvas) {
        val state = MechanicalClockState.capture(
            calendar = calendar,
            nowMs = System.currentTimeMillis(),
            batteryPercent = batteryPercent,
            isCharging = isCharging,
            tiltX = tiltX,
            tiltY = tiltY,
            pressScale = pressScale,
            crownPress = crownPress,
        )
        val save = canvas.save()
        if (pressScale != 1f) {
            canvas.scale(pressScale, pressScale, width * 0.5f, height * 0.5f)
        }
        renderer.draw(canvas, width.toFloat(), height.toFloat(), state)
        canvas.restoreToCount(save)
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                moved = false
                longPressTriggered = false
                downOnCrown = renderer.crownRect.contains(ev.x, ev.y)
                if (downOnCrown) {
                    animateCrownPress(1f)
                } else {
                    animatePress(0.965f)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (hypot(ev.x - downX, ev.y - downY) > touchSlop) {
                    moved = true
                    animatePress(1f)
                    animateCrownPress(0f)
                }
            }
            MotionEvent.ACTION_UP -> {
                animatePress(1f)
                animateCrownPress(0f)
                if (!moved && !longPressTriggered) {
                    if (downOnCrown) {
                        MxHapticFeedback.folderOpened(context)
                        MxMechanicalClockPrefs.cycleTheme(context, category)
                    } else {
                        MxHapticFeedback.iconPlaced(context)
                        MxClockPrefs.openClockApp(context)
                    }
                    performClick()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                animatePress(1f)
                animateCrownPress(0f)
            }
        }
        return super.onTouchEvent(ev)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun performLongClick(): Boolean {
        longPressTriggered = true
        animatePress(1f)
        animateCrownPress(0f)
        return super.performLongClick()
    }

    private fun animatePress(target: Float) {
        pressAnim?.cancel()
        pressAnim = ValueAnimator.ofFloat(pressScale, target).apply {
            duration = if (target < 1f) 110L else 220L
            interpolator = if (target < 1f) DecelerateInterpolator() else OvershootInterpolator(2.0f)
            addUpdateListener {
                pressScale = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun animateCrownPress(target: Float) {
        crownAnim?.cancel()
        crownAnim = ValueAnimator.ofFloat(crownPress, target).apply {
            duration = if (target > 0f) 90L else 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                crownPress = it.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun registerBatteryReceiver() {
        if (batteryRegistered) return
        val sticky = context.registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        if (sticky != null) {
            batteryReceiver.onReceive(context, sticky)
        }
        batteryRegistered = true
    }

    private fun unregisterBatteryReceiver() {
        if (!batteryRegistered) return
        try {
            context.unregisterReceiver(batteryReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        batteryRegistered = false
    }

    private fun registerScreenStateReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        context.registerReceiver(screenStateReceiver, filter)
        screenReceiverRegistered = true
    }

    private fun unregisterScreenStateReceiver() {
        if (!screenReceiverRegistered) return
        try {
            context.unregisterReceiver(screenStateReceiver)
        } catch (_: IllegalArgumentException) {
            // Already unregistered.
        }
        screenReceiverRegistered = false
    }

    private fun updateSensorRegistration() {
        val want = shouldAnimate() && tiltSensor != null
        if (want && !sensorRegistered) {
            sensorManager?.registerListener(sensorListener, tiltSensor, SensorManager.SENSOR_DELAY_UI)
            sensorRegistered = true
        } else if (!want && sensorRegistered) {
            unregisterSensor()
        }
    }

    private fun unregisterSensor() {
        if (!sensorRegistered) return
        sensorManager?.unregisterListener(sensorListener)
        sensorRegistered = false
    }

    private fun shouldAnimate(): Boolean =
        isAttachedToWindow &&
            windowVisibility == View.VISIBLE &&
            isAggregatedVisible &&
            isScreenInteractive &&
            hasFocus

    private fun refreshActiveState() {
        updateSensorRegistration()
        if (shouldAnimate()) {
            // Snap hands/date immediately to current wall-clock time on resume.
            invalidate()
            syncTicker()
        } else {
            stopTicker()
        }
    }

    private fun syncTicker() {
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
    }
}
