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
package com.android.launcher3.taskbar

import android.content.Context
import com.android.launcher3.R
import com.android.launcher3.icons.BaseIconFactory.IconOptions
import com.android.launcher3.icons.BitmapInfo
import com.android.launcher3.icons.LauncherIcons
import com.android.launcher3.util.CancellableTask
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.quickstep.TaskIconCache
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.GroupTask

/**
 * Handles loading and caching of icons for the Taskbar Recent Apps section. Delegating to
 * [TaskIconCache] for task icons, and managing the desktop icon cache.
 */
class TaskbarRecentAppsIconCache(
    private val context: Context,
    private val taskIconCache: TaskIconCache,
    private val iconFactoryProvider: (Context) -> LauncherIcons = { LauncherIcons.obtain(it) },
) {
    private var desktopTaskIcon: BitmapInfo? = null
    private val iconLoadRequests: MutableSet<CancellableTask<*>> = HashSet()

    /** Fetches the icon for a specific task within a [GroupTask]. */
    fun fetchIconForTask(
        groupTask: GroupTask,
        index: Int,
        forceUpdate: Boolean = false,
        onTaskUpdated: () -> Unit,
    ) {
        val task = groupTask.tasks[index]
        val cancellableTask =
            taskIconCache.getBitmapInfoInBackground(task, getTaskbarUiThread()) { bi, d, t ->
                if (
                    !forceUpdate &&
                        bi === groupTask.bitmapInfos[index] &&
                        d == task.titleDescription &&
                        t == task.title
                ) {
                    return@getBitmapInfoInBackground
                }
                groupTask.bitmapInfos[index] = bi
                task.titleDescription = d
                task.title = t
                onTaskUpdated()
            }
        if (cancellableTask != null) {
            iconLoadRequests.add(cancellableTask)
        }
    }

    /** Fetches the desktop icon for a [DesktopTask]. */
    fun fetchDesktopIcon(
        desktopTask: DesktopTask,
        forceUpdate: Boolean = false,
        onDesktopTaskUpdated: (DesktopTask) -> Unit,
    ) {
        if (forceUpdate) {
            desktopTaskIcon = null
        }
        if (desktopTaskIcon != null) {
            desktopTask.icon = desktopTaskIcon
            onDesktopTaskUpdated(desktopTask)
            return
        }

        val request =
            CancellableTask(
                {
                    iconFactoryProvider(context).use { li ->
                        val icon = context.getDrawable(R.drawable.ic_desktop_task)?.mutate()
                        icon?.setTint(context.getColor(R.color.materialColorOnSurfaceVariant))
                        li.createBadgedIconBitmap(
                            icon,
                            IconOptions()
                                .setWrapperBackgroundColor(
                                    context.getColor(R.color.materialColorSurfaceContainerHighest)
                                ),
                        )
                    }
                },
                getTaskbarUiThread(),
                { bi ->
                    desktopTaskIcon = bi
                    desktopTask.icon = bi
                    onDesktopTaskUpdated(desktopTask)
                },
            )

        iconLoadRequests.add(request)
        UI_HELPER_EXECUTOR.execute(request)
    }

    /** Cancels all pending icon load requests. */
    fun cancelIconLoadRequests() {
        for (r in iconLoadRequests) r.cancel()
        iconLoadRequests.clear()
    }
}
