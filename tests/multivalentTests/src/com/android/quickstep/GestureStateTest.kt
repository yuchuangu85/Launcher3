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

package com.android.quickstep

import android.content.ComponentName
import android.content.Intent
import android.content.res.Configuration
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.Display.DEFAULT_DISPLAY
import android.view.RemoteAnimationTarget
import android.view.SurfaceControl
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.TaskKeyUtil.createTaskKey
import com.android.quickstep.GestureState.GestureEndTarget
import com.android.quickstep.GestureState.TrackpadGestureType
import com.android.quickstep.TopTaskTracker.CachedTaskInfo
import com.android.quickstep.util.DesktopTask
import com.android.quickstep.util.FakeTaskFactory.newTaskInfo
import com.android.quickstep.util.SingleTask
import com.android.quickstep.window.RecentsSurfaceManager
import com.android.systemui.shared.recents.model.Task
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.stub

@SmallTest
@RunWith(AndroidJUnit4::class)
class GestureStateTest {

    private val componentObserver: OverviewComponentObserver = mock()
    private val containerInterface: BaseContainerInterface<*, *> = mock()
    private val runningTask: CachedTaskInfo = mock()

    @get:Rule val setFlagsRule = SetFlagsRule()

    @Before
    fun setUp() {
        whenever(componentObserver.getContainerInterface(DISPLAY_ID)).thenReturn(containerInterface)
    }

