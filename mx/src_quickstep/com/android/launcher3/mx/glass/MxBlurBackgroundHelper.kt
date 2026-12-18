package com.android.launcher3.mx.glass

import android.graphics.Canvas
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.view.View
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.dagger.ActivityContextSingleton
import com.android.launcher3.folder.Folder
import com.android.launcher3.graphics.PathWrapper
import com.android.launcher3.mx.glass.MxGlassShaders.setGlassRect
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.QuickstepBackgroundBlurHelper
import com.android.launcher3.util.Themes
import com.android.launcher3.util.WindowBlurStateConstants
import com.android.launcher3.views.ActivityContext
import javax.inject.Inject
import javax.inject.Named

/**
 * Folder blur for MX glass styles. With [MxGlassStyle.NATIVE] every call goes to the upstream
 * [QuickstepBackgroundBlurHelper] unchanged; otherwise the open folder panel is drawn as glass:
 * - the wallpaper behind the launcher window through a cross-window blur region,
 * - the workspace behind the folder from the upstream snapshot, blurred and, for LIQUID,
 *   refracted near the edge,
 * - a translucent body ([Folder]'s own background, recolored here) and an edge highlight.
 *
 * Popups keep the upstream path: [isBlurEnabled] is not overridden.
 */
@ActivityContextSingleton
class MxBlurBackgroundHelper
@Inject
constructor(
    private val activityContext: ActivityContext,
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE) private val blurState: ListenableRef<Boolean>,
) : QuickstepBackgroundBlurHelper(activityContext, blurState), MxFolderGlassHost {

    private val context = activityContext.asContext()
    private val material by lazy { MxGlassMaterial(context, MxGlassMaterial.Surface.PANEL) }
    private val folderCornerRadius = Themes.getDialogCornerRadius(context)

    /** Style captured when the folder opened; drawing never switches style mid-animation. */
    private var activeStyle = MxGlassStyle.NATIVE

    private var crossWindowBlur: BackgroundBlurDrawable? = null
    private var refraction: RuntimeShader? = null

    override fun overridesFolderBackground(): Boolean =
        MxGlass.style(context) != MxGlassStyle.NATIVE

    override fun folderBackgroundColor(): Int = material.tint(MxGlass.style(context))

    override fun prepareToOpenFolder(folder: Folder) {
        val style = MxGlass.style(context)
        activeStyle = style
        // Folder only sets its color at inflation; reapply so switching styles takes effect.
        // Folder#getBackgroundColor asks this helper, so it returns the glass tint when active.
        (folder.background as? GradientDrawable)?.setColor(folder.backgroundColor)
        if (style == MxGlassStyle.NATIVE) {
            super.prepareToOpenFolder(folder)
            return
        }
        super.folderCloseComplete()
        takeFolderSnapshot(folder)
    }

    override fun drawFolderBlur(canvas: Canvas, pathWrapper: PathWrapper?, view: View) {
        val style = activeStyle
        if (style == MxGlassStyle.NATIVE) {
            super.drawFolderBlur(canvas, pathWrapper, view)
            return
        }
        if (snapshotRendererForFolder.isTakingSnapshot) return
        // Both backdrop layers are RenderNode based; software canvases (drag previews) skip them.
        if (!canvas.isHardwareAccelerated) return

        // Glass bounds in folder coordinates; the clip reveal animation morphs them.
        val left = pathWrapper?.bounds?.left ?: 0f
        val top = pathWrapper?.bounds?.top ?: 0f
        val right = pathWrapper?.bounds?.right ?: view.width.toFloat()
        val bottom = pathWrapper?.bounds?.bottom ?: view.height.toFloat()
        val radius = pathWrapper?.cornerRadius ?: folderCornerRadius

        drawWallpaperBlur(canvas, view, left, top, right, bottom, radius)
        drawWorkspaceBackdrop(canvas, view, style, left, top, right, bottom, radius)
        material.drawEdge(canvas, style, left, top, right, bottom, radius)
        MxGlass.trackDrawn(view)
    }

    override fun folderCloseComplete() {
        super.folderCloseComplete()
        crossWindowBlur?.setVisible(false, false)
        activeStyle = MxGlassStyle.NATIVE
    }

    /** Same snapshot as upstream: the folder and its icon are hidden while recording. */
    private fun takeFolderSnapshot(folder: Folder) {
        val folderIcon = folder.folderIcon
        val nameVisibility = folderIcon.folderName.visibility
        val iconVisible = folderIcon.iconVisible
        val openFolder = Folder.getOpen(activityContext)
        val openVisibility = openFolder?.visibility ?: View.VISIBLE
        try {
            folderIcon.setTextVisible(false)
            folderIcon.setIconVisible(false)
            openFolder?.visibility = View.INVISIBLE
            snapshotRendererForFolder.takeSnapshot()
        } finally {
            folderIcon.folderName.visibility = nameVisibility
            folderIcon.setIconVisible(iconVisible)
            openFolder?.visibility = openVisibility
        }
    }

    private fun drawWallpaperBlur(
        canvas: Canvas, view: View,
        left: Float, top: Float, right: Float, bottom: Float, radius: Float,
    ) {
        if (!MxGlass.canBlurBehindWindow(context, canvas)) return
        val blur = crossWindowBlur
            ?: view.viewRootImpl?.createBackgroundBlurDrawable()?.also {
                it.setBlurRadius(material.blurRadius.toInt())
                crossWindowBlur = it
            }
            ?: return
        blur.setVisible(true, false)
        blur.setBounds(left.toInt(), top.toInt(), right.toInt(), bottom.toInt())
        blur.setCornerRadius(radius)
        blur.draw(canvas)
    }

    private fun drawWorkspaceBackdrop(
        canvas: Canvas, view: View, style: MxGlassStyle,
        left: Float, top: Float, right: Float, bottom: Float, radius: Float,
    ) {
        val renderer = snapshotRendererForFolder
        val node = renderer.workspaceBlurRenderNode
        if (!node.hasDisplayList()) return

        // The snapshot covers the drag layer; shift it so the folder's area lines up.
        node.translationX = -view.left.toFloat()
        node.translationY = -view.top.toFloat()
        renderer.outline.setRoundRect(
            (view.left + left).toInt(), (view.top + top).toInt(),
            (view.left + right).toInt(), (view.top + bottom).toInt(), radius,
        )
        node.setOutline(renderer.outline)
        node.clipToOutline = true

        val blurPx = material.blurRadius
        val blur = RenderEffect.createBlurEffect(blurPx, blurPx, Shader.TileMode.CLAMP)
        node.setRenderEffect(
            if (style == MxGlassStyle.LIQUID && Build.VERSION.SDK_INT >= 33) {
                // The effect runs in snapshot (drag layer) coordinates.
                val shader = refraction ?: MxGlassShaders.refraction().also { refraction = it }
                shader.setGlassRect(
                    view.left + left, view.top + top, view.left + right, view.top + bottom, radius,
                )
                shader.setFloatUniform("bezel", material.dp(22f))
                shader.setFloatUniform("strength", material.dp(10f))
                shader.setFloatUniform("dispersion", material.dp(1.5f))
                MxGlassShaders.refractedBlur(blur, shader)
            } else {
                blur
            }
        )
        canvas.drawRenderNode(node)
    }
}
