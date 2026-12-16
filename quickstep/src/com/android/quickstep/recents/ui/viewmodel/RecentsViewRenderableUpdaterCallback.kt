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

import androidx.recyclerview.widget.ListUpdateCallback
import com.android.app.tracing.traceSection
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask
import com.android.quickstep.util.SingleTask
import com.android.quickstep.util.SplitTask
import com.android.quickstep.views.DesktopTaskView
import com.android.quickstep.views.GroupedTaskView
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.TaskView
import com.android.quickstep.views.TaskViewType

/**
 * A [ListUpdateCallback] that translates list diffs into structural updates on [RecentsView].
 * Manages view recycling, binding, and a local scrap heap for performance.
 */
class RecentsViewRenderableUpdaterCallback(
    private val recentsView: RecentsView<*, *>,
    taskGroups: List<GroupTask>,
    private val newList: List<RecentsViewRenderable>,
) : ListUpdateCallback {

    // These maps make the findGroupTask lookup faster
    private val singleTaskMap =
        taskGroups.filterIsInstance<SingleTask>().associateBy { it.task.key.id }
    private val splitTaskMap =
        taskGroups.filterIsInstance<SplitTask>().associateBy {
            SplitTaskKey(it.topLeftTask.key.id, it.bottomRightTask.key.id)
        }
    private val desktopTaskMap =
        taskGroups.filterIsInstance<DesktopTask>().associateBy { it.deskId }

    // These scraps allow removes then adds to be treated as a rebind (remove then add) without
    // fully recycling which is more expensive
    private val scrapSingles = mutableListOf<TaskView>()
    private val scrapSplits = mutableListOf<GroupedTaskView>()
    private val scrapDesktops = mutableListOf<DesktopTaskView>()

    override fun onInserted(position: Int, count: Int) =
        traceSection("onInserted pos=$position count=$count") {
            (position until position + count).forEach { pos ->
                val view =
                    when (val renderable = newList[pos]) {
                        is RecentsViewRenderable.AddDesktopButton -> recentsView.addDeskButton
                        is RecentsViewRenderable.ClearAllButton -> recentsView.clearAllButton
                        is RecentsViewRenderable.Single -> {
                            val taskView =
                                scrapSingles.removeFirstOrNull()
                                    ?: recentsView.getTaskViewFromPool(TaskViewType.SINGLE)
                            bindView(taskView, renderable)
                            taskView
                        }
                        is RecentsViewRenderable.Split -> {
                            val groupedView =
                                scrapSplits.removeFirstOrNull()
                                    ?: recentsView.getTaskViewFromPool(TaskViewType.GROUPED)
                                        as GroupedTaskView
                            bindView(groupedView, renderable)
                            groupedView
                        }
                        is RecentsViewRenderable.Desktop -> {
                            val desktopView =
                                scrapDesktops.removeFirstOrNull()
                                    ?: recentsView.getTaskViewFromPool(TaskViewType.DESKTOP)
                                        as DesktopTaskView
                            bindView(desktopView, renderable)
                            desktopView
                        }
                    }
                if (view != null) {
                    recentsView.addView(view, pos)
                }
            }
        }

    override fun onRemoved(position: Int, count: Int) =
        traceSection("onRemoved pos=$position count=$count") {
            repeat(count) {
                val view = recentsView.getChildAt(position)
                recentsView.removeViewAt(position)
                if (view is TaskView) {
                    when (view) {
                        is DesktopTaskView -> scrapDesktops.add(view)
                        is GroupedTaskView -> scrapSplits.add(view)
                        else -> scrapSingles.add(view)
                    }
                }
            }
        }

    override fun onMoved(fromPosition: Int, toPosition: Int) =
        traceSection("onMoved from=$fromPosition to=$toPosition") {
            val view = recentsView.getChildAt(fromPosition)
            recentsView.removeView(view)
            recentsView.addView(view, toPosition)
        }

    override fun onChanged(position: Int, count: Int, payload: Any?) =
        traceSection("onChanged pos=$position count=$count") {
            (position until position + count).forEach { pos ->
                val view = recentsView.getChildAt(pos)
                if (view is TaskView) {
                    val renderable = newList[pos]
                    bindView(view, renderable)
                }
            }
        }

    private fun bindView(view: TaskView, renderable: RecentsViewRenderable) {
        val groupTask = findGroupTask(renderable) ?: return
        val orientedState = recentsView.pagedViewOrientedState
        val taskOverlayFactory = recentsView.taskOverlayFactory
        when (renderable) {
            is RecentsViewRenderable.Single -> {
                if (groupTask is SingleTask) {
                    view.bind(groupTask, orientedState, taskOverlayFactory)
                }
            }
            is RecentsViewRenderable.Split -> {
                if (view is GroupedTaskView && groupTask is SplitTask) {
                    view.bind(groupTask, orientedState, taskOverlayFactory)
                }
            }
            is RecentsViewRenderable.Desktop -> {
                if (view is DesktopTaskView && groupTask is DesktopTask) {
                    view.bind(groupTask, orientedState, taskOverlayFactory)
                }
            }
            else -> {}
        }
    }

    private fun findGroupTask(renderable: RecentsViewRenderable): GroupTask? {
        return when (renderable) {
            is RecentsViewRenderable.Single -> singleTaskMap[renderable.taskId]
            is RecentsViewRenderable.Split ->
                splitTaskMap[SplitTaskKey(renderable.leftTopTask, renderable.bottomRightTask)]
            is RecentsViewRenderable.Desktop -> desktopTaskMap[renderable.deskId]
            else -> null
        }
    }

    fun recycleRemainingRenderables() {
        scrapSingles.forEach { recentsView.clearAndRecycleTaskView(it) }
        scrapSingles.clear()
        scrapSplits.forEach { recentsView.clearAndRecycleTaskView(it) }
        scrapSplits.clear()
        scrapDesktops.forEach { recentsView.clearAndRecycleTaskView(it) }
        scrapDesktops.clear()
    }

    private data class SplitTaskKey(val task1Id: Int, val task2Id: Int)
}
