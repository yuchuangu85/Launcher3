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

package com.android.quickstep.recents.ui.viewmodel

import androidx.recyclerview.widget.DiffUtil
import com.android.quickstep.util.GroupTask
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.RecentsViewUtils

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Coordinator that drives list diffing and layout updates for [RecentsView]. Ensures that the
 * underlying [GroupTask] data and [RecentsViewRenderable] view models are processed and bound in a
 * single atomic transaction, preventing mismatches.
 */
class RecentsViewRenderableUpdater
@AssistedInject
constructor(
    @Assisted private val recentsView: RecentsView<*, *>,
    @Assisted private val recentsViewUtils: RecentsViewUtils,
) {

    @AssistedFactory
    interface Factory {
        fun create(
            recentsView: RecentsView<*, *>,
            recentsViewUtils: RecentsViewUtils,
        ): RecentsViewRenderableUpdater
    }

    /**
     * Updates the RecentsView to display the given [taskGroups] with split filtering. Calculates
     * the structural differences and applies them via layout adjustments and view recycling.
     */
    fun update(taskGroups: List<GroupTask>, splitSelectedTaskId: Int) {
        val oldList = recentsViewUtils.getCurrentRenderables()
        val newList = recentsViewUtils.processTasksForRendering(taskGroups, splitSelectedTaskId)

        val viewUpdateCallback =
            RecentsViewRenderableUpdaterCallback(recentsView, taskGroups, newList)

        val diffingCallback = RecentsViewRenderableUpdaterDiffer(oldList, newList)

        DiffUtil.calculateDiff(diffingCallback, /* detectMoves= */ true)
            .dispatchUpdatesTo(viewUpdateCallback)

        viewUpdateCallback.recycleRemainingRenderables()
    }
}
