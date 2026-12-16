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

package com.android.quickstep.window

import android.graphics.Rect
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import android.view.WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
import com.android.internal.policy.DesktopModeCompatPolicy
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.util.Executors
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.WallpaperColorHints
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.RecentsSurfaceInterface
import com.android.quickstep.fallback.RecentsState.Companion.DEFAULT
import com.android.quickstep.fallback.RecentsState.Companion.HIDDEN
import com.android.quickstep.util.FakeTaskFactory
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import com.google.common.truth.Truth.assertThat
import dagger.Lazy
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SkipOnDeviceless
@RunWith(LauncherMultivalentJUnit::class)
class RecentsSurfaceManagerTest {

    private val desktopModeCompatPolicy = mock<DesktopModeCompatPolicy>()
    private lateinit var sut: RecentsSurfaceManager
    private lateinit var listener: TaskStackChangeListener

    @get:Rule val context = SandboxApplication()
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val limitDevicesRule = LimitDevicesRule()

    private fun runOnMainSync(runnable: () -> Unit) {
        Executors.MAIN_EXECUTOR.submit(runnable).get()
    }

    @Before
    fun setUp() {
        val recentsSurfaceInterface = mock<RecentsSurfaceInterface>()
        val taskStackChangeListeners = mock<TaskStackChangeListeners>()
        val wallpaperColorHints = mock<WallpaperColorHints>()
        val invariantDeviceProfile = mock<InvariantDeviceProfile>()
        val overviewComponentObserver = mock<Lazy<OverviewComponentObserver?>>()

        doReturn(0).whenever(wallpaperColorHints).hints
        doReturn(null).whenever(overviewComponentObserver).get()
        val deviceProfile = InvariantDeviceProfile.INSTANCE.get(context).getDeviceProfile(context)
        doReturn(deviceProfile).whenever(invariantDeviceProfile).getDeviceProfile(any())
        doReturn(deviceProfile)
            .whenever(invariantDeviceProfile)
            .createDeviceProfileForSecondaryDisplay(any())
        doAnswer {
                val outRect = it.getArgument<Rect>(2)
                outRect.set(0, 0, 1080, 1920)
            }
            .whenever(recentsSurfaceInterface)
            .calculateTaskSize(any(), any(), any(), any())

        runOnMainSync {
            context.resources.configuration.windowConfiguration.setAppBounds(Rect(0, 0, 1080, 1920))
            sut =
                RecentsSurfaceManager(
                    windowContext =
                        context.createWindowContext(
                            context.display,
                            TYPE_APPLICATION_OVERLAY,
                            null,
                        ),
                    recentsSurfaceInterface = recentsSurfaceInterface,
                    recentsSurfaceTracker = mock(),
                    wallpaperColorHints = wallpaperColorHints,
                    systemUiProxy = mock(),
                    recentsModel = mock(),
                    screenOnTracker = mock(),
                    desktopState = mock(),
                    displayController = mock(),
                    uiExecutor = Executors.MAIN_EXECUTOR,
                    invariantDeviceProfile = invariantDeviceProfile,
                    lifeCycle = mock(),
                    blurState = mock(),
                    overviewComponentObserver = overviewComponentObserver,
                    taskStackChangeListeners = taskStackChangeListeners,
                    taskViewUtils = mock(),
                    desktopModeCompatPolicy = desktopModeCompatPolicy,
                )
            val captor = argumentCaptor<TaskStackChangeListener>()
            verify(taskStackChangeListeners).registerTaskStackListener(captor.capture())
            listener = captor.firstValue
            sut.createSurfaceView()
        }
    }

    @After
    fun tearDown() {
        runOnMainSync { sut.destroy() }
    }

    @Test
    @EnableFlags(
        Flags.FLAG_ALLOW_FLOATING_TASKS_IN_RECENTS_WINDOW,
        Flags.FLAG_ENABLE_RECENTS_WINDOW_LIVETILE_FIX,
    )
    fun onTaskMovedToFront_transparentTask_keepsRecentsOpen() {
        whenever(desktopModeCompatPolicy.isTransparentTask(any())).thenReturn(true)

        runOnMainSync {
            sut.stateManager.goToState(DEFAULT, /* animated= */ false)
            listener.onTaskMovedToFront(FakeTaskFactory.newTaskInfo(taskId = 1))
        }

        assertThat(sut.stateManager.state).isEqualTo(DEFAULT)
    }

    @Test
    @EnableFlags(
        Flags.FLAG_ALLOW_FLOATING_TASKS_IN_RECENTS_WINDOW,
        Flags.FLAG_ENABLE_RECENTS_WINDOW_LIVETILE_FIX,
    )
    fun onTaskMovedToFront_opaqueTask_closesRecentsWindow() {
        whenever(desktopModeCompatPolicy.isTransparentTask(any())).thenReturn(false)

        runOnMainSync {
            sut.stateManager.goToState(DEFAULT, /* animated= */ false)
            listener.onTaskMovedToFront(FakeTaskFactory.newTaskInfo(taskId = 1))
        }

        assertThat(sut.stateManager.state).isEqualTo(HIDDEN)
    }
}
