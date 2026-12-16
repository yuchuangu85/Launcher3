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

package com.android.launcher3.allapps.edu.logging

import android.view.View
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_BEGIN
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_END
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_BEGIN
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_END

/** Critical User Interaction (CUI) events for All Apps Education feature. */
enum class AllAppsEduCui {
    OPEN_ANIMATION_BEGIN,
    OPEN_ANIMATION_END,
    CLOSE_ANIMATION_BEGIN,
    CLOSE_ANIMATION_END,
}

/** Interface for reporting CUI events for All Apps Education. */
fun interface AllAppsEduCuiReporter {
    fun report(event: AllAppsEduCui, view: View)
}

/**
 * Reports All Apps Edu UI events to stats logger for InteractionJankMonitor instrumentation
 * purposes.
 */
class LauncherAllAppsEduCuiReporter(private val statsLogManager: StatsLogManager) :
    AllAppsEduCuiReporter {
    override fun report(event: AllAppsEduCui, view: View) {
        val launcherUiEvent =
            when (event) {
                AllAppsEduCui.OPEN_ANIMATION_BEGIN -> LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_BEGIN
                AllAppsEduCui.OPEN_ANIMATION_END -> LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_END
                AllAppsEduCui.CLOSE_ANIMATION_BEGIN -> LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_BEGIN
                AllAppsEduCui.CLOSE_ANIMATION_END -> LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_END
            }

        statsLogManager.logger().sendToInteractionJankMonitor(launcherUiEvent, view)
    }
}
