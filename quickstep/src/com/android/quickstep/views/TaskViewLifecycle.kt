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

package com.android.quickstep.views

import com.android.quickstep.TaskOverlayFactory
import com.android.quickstep.util.RecentsOrientedState

/** Tracks the lifecycle of a TaskView. */
interface TaskViewLifecycle {
    /**
     * Binds the TaskView. Should be called after setting up a way to access which task ids are
     * present. Can be called on TaskViews that have never been bound or on TaskViews that are
     * already bound.
     */
    fun onBind(orientedState: RecentsOrientedState, taskOverlayFactory: TaskOverlayFactory)

    /** See [android.view.View.onAttachedToWindow]. */
    fun onAttachedToWindow()

    /** See [android.view.View.onDetachedFromWindow]. */
    fun onDetachedFromWindow()

    /** Unbinds the TaskView. This is expected to perform heavier clean up operations */
    fun onUnbind()
}
