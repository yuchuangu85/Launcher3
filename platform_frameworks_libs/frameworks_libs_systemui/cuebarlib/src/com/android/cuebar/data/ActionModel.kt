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

package com.android.cuebar.data

import android.app.ActivityTaskManager.INVALID_TASK_ID
import android.graphics.drawable.Drawable
import com.android.systemui.plugins.annotations.ProvidesInterface

@ProvidesInterface(version = ActionModel.VERSION)
data class ActionModel(
    val icon: IconModel,
    val label: String,
    val attribution: String?,
    val onPerformAction: () -> Unit,
    val onPerformSecondaryAction: () -> Unit,
    val onLiveDataRequested: ((String) -> Unit)? = null,
    val taskId: Int = INVALID_TASK_ID,
    val actionType: String? = null,
    val oneTapEnabled: Boolean = false,
    val oneTapDelayMs: Long = 0L,
    val isEnabledWithImeVisible: Boolean = false,
    val clientSessionId: String? = null,
    val cardIds: List<String> = emptyList(),
    val contentDescription: CharSequence? = null,
    /**
     * The 0-based flat index of the underlying child insight within the PublishedContextInsight
     * collection, used for reporting item-level ACE impression events.
     */
    val index: Int? = null,
) {
    companion object {
        const val VERSION = 7
    }
}

@ProvidesInterface(version = IconModel.VERSION)
data class IconModel(val small: Drawable, val large: Drawable, val iconId: String) {
    companion object {
        const val VERSION = 1
    }
}
