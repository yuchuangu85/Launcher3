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
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER
import com.android.launcher3.R
import com.android.launcher3.apppairs.AppPairIcon
import com.android.launcher3.folder.FolderIcon
import com.android.launcher3.model.data.AppPairInfo
import com.android.launcher3.model.data.CollectionInfo
import com.android.launcher3.model.data.FolderInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.taskbar.TaskbarActivityContext
import com.android.launcher3.taskbar.TaskbarOverflowView
import com.android.launcher3.util.ViewCache

/** View factory for each taskbar icon in pinned container. */
class TaskbarPinnedAppsIconsViewFactory(
    private val activityContext: TaskbarActivityContext,
    private val parentView: ViewGroup,
) : TaskbarIconsViewFactory<ItemInfo> {

    private val viewCache = ViewCache()

    override fun getView(item: ItemInfo, index: Int): View {
        val expectedLayoutResId = getExpectedLayoutResId(item)
        var itemView = findViewToRecycle(item, expectedLayoutResId, index)
        if (itemView != null) return itemView

        if (item !is CollectionInfo) {
            itemView = viewCache.getView(expectedLayoutResId, activityContext, parentView)
            (itemView as BubbleTextView).setContainerTextVisibility(false)
            return itemView
        }

        return when (item.itemType) {
            ITEM_TYPE_APP_GROUP -> {
                itemView =
                    AppPairIcon.inflateIcon(
                        expectedLayoutResId,
                        activityContext,
                        parentView,
                        item as AppPairInfo,
                        BubbleTextView.DISPLAY_TASKBAR,
                    )
                itemView.titleTextView.setContainerTextVisibility(false)
                itemView
            }

            ITEM_TYPE_FOLDER -> {
                itemView =
                    FolderIcon.inflateFolderAndIcon(
                        expectedLayoutResId,
                        activityContext,
                        parentView,
                        item as FolderInfo,
                    )
                itemView.folderName.setContainerTextVisibility(false)
                itemView
            }

            else -> {
                throw IllegalStateException("Unexpected item type: " + item.itemType)
            }
        }
    }

    override fun getExpectedLayoutResId(item: ItemInfo): Int {
        return if (item.isPredictedItem) {
            R.layout.taskbar_predicted_app_icon
        } else if (item is CollectionInfo) {
            if (item.itemType == ITEM_TYPE_APP_GROUP) {
                R.layout.app_pair_icon
            } else {
                R.layout.folder_icon
            }
        } else {
            R.layout.taskbar_app_icon
        }
    }

    /**
     * Finds a view to recycle for the given [item].
     *
     * Because [TaskbarOverflowView] is at the END in Pinned, it does not shift the physical indices
     * of preceding app icons. We can start searching directly from [currentIndex]. However, if
     * preceding views are mismatched and recycled, the overflow view will shift left and we might
     * encounter it, so we must explicitly skip it to prevent it from being recycled.
     */
    override fun findViewToRecycle(
        item: ItemInfo,
        expectedLayoutResId: Int,
        currentIndex: Int,
    ): View? {
        var candidateIndex = currentIndex
        while (candidateIndex < parentView.childCount) {
            val itemView = parentView[candidateIndex]
            if (itemView is TaskbarOverflowView) {
                candidateIndex++
                continue
            }
            if (
                itemView.sourceLayoutResId == expectedLayoutResId &&
                    (item !is CollectionInfo || itemView.tag === item)
            ) {
                // View found
                return itemView
            }
            // If it doesn't match, we recycle it.
            // Because removeAndRecycle removes the view from parentView, the "next" view shifts
            // into the current candidateIndex.
            // We do NOT increment candidateIndex here.
            removeAndRecycle(itemView)
        }
        return null
    }

    override fun removeAndRecycle(view: View) {
        parentView.removeView(view)
        view.setOnClickListener(null)
        view.onLongClickListener = null
        if (view.tag !is CollectionInfo) {
            viewCache.recycleView(view.sourceLayoutResId, view)
        }
        view.tag = null
    }
}
