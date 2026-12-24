package com.android.launcher3.mx.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.android.launcher3.R
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.custom.CustomWidget
import java.util.Calendar
import javax.inject.Inject

/** Built-in TSF-style clock widget registered into Launcher's standard CustomWidgetManager. */
class MxClockCustomWidget @Inject constructor() : CustomWidget {

    override val id: String = ID

    override fun updateWidgetInfo(context: Context, info: LauncherAppWidgetProviderInfo) {
        info.label = context.getString(R.string.mx_clock_widget_label)
        info.icon = R.drawable.ic_schedule
        info.previewImage = 0
        info.previewLayout = 0
        info.resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL
        info.spanX = 4
        info.spanY = 3
        info.minSpanX = 2
        info.minSpanY = 2
        info.maxSpanX = Int.MAX_VALUE
        info.maxSpanY = 4
        info.targetCellWidth = info.spanX
        info.targetCellHeight = info.spanY
    }

    override fun createView(
        context: Context,
        info: LauncherAppWidgetProviderInfo,
    ): AppWidgetHostView = MxClockWidgetView(context)

    override fun createPreviewBitmap(
        context: Context,
        info: LauncherAppWidgetProviderInfo,
        widthPx: Int,
        heightPx: Int,
    ): Bitmap {
        val w = widthPx.coerceAtLeast(1)
        val h = heightPx.coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val style = MxClockPrefs.getStyle(context)
        val renderer = MxClockRenderers.create(context, style)
        val cal = Calendar.getInstance()
        val previewState = ClockState.capture(
            context = context,
            calendar = cal,
            nowMs = System.currentTimeMillis(),
            batteryPercent = 82,
            isCharging = false,
            tiltX = -0.15f,
            tiltY = 0.12f,
            hourFlipProgress = 1f,
            minuteFlipProgress = 1f,
            prevHourText = "",
            prevMinuteText = "",
            pressScale = 1f,
            batteryTempC = 28,
        )
        renderer.draw(canvas, w.toFloat(), h.toFloat(), previewState)
        return bitmap
    }

    companion object {
        const val ID = "mx-tsf-clock-widget"
    }
}
