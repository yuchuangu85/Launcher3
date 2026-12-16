/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.util

import android.app.WindowConfiguration
import android.app.WindowConfiguration.ACTIVITY_TYPE_STANDARD
import android.content.ComponentName
import android.content.Intent
import android.graphics.drawable.Icon
import android.view.Display
import com.android.systemui.shared.recents.model.Task

object TaskKeyUtil {
    @JvmStatic
    @JvmOverloads
    fun createTaskKey(
        taskId: Int,
        windowingMode: Int = 0,
        intent: Intent =
            Intent(Intent.ACTION_MAIN).setComponent(ComponentName("test.pkg", "test.cls")),
        sourceComponent: ComponentName = ComponentName("", ""),
        userId: Int = 0,
        lastActiveTime: Long = 0L,
        lastFocusedTime: Long = lastActiveTime,
        displayId: Int = Display.DEFAULT_DISPLAY,
        baseActivity: ComponentName? = null,
        numActivities: Int = 0,
        isTopActivityNoDisplay: Boolean = false,
        isActivityStackTransparent: Boolean = false,
        @WindowConfiguration.ActivityType topActivityType: Int = ACTIVITY_TYPE_STANDARD,
        isTopActivityTransparent: Boolean = false,
        taskDescriptionIcon: Icon? = null,
        taskDescriptionLabel: String? = null,
    ): Task.TaskKey =
        Task.TaskKey(
            taskId,
            windowingMode,
            intent,
            sourceComponent,
            userId,
            lastActiveTime,
            lastFocusedTime,
            displayId,
            baseActivity,
            numActivities,
            isTopActivityNoDisplay,
            isActivityStackTransparent,
            topActivityType,
            isTopActivityTransparent,
            taskDescriptionIcon,
            taskDescriptionLabel,
        )
}
