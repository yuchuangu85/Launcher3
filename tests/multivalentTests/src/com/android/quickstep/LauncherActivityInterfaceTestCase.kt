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

import android.animation.Animator.AnimatorListener
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.Display.DEFAULT_DISPLAY
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.app.displaylib.PerDisplayRepository
import com.android.launcher3.Flags.FLAG_ENABLE_HOME_AS_DEFAULT_DESK_FOR_RECENTS
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.ContextTracker.ActivityTracker
import com.android.wm.shell.shared.desktopmode.FakeDesktopState
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class LauncherActivityInterfaceTestCase :
    BaseContainerInterfaceTestCase<
        LauncherState,
        Launcher,
        LauncherActivityInterface,
        ActivityTracker<Launcher>,
    >() {

    @get:Rule val setFlagsRule = SetFlagsRule(SetFlagsRule.DefaultInitValueType.DEVICE_DEFAULT)

    private val fakeDesktopState = FakeDesktopState()
    private val mockTaskAnimationManagerRepo = mock<PerDisplayRepository<TaskAnimationManager>>()
    private val activityTracker = ActivityTracker<Launcher>()
    private val mockLauncher = mock<QuickstepLauncher>()
    private val mockStateManager = mock<StateManager<LauncherState, Launcher>>()
    private val mockTopTaskTracker = mock<TopTaskTracker>()
    private val mockSystemUiProxy = mock<SystemUiProxy>()
    private val mockDesktopVisibilityController = mock<DesktopVisibilityController>()
    private val mockCachedTaskInfo = mock<TopTaskTracker.CachedTaskInfo>()

    override fun createContainerInterface(displayId: Int) =
        LauncherActivityInterface(
            fakeDesktopState,
            mockTopTaskTracker,
            mockSystemUiProxy,
            mockTaskAnimationManagerRepo,
            mockDesktopVisibilityController,
            activityTracker,
        )

    override fun getContainer(displayId: Int) = mockLauncher

    override fun getContainerStateManager() = mockStateManager

    override fun getContextTracker(displayId: Int) = activityTracker

    override fun getOverviewState(): LauncherState = LauncherState.OVERVIEW

    override fun getHiddenOverviewState(): LauncherState = LauncherState.NORMAL

    override fun setUp() {
        super.setUp()
        whenever(mockTaskAnimationManagerRepo[DEFAULT_DISPLAY]).thenReturn(mock())

        whenever(mockLauncher.isStarted).thenReturn(true)
        whenever(mockLauncher.hasBeenResumed()).thenReturn(true)
        whenever(mockLauncher.displayId).thenReturn(DEFAULT_DISPLAY)
        whenever(mockLauncher.overlayManager).thenReturn(mock())

        whenever(mockTopTaskTracker.getCachedTopTask(any(), any())).thenReturn(mockCachedTaskInfo)
        whenever(mockSystemUiProxy.homeVisibilityState).thenReturn(mock())
    }

    override fun setupContainer(isContainerCreated: Boolean, displayId: Int) {
        setupContainerAndDesktop(
            isContainerCreated,
            displayId,
            isTopTaskDesktop = false,
            isInDesktopMode = false,
        )
    }

    private fun setupContainerAndDesktop(
        isContainerCreated: Boolean = true,
        displayId: Int = DEFAULT_DISPLAY,
        isTopTaskDesktop: Boolean = false,
        isInDesktopMode: Boolean = false,
    ) {
        super.setupContainer(isContainerCreated, displayId)

        whenever(mockCachedTaskInfo.isDesktopTask()).thenReturn(isTopTaskDesktop)
        whenever(mockDesktopVisibilityController.isInDesktopMode(displayId))
            .thenReturn(isInDesktopMode)
    }

    @Test
    fun switchToRecents_launcherNotVisible_returnsFalse() {
        setupContainer(isContainerCreated = false)

        val result = containerInterface.switchToRecentsIfLauncherIsVisible(null)

        assertThat(result).isFalse()
        verify(getContainerStateManager(), never())
            .goToState(any(), any<Boolean>(), anyOrNull<AnimatorListener>())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_AS_DEFAULT_DESK_FOR_RECENTS)
    fun switchToRecents_flagEnabled_isDesktopTask_returnsFalse() {
        setupContainerAndDesktop(isContainerCreated = true, isTopTaskDesktop = true)

        val result = containerInterface.switchToRecentsIfLauncherIsVisible(null)

        assertThat(result).isFalse()
        verify(getContainerStateManager(), never())
            .goToState(any(), any<Boolean>(), anyOrNull<AnimatorListener>())
    }

    @Test
    @DisableFlags(FLAG_ENABLE_HOME_AS_DEFAULT_DESK_FOR_RECENTS)
    fun switchToRecents_flagDisabled_inDesktopMode_returnsFalse() {
        setupContainerAndDesktop(isContainerCreated = true, isInDesktopMode = true)

        val result = containerInterface.switchToRecentsIfLauncherIsVisible(null)

        assertThat(result).isFalse()
        verify(getContainerStateManager(), never())
            .goToState(any(), any<Boolean>(), anyOrNull<AnimatorListener>())
    }

    @Test
    @DisableFlags(FLAG_ENABLE_HOME_AS_DEFAULT_DESK_FOR_RECENTS)
    fun switchToRecents_flagDisabled_notInDesktopMode_returnsTrue() {
        setupContainerAndDesktop(isContainerCreated = true, isInDesktopMode = false)

        val result = containerInterface.switchToRecentsIfLauncherIsVisible(null)

        assertThat(result).isTrue()
        verify(getContainerStateManager())
            .goToState(any(), any<Boolean>(), anyOrNull<AnimatorListener>())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_HOME_AS_DEFAULT_DESK_FOR_RECENTS)
    fun switchToRecents_flagEnabled_notDesktopTask_returnsTrue() {
        setupContainerAndDesktop(isContainerCreated = true, isTopTaskDesktop = false)

        val result = containerInterface.switchToRecentsIfLauncherIsVisible(null)

        assertThat(result).isTrue()
        verify(getContainerStateManager())
            .goToState(any(), any<Boolean>(), anyOrNull<AnimatorListener>())
    }
}
