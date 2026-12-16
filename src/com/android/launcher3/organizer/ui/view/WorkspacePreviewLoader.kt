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

package com.android.launcher3.organizer.ui.view

import android.graphics.RenderNode
import com.android.launcher3.CellLayout
import com.android.launcher3.Launcher
import com.android.launcher3.concurrent.annotations.UiContext
import com.android.launcher3.organizer.OrganizerScope
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.withContext

/** Loads preview graphics for a given workspace page. */
@OrganizerScope
class WorkspacePreviewLoader
@Inject
constructor(@UiContext private val uiContext: CoroutineContext) {

    suspend fun loadPagePreview(pageId: Int): RenderNode? {
        val page = getCellLayout(pageId) ?: return null
        return withContext(uiContext) { recordRenderNode(page, pageId) }
    }

    private fun getCellLayout(pageId: Int): CellLayout? {
        val launcher = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>() ?: return null
        val workspace = launcher.workspace ?: return null
        val page = workspace.getScreenWithId(pageId) ?: return null
        if (page.width <= 0 || page.height <= 0) return null
        return page
    }

    private fun recordRenderNode(page: CellLayout, pageId: Int): RenderNode {
        val renderNode =
            RenderNode("WorkspacePagePreview-$pageId").apply {
                setPosition(0, 0, page.width, page.height)
            }
        val canvas = renderNode.beginRecording()
        try {
            page.draw(canvas)
        } finally {
            renderNode.endRecording()
        }
        return renderNode
    }
}
