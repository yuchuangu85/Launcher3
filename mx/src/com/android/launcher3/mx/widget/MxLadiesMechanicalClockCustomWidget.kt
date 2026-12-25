package com.android.launcher3.mx.widget

import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import com.android.launcher3.R
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.custom.CustomWidget
import javax.inject.Inject

/** Standalone Ladies Haute Horlogerie mechanical clock widget registered into CustomWidgetManager. */
class MxLadiesMechanicalClockCustomWidget @Inject constructor() : CustomWidget {

    override val id: String = ID

    override fun updateWidgetInfo(context: Context, info: LauncherAppWidgetProviderInfo) {
        info.label = context.getString(R.string.mx_ladies_mechanical_clock_widget_label)
        info.icon = R.drawable.ic_schedule
        info.previewImage = 0
        info.previewLayout = 0
        info.resizeMode = AppWidgetProviderInfo.RESIZE_HORIZONTAL or AppWidgetProviderInfo.RESIZE_VERTICAL
        info.spanX = 3
        info.spanY = 3
        info.minSpanX = 2
        info.minSpanY = 2
        info.maxSpanX = 4
        info.maxSpanY = 4
        info.targetCellWidth = info.spanX
        info.targetCellHeight = info.spanY
    }

    override fun createView(
        context: Context,
        info: LauncherAppWidgetProviderInfo,
    ): AppWidgetHostView = MxMechanicalClockWidgetView(context, MxMechanicalClockCategory.LADIES)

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
        val renderer = MxMechanicalDialRenderers.create(
            context,
            MxMechanicalClockPrefs.getTheme(context, MxMechanicalClockCategory.LADIES),
        )
        try {
            val previewState = MechanicalClockState(
                nowMs = 1_766_640_000_000L, // static showcase epoch with balanced waxing moon phase
                hour24 = 10,
                minute = 10,
                second = 32,
                millis = 0,
                dayOfMonth = 24,
                batteryPercent = 82,
                isCharging = false,
                tiltX = -0.18f,
                tiltY = 0.14f,
                pressScale = 1f,
                crownPress = 0f,
            )
            renderer.draw(canvas, w.toFloat(), h.toFloat(), previewState)
        } finally {
            renderer.release()
        }
        return bitmap
    }

    companion object {
        const val ID = "mx-ladies-mechanical-clock-widget"
    }
}
