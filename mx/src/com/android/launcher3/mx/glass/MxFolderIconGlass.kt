package com.android.launcher3.mx.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewTreeObserver
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.CellLayout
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
        // Track native draws too, so switching glass on repaints icons that are already shown.
        host?.let(MxGlass::trackDrawn)
        if (style == MxGlassStyle.NATIVE) return false
        val m = material(context)

        val left = offsetX
        val top = offsetY
        val right = offsetX + radius * 2
        val rectangle = shape as? ShapeDelegate.RoundedRectangle
        val bottom = offsetY + radius * 2 * (rectangle?.heightRatio ?: 1f)
        val corner = when (shape) {
            is ShapeDelegate.RoundedSquare -> radius * shape.radiusRatio
            is ShapeDelegate.RoundedRectangle -> radius * shape.radiusRatio
            else -> null
        }

        if (corner != null && host != null && MxGlass.canBlurBehindWindow(context, canvas)) {
            // Blur regions are composited at the view's untransformed position, so they would
            // stay behind while a page effect bends, rotates or fades the page.
            val settled = isSettled(host)
            watchTransforms(host, settled)
            if (settled) blurFor(owner, host, m)?.let { blur ->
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

    /** Settled state each host was last drawn with. */
    private val drawnSettled = WeakHashMap<View, Boolean>()
    private val watchedObservers = WeakHashMap<ViewTreeObserver, Boolean>()

    /**
     * Redraws a host when its settled state changes. Pre-draw only runs while something on
     * screen is drawing, so an idle home screen costs nothing.
     */
    private fun watchTransforms(host: View, settled: Boolean) {
        drawnSettled[host] = settled
        val observer = host.viewTreeObserver
        if (!observer.isAlive || watchedObservers.containsKey(observer)) return
        watchedObservers[observer] = true
        observer.addOnPreDrawListener {
            for ((view, wasSettled) in drawnSettled.entries.toList()) {
                if (view.isAttachedToWindow && isSettled(view) != wasSettled) view.invalidate()
            }
            true
        }
    }

    /** True when no ancestor rotates, scales, fades or slides its page. */
    private fun isSettled(view: View): Boolean {
        var v: View? = view
        while (v != null) {
            if (v.alpha < 1f || v.scaleX != 1f || v.scaleY != 1f || v.rotation != 0f ||
                v.rotationX != 0f || v.rotationY != 0f) return false
            // Page effects move the page itself while they resample it with a shader.
            if (v is CellLayout && (v.translationX != 0f || v.translationY != 0f)) return false
            v = v.parent as? View
        }
        return true
    }

    private fun blurFor(owner: Any, host: View, m: MxGlassMaterial): BackgroundBlurDrawable? {
        blurs[owner]?.let { return it }
        val created = host.viewRootImpl?.createBackgroundBlurDrawable() ?: return null
        created.setBlurRadius(m.blurRadius.toInt())
        blurs[owner] = created
        return created
    }
}
