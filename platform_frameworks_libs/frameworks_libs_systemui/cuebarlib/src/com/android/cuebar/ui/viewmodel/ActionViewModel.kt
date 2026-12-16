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

package com.android.cuebar.ui.viewmodel

import android.graphics.drawable.Drawable

data class ActionViewModel(
    val icon: IconViewModel,
    val label: String,
    val attribution: String? = null,
    val onPerformAction: () -> Unit,
    val onPerformSecondaryAction: () -> Unit,
    val onLiveDataRequested: ((String) -> Unit)? = null,
    val actionType: ActionType,
    val oneTapEnabled: Boolean = false,
    val oneTapDelayMs: Long = 0L,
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
        const val NAV_BAR_CONTENT_DESCRIPTION_KEY = "navBarContentDescription"
        const val CHIP_CONTENT_DESCRIPTION_KEY = "chipContentDescription"
    }
}

enum class ActionType {
    MA,
    MR,
    RICH_CARD,
    Unknown,
}

data class IconViewModel(
    val small: Drawable,
    val large: Drawable,
    val iconId: String,
    val repeatCount: Int,
)

fun ActionViewModel.getNavBarContentDescription(useDefault: Boolean): String? {
    if (useDefault) return this.contentDescription?.toString()
    return getSpannedContentDescription(
        this.contentDescription,
        ActionViewModel.NAV_BAR_CONTENT_DESCRIPTION_KEY,
    )
}

fun ActionViewModel.getChipContentDescription(): String? {
    return getSpannedContentDescription(
        this.contentDescription,
        ActionViewModel.CHIP_CONTENT_DESCRIPTION_KEY,
    )
}

private fun getSpannedContentDescription(text: CharSequence?, key: String): String? {
    if (text is android.text.Spanned) {
        val annotations = text.getSpans(0, text.length, android.text.Annotation::class.java)
        val value = annotations.firstOrNull { it.key == key }?.value
        if (value != null) return value
    }
    return text?.toString()
}
