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

import com.android.launcher3.Launcher
import com.android.launcher3.organizer.OrganizerScope
import com.android.launcher3.organizer.ui.viewmodel.WorkspacePage
import javax.inject.Inject

/** Synchronizes Launcher's underlying workspace current page with Home Organizer's selection. */
@OrganizerScope
class WorkspacePageSynchronizer @Inject constructor() {

    /** Synchronizes the workspace to the page matching [selectedPageId]. */
    fun syncCurrentPage(
        selectedPageId: Int,
        pages: List<WorkspacePage>,
        launcher: Launcher? = Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>(),
    ) {
        if (selectedPageId == -1) return
        val targetScreenId = pages.firstOrNull { it.pageId == selectedPageId }?.screenId ?: return

        launcher?.workspace?.apply {
            getPageIndexForScreenId(targetScreenId)
                .takeUnless { it == -1 || it == currentPage }
                ?.let { currentPage = it }
        }
    }
}
