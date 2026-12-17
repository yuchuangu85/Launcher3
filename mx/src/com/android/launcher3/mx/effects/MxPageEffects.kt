package com.android.launcher3.mx.effects

import android.content.Context
import android.view.View
import com.android.launcher3.CellLayout
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.MultipageCellLayout
import com.android.launcher3.R
import com.android.launcher3.Reorderable
import com.android.launcher3.util.MultiTranslateDelegate.INDEX_MOVE_FROM_CENTER_ANIM

/**
 * Applies the selected [MxPageEffect] and the optional edge bounce to workspace pages.
 *
 * Transforms go on the [CellLayout] itself: its hardware layer is composited with the transform,
 * so pages do not redraw while scrolling. Wave moves icons through their translate delegate slot
 * for the move-from-center animation, which only runs while returning home, never mid-scroll.
 */
object MxPageEffects {

    @JvmField val PAGE_EFFECT = LauncherPrefs.backedUpItem("mx_page_effect", MxPageEffect.CLASSIC.key)
    @JvmField val EDGE_BOUNCE = LauncherPrefs.backedUpItem("mx_page_edge_bounce", false)

    private const val CAMERA_DISTANCE = 8000f

    @Volatile private var effect = MxPageEffect.CLASSIC
    @Volatile private var edgeBounce = false
    @Volatile private var initialized = false

    private val prefListener = LauncherPrefChangeListener { key ->
        if (key == PAGE_EFFECT.sharedPrefKey || key == EDGE_BOUNCE.sharedPrefKey) reload()
    }
    private var prefs: LauncherPrefs? = null

    private fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = LauncherPrefs.get(context)
            prefs = p
            reload()
            p.addListener(prefListener, PAGE_EFFECT, EDGE_BOUNCE)
            initialized = true
        }
    }

    private fun reload() {
        val p = prefs ?: return
        effect = MxPageEffect.fromKey(p.get(PAGE_EFFECT))
        edgeBounce = p.get(EDGE_BOUNCE)
    }

    /**
     * Updates one page for the current scroll. With [enabled] false (drag, state change, modal
     * workspace) any transform left by an earlier frame is cleared.
     */
    @JvmStatic
    fun applyToPage(page: CellLayout, progress: Float, stride: Float, enabled: Boolean) {
        ensureInitialized(page.context)
        val active = enabled && page !is MultipageCellLayout
        val current = if (active) effect else MxPageEffect.CLASSIC

        val t = MxPageTransforms.compute(
            current, progress, page.width.toFloat(), page.height.toFloat(), stride,
        )
        if (t.isIdentity) {
            resetPage(page)
        } else {
            page.cameraDistance = CAMERA_DISTANCE * page.resources.displayMetrics.density
            page.pivotX = t.pivotX
            page.pivotY = t.pivotY
            page.translationX = t.translationX
            page.rotationY = t.rotationY
            page.rotation = t.rotation
            page.scaleX = t.scale
            page.scaleY = t.scale
            page.alpha = t.alpha
            page.setTag(R.id.mx_page_effect_applied, true)
        }

        applyWave(page, if (current == MxPageEffect.WAVE) progress else 0f, stride)
    }

    /**
     * Shifts the first or last page while it is pulled past the edge. `leftPull` and `rightPull`
     * are the edge effects' pull distances (0..1); the edge effect animates them back to 0.
     */
    @JvmStatic
    fun applyEdgeBounce(first: CellLayout?, last: CellLayout?, leftPull: Float, rightPull: Float) {
        val context = first?.context ?: last?.context ?: return
        ensureInitialized(context)
        val on = edgeBounce
        first?.let { setBounce(it, if (on) MxPageTransforms.bounceOffset(leftPull, it.width.toFloat()) else 0f) }
        if (last !== first) {
            last?.let {
                setBounce(it, if (on) -MxPageTransforms.bounceOffset(rightPull, it.width.toFloat()) else 0f)
            }
        }
    }

    private fun setBounce(page: CellLayout, offset: Float) {
        val bounced = page.getTag(R.id.mx_page_bounce_applied) == true
        if (offset == 0f && !bounced) return
        // Bounce only happens at rest at the edge, where page effects are at identity.
        page.translationX = offset
        page.setTag(R.id.mx_page_bounce_applied, offset != 0f)
    }

    private fun resetPage(page: View) {
        if (page.getTag(R.id.mx_page_effect_applied) != true) return
        page.translationX = 0f
        page.rotationY = 0f
        page.rotation = 0f
        page.scaleX = 1f
        page.scaleY = 1f
        page.alpha = 1f
        page.setTag(R.id.mx_page_effect_applied, false)
    }

    private fun applyWave(page: CellLayout, progress: Float, stride: Float) {
        val container = page.shortcutsAndWidgets
        val waving = progress != 0f
        if (!waving && container.getTag(R.id.mx_page_effect_applied) != true) return
        val height = container.height.coerceAtLeast(1).toFloat()
        for (i in 0 until container.childCount) {
            val child = container.getChildAt(i)
            if (child !is Reorderable) continue
            val rowFraction = (child.top + child.height / 2f) / height
            val offset = if (waving) MxPageTransforms.waveOffset(progress, stride, rowFraction) else 0f
            child.translateDelegate.getTranslationX(INDEX_MOVE_FROM_CENTER_ANIM).setValue(offset)
        }
        container.setTag(R.id.mx_page_effect_applied, waving)
    }
}
