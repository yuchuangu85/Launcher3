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

/**
 * A [DiffUtil.Callback] implementation for diffing [RecentsViewRenderable] lists. Separated from
 * the view layout system for easy testing.
 */
class RecentsViewRenderableUpdaterDiffer(
    private val oldList: List<RecentsViewRenderable>,
    private val newList: List<RecentsViewRenderable>,
) : DiffUtil.Callback() {

    override fun getOldListSize() = oldList.size

    override fun getNewListSize() = newList.size

    override fun areItemsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean {
        val oldItem = oldList[oldItemPosition]
        val newItem = newList[newItemPosition]
        return when {
            oldItem is RecentsViewRenderable.Single && newItem is RecentsViewRenderable.Single ->
                oldItem.taskId == newItem.taskId
            oldItem is RecentsViewRenderable.Split && newItem is RecentsViewRenderable.Split ->
                oldItem.leftTopTask == newItem.leftTopTask &&
                    oldItem.bottomRightTask == newItem.bottomRightTask
            oldItem is RecentsViewRenderable.Desktop && newItem is RecentsViewRenderable.Desktop ->
                oldItem.deskId == newItem.deskId
            oldItem::class == newItem::class -> true
            else -> false
        }
    }

    override fun areContentsTheSame(oldItemPosition: Int, newItemPosition: Int): Boolean =
        oldList[oldItemPosition] == newList[newItemPosition]
}
