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

package com.android.quickstep.cuebar.data

import android.service.personalcontext.RenderToken
import android.service.personalcontext.insight.PublishedContextInsight
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import javax.inject.Inject

@LauncherAppSingleton
class CueBarInsightProvider @Inject constructor() {
    data class CueBarInsight(val contextInsight: PublishedContextInsight, val token: RenderToken)

    private val _state = MutableListenableRef<CueBarInsight?>(null)
    val state: ListenableRef<CueBarInsight?> = _state

    fun onInsightReceived(publishedInsight: PublishedContextInsight, renderToken: RenderToken) {
        _state.dispatchValue(CueBarInsight(publishedInsight, renderToken))
    }

    fun clearCache() {
        _state.dispatchValue(null)
    }
}
