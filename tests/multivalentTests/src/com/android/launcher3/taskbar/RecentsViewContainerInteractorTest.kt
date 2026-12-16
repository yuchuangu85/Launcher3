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

import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_ENFORCE_MAIN_THREAD_RECENTS
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.MutableListenableRef
import com.android.quickstep.BaseContainerInterface
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.TopTaskTracker
import com.android.quickstep.fallback.RecentsState
import com.android.quickstep.views.RecentsViewContainer
import com.android.quickstep.window.RecentsSurfaceManager
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.Executor
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.MockitoAnnotations
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
@EnableFlags(FLAG_ENABLE_ENFORCE_MAIN_THREAD_RECENTS)
class RecentsViewContainerInteractorTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private class TestExecutor : Executor {
        private val tasks = mutableListOf<Runnable>()

        override fun execute(command: Runnable) {
            tasks.add(command)
        }

        fun runNext(): Boolean {
            if (tasks.isEmpty()) return false
            tasks.removeAt(0).run()
            return true
        }

        fun runAll() {
            while (runNext()) {}
        }
    }

    @Mock lateinit var overviewComponentObserver: OverviewComponentObserver
    @Mock lateinit var topTaskTracker: TopTaskTracker

    private val testMainExecutor = TestExecutor()

    @Before
    fun setUp() {
        MockitoAnnotations.initMocks(this)
    }

    @Test
    fun init_withContainer_resolvesEagerly() {
        val displayId = 123
        val mockContainer = createMockContainer(displayId)
        val interactor = createInteractor(displayId = null, container = mockContainer)
        val mockTaskbarInteractor = mock<TaskbarInteractor>()

        interactor.setTaskbarInteractor(mockTaskbarInteractor)

        // Operations run immediately on the caller thread when container is available.
        assertThat(interactor.displayId).isEqualTo(displayId)
        verify(mockContainer).setTaskbarInteractor(mockTaskbarInteractor)
    }

    @Test
    fun init_withDisplayId_resolvesLazily() {
        val displayId = 456
        val mockContainer = createMockContainer(displayId)
        val mockContainerInterface = createMockContainerInterface(mockContainer)
        val mockTaskbarInteractor = mock<TaskbarInteractor>()
        whenever(overviewComponentObserver.getContainerInterface(displayId))
            .thenReturn(mockContainerInterface)

        val interactor = createInteractor(displayId = displayId)

        interactor.setTaskbarInteractor(mockTaskbarInteractor)

        // Resolve container and callback task shouldn't run yet.
        verify(mockContainer, never()).setTaskbarInteractor(any())

        testMainExecutor.runAll()

        assertThat(interactor.displayId).isEqualTo(displayId)
        verify(mockContainer).setTaskbarInteractor(mockTaskbarInteractor)
    }

    @Test
    fun init_withDisplayId_queuesTasksUntilResolved() {
        val displayId = 456
        val mockStateManager = mock<StateManager<RecentsState, RecentsSurfaceManager>>()
        val mockContainer = createMockContainer(displayId, mockStateManager)
        val containerRef = MutableListenableRef<RecentsSurfaceManager?>(null)
        val mockContainerInterface = createMockContainerInterface(mockContainer, containerRef)
        whenever(overviewComponentObserver.getContainerInterface(displayId))
            .thenReturn(mockContainerInterface)

        val interactor = createInteractor(displayId = displayId)
        val mockTaskbarInteractor = mock<TaskbarInteractor>()
        interactor.setTaskbarInteractor(mockTaskbarInteractor)

        testMainExecutor.runNext()
        verify(mockContainer, never()).setTaskbarInteractor(any())

        val mockStateListener = mock<StateManager.StateListener<RecentsState>>()
        interactor.addRecentsStateListener(mockStateListener)

        // Tasks still shouldn't run until containerRef is dispatched.
        verify(mockContainer, never()).setTaskbarInteractor(mockTaskbarInteractor)
        verify(mockStateManager, never()).addStateListener(any())

        containerRef.dispatchValue(mockContainer)
        testMainExecutor.runAll()

        verify(mockContainer).setTaskbarInteractor(mockTaskbarInteractor)
        verify(mockStateManager).addStateListener(any())
    }

    @Test
    fun onContainerResolved_closesContainerCloseableOnFirstResolution() {
        val displayId = 456
        val mockStateManager = mock<StateManager<RecentsState, RecentsSurfaceManager>>()
        val mockContainer = createMockContainer(displayId, mockStateManager)
        val containerRef = MutableListenableRef<RecentsSurfaceManager?>(null)
        val mockContainerInterface = createMockContainerInterface(mockContainer, containerRef)
        whenever(overviewComponentObserver.getContainerInterface(displayId))
            .thenReturn(mockContainerInterface)

        val interactor = createInteractor(displayId = displayId)
        val mockTaskbarInteractor = mock<TaskbarInteractor>()
        interactor.setTaskbarInteractor(mockTaskbarInteractor)

        // Dispatch initial container.
        containerRef.dispatchValue(mockContainer)
        testMainExecutor.runAll()

        verify(mockContainer).setTaskbarInteractor(mockTaskbarInteractor)
        verify(mockStateManager).addStateListener(any())

        // Dispatch another container afterwards.
        val newContainer = createMockContainer(displayId)
        containerRef.dispatchValue(newContainer)
        testMainExecutor.runAll()

        // Because containerCloseable was closed on first resolution, newContainer is ignored.
        verify(newContainer, never()).setTaskbarInteractor(any())
    }

    @Test
    fun onDestroy_clearsContainerAndQueuedTasks() {
        val displayId = 789
        val mockStateManager = mock<StateManager<RecentsState, RecentsSurfaceManager>>()
        val mockContainer = createMockContainer(displayId, mockStateManager)
        val containerRef = MutableListenableRef<RecentsSurfaceManager?>(null)
        val mockContainerInterface = createMockContainerInterface(mockContainer, containerRef)
        whenever(overviewComponentObserver.getContainerInterface(displayId))
            .thenReturn(mockContainerInterface)

        val interactor = createInteractor(displayId = displayId)
        val mockTaskbarInteractor = mock<TaskbarInteractor>()
        interactor.setTaskbarInteractor(mockTaskbarInteractor)

        interactor.onDestroy()

        containerRef.dispatchValue(mockContainer)
        val mockStateListener = mock<StateManager.StateListener<RecentsState>>()
        interactor.addRecentsStateListener(mockStateListener)

        testMainExecutor.runAll()

        verify(mockContainer, never()).setTaskbarInteractor(mockTaskbarInteractor)
        verify(mockStateManager, never()).addStateListener(any())
    }

    @Test
    fun isIn3pHomeOrRecents_checksTopTaskTracker() {
        val displayId = 123
        val mockContainer = createMockContainer(displayId)
        val interactor = createInteractor(displayId = null, container = mockContainer)

        val mockCachedTaskInfoHome =
            mock<TopTaskTracker.CachedTaskInfo> {
                on { isHomeTask } doReturn true
                on { isRecentsTask } doReturn false
            }
        val mockCachedTaskInfoRecents =
            mock<TopTaskTracker.CachedTaskInfo> {
                on { isHomeTask } doReturn false
                on { isRecentsTask } doReturn true
            }
        val mockCachedTaskInfoApp =
            mock<TopTaskTracker.CachedTaskInfo> {
                on { isHomeTask } doReturn false
                on { isRecentsTask } doReturn false
            }

        // Test case 1: Home task
        whenever(topTaskTracker.getCachedTopTask(true, displayId))
            .thenReturn(mockCachedTaskInfoHome)
        assertThat(interactor.isIn3pHomeOrRecents()).isTrue()

        // Test case 2: Recents task
        whenever(topTaskTracker.getCachedTopTask(true, displayId))
            .thenReturn(mockCachedTaskInfoRecents)
        assertThat(interactor.isIn3pHomeOrRecents()).isTrue()

        // Test case 3: App task (neither home nor recents)
        whenever(topTaskTracker.getCachedTopTask(true, displayId)).thenReturn(mockCachedTaskInfoApp)
        assertThat(interactor.isIn3pHomeOrRecents()).isFalse()
    }

    private fun createMockContainer(
        displayId: Int,
        stateManager: StateManager<RecentsState, RecentsSurfaceManager>? = null,
    ): RecentsSurfaceManager {
        val mockContainer = mock<RecentsSurfaceManager>()
        whenever(mockContainer.asContext()).thenReturn(mockContainer)
        whenever(mockContainer.displayId).thenReturn(displayId)
        whenever(mockContainer.stateManager).thenReturn(stateManager)
        return mockContainer
    }

    private fun createMockContainerInterface(
        container: RecentsViewContainer?,
        containerRef: ListenableRef<*>? = null,
    ): BaseContainerInterface<*, *> {
        val mockInterface = mock<BaseContainerInterface<*, *>>()
        doReturn(if (containerRef != null) null else container)
            .whenever(mockInterface)
            .createdContainer
        val ref = containerRef ?: MutableListenableRef(container)
        doReturn(ref).whenever(mockInterface).containerRef
        return mockInterface
    }

    private fun createInteractor(
        displayId: Int?,
        container: RecentsViewContainer? = null,
    ): RecentsViewContainerInteractor =
        RecentsViewContainerInteractor(
            displayId = displayId,
            container = container,
            overviewComponentObserver = overviewComponentObserver,
            mainExecutor = testMainExecutor,
            topTaskTracker = topTaskTracker,
        )
}
