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
import com.android.launcher3.util.ListenableStream
import com.android.launcher3.util.SafeCloseable

/** Provides access to Taskbar's runtime state and capabilities for Ambient Cue. */
interface TaskbarSessionInfo : SafeCloseable {
    val isGestureNav: Boolean
    val isImeVisible: Boolean
    val isOccludedBySystemUi: Boolean
    val isAmbientCueEnabled: Boolean
    val isTaskBarVisible: Boolean
    val recentsButtonPosition: Rect?
    val globallyFocusedTaskId: Int
    val frontTaskPackageName: String?
    val ambientCueTimeoutMs: Long

    val changes: ListenableStream<Unit>
}