    @Test
    fun doNotUseSyntheticTransitionOverApps() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, APP_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<QuickstepLauncher>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isFalse()
    }

    @Test
    fun useSyntheticTransitionOver1pHome() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, SYSTEM_HOME_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<QuickstepLauncher>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isTrue()
    }

    @Test
    fun useSyntheticTransitionOverWidgetPicker() {
        // Widget picker have QuickstepWidgetPickerActivity as topActivity, but NexusLauncher as
        // baseActivity
        runningTask.stub {
            on { legacyBaseTask } doReturn
                    newTaskInfo(1, SYSTEM_HOME_COMPONENT).apply {
                        topActivity = WIDGET_PICKER_COMPONENT
                    }
        }
        componentObserver.stub {
            on { getHomeIntent(DISPLAY_ID) } doReturn
                    Intent().apply { component = SYSTEM_HOME_COMPONENT }
            on { overviewIntent } doReturn Intent().apply { component = SYSTEM_HOME_COMPONENT }
        }
        containerInterface.stub { on { createdContainer } doReturn mock<QuickstepLauncher>() }

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isTrue()
    }

    @Test
    fun doNotUeSyntheticTransitionOver3pHome() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, THIRD_PARTY_HOME_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = THIRD_PARTY_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = FALLBACK_OVERVIEW_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<QuickstepLauncher>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isFalse()
    }

    @Test
    fun doNotUseSyntheticTransitionOverAppsForRecentsWindow() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, APP_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<RecentsSurfaceManager>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isFalse()
    }

    @Test
    fun useSyntheticTransitionOver1pHomeForRecentsWindow() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, SYSTEM_HOME_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = SYSTEM_HOME_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<RecentsSurfaceManager>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isTrue()
    }

    @Test
    fun useSyntheticTransitionOver3pHomeForRecentsWindow() {
        whenever(runningTask.legacyBaseTask).thenReturn(newTaskInfo(1, THIRD_PARTY_HOME_COMPONENT))
        whenever(componentObserver.getHomeIntent(DISPLAY_ID))
            .thenReturn(Intent().apply { component = THIRD_PARTY_HOME_COMPONENT })
        whenever(componentObserver.overviewIntent)
            .thenReturn(Intent().apply { component = FALLBACK_OVERVIEW_COMPONENT })
        whenever(containerInterface.createdContainer).thenReturn(mock<RecentsSurfaceManager>())

        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.updateRunningTask(runningTask)

        assertThat(gestureState.useSyntheticRecentsTransition()).isTrue()
    }

    @Test
    fun getLastStartedTasksPredicate_nullLastStartedTasks() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.lastStartedTasks = null

        assertThat(gestureState.isTargetLastStarted(getRemoteAnimationTarget(taskId = 1))).isFalse()
    }

    @Test
    fun getLastStartedTasksPredicate_doNotMatchLastStartedTasks() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.lastStartedTasks = SingleTask(Task(createTaskKey(/* taskId= */ 1)))

        assertThat(gestureState.isTargetLastStarted(getRemoteAnimationTarget(taskId = 2))).isFalse()
    }

    @Test
    fun getLastStartedTasksPredicate_matchLastStartedTasks() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.lastStartedTasks = SingleTask(Task(createTaskKey(/* taskId= */ 1)))

        assertThat(gestureState.isTargetLastStarted(getRemoteAnimationTarget(taskId = 1))).isTrue()
    }

    @Test
    fun getLastStartedTasksPredicate_desktopWallpaperActivity_lastStartedTasksIsSingle() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.lastStartedTasks = SingleTask(Task(createTaskKey(/* taskId= */ 1)))

        assertThat(
                gestureState.isTargetLastStarted(
                    getRemoteAnimationTarget(taskId = 2, DESKTOP_WALLPAPER_ACTIVITY_COMPONENT)
                )
            )
            .isFalse()
    }

    @Test
    fun getLastStartedTasksPredicate_desktopWallpaperActivity_lastStartedTasksIsDesktop() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.lastStartedTasks =
            DesktopTask(deskId = 5, DEFAULT_DISPLAY, listOf(Task(createTaskKey(/* taskId= */ 1))))

        assertThat(
                gestureState.isTargetLastStarted(
                    getRemoteAnimationTarget(taskId = 2, DESKTOP_WALLPAPER_ACTIVITY_COMPONENT)
                )
            )
            .isTrue()
    }

    private fun getRemoteAnimationTarget(
        taskId: Int,
        componentName: ComponentName = ComponentName("test", "test"),
    ) =
        RemoteAnimationTarget(
            /* taskId= */ taskId,
            /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
            /* leash= */ SurfaceControl(),
            /* isTranslucent= */ false,
            /* clipRect= */ null,
            /* contentInsets= */ null,
            /* prefixOrderIndex= */ 0,
            /* position= */ null,
            /* localBounds= */ null,
            /* screenSpaceBounds= */ null,
            Configuration().windowConfiguration,
            /* isNotInRecents= */ false,
            /* startLeash= */ null,
            /* startBounds= */ null,
            /* taskInfo= */ newTaskInfo(taskId, componentName),
            /* allowEnterPip= */ false,
        )

    @Test
    @EnableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_allConditionsMet_returnsTrue() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setState(GestureState.STATE_RECENTS_ANIMATION_INITIALIZED)
        gestureState.setTrackpadGestureType(TrackpadGestureType.THREE_FINGER)
        gestureState.setEndTarget(GestureEndTarget.RECENTS, false /* isAtomic */)

        assertThat(gestureState.shouldIgnoreNewGesture()).isTrue()
    }

    @Test
    @EnableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_notInitialized_returnsFalse() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setTrackpadGestureType(TrackpadGestureType.THREE_FINGER)
        gestureState.setEndTarget(GestureEndTarget.RECENTS, false /* isAtomic */)

        assertThat(gestureState.shouldIgnoreNewGesture()).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_notTrackpad_returnsFalse() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setState(GestureState.STATE_RECENTS_ANIMATION_INITIALIZED)
        gestureState.setTrackpadGestureType(TrackpadGestureType.NONE)
        gestureState.setEndTarget(GestureEndTarget.RECENTS, false /* isAtomic */)

        assertThat(gestureState.shouldIgnoreNewGesture()).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_targetNotRecents_returnsFalse() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setState(GestureState.STATE_RECENTS_ANIMATION_INITIALIZED)
        gestureState.setTrackpadGestureType(TrackpadGestureType.THREE_FINGER)
        gestureState.setEndTarget(GestureEndTarget.HOME, false /* isAtomic */)

        assertThat(gestureState.shouldIgnoreNewGesture()).isFalse()
    }

    @Test
    @EnableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_gestureEnded_returnsFalse() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setState(GestureState.STATE_RECENTS_ANIMATION_INITIALIZED)
        gestureState.setTrackpadGestureType(TrackpadGestureType.THREE_FINGER)
        gestureState.setEndTarget(GestureEndTarget.RECENTS, false /* isAtomic */)
        gestureState.setState(GestureState.STATE_GESTURE_ENDED)

        assertThat(gestureState.shouldIgnoreNewGesture()).isFalse()
    }

    @Test
    @DisableFlags(Flags.FLAG_BLOCK_TRACKPAD_INTERRUPTION_TO_OVERVIEW)
    fun shouldIgnoreNewGesture_flagDisabled_returnsFalse() {
        val gestureState = GestureState(componentObserver, DISPLAY_ID, GESTURE_ID)
        gestureState.setState(GestureState.STATE_RECENTS_ANIMATION_INITIALIZED)
        gestureState.setTrackpadGestureType(TrackpadGestureType.THREE_FINGER)
        gestureState.setEndTarget(GestureEndTarget.RECENTS, false /* isAtomic */)

        assertThat(gestureState.shouldIgnoreNewGesture()).isFalse()
    }

    private companion object {
        const val GESTURE_ID = 1
        const val DISPLAY_ID = 10
        val FALLBACK_OVERVIEW_COMPONENT =
            ComponentName("com.android.quickstep", "com.android.quickstep.RecentsActivity")
        val SYSTEM_HOME_COMPONENT =
            ComponentName(
                "com.android.quickstep",
                "com.android.launcher3.uioverrides.QuickstepLauncher",
            )
        val WIDGET_PICKER_COMPONENT =
            ComponentName(
                "com.android.quickstep",
                "com.android.launcher3.QuickstepWidgetPickerActivity",
            )
        val THIRD_PARTY_HOME_COMPONENT =
            ComponentName("com.example.launcher", "com.example.abc.LauncherActivity")
        val APP_COMPONENT = ComponentName("com.example.abc", "com.example.abc.WelcomeActivity")
        val DESKTOP_WALLPAPER_ACTIVITY_COMPONENT =
            ComponentName(
                "com.android.systemui",
                "com.android.wm.shell.desktopmode.DesktopWallpaperActivity",
            )
    }
}
