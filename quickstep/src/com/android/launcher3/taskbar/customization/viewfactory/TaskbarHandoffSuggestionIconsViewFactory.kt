/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.taskbar.customization.viewfactory

import android.view.View
import android.view.ViewGroup
import androidx.core.view.get
import com.android.launcher3.R
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.handoff.HandoffSuggestion
import com.android.launcher3.views.PredictedAppIcon
import com.android.launcher3.util.ViewCache

/** View factory for each taskbar icon in handoff container. */
class TaskbarHandoffSuggestionIconsViewFactory(
    private val activityContext: TaskbarActivityContext,
    private val parentView: ViewGroup,
) : TaskbarIconsViewFactory<HandoffSuggestion> {

    private val viewCache = ViewCache()

    override fun getView(item: HandoffSuggestion, index: Int): View {
        val expectedLayoutResId = getExpectedLayoutResId(item)
        var itemView = findViewToRecycle(item, expectedLayoutResId, index)
        if (itemView != null) return itemView

        itemView = viewCache.getView(expectedLayoutResId, activityContext, parentView)
        (itemView as PredictedAppIcon).setContainerTextVisibility(false)
        return itemView
    }

    override fun getExpectedLayoutResId(item: HandoffSuggestion): Int {
        return R.layout.taskbar_predicted_app_icon
    }

    override fun findViewToRecycle(
        item: HandoffSuggestion,
        expectedLayoutResId: Int,
        currentIndex: Int,
    ): View? {
        while (currentIndex < parentView.childCount) {
            val itemView = parentView[currentIndex]
            if (itemView.sourceLayoutResId != expectedLayoutResId || itemView.tag !== item) {
                removeAndRecycle(itemView)
            } else {
                // View found
                return itemView
            }
        }
        return null
    }

    override fun removeAndRecycle(view: View) {
        parentView.removeView(view)
        view.setOnClickListener(null)
        view.onLongClickListener = null
        view.tag = null
    }
}
