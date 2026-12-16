/*
 *  Copyright (C) 2023 The Android Open Source Project
 *
 *  Licensed under the Apache License, Version 2.0 (the "License");
 *  you may not use this file except in compliance with the License.
 *  You may obtain a copy of the License at
 *
 *       http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing, software
 *  distributed under the License is distributed on an "AS IS" BASIS,
 *  WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 *  See the License for the specific language governing permissions and
 *  limitations under the License.
 *
 */

package com.android.launcher3.taskbar

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.quickstep.RecentsActivity
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.fallback.RecentsState
import com.android.window.flags.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class FallbackTaskbarUIControllerTest : TaskbarBaseTestCase() {

    @get:Rule val setFlagsRule = SetFlagsRule()

    lateinit var fallbackTaskbarUIController: FallbackTaskbarUIController
    lateinit var stateListener: StateManager.StateListener<RecentsState>

    private val recentsActivity: RecentsActivity =
        mock(
            defaultAnswer = { invocation ->
                if (invocation.method.name == "asContext") {
                    invocation.mock
                } else {
                    Mockito.RETURNS_DEFAULTS.answer(invocation)
                }
            }
        )
    private val stateManager: StateManager<RecentsState, RecentsActivity> = mock {
        on { state } doReturn RecentsState.DEFAULT
    }

    @Before
    override fun setup() {
        super.setup()
        doReturn(stateManager).whenever(recentsActivity).stateManager
        val cachedTaskInfo: TopTaskTracker.CachedTaskInfo = mock {
            on { isHomeTask } doReturn false
            on { isRecentsTask } doReturn false
        }
        val topTaskTrackerMock: TopTaskTracker = mock {
            on { getCachedTopTask(any<Boolean>(), any<Int>()) } doReturn cachedTaskInfo
        }
        val interactor =
            RecentsViewContainerInteractor(
                null,
                recentsActivity,
                mock(),
                { it.run() },
                topTaskTrackerMock,
            )
        fallbackTaskbarUIController = FallbackTaskbarUIController(interactor)
        taskbarControllers.uiController = fallbackTaskbarUIController

        // Capture registered state listener to send events to in our tests
        val captor = argumentCaptor<StateManager.StateListener<RecentsState>>()
        fallbackTaskbarUIController.init(taskbarControllers)
        taskbarControllers.taskbarInteractionPolicyController.init(taskbarControllers)

        verify(stateManager).addStateListener(captor.capture())
        stateListener = captor.lastValue
    }

    @Test
    @DisableFlags(Flags.FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun stateTransitionComplete_stateDefault_flagDisabled() {
        stateListener.onStateTransitionComplete(RecentsState.DEFAULT)
        runOnTaskbarUiThreadSync {
            // verify dragging disabled
            verify(taskbarDragController, times(1)).setDisallowGlobalDrag(true)
            verify(taskbarAllAppsController, times(1)).setDisallowGlobalDrag(true)
            // verify long click enabled
            verify(taskbarDragController, times(1)).setDisallowLongClick(false)
            verify(taskbarAllAppsController, times(1)).setDisallowLongClick(false)
            // verify split selection enabled
            assertThat(fallbackTaskbarUIController.allowInitialSplitSelection).isTrue()
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun stateTransitionComplete_stateDefault() {
        stateListener.onStateTransitionComplete(RecentsState.DEFAULT)
        runOnTaskbarUiThreadSync {
            val controller = taskbarControllers.taskbarInteractionPolicyController
            assertThat(controller.disallowGlobalDrag).isTrue()
            assertThat(controller.disallowLongClick).isFalse()
            assertThat(controller.allowInitialSplitSelection).isTrue()
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_DISABLE_TASKBAR_ICON_MENU_IN_SPLIT_SELECT)
    fun stateTransitionComplete_stateSplitSelect() {
        stateListener.onStateTransitionComplete(RecentsState.OVERVIEW_SPLIT_SELECT)
        runOnTaskbarUiThreadSync {
            // verify dragging disabled
            verify(taskbarDragController, times(1)).setDisallowGlobalDrag(false)
            verify(taskbarAllAppsController, times(1)).setDisallowGlobalDrag(false)
            // verify long click enabled
            verify(taskbarDragController, times(1)).setDisallowLongClick(true)
            verify(taskbarAllAppsController, times(1)).setDisallowLongClick(true)
            // verify split selection enabled
            assertThat(fallbackTaskbarUIController.allowInitialSplitSelection).isFalse()
        }
    }

    @Test
    fun init_withCurrentState_updatesStashState() {
        runOnTaskbarUiThreadSync {
            verify(taskbarStashController)
                .updateStateForFlag(
                    TaskbarStashController.FLAG_IN_STASHED_LAUNCHER_STATE.toLong(),
                    false,
                )
            verify(taskbarStashController)
                .updateStateForFlag(TaskbarStashController.FLAG_IN_APP.toLong(), true)
            verify(taskbarStashController).applyState(0)
        }
    }

    @Test
    fun init_withCurrentState_forceStash_updatesStashState() {
        whenever(taskbarActivityContext.isPrimaryDisplay).thenReturn(true)
        val homeTask: TopTaskTracker.CachedTaskInfo = mock { on { isHomeTask } doReturn true }
        val topTaskTrackerMock: TopTaskTracker = mock {
            on { getCachedTopTask(any<Boolean>(), any<Int>()) } doReturn homeTask
        }
        val interactor =
            RecentsViewContainerInteractor(
                null,
                recentsActivity,
                mock(),
                { it.run() },
                topTaskTrackerMock,
            )
        val controller = FallbackTaskbarUIController(interactor)
        Mockito.reset(taskbarStashController)
        controller.init(taskbarControllers)

        runOnTaskbarUiThreadSync {
            verify(taskbarStashController)
                .updateStateForFlag(
                    TaskbarStashController.FLAG_IN_STASHED_LAUNCHER_STATE.toLong(),
                    true,
                )
            verify(taskbarStashController)
                .updateStateForFlag(TaskbarStashController.FLAG_IN_APP.toLong(), false)
            verify(taskbarStashController).applyState(0)
        }
    }
}
