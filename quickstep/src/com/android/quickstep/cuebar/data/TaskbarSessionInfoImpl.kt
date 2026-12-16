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

import android.graphics.Rect
import com.android.cuebar.data.AmbientCueRepository
import com.android.cuebar.data.TaskbarSessionInfo
import com.android.launcher3.util.Executors.IMMEDIATE_EXECUTOR
import com.android.launcher3.util.ListenableStream
import com.android.launcher3.util.MutableListenableStream
import com.android.launcher3.util.SafeCloseable
import javax.inject.Inject

class TaskbarSessionInfoImpl
@Inject
constructor(
    private val ambientCueRepository: AmbientCueRepository,
) : TaskbarSessionInfo {

    private val _changes = MutableListenableStream<Unit>()
    override val changes: ListenableStream<Unit> = _changes

    override val isGestureNav: Boolean
        get() = ambientCueRepository.isGestureNav.value

    override val isImeVisible: Boolean
        get() = ambientCueRepository.isImeVisible.value

    override val isOccludedBySystemUi: Boolean
        get() = ambientCueRepository.isOccludedBySystemUi.value

    override val isAmbientCueEnabled: Boolean
        get() = ambientCueRepository.isAmbientCueEnabled.value

    override val isTaskBarVisible: Boolean
        get() = ambientCueRepository.isTaskBarVisible.value

    override val recentsButtonPosition: Rect?
        get() = ambientCueRepository.recentsButtonPosition.value

    override val globallyFocusedTaskId: Int
        get() = ambientCueRepository.globallyFocusedTaskId.value

    override val frontTaskPackageName: String?
        get() = ambientCueRepository.frontTaskPackageName.value

    override val ambientCueTimeoutMs: Long
        get() = ambientCueRepository.ambientCueTimeoutMs.value.toLong()

    private val streamClosers = mutableListOf<SafeCloseable>()

    init {
        val dispatchChange = { _: Any? -> _changes.dispatchValue(Unit) }
        streamClosers.add(
            ambientCueRepository.isImeVisible.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.isOccludedBySystemUi.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.isAmbientCueEnabled.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.isGestureNav.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.isTaskBarVisible.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.recentsButtonPosition.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
        streamClosers.add(
            ambientCueRepository.globallyFocusedTaskId.forEach(IMMEDIATE_EXECUTOR, dispatchChange)
        )
    }

    override fun close() {
        streamClosers.forEach { it.close() }
        streamClosers.clear()
    }
}
