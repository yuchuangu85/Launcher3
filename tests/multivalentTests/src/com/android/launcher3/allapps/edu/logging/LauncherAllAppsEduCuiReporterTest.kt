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

import android.content.Context
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_BEGIN
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_END
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_BEGIN
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_END
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.`when` as whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherAllAppsEduCuiReporterTest {

    private lateinit var statsLogManager: StatsLogManager
    private lateinit var statsLogger: StatsLogManager.StatsLogger
    private lateinit var view: View
    private lateinit var cuiReporter: LauncherAllAppsEduCuiReporter

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        view = View(context)
        statsLogManager = mock(StatsLogManager::class.java)
        statsLogger = mock(StatsLogManager.StatsLogger::class.java)
        whenever(statsLogManager.logger()).thenReturn(statsLogger)
        cuiReporter = LauncherAllAppsEduCuiReporter(statsLogManager)
    }

    @Test
    fun report_openAnimationBegin_sendsToInteractionJankMonitor() {
        cuiReporter.report(AllAppsEduCui.OPEN_ANIMATION_BEGIN, view)

        verify(statsLogger)
            .sendToInteractionJankMonitor(LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_BEGIN, view)
    }

    @Test
    fun report_openAnimationEnd_sendsToInteractionJankMonitor() {
        cuiReporter.report(AllAppsEduCui.OPEN_ANIMATION_END, view)

        verify(statsLogger)
            .sendToInteractionJankMonitor(LAUNCHER_ALL_APPS_EDU_OPEN_ANIMATION_END, view)
    }

    @Test
    fun report_closeAnimationBegin_sendsToInteractionJankMonitor() {
        cuiReporter.report(AllAppsEduCui.CLOSE_ANIMATION_BEGIN, view)

        verify(statsLogger)
            .sendToInteractionJankMonitor(LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_BEGIN, view)
    }

    @Test
    fun report_closeAnimationEnd_sendsToInteractionJankMonitor() {
        cuiReporter.report(AllAppsEduCui.CLOSE_ANIMATION_END, view)

        verify(statsLogger)
            .sendToInteractionJankMonitor(LAUNCHER_ALL_APPS_EDU_CLOSE_ANIMATION_END, view)
    }
}
