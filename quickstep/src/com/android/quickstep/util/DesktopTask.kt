/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.quickstep.util

import com.android.launcher3.icons.BitmapInfo
import com.android.quickstep.views.TaskViewType
import com.android.systemui.shared.recents.model.Task
import java.util.Objects

/**
 * A [Task] container that can contain N number of tasks that are part of the desktop in recent
 * tasks list. Note that desktops can be empty with no tasks in them. The [deskId], [displayId]
 * makes sense only when the multiple desks feature is enabled.
 *
 * It overrides [lastActiveTime] to return the maximum of its current tasks' active times and
 * [deskLastActiveTime]. The desk time is maintained by the system to ensure the desktop tile
 * retains its chronological position in the recents list even when tasks are moved out of it (e.g.
 * transitioned to fullscreen) or closed.
 */
class DesktopTask
@JvmOverloads
constructor(
    val deskId: Int,
    desktopDisplayId: Int,
    tasks: List<Task>,
    private val deskLastActiveTime: Long = 0L,
) : GroupTask(tasks, desktopDisplayId, TaskViewType.DESKTOP) {

    override val lastActiveTime: Long
        get() = maxOf(super.lastActiveTime, deskLastActiveTime)

    /** Icon that represents `this` task. */
    var icon: BitmapInfo? = null

    override fun copy() = DesktopTask(deskId, displayId, tasks)

    override fun toString() = "type=$taskViewType deskId=$deskId displayId=$displayId tasks=$tasks"

    override fun equals(o: Any?): Boolean {
        if (this === o) return true
        if (o !is DesktopTask) return false
        if (deskId != o.deskId) return false
        if (displayId != o.displayId) return false
        return super.equals(o)
    }

    override fun hashCode() = Objects.hash(super.hashCode(), deskId, displayId)
}
