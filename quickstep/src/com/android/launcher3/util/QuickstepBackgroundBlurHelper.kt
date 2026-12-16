/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.util

import android.graphics.Canvas
import android.graphics.Outline
import android.graphics.Path
import android.graphics.Picture
import android.graphics.Rect
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.view.View
import android.view.View.LAYER_TYPE_HARDWARE
import android.view.View.LAYER_TYPE_NONE
import androidx.annotation.VisibleForTesting
import androidx.core.graphics.toRect
import androidx.core.view.allViews
import com.android.internal.graphics.drawable.BackgroundBlurDrawable
import com.android.launcher3.Flags.enableBlurForComposeMenus
import com.android.launcher3.R
import com.android.launcher3.Utilities.shouldReduceWorkspaceBlurUsage
import com.android.launcher3.dagger.ActivityContextSingleton
import com.android.launcher3.folder.Folder
import com.android.launcher3.graphics.PathWrapper
import com.android.launcher3.popup.PopupContainer
import com.android.launcher3.views.ActivityContext
import javax.inject.Inject
import javax.inject.Named

/**
 * Quickstep implementation of the helper class that creates and updates the blur drawable used for
 * folders and the homescreen popup.
 */
@ActivityContextSingleton
open class QuickstepBackgroundBlurHelper
@Inject
constructor(
    private val activityContext: ActivityContext,
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE) private val blurState: ListenableRef<Boolean>,
) : BlurBackgroundHelper() {

    private val folderBlurRadius =
        activityContext.asContext().resources.getDimension(R.dimen.folder_blur_radius)
    private val folderCornerRadius = Themes.getDialogCornerRadius(activityContext.asContext())
    private val popupBlurRadius =
        activityContext.asContext().resources.getDimension(R.dimen.popup_blur_radius)

    @VisibleForTesting val snapshotRendererForFolder = SnapshotRenderer("folder", activityContext)
    private val folderBlurDrawable: BackgroundBlurDrawable? by lazy {
        if (!isBlurEnabled()) null
        else
            activityContext.dragLayer.getViewRootImpl().createBackgroundBlurDrawable()?.apply {
                setBlurRadius(folderBlurRadius.toInt())
                setVisible(false, false)
            }
    }

    @VisibleForTesting val snapshotRendererForMenu = SnapshotRenderer("menu", activityContext)

    override fun createBlurDrawable(
        view: View,
        blurRadius: Int,
        topCornerRadius: Float,
        bottomCornerRadius: Float,
    ): Drawable? {
        return view.viewRootImpl.createBackgroundBlurDrawable().apply {
            setBlurRadius(blurRadius)
            setCornerRadius(
                topCornerRadius,
                topCornerRadius,
                bottomCornerRadius,
                bottomCornerRadius,
            )
            setVisible(false, false)
        }
    }

    override fun prepareToOpenFolder(folder: Folder) {
        if (!isBlurEnabled()) {
            return
        }
        folderCloseComplete()

        val folderIcon = folder.folderIcon
        val folderNameVisibility: Int = folderIcon.folderName.visibility
        val isIconVisible = folderIcon.iconVisible
        val openedFolder = Folder.getOpen(activityContext)
        val folderVisibility = openedFolder?.visibility ?: View.VISIBLE

        try {
            folderIcon.setTextVisible(false)
            folderIcon.setIconVisible(false)

            openedFolder?.visibility = View.INVISIBLE

            snapshotRendererForFolder.takeSnapshot()
        } finally {
            folderIcon.folderName.visibility = folderNameVisibility
            folderIcon.setIconVisible(isIconVisible)

            openedFolder?.visibility = folderVisibility
        }
    }

    override fun prepareToOpenContextualMenu() {
        if (!isBlurEnabled() || !enableBlurForComposeMenus()) {
            return
        }

        val openedFolder = Folder.getOpen(activityContext)
        val openedMenu = PopupContainer.getOpen(activityContext)
        val folderVisibility = openedFolder?.visibility ?: View.VISIBLE
        val menuVisibility = openedMenu?.visibility ?: View.VISIBLE

        try {
            openedFolder?.visibility = View.INVISIBLE
            openedMenu?.visibility = View.INVISIBLE

            snapshotRendererForMenu.takeSnapshot()
        } finally {
            openedFolder?.visibility = folderVisibility
            openedMenu?.visibility = menuVisibility
        }
    }

    override fun drawFolderBlur(canvas: Canvas, pathWrapper: PathWrapper?, view: View) {
        if (!isBlurEnabled() || snapshotRendererForFolder.isTakingSnapshot) {
            return
        }

        drawCrossWindowBlur(canvas, pathWrapper, view)
        drawWorkspaceBlurForFolder(canvas, pathWrapper?.path, view)
    }

    override fun drawBlurForContextualMenu(
        drawable: Drawable?,
        canvas: Canvas,
        bounds: Rect,
        cornerRadius: Float,
    ) {
        if (
            !isBlurEnabled() ||
                !enableBlurForComposeMenus() ||
                snapshotRendererForMenu.isTakingSnapshot
        ) {
            return
        }

        drawCrossWindowBlur(drawable, bounds.width(), bounds.height(), canvas)
        drawWorkspaceBlurForMenu(canvas, bounds, cornerRadius)
    }

    private fun drawCrossWindowBlur(drawable: Drawable?, width: Int, height: Int, canvas: Canvas) {
        val d = drawable ?: return
        d.let {
            if (it is BackgroundBlurDrawable) {
                it.setVisible(true, false)
                it.setBounds(0, 0, width, height)
                it.draw(canvas)
            }
        }
    }

    private fun drawWorkspaceBlurForFolder(canvas: Canvas, path: Path?, view: View) {
        val renderNode = snapshotRendererForFolder.workspaceBlurRenderNode
        if (!renderNode.hasDisplayList()) {
            return
        }

        renderNode.translationX = -view.left.toFloat()
        // Cannot use Folder#getTranslationY() directly because we reset it to 0 before animating
        // in KeyboardInsetAnimationCallback. Each of the frame of the animation setTranslationY(),
        // but that doesn't trigger a BackgroundBlurDrawable update. The best solution here is to
        // to set the final translationY in onApplyWindowInsets and call it a day.
        renderNode.translationY = -view.top.toFloat() - folderTranslationYFromIme

        if (path != null && !path.isEmpty) {
            snapshotRendererForFolder.outline.setPath(path)
            snapshotRendererForFolder.outline.mPath.offset(view.left.toFloat(), view.top.toFloat())
        } else {
            snapshotRendererForFolder.outline.setRoundRect(
                view.left,
                view.top,
                view.right,
                view.bottom,
                folderCornerRadius,
            )
        }
        snapshotRendererForFolder.outline.offset(0, folderTranslationYFromIme.toInt())
        renderNode.setOutline(snapshotRendererForFolder.outline)
        renderNode.setClipToOutline(true)

        renderNode.setRenderEffect(
            RenderEffect.createBlurEffect(folderBlurRadius, folderBlurRadius, Shader.TileMode.CLAMP)
        )
        canvas.drawRenderNode(renderNode)
    }

    private fun drawWorkspaceBlurForMenu(canvas: Canvas, bounds: Rect, cornerRadius: Float) {
        val renderNode = snapshotRendererForMenu.workspaceBlurRenderNode
        if (!renderNode.hasDisplayList()) {
            return
        }

        renderNode.translationX = -bounds.left.toFloat()
        renderNode.translationY = -bounds.top.toFloat()

        snapshotRendererForMenu.outline.setRoundRect(bounds, cornerRadius)
        renderNode.setOutline(snapshotRendererForMenu.outline)
        renderNode.setClipToOutline(true)

        renderNode.setRenderEffect(
            RenderEffect.createBlurEffect(popupBlurRadius, popupBlurRadius, Shader.TileMode.CLAMP)
        )
        canvas.drawRenderNode(renderNode)
    }

    private fun drawCrossWindowBlur(canvas: Canvas, pathWrapper: PathWrapper?, view: View) {
        val d = folderBlurDrawable ?: return

        d.setVisible(true, false)
        if (pathWrapper != null) {
            d.setBounds(pathWrapper.bounds.toRect())
            d.setCornerRadius(pathWrapper.cornerRadius)
        } else {
            d.setBounds(0, 0, view.width, view.height)
            d.setCornerRadius(folderCornerRadius)
        }
        d.draw(canvas)
    }

    override fun folderCloseComplete() {
        if (snapshotRendererForFolder.workspaceBlurRenderNode.hasDisplayList()) {
            snapshotRendererForFolder.workspaceBlurRenderNode.discardDisplayList()
        }
        folderBlurDrawable?.setVisible(false, false)
    }

    override fun isBlurEnabled(): Boolean {
        return !shouldReduceWorkspaceBlurUsage(activityContext.asContext()) &&
            isHomescreenBlurFlagEnabled() &&
            blurState.value
    }

    class SnapshotRenderer(name: String, private val activityContext: ActivityContext) {

        var isTakingSnapshot = false
        val workspaceBlurRenderNode = RenderNode(name)
        val outline = Outline()
        private val workspaceSnapshot = Picture()

        fun takeSnapshot() {
            var reassignedViews: List<View> = emptyList()
            try {
                val dragLayer = activityContext.dragLayer
                isTakingSnapshot = true
                // Workaround for using the Picture API to draw hardware layer content when
                // drawsWithRenderNode is false
                reassignedViews =
                    activityContext.dragLayer.allViews
                        .filter { it.layerType == LAYER_TYPE_HARDWARE }
                        .onEach { it.setLayerType(LAYER_TYPE_NONE, null) }
                        .toList()
                dragLayer.draw(
                    workspaceSnapshot.beginRecording(dragLayer.getWidth(), dragLayer.getHeight())
                )
                workspaceSnapshot.endRecording()
            } finally {
                reassignedViews.forEach { v -> v.setLayerType(LAYER_TYPE_HARDWARE, null) }
                isTakingSnapshot = false
            }

            workspaceSnapshot.draw(workspaceBlurRenderNode.beginRecording())
            workspaceBlurRenderNode.setPosition(
                0,
                0,
                workspaceSnapshot.width,
                workspaceSnapshot.height,
            )
            workspaceBlurRenderNode.endRecording()
        }
    }
}
