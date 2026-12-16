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

package com.android.launcher3.taskbar.bubbles.scheduler

/** An interface for scheduling jobs. */
interface Scheduler {

    /** Schedule the given [block] to run. */
    fun post(block: Runnable)

    /** Schedule the given [block] to start with a delay of [delayMillis]. */
    fun postDelayed(delayMillis: Long, block: Runnable)

    /** Cancel the given [block] if it hasn't started yet. */
    fun cancel(block: Runnable)
}
