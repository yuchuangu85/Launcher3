package com.android.launcher3.mx.effects

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Picture
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.SystemClock
import android.os.UserHandle
import android.view.View
import android.view.animation.LinearInterpolator
import com.android.launcher3.BaseActivity.EVENT_RESUMED
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherState
import com.android.launcher3.Utilities
import com.android.launcher3.dragndrop.DragView
import com.android.launcher3.dragndrop.DraggableView
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.mx.feedback.MxHapticFeedback
import com.android.launcher3.util.ApplicationInfoWrapper
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.BaseDragLayer
import com.android.launcher3.widget.LauncherAppWidgetHostView

/**
 * Plays configurable particle effects (dissolve, fireworks, vortex, shatter, stardust) as
 * short-lived DragLayer overlays independent of the removed item view.
 */
object MxIconDissolve {
    private const val MAX_RESUME_DELAY_MS = 2500L
    private const val DEDUP_WINDOW_MS = 2500L

    internal data class PackageKey(val packageName: String, val user: UserHandle)

    private val recentItemAnimations = HashMap<Int, Long>()
    private val recentUninstallPackages = HashMap<PackageKey, Long>()

    @JvmOverloads
    @JvmStatic
    fun play(
        layer: BaseDragLayer<*>,
        source: View?,
        dragPreview: DragView?,
        item: ItemInfo? = null,
    ): ValueAnimator? {
        val effect = MxRemovalEffectPrefs.read(layer.context, MxRemovalAction.DELETE)
        if (effect == MxRemovalEffect.NONE) return null

        val burst = if (effect == MxRemovalEffect.FIREWORK) {
            // Firework always prefers launching from the icon's original home position.
            captureIcon(layer, source, allowHidden = true, effect = effect)
                ?: captureDragAtAnchor(layer, dragPreview, resolveFolderAnchor(layer, item), effect)
                ?: captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
        } else {
            captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
                ?: captureIcon(layer, source, allowHidden = false, effect = effect)
        }
        return burst?.play(layer)
    }

    /** Plays the delete particle effect and returns the [Burst] so Undo can replay it in reverse. */
    @JvmOverloads
    @JvmStatic
    fun playForDelete(
        layer: BaseDragLayer<*>,
        source: View?,
        dragPreview: DragView?,
        item: ItemInfo? = null,
    ): Burst? {
        val effect = MxRemovalEffectPrefs.read(layer.context, MxRemovalAction.DELETE)
        if (effect == MxRemovalEffect.NONE) return null

        val burst = if (effect == MxRemovalEffect.FIREWORK) {
            captureIcon(layer, source, allowHidden = true, effect = effect)
                ?: captureDragAtAnchor(layer, dragPreview, resolveFolderAnchor(layer, item), effect)
                ?: captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
        } else {
            captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
                ?: captureIcon(layer, source, allowHidden = false, effect = effect)
        }
        return burst?.also { it.play(layer) }
    }

    /** Captures a fallback uninstall burst when dragging an icon onto [SecondaryDropTarget]. */
    @JvmOverloads
    @JvmStatic
    fun captureForUninstallDrag(
        launcher: Launcher,
        dragPreview: DragView?,
        originalInfo: ItemInfo? = null,
        target: ComponentName? = null,
    ): Burst? {
        val effect = MxRemovalEffectPrefs.read(launcher, MxRemovalAction.UNINSTALL)
        if (effect == MxRemovalEffect.NONE) return null
        val layer = launcher.dragLayer
        val packageName = target?.packageName
            ?: originalInfo?.targetComponent?.packageName
            ?: originalInfo?.targetPackage
        val user = originalInfo?.user
        val pkgKey = if (packageName != null && user != null) PackageKey(packageName, user) else null

        val folderAnchor = if (effect == MxRemovalEffect.FIREWORK && originalInfo != null &&
            originalInfo.container >= 0) {
            launcher.workspace?.getViewByItemId(originalInfo.container)
        } else null

        val burst = captureDragAtAnchor(layer, dragPreview, folderAnchor, effect)
            ?: captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
            ?: return null
        return burst.withPackageKey(pkgKey)
    }

