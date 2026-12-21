package com.android.launcher3.folder

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.core.view.OneShotPreDrawListener
import androidx.graphics.shapes.toPath
import com.android.app.animation.Interpolators.FAST_OUT_SLOW_IN
import com.android.launcher3.graphics.ShapeDelegate
import com.android.launcher3.graphics.ShapeDelegate.GenericPathShape
import com.android.launcher3.graphics.ShapeDelegate.RoundedRectangle
import com.android.launcher3.graphics.ShapeDelegate.RoundedSquare
import com.android.launcher3.model.data.ItemInfo
import java.util.IdentityHashMap
import kotlin.math.roundToInt

/** Morphs the preview of a workspace folder after its grid footprint has changed. */
class FolderResizeAnimation private constructor(
    private val icon: FolderIcon,
    private val start: Frame,
) {
    private val label = icon.folderName
    private val labelTranslationX = label.translationX
    private val labelTranslationY = label.translationY
    private val dot = Rect()
    private var preDraw: OneShotPreDrawListener? = null
    private var animator: ValueAnimator? = null
    private var end: Frame? = null
    private var progress = 0f
    private var items = emptyList<ItemMotion>()
    private lateinit var panelShape: PanelShape

    fun startAfterLayout() {
        preDraw = OneShotPreDrawListener.add(icon) {
            preDraw = null
            val target = captureFrame(icon)
            if (target == null) {
                finish()
                return@add
            }
            end = target
            items = matchPreviewItems(start, target)
            panelShape = PanelShape(start, target)
            applyProgress(0f, target)
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = DURATION_MS
                interpolator = FAST_OUT_SLOW_IN
                addUpdateListener { applyProgress(it.animatedFraction, target) }
                addListener(object : AnimatorListenerAdapter() {
                    override fun onAnimationEnd(animation: Animator) {
                        animator = null
                        finish()
                    }
                })
                start()
            }
        }
    }

    fun finish() {
        preDraw?.removeListener()
        preDraw = null
        animator?.apply {
            removeAllListeners()
            cancel()
        }
        animator = null
        if (end != null) {
            label.translationX = labelTranslationX
            label.translationY = labelTranslationY
        }
        icon.clearResizeAnimation(this)
    }

    private fun applyProgress(fraction: Float, target: Frame) {
        progress = fraction
        label.translationX = labelTranslationX + (start.labelX - target.labelX) * (1f - fraction)
        label.translationY = labelTranslationY + (start.labelY - target.labelY) * (1f - fraction)
        icon.invalidate()
    }

    fun draw(canvas: Canvas): Boolean {
        val target = end ?: return false
        val t = progress
        // Snapshots are in parent coordinates: a resize can move the folder up or left.
        val dx = icon.left
        val dy = icon.top
        val left = lerp(start.panelX, target.panelX, t) - dx
        val top = lerp(start.panelY, target.panelY, t) - dy
        val radius = lerp(start.radius, target.radius, t)
        val panelHeight = lerp(start.panelHeight, target.panelHeight, t)
        icon.folderBackground.drawPanel(canvas, panelShape.at(t, radius, panelHeight), left, top, radius)
        for (i in items.indices.reversed()) {
            items[i].draw(canvas, t, dx, dy)
        }
        dot.set(
            lerp(start.dot.left.toFloat(), target.dot.left.toFloat(), t).roundToInt() - dx,
            lerp(start.dot.top.toFloat(), target.dot.top.toFloat(), t).roundToInt() - dy,
            lerp(start.dot.right.toFloat(), target.dot.right.toFloat(), t).roundToInt() - dx,
            lerp(start.dot.bottom.toFloat(), target.dot.bottom.toFloat(), t).roundToInt() - dy,
        )
        icon.drawDotAt(canvas, dot)
        return true
    }

    data class PreviewItem(
        val item: ItemInfo,
        val drawable: Drawable,
        val left: Float,
        val top: Float,
        val size: Float,
    )

    private data class Frame(
        val panelX: Float,
        val panelY: Float,
        val radius: Float,
        val panelHeight: Float,
        val shape: ShapeDelegate,
        val labelX: Float,
        val labelY: Float,
        val dot: Rect,
        val items: List<PreviewItem>,
    )

    private class PanelShape(private val from: Frame, private val to: Frame) {
        private val fromRound = from.shape as? RoundedSquare
        private val toRound = to.shape as? RoundedSquare
        private val fromRectangle = from.shape as? RoundedRectangle
        private val toRectangle = to.shape as? RoundedRectangle
        private val round = fromRound ?: toRound
        private val generic = (from.shape as? GenericPathShape) ?: (to.shape as? GenericPathShape)
        private val morph = if (round != null) generic?.morphToRoundedSquare(round.radiusRatio) else null
        private val path = Path()
        private val morphShape = object : ShapeDelegate by from.shape {
            override fun drawShape(
                canvas: Canvas, offsetX: Float, offsetY: Float, radius: Float, paint: Paint,
            ) {
                val save = canvas.save()
                canvas.translate(offsetX, offsetY)
                canvas.scale(radius / 50f, radius / 50f)
                canvas.drawPath(path, paint)
                canvas.restoreToCount(save)
            }
        }

        fun at(t: Float, radius: Float, panelHeight: Float): ShapeDelegate {
            if (t <= 0f) return from.shape
            if (t >= 1f) return to.shape
            if (fromRectangle != null || toRectangle != null) {
                val fromRatio = fromRectangle?.heightRatio ?: 1f
                val toRatio = toRectangle?.heightRatio ?: 1f
                val fromCorner = from.radius * (fromRectangle?.radiusRatio ?: fromRound?.radiusRatio ?: 0.25f)
                val toCorner = to.radius * (toRectangle?.radiusRatio ?: toRound?.radiusRatio ?: 0.25f)
                return RoundedRectangle(
                    heightRatio = panelHeight / (radius * 2f),
                    radiusRatio = lerp(fromCorner, toCorner, t) / radius,
                )
            }
            if (fromRound != null && toRound != null) {
                val corner = lerp(from.radius * fromRound.radiusRatio, to.radius * toRound.radiusRatio, t)
                return RoundedSquare(corner / radius)
            }
            if (morph != null) {
                morph.toPath(if (fromRound == null) t else 1f - t, path)
                return morphShape
            }
            return to.shape
        }
    }

    private data class Placement(val x: Float, val y: Float, val size: Float)

    private class ItemMotion(
        private val drawable: Drawable,
        private val from: Placement,
        private val to: Placement,
        private val fromAlpha: Int,
        private val toAlpha: Int,
    ) {
        fun draw(canvas: Canvas, t: Float, dx: Int, dy: Int) {
            val alpha = lerp(fromAlpha.toFloat(), toAlpha.toFloat(), t).roundToInt()
            val bounds = drawable.bounds
            if (alpha == 0 || bounds.isEmpty) return
            val size = lerp(from.size, to.size, t)
            val left = lerp(from.x, to.x, t) - size / 2 - dx
            val top = lerp(from.y, to.y, t) - size / 2 - dy
            val save = if (alpha == 255) canvas.save()
                else canvas.saveLayerAlpha(left, top, left + size, top + size, alpha)
            canvas.translate(left, top)
            canvas.scale(size / bounds.width(), size / bounds.height())
            canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
            drawable.draw(canvas)
            canvas.restoreToCount(save)
        }
    }

    companion object {
        private const val DURATION_MS = 300L
        private const val HIDDEN_ITEM_SCALE = 0.45f

        @JvmStatic
        fun capture(icon: FolderIcon): FolderResizeAnimation? {
            if (!ValueAnimator.areAnimatorsEnabled() || !icon.isAttachedToWindow ||
                !icon.isLaidOut || !icon.iconVisible || icon.folderBackground.drawingDelegated()) {
                return null
            }
            return captureFrame(icon)?.let { FolderResizeAnimation(icon, it) }
        }

        private fun captureFrame(icon: FolderIcon): Frame? {
            val manager = icon.previewItemManager
            manager.recomputePreviewDrawingParams()
            val bg = icon.folderBackground
            val radius = bg.scaledRadius.toFloat()
            if (radius <= 0f) return null
            val label = icon.folderName
            val x = icon.left
            val y = icon.top
            return Frame(
                panelX = (x + bg.offsetX).toFloat(),
                panelY = (y + bg.offsetY).toFloat(),
                radius = radius,
                panelHeight = bg.scaledHeight.toFloat(),
                shape = bg.shape,
                labelX = x + label.x + label.width / 2f,
                labelY = y + label.y,
                dot = Rect().also { icon.getDotBounds(it); it.offset(x, y) },
                items = manager.captureResizeItems().map { it.copy(left = it.left + x, top = it.top + y) },
            )
        }

        private fun matchPreviewItems(from: Frame, to: Frame): List<ItemMotion> {
            val pending = from.items.associateByTo(IdentityHashMap()) { it.item }
            return buildList {
                for (item in to.items) {
                    val old = pending.remove(item.item)
                    val target = item.placement()
                    val source = old?.placement() ?: project(target, to, from)
                    add(ItemMotion(old?.drawable ?: item.drawable, source, target, if (old == null) 0 else 255, 255))
                }
                for (item in from.items) {
                    if (!pending.containsKey(item.item)) continue
                    val source = item.placement()
                    add(ItemMotion(item.drawable, source, project(source, from, to), 255, 0))
                }
            }
        }

        private fun PreviewItem.placement() = Placement(left + size / 2, top + size / 2, size)

        private fun project(item: Placement, from: Frame, to: Frame): Placement {
            val scaleX = to.radius / from.radius
            val scaleY = to.panelHeight / from.panelHeight
            return Placement(
                to.panelX + (item.x - from.panelX) * scaleX,
                to.panelY + (item.y - from.panelY) * scaleY,
                item.size * minOf(scaleX, scaleY) * HIDDEN_ITEM_SCALE,
            )
        }

        private fun lerp(from: Float, to: Float, t: Float) = from + (to - from) * t
    }
}
