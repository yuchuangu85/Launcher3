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

package com.android.launcher3.taskbar.customization.viewfactory

import android.view.View
import android.view.ViewGroup
import androidx.core.view.get
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags.enableTaskbarTransitionManager
import com.android.launcher3.R
import com.android.launcher3.apppairs.AppPairIcon
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.customization.containers.TaskbarRecentsAppsIconContainer
import com.android.launcher3.util.ViewCache
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask

/** View factory for each taskbar icon in recents container. */
class TaskbarRecentsAppsIconsViewFactory(
    private val activityContext: TaskbarActivityContext,
    private val parentView: ViewGroup,
) : TaskbarIconsViewFactory<GroupTask> {
    private val viewCache = ViewCache()
    private val viewsPendingRecycle = mutableListOf<View>()

    override fun getView(item: GroupTask, index: Int): View {
        val expectedLayoutResId = getExpectedLayoutResId(item)
        var itemView = findViewToRecycle(item, expectedLayoutResId, index)
        if (itemView != null) return itemView

        return when (item) {
            is SingleTask,
            is DesktopTask -> {
                itemView = viewCache.getView(expectedLayoutResId, activityContext, parentView)
                (itemView as? BubbleTextView)?.setContainerTextVisibility(false)
                itemView
            }

            is SplitTask -> {
                itemView =
                    AppPairIcon.inflateIcon(
                        expectedLayoutResId,
                        activityContext,
                        parentView,
                        item.toAppPairInfo(),
                        BubbleTextView.DISPLAY_TASKBAR,
                    )
                itemView.titleTextView.setContainerTextVisibility(false)
                itemView.tag = item
                itemView
            }

            else -> {
                throw IllegalStateException("Unexpected item type: " + item.taskViewType)
            }
        }
    }

    override fun getExpectedLayoutResId(item: GroupTask): Int {
        return when (item) {
            is SingleTask,
            is DesktopTask -> R.layout.taskbar_app_icon
            is SplitTask -> R.layout.app_pair_icon
            else -> -1
        }
    }

    /**
     * Finds a view to recycle for the given [item].
     *
     * Because [TaskbarOverflowView] is at index 0 (START) in Recents, it shifts all app icon views
     * by +1. We offset the search index (`currentIndex + 1`) to avoid inspecting (and accidentally
     * recycling) views that were already processed and kept in previous steps. This offset also
     * ensures we never inspect index 0, so we don't need to check for [TaskbarOverflowView] inside
     * the loop.
     */
    override fun findViewToRecycle(
        item: GroupTask,
        expectedLayoutResId: Int,
        currentIndex: Int,
    ): View? {
        val container = parentView as TaskbarRecentsAppsIconContainer
        while (currentIndex < parentView.childCount) {
            val itemView = parentView[currentIndex]
            if (
                itemView.sourceLayoutResId == expectedLayoutResId &&
                    itemView.tag == item &&
                    (enableTaskbarTransitionManager() || itemView !is AppPairIcon)
            ) {
                return itemView
            } else if (container.itemsBySection.nonOverflownItems.contains(itemView.tag)) {
                return null
            } else {
                removeAndRecycle(itemView)
            }
        }
        return null
    }

    override fun removeAndRecycle(view: View) {
        parentView.removeView(view)
        view.setOnClickListener(null)
        view.onLongClickListener = null
        if (enableTaskbarTransitionManager()) {
            viewsPendingRecycle.add(view)
        } else {
            viewCache.recycleView(view.sourceLayoutResId, view)
        }
        view.tag = null
    }

    /**
     * Caches all pending icons that were removed, to be called **after** updating the container.
     *
     * Adding icons that were recycled in the same layout pass confuses `TransitionManager` into
     * thinking an icon was moved instead of removed. For instance, consider fullscreen recents
     * where there are up to 2 icons. If the first icon is tapped, the following usually happens:
     * 1. First icon is removed now that it is the current app.
     * 2. Second icon moves to the first position.
     * 3. A new icon appears in the second position for what is now the previous task.
     *
     * If we cache the first icon immediately, it becomes the same icon in step 3, so
     * `TransitionManager` thinks it needs to slide the icon from the first to second position. But
     * if we cache after the layout pass, the manager will correctly consider it a new icon.
     */
    fun commitRecycledViews() {
        if (!enableTaskbarTransitionManager()) return
        for (view in viewsPendingRecycle) viewCache.recycleView(view.sourceLayoutResId, view)
        viewsPendingRecycle.clear()
    }
}
