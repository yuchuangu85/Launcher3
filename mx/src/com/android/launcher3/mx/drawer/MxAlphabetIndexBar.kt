package com.android.launcher3.mx.drawer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.core.content.ContextCompat
import com.android.launcher3.R
import com.android.launcher3.mx.feedback.MxHapticFeedback
import kotlin.math.max
import kotlin.math.min

/**
 * Right-edge vertical A–Z index rail shown in alphabetical drawer grouping mode.
 *
 * Supports tap and drag scrubbing with active-section highlight and haptic ticks.
 */
class MxAlphabetIndexBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    interface Listener {
        fun onSectionSelected(entry: MxIndexEntry, index: Int, centerYInBar: Float)
        fun onScrubFinished()
    }

    private val density = resources.displayMetrics.density
    private val maxSlotHeightPx = 20f * density
    private val minTextSizePx = 9f * density
    private val maxTextSizePx = 11.5f * density
    private val maxExclusionHeightPx = (196f * density).toInt()

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val activeCirclePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val activeTextColor = ContextCompat.getColor(context, R.color.materialColorOnPrimary)
    private val activeCircleColor = ContextCompat.getColor(context, R.color.materialColorPrimary)
    private val inactiveTextColor =
        ContextCompat.getColor(context, R.color.materialColorOnSurfaceVariant)

    private val exclusionRect = Rect()
    private val exclusionRects = listOf(exclusionRect)

    private var sections: List<MxIndexEntry> = emptyList()
    private var activeIndex: Int = -1
    private var isScrubbing: Boolean = false
    private var lastScrubbedIndex: Int = -1
    private var stackTop: Float = 0f
    private var slotHeight: Float = 0f
    private var listener: Listener? = null

    fun setListener(listener: Listener?) {
        this.listener = listener
    }

    fun setSections(entries: List<MxIndexEntry>) {
        if (sections == entries) return
        sections = entries
        if (activeIndex >= sections.size) {
            activeIndex = if (sections.isEmpty()) -1 else 0
        }
        computeStackGeometry()
        updateGestureExclusion()
        invalidate()
    }

    fun setActiveIndex(index: Int) {
        val bounded = if (sections.isEmpty()) -1 else index.coerceIn(0, sections.lastIndex)
        if (activeIndex == bounded) return
        activeIndex = bounded
        invalidate()
    }

    fun isScrubbing(): Boolean = isScrubbing

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeStackGeometry()
        updateGestureExclusion()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        computeStackGeometry()
        updateGestureExclusion()
    }

    private fun computeStackGeometry() {
        val count = sections.size
        val availableHeight = (height - paddingTop - paddingBottom).coerceAtLeast(0).toFloat()
        if (count == 0 || availableHeight <= 0f) {
            stackTop = paddingTop.toFloat()
            slotHeight = 0f
            return
        }
        slotHeight = min(maxSlotHeightPx, availableHeight / count)
        val totalHeight = slotHeight * count
        stackTop = paddingTop + (availableHeight - totalHeight) / 2f
    }

    private fun updateGestureExclusion() {
        if (width <= 0 || height <= 0 || sections.isEmpty()) {
            systemGestureExclusionRects = emptyList()
            return
        }
        val stackHeight = (slotHeight * sections.size).toInt().coerceAtMost(maxExclusionHeightPx)
        val centerY = (stackTop + slotHeight * sections.size / 2f).toInt()
        val top = (centerY - stackHeight / 2).coerceAtLeast(0)
        val bottom = (top + stackHeight).coerceAtMost(height)
        exclusionRect.set(0, top, width, bottom)
        systemGestureExclusionRects = exclusionRects
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sections.isEmpty() || slotHeight <= 0f) return

        val centerX = width / 2f
        val textSize = (slotHeight * 0.64f).coerceIn(minTextSizePx, maxTextSizePx)
        textPaint.textSize = textSize
        val fm = textPaint.fontMetrics
        val textBaselineOffset = -(fm.ascent + fm.descent) / 2f
        val badgeRadius = min(slotHeight * 0.46f, 9f * density)

        for (i in sections.indices) {
            val centerY = stackTop + slotHeight * (i + 0.5f)
            val isActive = i == activeIndex
            if (isActive) {
                activeCirclePaint.color = activeCircleColor
                canvas.drawCircle(centerX, centerY, badgeRadius, activeCirclePaint)
                textPaint.color = activeTextColor
            } else {
                textPaint.color = inactiveTextColor
            }
            canvas.drawText(
                sections[i].label,
                centerX,
                centerY + textBaselineOffset,
                textPaint,
            )
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty() || slotHeight <= 0f) return false

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                isScrubbing = true
                lastScrubbedIndex = -1
                parent?.requestDisallowInterceptTouchEvent(true)
                handleScrub(event.y)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (isScrubbing) {
                    handleScrub(event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (isScrubbing) {
                    isScrubbing = false
                    lastScrubbedIndex = -1
                    parent?.requestDisallowInterceptTouchEvent(false)
                    listener?.onScrubFinished()
                    return true
                }
            }
        }
        return super.onTouchEvent(event)
    }

    private fun handleScrub(y: Float) {
        if (sections.isEmpty() || slotHeight <= 0f) return
        val rawIndex = ((y - stackTop) / slotHeight).toInt()
        val index = rawIndex.coerceIn(0, sections.lastIndex)
        val centerY = stackTop + slotHeight * (index + 0.5f)
        if (index != lastScrubbedIndex) {
            lastScrubbedIndex = index
            activeIndex = index
            invalidate()
            if (MxHapticFeedback.isEnabled(context)) {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            }
            listener?.onSectionSelected(sections[index], index, centerY)
        }
    }

    override fun hasOverlappingRendering(): Boolean = false
}
