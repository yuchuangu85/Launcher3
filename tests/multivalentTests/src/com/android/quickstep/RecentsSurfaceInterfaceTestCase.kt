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

import android.view.View
import android.view.ViewRootImpl
import android.window.InputTransferToken
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry.Companion.createUnsafe
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherRootView
import com.android.launcher3.dagger.PerDisplayCleanupTask
import com.android.launcher3.secondarydisplay.SecondaryDisplayLauncher
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.util.ContextTracker.ActivityTracker
import com.android.quickstep.fallback.RecentsState
import com.android.quickstep.fallback.RecentsState.Companion.DEFAULT
import com.android.quickstep.fallback.RecentsState.Companion.HIDDEN
import com.android.quickstep.window.RecentsSurfaceManager
import com.android.quickstep.window.RecentsSurfaceTracker
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class RecentsSurfaceInterfaceTestCase :
    BaseContainerInterfaceTestCase<
        RecentsState,
        RecentsSurfaceManager,
        RecentsSurfaceInterface,
        RecentsSurfaceTracker,
    >() {

    private val mockRecentsSurfaceTracker = mock<RecentsSurfaceTracker>()
    private val mockWindowManager = mock<RecentsSurfaceManager>()
    private val mockLauncher = mock<Launcher>()
    private val mockStateManager = mock<StateManager<RecentsState, RecentsSurfaceManager>>()
    private val mockTaskAnimationManager = mock<TaskAnimationManager>()
    private val mockCleanupTask = mock<PerDisplayCleanupTask>()
    private val launcherActivityTracker = ActivityTracker<Launcher>()
    private val secondaryDisplayLauncherTracker = ActivityTracker<SecondaryDisplayLauncher>()
    private val secondaryDisplayContainerInterface = createContainerInterface(displayId = 1)

    override fun createContainerInterface(displayId: Int) =
        RecentsSurfaceInterface(
            mockRecentsSurfaceTracker,
            mockTaskAnimationManager,
            launcherActivityTracker,
            secondaryDisplayLauncherTracker,
            mockCleanupTask,
            displayId,
        )

    override fun getContainer(displayId: Int) = mockWindowManager

    override fun getContainerStateManager() = mockStateManager

    override fun getContextTracker(displayId: Int) = mockRecentsSurfaceTracker

    override fun getOverviewState() = DEFAULT

    override fun getHiddenOverviewState() = HIDDEN

    override fun setupContainer(isContainerCreated: Boolean, displayId: Int) {
        super.setupContainer(isContainerCreated, displayId)
        if (isContainerCreated) {
            containerInterface.setRecentsSurfaceManager(getContainer(displayId))
        }
    }

    override fun setUp() {
        super.setUp()
        val lifecycleRegistry = createUnsafe(mockLauncher)
        lifecycleRegistry.currentState = Lifecycle.State.INITIALIZED
        whenever(mockLauncher.lifecycle).thenReturn(lifecycleRegistry)

        val windowManagerLifecycle = createUnsafe(mockWindowManager)
        windowManagerLifecycle.currentState = Lifecycle.State.INITIALIZED
        whenever(mockWindowManager.lifecycle).thenReturn(windowManagerLifecycle)
    }

    @Test
    fun getContainerRef_returnsNullInitialValue() {
        val containerRef = containerInterface.containerRef

        assertThat(containerRef.value).isNull()
        assertThat(containerInterface.createdContainer).isNull()
    }

    @Test
    fun setRecentsSurfaceManager_updatesContainerRefValue() {
        val containerRef = containerInterface.containerRef
        assertThat(containerRef.value).isNull()
        assertThat(containerInterface.createdContainer).isNull()

        containerInterface.setRecentsSurfaceManager(mockWindowManager)
        assertThat(containerRef.value).isSameInstanceAs(mockWindowManager)
        assertThat(containerInterface.createdContainer).isSameInstanceAs(mockWindowManager)
    }

    @Test
    fun getLauncherInputTransferToken_reusesSameInstance_onSecondaryDisplay() {
        val listenableRef = secondaryDisplayContainerInterface.launcherInputTransferToken

        assertThat(listenableRef.value).isNull()
        assertThat(secondaryDisplayContainerInterface.launcherInputTransferToken)
            .isSameInstanceAs(listenableRef)
    }

    @Test
    fun getLauncherInputTransferToken_reusesSameInstance_onPrimaryDisplay() {
        val listenableRef = containerInterface.launcherInputTransferToken

        assertThat(listenableRef.value).isNull()
        assertThat(containerInterface.launcherInputTransferToken).isSameInstanceAs(listenableRef)
    }

    @Test
    fun getLauncherInputTransferToken_withAvailableInputToken_returnsCorrectValue() {
        launcherActivityTracker.handleCreate(mockLauncher)

        val rootView = mock<LauncherRootView>()
        val viewRootImpl = mock<ViewRootImpl>()
        val inputTransferToken = mock<InputTransferToken>()

        whenever(mockLauncher.rootView).thenReturn(rootView)
        whenever(rootView.viewRootImpl).thenReturn(viewRootImpl)
        whenever(rootView.isAttachedToWindow).thenReturn(true)
        whenever(viewRootImpl.inputTransferToken).thenReturn(inputTransferToken)

        val attachStateListener = argumentCaptor<View.OnAttachStateChangeListener>()

        // Create listenableRef with attached root view
        val listenableRef = containerInterface.launcherInputTransferToken
        verify(rootView).addOnAttachStateChangeListener(attachStateListener.capture())
        assertThat(listenableRef.value).isSameInstanceAs(inputTransferToken)

        // Detach root view from window
        attachStateListener.lastValue.onViewDetachedFromWindow(rootView)
        assertThat(listenableRef.value).isNull()

        // Reattach root view from window
        attachStateListener.lastValue.onViewAttachedToWindow(rootView)
        assertThat(listenableRef.value).isSameInstanceAs(inputTransferToken)
    }

    @Test
    fun getLauncherInputTransferToken_afterLauncherCreate_returnsCorrectValue() {
        val rootView = mock<LauncherRootView>()
        val viewRootImpl = mock<ViewRootImpl>()
        val inputTransferToken = mock<InputTransferToken>()

        whenever(mockLauncher.rootView).thenReturn(rootView)
        whenever(rootView.viewRootImpl).thenReturn(viewRootImpl)
        whenever(rootView.isAttachedToWindow).thenReturn(true)
        whenever(viewRootImpl.inputTransferToken).thenReturn(inputTransferToken)

        // Create listenableRef before launcher creation
        val listenableRef = containerInterface.launcherInputTransferToken
        verify(rootView, never()).addOnAttachStateChangeListener(any())
        assertThat(listenableRef.value).isNull()

        // Notify launcher creation
        launcherActivityTracker.handleCreate(mockLauncher)
        assertThat(listenableRef.value).isSameInstanceAs(inputTransferToken)
    }

    @Test
    fun getLauncherInputTransferToken_withDelayedInputToken_returnsCorrectValue() {
        launcherActivityTracker.handleCreate(mockLauncher)

        val rootView = mock<LauncherRootView>()
        val viewRootImpl = mock<ViewRootImpl>()
        val inputTransferToken = mock<InputTransferToken>()
        val attachStateListener = argumentCaptor<View.OnAttachStateChangeListener>()

        whenever(viewRootImpl.inputTransferToken).thenReturn(inputTransferToken)

        // Create ListenableRef with null root view
        val listenableRef = containerInterface.launcherInputTransferToken
        verify(rootView, never()).addOnAttachStateChangeListener(any())
        assertThat(listenableRef.value).isNull()

        // Call init with null ViewRootImpl
        whenever(mockLauncher.rootView).thenReturn(rootView)
        launcherActivityTracker.handleNewIntent(mockLauncher)
        verify(rootView, never()).addOnAttachStateChangeListener(any())
        assertThat(listenableRef.value).isNull()

        // Call init while root view is not attached to window
        whenever(rootView.viewRootImpl).thenReturn(viewRootImpl)
        launcherActivityTracker.handleNewIntent(mockLauncher)
        verify(rootView).addOnAttachStateChangeListener(attachStateListener.capture())
        assertThat(listenableRef.value).isNull()

        // Attach root view to window
        attachStateListener.lastValue.onViewAttachedToWindow(rootView)
        assertThat(listenableRef.value).isSameInstanceAs(inputTransferToken)
    }
}