    @JvmStatic
    fun captureForDrag(layer: BaseDragLayer<*>, dragPreview: DragView?): Burst? {
        val effect = MxRemovalEffectPrefs.read(layer.context, MxRemovalAction.UNINSTALL)
        return captureForDrag(layer, dragPreview, effect, fromTopDropTarget = true)
    }

    /** The confirmed model removal can arrive while the uninstall dialog still covers Home. */
    @JvmOverloads
    @JvmStatic
    fun onWorkspaceRemoval(
        launcher: Launcher,
        view: View?,
        allowHidden: Boolean,
        item: ItemInfo? = view?.tag as? ItemInfo,
    ): Boolean {
        if (launcher.isForceInvisible) return false
        val effect = MxRemovalEffectPrefs.read(launcher, MxRemovalAction.UNINSTALL)
        if (effect == MxRemovalEffect.NONE) return false

        val now = SystemClock.uptimeMillis()
        pruneDedupMaps(now)
        val itemId = item?.id ?: ItemInfo.NO_ID
        if (itemId != ItemInfo.NO_ID) {
            val prev = recentItemAnimations[itemId]
            if (prev != null && now - prev <= DEDUP_WINDOW_MS) return true
        }

        val layer = launcher.dragLayer
        val burst = captureIcon(layer, view, allowHidden, effect) ?: return false

        if (itemId != ItemInfo.NO_ID) {
            recentItemAnimations[itemId] = now
        }
        packageKeyFor(item)?.let { recentUninstallPackages[it] = now }

        if (launcher.hasBeenResumed()) {
            burst.play(layer)
        } else {
            val capturedAt = now
            launcher.addEventCallback(EVENT_RESUMED) {
                if (!launcher.isForceInvisible &&
                    SystemClock.uptimeMillis() - capturedAt <= MAX_RESUME_DELAY_MS) {
                    burst.play(layer)
                }
            }
        }
        return true
    }

    /**
     * Captures the uninstall effect for popup-menu uninstall actions (such as from AllApps or a
     * closed large folder) where [Workspace.removeItemsByMatcher] does not animate the view.
     */
    @JvmStatic
    fun onPopupUninstall(
        activityContext: ActivityContext?,
        item: ItemInfo?,
        originalView: View?,
        target: ComponentName?,
    ) {
        val launcher = activityContext as? Launcher ?: return
        val cn = target ?: return
        val user = item?.user ?: return
        val effect = MxRemovalEffectPrefs.read(launcher, MxRemovalAction.UNINSTALL)
        if (effect == MxRemovalEffect.NONE) return

        // Top-level workspace icons while Home is visible are animated directly on model removal.
        val isVisibleWorkspaceItem = launcher.isInState(LauncherState.NORMAL) &&
            item.container in setOf(CONTAINER_DESKTOP, CONTAINER_HOTSEAT)
        if (isVisibleWorkspaceItem) return

        val layer = launcher.dragLayer
        val burst = captureIcon(layer, originalView, allowHidden = false, effect = effect) ?: return
        val pkgKey = PackageKey(cn.packageName, user)
        launcher.addEventCallback(EVENT_RESUMED) {
            if (launcher.isForceInvisible) return@addEventCallback
            if (ApplicationInfoWrapper(launcher, cn.packageName, user).getInfo() != null) {
                return@addEventCallback
            }
            val now = SystemClock.uptimeMillis()
            pruneDedupMaps(now)
            val prev = recentUninstallPackages[pkgKey]
            if (prev != null && now - prev <= DEDUP_WINDOW_MS) return@addEventCallback
            recentUninstallPackages[pkgKey] = now
            burst.play(layer)
        }
    }

    private fun resolveFolderAnchor(layer: BaseDragLayer<*>, item: ItemInfo?): View? {
        if (item == null || item.container < 0) return null
        return findLauncher(layer.context)?.workspace?.getViewByItemId(item.container)
    }

