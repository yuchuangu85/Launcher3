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

package com.android.cuebar.logger

import android.service.personalcontext.PersonalContextManager
import android.service.personalcontext.RenderToken
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.PublishedContextInsight
import android.service.personalcontext.insight.interaction.InsightEvent
import android.util.Log
import com.android.personalcontext.ace.common.FlatIndexUtils.flatIndexOf
import com.android.personalcontext.ace.common.PackedIntUtils.packValue
import com.android.personalcontext.ace.common.wrappers.wrap

/** Logger for Ambient Cue Ace insights. */
class AmbientCueAceLogger(private val personalContextManager: PersonalContextManager?) {

    /**
     * Reports an insight event.
     *
     * @param event The type of event from [InsightEvent].
     * @param publishedInsight The specific PublishedContextInsight this event pertains to.
     * @param token The RenderToken associated with the UI state when the event occurred.
     * @param childInsight Optional specific child insight within the collection if the event
     *   targets a sub-element.
     */
    fun reportInsightEvent(
        event: Int,
        publishedInsight: PublishedContextInsight?,
        token: RenderToken?,
        childInsight: ContextInsight? = null,
    ) {
        if (publishedInsight != null && token != null) {
            val flatIndex =
                if (childInsight != null) publishedInsight.wrap().flatIndexOf(childInsight) else 0
            reportInsightEvent(event, publishedInsight, token, flatIndex)
        } else {
            Log.w(TAG, "reportInsightEvent skipped: publishedInsight or token is null")
        }
    }

    /**
     * Reports an insight event for a specific sub-element by its precomputed flat index.
     *
     * @param event The type of event from [InsightEvent].
     * @param publishedInsight The specific PublishedContextInsight this event pertains to.
     * @param token The RenderToken associated with the UI state when the event occurred.
     * @param index The 0-based flat index of the child insight within the collection.
     */
    fun reportInsightEvent(
        event: Int,
        publishedInsight: PublishedContextInsight?,
        token: RenderToken?,
        index: Int,
    ) {
        if (publishedInsight != null && token != null) {
            Log.d(TAG, "reportInsightEvent: $event, index: $index")
            val packedEvent = event.packValue(index)
            personalContextManager?.reportInsightEvent(publishedInsight, packedEvent, token)
        } else {
            Log.w(TAG, "reportInsightEvent skipped: publishedInsight or token is null")
        }
    }

    companion object {
        private const val TAG = "AmbientCueAceLogger"
    }
}
