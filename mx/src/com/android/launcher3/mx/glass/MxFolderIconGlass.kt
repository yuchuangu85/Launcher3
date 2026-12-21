package com.android.launcher3.mx.glass

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.View.LAYER_TYPE_HARDWARE
import android.view.ViewTreeObserver
import android.view.animation.AnimationUtils
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.CellLayout
import com.android.launcher3.R
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.graphics.ShapeDelegate
import java.util.WeakHashMap

/**
 * Glass background for folder icons on the workspace and hotseat.
 *
 * The icon sits over the system wallpaper, which a standalone launcher cannot sample, so the
 * backdrop comes from a cross-window blur region when it can align with the icon. Otherwise the
 * glass body is drawn locally so it can be cached and transformed together with the page.
 */
object MxFolderIconGlass {

    /** One blur region per folder preview; regions follow their RenderNode while it is drawn. */
    private val blurs = WeakHashMap<Any, Backdrop>()
    private var material: MxGlassMaterial? = null

    /** A translating page can keep its blur if only its widgets are cached. */
    @JvmStatic
    fun needsUncachedPage(page: CellLayout): Boolean {
        if (!page.isHardwareAccelerated || MxGlass.style(page.context) == MxGlassStyle.NATIVE ||
            !MxGlass.isWindowBlurAvailable(page.context)) return false
        val content = page.shortcutsAndWidgets
        for (index in 0 until content.childCount) {
            val child = content.getChildAt(index)
            if (child is FolderIcon && child.visibility == View.VISIBLE && child.iconVisible) {
                return true
            }
        }
        return false
    }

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
        if (style == MxGlassStyle.NATIVE) {
            if (canvas.isHardwareAccelerated) {
                blurs.remove(owner)?.drawable?.setVisible(false, false)
                if (host != null) drawnSettled.remove(host)
            }
            return false
        }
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

        if (canvas.isHardwareAccelerated) {
            val wasMoving = host != null && drawnSettled[host] == false
            val settled = if (corner != null && host != null) {
                isSettled(host).also { watchTransforms(host, it) }
            } else false
            val backdrop = if (settled && host != null && corner != null &&
                MxGlass.canBlurBehindWindow(context, canvas)) {
                blurFor(owner, host, m, wasMoving)
            } else null
            if (backdrop != null && corner != null && host != null) {
                val blur = backdrop.drawable
                blur.alpha = backdrop.alphaForFrame(host)
                blur.setVisible(true, false)
                blur.setBounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
                blur.setCornerRadius(corner)
                blur.draw(canvas)
            } else {
                blurs[owner]?.suspend()
            }
        }

        // Keep the tint and edge identical on both sides of the backdrop handoff.
        m.drawIconBody(canvas, style, shape, left, top, radius, bottom - top)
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
            for ((view, wasSettled) in drawnSettled) {
                if (view.isAttachedToWindow && isSettled(view) != wasSettled) view.invalidate()
            }
            true
        }
    }

    /** Window blur cannot be folded into a cached or projected page. */
    private fun isSettled(view: View): Boolean {
        var v: View? = view
        while (v != null) {
            if (v.alpha < 1f || v.scaleX != 1f || v.scaleY != 1f || v.rotation != 0f ||
                v.rotationX != 0f || v.rotationY != 0f) return false
            if (v.layerType == LAYER_TYPE_HARDWARE) return false
            if (v is CellLayout && (v.translationX != 0f || v.translationY != 0f ||
                v.getTag(R.id.mx_page_surface_applied) != null)) return false
            v = v.parent as? View
        }
        return true
    }

    private fun blurFor(
        owner: Any, host: View, m: MxGlassMaterial, wasMoving: Boolean,
    ): Backdrop? {
        blurs[owner]?.let { return it }
        val created = host.viewRootImpl?.createBackgroundBlurDrawable() ?: return null
        created.setBlurRadius(m.blurRadius.toInt())
        return Backdrop(created, wasMoving).also { blurs[owner] = it }
    }

    private class Backdrop(val drawable: BackgroundBlurDrawable, private var suspended: Boolean) {
        private var resumeTime = -1L

        fun suspend() {
            drawable.setVisible(false, false)
            suspended = true
            resumeTime = -1L
        }

        fun alphaForFrame(host: View): Int {
            val now = AnimationUtils.currentAnimationTimeMillis()
            if (suspended) {
                suspended = false
                if (ValueAnimator.areAnimatorsEnabled()) resumeTime = now
            }
            if (resumeTime < 0) return 255
            val elapsed = now - resumeTime
            if (elapsed >= RESTORE_BLUR_MS) {
                resumeTime = -1L
                return 255
            }
            host.postInvalidateOnAnimation()
            return (elapsed * 255 / RESTORE_BLUR_MS).toInt().coerceIn(0, 255)
        }
    }

    private const val RESTORE_BLUR_MS = 150L
}