    private fun findLauncher(context: Context): Launcher? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Launcher) return current
            current = current.baseContext
        }
        return current as? Launcher
    }

    private fun captureDragAtAnchor(
        layer: BaseDragLayer<*>,
        dragPreview: DragView?,
        anchorView: View?,
        effect: MxRemovalEffect,
    ): Burst? {
        if (dragPreview == null || anchorView == null) return null
        val anchorArea = boundsInLayer(layer, anchorView, allowHidden = true) ?: return null
        val bitmap = recordDragBitmap(dragPreview) ?: return null
        return buildBurst(layer, bitmap, anchorArea, effect, fromTopDropTarget = false)
    }

    private fun captureForDrag(
        layer: BaseDragLayer<*>,
        dragPreview: DragView?,
        effect: MxRemovalEffect,
        fromTopDropTarget: Boolean,
    ): Burst? {
        if (dragPreview == null || effect == MxRemovalEffect.NONE) return null
        val inset = dragPreview.blurSizeOutline / 2
        val crop = Rect(inset, inset, dragPreview.width - inset, dragPreview.height - inset)
        return capture(
            layer, dragPreview, crop, allowHidden = false,
            effect = effect, fromTopDropTarget = fromTopDropTarget,
            draw = dragPreview::draw,
        )
    }

    private fun captureIcon(
        layer: BaseDragLayer<*>,
        view: View?,
        allowHidden: Boolean,
        effect: MxRemovalEffect,
    ): Burst? {
        if (effect == MxRemovalEffect.NONE || view == null) return null
        val isIcon = view is DraggableView && view.viewType == DraggableView.DRAGGABLE_ICON
        val isWidget = view is LauncherAppWidgetHostView ||
            (view is DraggableView && view.viewType == DraggableView.DRAGGABLE_WIDGET)
        if (!isIcon && !isWidget) return null
        val crop = if (isIcon) {
            Rect().also((view as DraggableView)::getWorkspaceVisualDragBounds)
        } else {
            Rect(0, 0, view.width, view.height)
        }
        return capture(
            layer, view, crop, allowHidden,
            effect = effect, fromTopDropTarget = false,
        ) { canvas ->
            if (view is BubbleTextView) {
                // Read the actual themed icon without drawing the label or notification dot.
                val icon = view.icon ?: return@capture
                val bounds = icon.bounds
                if (bounds.isEmpty) return@capture
                canvas.translate(crop.left.toFloat(), crop.top.toFloat())
                canvas.scale(
                    crop.width().toFloat() / bounds.width(),
                    crop.height().toFloat() / bounds.height(),
                )
                canvas.translate(-bounds.left.toFloat(), -bounds.top.toFloat())
                icon.draw(canvas)
            } else {
                // Guard against third-party widget views that cannot replay into a Picture canvas.
                runCatching { view.draw(canvas) }
            }
        }
    }

    private fun capture(
        layer: BaseDragLayer<*>,
        view: View,
        crop: Rect,
        allowHidden: Boolean,
        effect: MxRemovalEffect,
        fromTopDropTarget: Boolean,
        draw: (Canvas) -> Unit,
    ): Burst? {
        if (crop.isEmpty || !ValueAnimator.areAnimatorsEnabled() || !view.isAttachedToWindow ||
            view.windowVisibility != View.VISIBLE || (!allowHidden && !view.isShown)) return null
        if (!isDescendantOf(view, layer)) return null

        val area = RectF()
        Utilities.getBoundsForViewInDragLayer(layer, view, crop, false, null, area)
        if (area.isEmpty || !RectF.intersects(
                area,
                RectF(0f, 0f, layer.width.toFloat(), layer.height.toFloat()),
            )) return null

        val bitmap = recordBitmap(crop, draw)
        return buildBurst(layer, bitmap, area, effect, fromTopDropTarget)
    }

    private fun boundsInLayer(layer: BaseDragLayer<*>, view: View, allowHidden: Boolean): RectF? {
        if (!view.isAttachedToWindow || view.windowVisibility != View.VISIBLE ||
            (!allowHidden && !view.isShown) || !isDescendantOf(view, layer)) return null
        val crop = if (view is DraggableView) {
            Rect().also(view::getWorkspaceVisualDragBounds)
        } else {
            Rect(0, 0, view.width, view.height)
        }
        if (crop.isEmpty) return null
        val area = RectF()
        Utilities.getBoundsForViewInDragLayer(layer, view, crop, false, null, area)
        if (area.isEmpty || !RectF.intersects(
                area,
                RectF(0f, 0f, layer.width.toFloat(), layer.height.toFloat()),
            )) return null
        return area
    }

    private fun isDescendantOf(view: View, layer: BaseDragLayer<*>): Boolean {
        var ancestor = view.parent
        while (ancestor is View && ancestor !== layer) ancestor = ancestor.parent
        return ancestor === layer
    }

    private fun recordDragBitmap(dragPreview: DragView): Bitmap? {
        val inset = dragPreview.blurSizeOutline / 2
        val crop = Rect(inset, inset, dragPreview.width - inset, dragPreview.height - inset)
        if (crop.isEmpty) return null
        return recordBitmap(crop, dragPreview::draw)
    }

    private fun recordBitmap(crop: Rect, draw: (Canvas) -> Unit): Bitmap {
        val sample = MxRemovalRenderers.SAMPLE_SIZE
        val picture = Picture()
        val canvas = picture.beginRecording(sample, sample)
        try {
            canvas.scale(sample.toFloat() / crop.width(), sample.toFloat() / crop.height())
            canvas.translate(-crop.left.toFloat(), -crop.top.toFloat())
            draw(canvas)
        } finally {
            picture.endRecording()
        }
        // Picture replay also handles a drag preview backed by a hardware bitmap.
        return Bitmap.createBitmap(picture, sample, sample, Bitmap.Config.ARGB_8888)
    }

    private fun buildBurst(
        layer: BaseDragLayer<*>,
        bitmap: Bitmap,
        area: RectF,
        effect: MxRemovalEffect,
        fromTopDropTarget: Boolean,
    ): Burst? {
        val density = layer.resources.displayMetrics.density
        val animation = MxRemovalRenderers.create(
            effect = effect,
            bitmap = bitmap,
            area = area,
            viewportWidth = layer.width.toFloat(),
            viewportHeight = layer.height.toFloat(),
            density = density,
            fromTopDropTarget = fromTopDropTarget,
        ) ?: return null
        return Burst(effect, animation)
    }

    private fun packageKeyFor(item: ItemInfo?): PackageKey? {
        if (item == null) return null
        val pkg = item.targetComponent?.packageName ?: item.targetPackage ?: return null
        return PackageKey(pkg, item.user)
    }

    private fun pruneDedupMaps(now: Long) {
        recentItemAnimations.entries.removeIf { now - it.value > DEDUP_WINDOW_MS }
        recentUninstallPackages.entries.removeIf { now - it.value > DEDUP_WINDOW_MS }
    }

    class Burst internal constructor(
        private val effect: MxRemovalEffect,
        private val animation: MxRemovalAnimation,
        private val packageKey: PackageKey? = null,
    ) : Drawable() {
        private var progress = 0f
        private var activeAnimator: ValueAnimator? = null
        private var activeAttachment: View.OnAttachStateChangeListener? = null
        private var attachedLayer: BaseDragLayer<*>? = null

        init {
            val out = Rect()
            animation.computeBounds(out)
            bounds = out
        }

        internal fun withPackageKey(key: PackageKey?): Burst = Burst(effect, animation, key)

        /**
         * Plays this fallback burst only if no workspace icon for the same package already played
         * an uninstall animation in this resume cycle.
         */
        fun playIfNotAnimated(layer: BaseDragLayer<*>): ValueAnimator? {
            val key = packageKey
            if (key != null) {
                val now = SystemClock.uptimeMillis()
                pruneDedupMaps(now)
                val prev = recentUninstallPackages[key]
                if (prev != null && now - prev <= DEDUP_WINDOW_MS) return null
                recentUninstallPackages[key] = now
            }
            return play(layer)
        }

        fun play(layer: BaseDragLayer<*>): ValueAnimator? {
            if (!layer.isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) return null
            cancelActive()

            val animator = ValueAnimator.ofFloat(0f, 1f)
            val attachment = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) = animator.cancel()
            }
            val burstAt = animation.burstTriggerFraction
            var burstHapticFired = false

            progress = 0f
            activeAnimator = animator
            activeAttachment = attachment
            attachedLayer = layer
            layer.overlay.add(this)
            layer.addOnAttachStateChangeListener(attachment)
            if (effect == MxRemovalEffect.FIREWORK) {
                MxHapticFeedback.fireworkLaunch(layer.context)
            }
            animator.duration = animation.durationMs
            animator.interpolator = LinearInterpolator()
            animator.addUpdateListener {
                progress = it.animatedValue as Float
                if (burstAt != null && !burstHapticFired && progress >= burstAt) {
                    burstHapticFired = true
                    MxHapticFeedback.fireworkBurst(layer.context)
                }
                invalidateSelf()
            }
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activeAnimator === animation) {
                        detach(layer, attachment)
                    }
                }
            })
            animator.start()
            return animator
        }

        /**
         * Replays the particle effect in reverse from the current progress (or `1f` if the forward
         * animation has already finished) back to `0f` to visually reassemble the icon on Undo.
         */
        @JvmOverloads
        fun playReverse(layer: BaseDragLayer<*>, onComplete: Runnable? = null): ValueAnimator? {
            if (!layer.isAttachedToWindow || !ValueAnimator.areAnimatorsEnabled()) {
                cancelActive()
                onComplete?.run()
                return null
            }
            val startProgress = if (activeAnimator != null) progress.coerceIn(0f, 1f) else 1f
            cancelActive()
            if (startProgress <= 0.01f) {
                onComplete?.run()
                return null
            }

            val animator = ValueAnimator.ofFloat(startProgress, 0f)
            val attachment = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) = Unit
                override fun onViewDetachedFromWindow(v: View) = animator.cancel()
            }
            var finished = false

            progress = startProgress
            activeAnimator = animator
            activeAttachment = attachment
            attachedLayer = layer
            layer.overlay.add(this)
            layer.addOnAttachStateChangeListener(attachment)
            animator.duration = (animation.durationMs * 0.85f * startProgress).toLong().coerceAtLeast(180L)
            animator.interpolator = LinearInterpolator()
            animator.addUpdateListener {
                progress = it.animatedValue as Float
                invalidateSelf()
            }
            animator.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (activeAnimator === animation) {
                        detach(layer, attachment)
                    }
                    if (!finished) {
                        finished = true
                        onComplete?.run()
                    }
                }
            })
            animator.start()
            return animator
        }

        fun cancel() = cancelActive()

        private fun cancelActive() {
            val prevAnimator = activeAnimator
            val prevLayer = attachedLayer
            val prevAttachment = activeAttachment
            activeAnimator = null
            activeAttachment = null
            attachedLayer = null
            prevAnimator?.cancel()
            if (prevLayer != null) {
                if (prevAttachment != null) {
                    prevLayer.removeOnAttachStateChangeListener(prevAttachment)
                }
                prevLayer.overlay.remove(this)
            }
        }

        private fun detach(layer: BaseDragLayer<*>, attachment: View.OnAttachStateChangeListener) {
            layer.removeOnAttachStateChangeListener(attachment)
            layer.overlay.remove(this)
            activeAnimator = null
            activeAttachment = null
            attachedLayer = null
        }

        override fun draw(canvas: Canvas) {
            animation.draw(canvas, progress)
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("Deprecated in Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
