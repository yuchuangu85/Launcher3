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

package com.android.cuebar.data

import android.graphics.Rect
import android.service.personalcontext.RenderToken
import android.service.personalcontext.insight.ContextInsight
import android.service.personalcontext.insight.PublishedContextInsight
import androidx.annotation.VisibleForTesting
import com.android.cuebar.logger.AceLoggingContext
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import java.io.PrintWriter

/** Source of truth for ambient actions and visibility of their system space. */
interface AmbientCueRepository {
    /** Chips that should be visible on the UI. */
    val actions: ListenableRef<AmbientCueActions>

    /** If IME is visible or not. */
    val isImeVisible: ListenableRef<Boolean>

    /** If the UI is occluded. (Hard to determine globally from Launcher) */
    val isOccludedBySystemUi: ListenableRef<Boolean>

    /** If the UI is deactivated, such as closed by user or not used for a long period. */
    val isDeactivated: MutableListenableRef<Boolean>

    /** If the taskbar is fully visible and not stashed. */
    val isTaskBarVisible: MutableListenableRef<Boolean>

    /** True if in gesture nav mode, false when in 3-button navbar. */
    val isGestureNav: MutableListenableRef<Boolean>

    val recentsButtonPosition: MutableListenableRef<Rect?>

    /* If AmbientCue is enabled. */
    val isAmbientCueEnabled: ListenableRef<Boolean>

    /* The timeout for Ambient Cue to disappear. */
    val ambientCueTimeoutMs: ListenableRef<Int>

    /** Task Id which is globally focused on display. */
    val globallyFocusedTaskId: ListenableRef<Int>

    /** The package name of the task that is in the foreground. */
    val frontTaskPackageName: ListenableRef<String>

    val isTestMode: ListenableRef<Boolean>

    fun updateActions(actionsBundle: AmbientCueActions)

    fun connectToAce()

    fun disconnectFromAce()

    fun dump(pw: PrintWriter, prefix: String)

    fun reportCloseEvent(loggingContext: AceLoggingContext?)

    fun onInsightEgressed(insight: ContextInsight, loggingContext: AceLoggingContext?)
}
