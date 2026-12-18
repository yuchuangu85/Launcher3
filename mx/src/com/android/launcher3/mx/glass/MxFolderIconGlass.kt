package com.android.launcher3.mx.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.graphics.ShapeDelegate
import java.util.WeakHashMap

/**
 * Glass background for folder icons on the workspace and hotseat.
 *
 * The icon sits over the system wallpaper, which a standalone launcher cannot sample, so the
 * backdrop comes from a cross-window blur region and no refraction is possible. Blur regions are
 * rounded rects; for other icon shapes only the translucent body is drawn so no blurred square
 * shows past the shape.
 */
object MxFolderIconGlass {

    /** One blur region per folder preview; regions follow their RenderNode while it is drawn. */
    private val blurs = WeakHashMap<Any, BackgroundBlurDrawable>()
    private var material: MxGlassMaterial? = null
    private val body = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * Draws the glass folder icon background. Returns false with [MxGlassStyle.NATIVE] so the
     * caller draws the upstream fill.
     *
     * @param owner identifies the preview (one blur region each)
     * @param host the view whose canvas is being drawn, used to create the blur region
     */
    @JvmStatic
    fun drawBackground(
        context: Context, owner: Any, host: View?, canvas: Canvas, shape: ShapeDelegate,
        offsetX: Float, offsetY: Float, radius: Float,
    ): Boolean {
        val style = MxGlass.style(context)
        if (style == MxGlassStyle.NATIVE) return false
        val m = material(context)

        val left = offsetX
        val top = offsetY
        val right = offsetX + radius * 2
        val bottom = offsetY + radius * 2
        val corner = (shape as? ShapeDelegate.RoundedSquare)?.let { radius * it.radiusRatio }

        if (corner != null && host != null && MxGlass.canBlurBehindWindow(context, canvas)) {
            blurFor(owner, host, m)?.let { blur ->
                blur.setVisible(true, false)
                blur.setBounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
                blur.setCornerRadius(corner)
                blur.draw(canvas)
            }
        }

        body.color = m.tint(style)
        shape.drawShape(canvas, offsetX, offsetY, radius, body)
        if (corner != null) {
            m.drawEdge(canvas, style, left, top, right, bottom, corner)
        }
        host?.let(MxGlass::trackDrawn)
        return true
    }

    /**
     * Body color of the folder icon. The folder open/close animation morphs the panel color from
     * and to this value, so with a glass style it must be the glass tint, not the opaque default.
     */
    @JvmStatic
    fun previewColor(context: Context, nativeColor: Int): Int {
        val style = MxGlass.style(context)
        return if (style == MxGlassStyle.NATIVE) nativeColor else material(context).tint(style)
    }

    private fun material(context: Context): MxGlassMaterial = material
        ?: MxGlassMaterial(context.applicationContext, MxGlassMaterial.Surface.ICON)
            .also { material = it }

    private fun blurFor(owner: Any, host: View, m: MxGlassMaterial): BackgroundBlurDrawable? {
        blurs[owner]?.let { return it }
        val created = host.viewRootImpl?.createBackgroundBlurDrawable() ?: return null
        created.setBlurRadius(m.blurRadius.toInt())
        blurs[owner] = created
        return created
    }
}
