package com.android.launcher3.mx.effects

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import com.android.launcher3.BaseActivity.EVENT_RESUMED
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.Utilities
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.dragndrop.DraggableView
import com.android.launcher3.views.BaseDragLayer
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

/** A short-lived overlay made from pieces of the removed icon, independent of the item view. */
object MxIconDissolve {
    private const val SAMPLE_SIZE = 64
    private const val TILE_SIZE = 8
    private const val DURATION_MS = 620L
    private const val MAX_RESUME_DELAY_MS = 1500L
    private const val MIN_FRAGMENT_DP = 4.5f
    private const val FADE_START = 0.46f

    fun play(layer: BaseDragLayer<*>, source: View?, dragPreview: DragView?): ValueAnimator? {
        val burst = captureForDrag(layer, dragPreview) ?: captureIcon(layer, source, false)
        return burst?.play(layer)
    }

    @JvmStatic
    fun captureForDrag(layer: BaseDragLayer<*>, dragPreview: DragView?): Burst? {
        if (dragPreview == null) return null
        val inset = dragPreview.blurSizeOutline / 2
        val crop = Rect(inset, inset, dragPreview.width - inset, dragPreview.height - inset)
        return capture(layer, dragPreview, crop, allowHidden = false, dragPreview::draw)
    }

    /** The confirmed model removal can arrive while the uninstall dialog still covers Home. */
    @JvmStatic
    fun onWorkspaceRemoval(launcher: Launcher, view: View?, allowHidden: Boolean): Boolean {
        if (launcher.isForceInvisible) return false
        val layer = launcher.dragLayer
        val burst = captureIcon(layer, view, allowHidden) ?: return false
        if (launcher.hasBeenResumed()) {
            burst.play(layer)
        } else {
            val capturedAt = SystemClock.uptimeMillis()
            launcher.addEventCallback(EVENT_RESUMED) {
                if (!launcher.isForceInvisible &&
                    SystemClock.uptimeMillis() - capturedAt <= MAX_RESUME_DELAY_MS) {
                    burst.play(layer)
                }
            }
        }
        return true
    }

    private fun captureIcon(layer: BaseDragLayer<*>, view: View?, allowHidden: Boolean): Burst? {
        if (view !is DraggableView || view.viewType != DraggableView.DRAGGABLE_ICON) return null
        val crop = Rect().also(view::getWorkspaceVisualDragBounds)
        return capture(layer, view, crop, allowHidden) { canvas ->
            if (view is BubbleTextView) {
                // Read the actual themed icon without drawing the label or notification dot.
                val icon = view.icon ?: return@capture
                val bounds = icon.bounds
                if (bounds.isEmpty) return@capture
                canvas.translate(crop.left.toFloat(), crop.top.toFloat())
                canvas.scale(crop.width().toFloat() / bounds.width(),
                    crop.height().toFloat() / bounds.height())
                canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
                icon.draw(canvas)
            } else {
                view.draw(canvas)
            }
        }
    }

    private fun capture(
        layer: BaseDragLayer<*>, view: View, crop: Rect, allowHidden: Boolean,
        draw: (Canvas) -> Unit,
    ): Burst? {
        if (crop.isEmpty || !ValueAnimator.areAnimatorsEnabled() || !view.isAttachedToWindow ||
            view.windowVisibility != View.VISIBLE || (!allowHidden && !view.isShown)) return null
        var ancestor = view.parent
        while (ancestor is View && ancestor !== layer) ancestor = ancestor.parent
        if (ancestor !== layer) return null

        val area = RectF()
        Utilities.getBoundsForViewInDragLayer(layer, view, crop, false, null, area)
        if (area.isEmpty || !RectF.intersects(area, RectF(0f, 0f,
                layer.width.toFloat(), layer.height.toFloat()))) return null

        val picture = Picture()
        val canvas = picture.beginRecording(SAMPLE_SIZE, SAMPLE_SIZE)
        try {
            canvas.scale(SAMPLE_SIZE.toFloat() / crop.width(), SAMPLE_SIZE.toFloat() / crop.height())
            canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
            draw(canvas)
        } finally {
            picture.endRecording()
        }
        // Picture replay also handles a drag preview backed by a hardware bitmap.
        val bitmap = Bitmap.createBitmap(picture, SAMPLE_SIZE, SAMPLE_SIZE, Bitmap.Config.ARGB_8888)
        val density = layer.resources.displayMetrics.density
        val fragments = fragments(bitmap, area, density)
        return if (fragments.isEmpty()) null else Burst(bitmap, area, fragments, density)
    }

