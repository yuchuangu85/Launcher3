package com.android.launcher3.mx.drawer

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.core.content.ContextCompat
import com.android.launcher3.R
import com.android.launcher3.mx.feedback.MxHapticFeedback
import kotlin.math.abs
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
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val maxSlotHeightPx = 20f * density
    private val minTextSizePx = 9f * density
    private val maxTextSizePx = 11.5f * density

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

    private var sections: List<MxIndexEntry> = emptyList()
    private var activeIndex: Int = -1
    private var isScrubbing: Boolean = false
    private var isPendingTap: Boolean = false
    private var gestureRejected: Boolean = false
    private var downX: Float = 0f
    private var downY: Float = 0f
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
        // Keep the right-edge system Back gesture region unobstructed; horizontal inward swipes
        // are also filtered in onTouchEvent before selecting any letter.
        systemGestureExclusionRects = emptyList()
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
                isPendingTap = true
                isScrubbing = false
                gestureRejected = false
                lastScrubbedIndex = -1
                downX = event.x
                downY = event.y
                parent?.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (gestureRejected) {
                    return false
                }
                if (!isScrubbing && isPendingTap) {
                    val dx = abs(event.x - downX)
                    val dy = abs(event.y - downY)
                    // Treat horizontal inward swipes as a system back gesture rather than a letter tap.
                    if (dx > touchSlop && dx > dy) {
                        gestureRejected = true
                        isPendingTap = false
                        parent?.requestDisallowInterceptTouchEvent(false)
                        return false
                    }
                    if (dy > touchSlop) {
                        isPendingTap = false
                        isScrubbing = true
                        handleScrub(event.y)
                    }
                    return true
                }
                if (isScrubbing) {
                    handleScrub(event.y)
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                val wasPendingTap = isPendingTap && !gestureRejected
                val wasScrubbing = isScrubbing
                isPendingTap = false
                isScrubbing = false
                gestureRejected = false
                lastScrubbedIndex = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                if (wasPendingTap) {
                    handleScrub(downY)
                    listener?.onScrubFinished()
                    return true
                }
                if (wasScrubbing) {
                    listener?.onScrubFinished()
                    return true
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                val wasScrubbing = isScrubbing
                isPendingTap = false
                isScrubbing = false
                gestureRejected = false
                lastScrubbedIndex = -1
                parent?.requestDisallowInterceptTouchEvent(false)
                if (wasScrubbing) {
                    listener?.onScrubFinished()
                }
                return true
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
