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

import android.view.Display.DEFAULT_DISPLAY
import com.android.launcher3.statemanager.BaseState
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.statemanager.StatefulContainer
import com.android.launcher3.util.ContextTracker
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.mockito.kotlin.whenever

abstract class BaseContainerInterfaceTestCase<
    STATE : BaseState<STATE>,
    CONTAINER : StatefulContainer<STATE>,
    CONTAINER_INTERFACE : BaseContainerInterface<STATE, *>,
    TRACKER : ContextTracker<CONTAINER?>,
> {

    protected lateinit var containerInterface: CONTAINER_INTERFACE

    abstract fun createContainerInterface(displayId: Int = DEFAULT_DISPLAY): CONTAINER_INTERFACE

    abstract fun getContainer(displayId: Int = DEFAULT_DISPLAY): CONTAINER

    abstract fun getContainerStateManager(): StateManager<STATE, CONTAINER>

    abstract fun getContextTracker(displayId: Int = DEFAULT_DISPLAY): TRACKER

    abstract fun getOverviewState(): STATE

    abstract fun getHiddenOverviewState(): STATE

    protected open fun setupContainer(
        isContainerCreated: Boolean = true,
        displayId: Int = DEFAULT_DISPLAY,
    ) {
        if (isContainerCreated) {
            getContextTracker(displayId).handleCreate(getContainer(displayId))
        }
    }

    @Before
    open fun setUp() {
        containerInterface = createContainerInterface()

        val container = getContainer()
        val stateManager = getContainerStateManager()
        whenever(container.stateManager).thenReturn(stateManager)
    }

    @After
    fun tearDown() {
        getContextTracker().onContextDestroyed(getContainer())
    }

    @Test
    fun isInOverview_containerNotCreated_returnsFalse() {
        setupContainer(isContainerCreated = false)

        assertThat(containerInterface.isInOverview()).isFalse()
    }

    @Test
    fun isInOverview_containerCreated_inOverviewState_returnsTrue() {
        setupContainer(isContainerCreated = true)

        val stateManager = getContainerStateManager()
        val overviewState = getOverviewState()
        whenever(stateManager.state).thenReturn(overviewState)

        assertThat(containerInterface.isInOverview()).isTrue()
    }

    @Test
    fun isInOverview_containerCreated_notInOverviewState_returnsFalse() {
        setupContainer(isContainerCreated = true)

        val stateManager = getContainerStateManager()
        val hiddenOverviewState = getHiddenOverviewState()
        whenever(stateManager.state).thenReturn(hiddenOverviewState)

        assertThat(containerInterface.isInOverview()).isFalse()
    }
}