    private fun fragments(bitmap: Bitmap, area: RectF, density: Float): List<Fragment> = buildList {
        val random = Random.Default
        val spread = max(62f * density, max(area.width(), area.height()) * 0.95f)
        for (y in 0 until SAMPLE_SIZE step TILE_SIZE) {
            for (x in 0 until SAMPLE_SIZE step TILE_SIZE) {
                val centerX = (x + TILE_SIZE / 2f) / SAMPLE_SIZE
                val centerY = (y + TILE_SIZE / 2f) / SAMPLE_SIZE
                if (bitmap.getPixel(x + TILE_SIZE / 2, y + TILE_SIZE / 2) ushr 24 < 24) continue
                val dx = centerX - 0.5f
                val dy = centerY - 0.5f
                val length = hypot(dx, dy).coerceAtLeast(0.1f)
                val distance = spread * (0.4f + random.nextFloat() * 0.9f)
                add(Fragment(
                    Rect(x, y, x + TILE_SIZE, y + TILE_SIZE), centerX, centerY,
                    dx / length * distance, dy / length * distance - spread * 0.24f,
                    (random.nextFloat() - 0.5f) * 240f, random.nextFloat() * 0.10f,
                ))
            }
        }
    }

    data class Fragment(
        val source: Rect, val x: Float, val y: Float,
        val travelX: Float, val travelY: Float, val spin: Float, val delay: Float,
    )

    class Burst(
        private val bitmap: Bitmap,
        private val area: RectF,
        private val fragments: List<Fragment>,
        density: Float,
    ) : Drawable() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private val destination = RectF()
        private val gravity = 24f * density
        private val halfWidth = area.width() * TILE_SIZE / SAMPLE_SIZE / 2f
        private val halfHeight = area.height() * TILE_SIZE / SAMPLE_SIZE / 2f
        // The drop animation shrinks the drag preview before handing it to the burst.
        private val expandedScale = max(1f, MIN_FRAGMENT_DP * density / (2 * max(halfWidth, halfHeight)))
        private var progress = 0f

        init {
            val margin = fragments.maxOf { hypot(it.travelX, it.travelY) } + gravity +
                max(halfWidth, halfHeight) * expandedScale * 2f
            RectF(area).apply { inset(-margin, -margin) }.roundOut(bounds)
        }

        fun play(layer: BaseDragLayer<*>): ValueAnimator? {
            if (!layer.isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return null
            val animation = ValueAnimator.ofFloat(0f, 1f)
            val attachment = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) = animation.cancel()
            }
            layer.overlay.add(this)
            layer.addOnAttachStateChangeListener(attachment)
            animation.duration = DURATION_MS
            animation.interpolator = LinearInterpolator()
            animation.addUpdateListener {
                progress = it.animatedFraction
                invalidateSelf()
            }
            animation.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    layer.removeOnAttachStateChangeListener(attachment)
                    layer.overlay.remove(this@Burst)
                }
            })
            animation.start()
            return animation
        }

        override fun draw(canvas: Canvas) {
            for (fragment in fragments) {
                val t = ((progress - fragment.delay) / (1f - fragment.delay)).coerceIn(0f, 1f)
                val remaining = 1f - t
                val distance = 1f - remaining * remaining
                val x = area.left + fragment.x * area.width() + fragment.travelX * distance
                val y = area.top + fragment.y * area.height() + fragment.travelY * distance + gravity * t * t
                val opening = (t / 0.16f).coerceAtMost(1f)
                val fade = ((t - FADE_START) / (1f - FADE_START)).coerceIn(0f, 1f)
                val size = (1f + (expandedScale - 1f) * opening) * (1f - fade * 0.65f)
                paint.alpha = (255f * (1f - fade * fade)).roundToInt()
                destination.set(x - halfWidth * size, y - halfHeight * size,
                    x + halfWidth * size, y + halfHeight * size)
                val checkpoint = canvas.save()
                canvas.rotate(fragment.spin * t, x, y)
                canvas.drawBitmap(bitmap, fragment.source, destination, paint)
                canvas.restoreToCount(checkpoint)
            }
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
