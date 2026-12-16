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

package com.android.launcher3

import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.Display
import android.view.View
import android.view.Window
import android.view.accessibility.AccessibilityManager
import androidx.test.annotation.UiThreadTest
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_FALLBACK_REVEAL_ANIMATION
import com.android.launcher3.LauncherState.ALL_APPS
import com.android.launcher3.LauncherState.NORMAL
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.deviceprofile.WorkspaceProfile
import com.android.launcher3.dragndrop.DragLayer
import com.android.launcher3.statemanager.StateManager
import com.android.launcher3.statemanager.StateManager.AtomicAnimationFactory
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.LauncherMultivalentJUnit.Companion.isRunningInRobolectric
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.mutatedComponentBuilder
import com.android.quickstep.HomeVisibilityState
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.TaskViewUtils
import com.android.quickstep.util.binder.OneWayBinderList
import com.android.quickstep.views.RecentsView
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.wm.shell.startingsurface.IStartingWindowListener
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.doCallRealMethod
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@UiThreadTest
@SmallTest
@RunWith(LauncherMultivalentJUnit::class)
@MutatedComponent(target = LauncherAppComponent::class)
class QuickstepTransitionManagerTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val mockitoRule: MockitoRule = MockitoJUnit.rule()
    @get:Rule(order = 2) val appContext = SandboxApplication()

    @BindValue @Mock lateinit var systemUiProxy: SystemUiProxy
    @BindValue @Mock lateinit var taskViewUtils: TaskViewUtils

    @Mock lateinit var launcher: QuickstepLauncher
    private lateinit var stateManager: StateManager<LauncherState, Launcher>
    @Mock lateinit var dragLayer: DragLayer
    @Mock lateinit var deviceProfile: DeviceProfile
    @Mock lateinit var resources: Resources
    @Mock lateinit var window: Window
    @Mock lateinit var decorView: View
    @Mock lateinit var display: Display
    @Mock lateinit var packageManager: PackageManager

    private val homeVisibilityState = HomeVisibilityState()
    private val startingWindowListeners =
        OneWayBinderList(IStartingWindowListener.Stub::asInterface)
    private lateinit var transitionManager: QuickstepTransitionManager

    @Before
    fun setUp() {
        doReturn(startingWindowListeners).whenever(systemUiProxy).startingWindowListeners
        doReturn(homeVisibilityState).whenever(systemUiProxy).homeVisibilityState
        appContext.initDaggerComponent(mutatedComponentBuilder())

        doReturn(appContext).whenever(launcher).applicationContext
        doReturn(AtomicAnimationFactory<LauncherState>(0))
            .whenever(launcher)
            .createAtomicAnimationFactory()
        stateManager = StateManager(launcher, NORMAL)
        doReturn(stateManager).whenever(launcher).stateManager
        // StatefulContainer.isInState is an unoverridden Java default interface method: on ART
        // (Dexmaker), it is not proxied by Mockito and already runs the real method, whereas on
        // Robolectric (ByteBuddy), it is proxied and returns false unless configured to call the
        // real method.
        if (isRunningInRobolectric) {
            doCallRealMethod().whenever(launcher).isInState(any())
        }
        doReturn(dragLayer).whenever(launcher).dragLayer
        doReturn(deviceProfile).whenever(launcher).deviceProfile
        doReturn(appContext.resources).whenever(launcher).resources
        doReturn(appContext.theme).whenever(launcher).theme
        doReturn(appContext.packageManager).whenever(launcher).packageManager
        doReturn(window).whenever(launcher).window
        doReturn(decorView).whenever(window).decorView
        val realDisplay =
            appContext.display
                ?: appContext
                    .getSystemService(DisplayManager::class.java)
                    .getDisplay(Display.DEFAULT_DISPLAY)
        doReturn(realDisplay).whenever(launcher).display
        doReturn(realDisplay).whenever(launcher).displayNoVerify
        doReturn(mock<AccessibilityManager>())
            .whenever(launcher)
            .getSystemService(Context.ACCESSIBILITY_SERVICE)
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun homeVisibilityChangeListener_handleDesktopVisibilityOnlyChanges_returnsFalse() {
        transitionManager = QuickstepTransitionManager(launcher)
        val listener = transitionManager.mHomeVisibilityChangeListener

        assertThat(listener.handleDesktopVisibilityOnlyChanges()).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun onHomeVisibilityChanged_whenSkipHomeRevealAnimationTrue_doesNotStartRevealAnimation() {
        transitionManager = QuickstepTransitionManager(launcher)
        val listener = transitionManager.mHomeVisibilityChangeListener

        listener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ true,
        )

        assertThat(transitionManager.mIsLauncherAnimating).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun onHomeVisibilityChanged_whenNotVisible_doesNotStartRevealAnimation() {
        transitionManager = QuickstepTransitionManager(launcher)
        val listener = transitionManager.mHomeVisibilityChangeListener

        listener.onHomeVisibilityChanged(
            /* isVisible = */ false,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )

        assertThat(transitionManager.mIsLauncherAnimating).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun onHomeVisibilityChanged_whenKeyguardGoingAwayOrWaking_doesNotStartRevealAnimation() {
        transitionManager = QuickstepTransitionManager(launcher)
        val listener = transitionManager.mHomeVisibilityChangeListener

        listener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ true,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )

        assertThat(transitionManager.mIsLauncherAnimating).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun onHomeVisibilityChanged_whenNotInNormalState_doesNotStartRevealAnimation() {
        stateManager.goToState(ALL_APPS, /* animated= */ false)
        transitionManager = QuickstepTransitionManager(launcher)
        val listener = transitionManager.mHomeVisibilityChangeListener

        listener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )

        assertThat(transitionManager.mIsLauncherAnimating).isFalse()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun onHomeVisibilityChanged_whenAlreadyAnimating_doesNotStartRevealAnimation() {
        transitionManager = QuickstepTransitionManager(launcher)
        transitionManager.mIsLauncherAnimating = true
        val listener = transitionManager.mHomeVisibilityChangeListener

        listener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )

        assertThat(transitionManager.mIsLauncherAnimating).isTrue()
    }

    @Test
    @EnableFlags(FLAG_FALLBACK_REVEAL_ANIMATION)
    fun createWallpaperOpenAnimations_afterFallbackRevealEnds_keepsAllAppsState() {
        val workspace: Workspace<*> = mock()
        val workspaceStateAnim: WorkspaceStateTransitionAnimation = mock()
        val hotseat: Hotseat = mock()
        val recentsView: RecentsView<QuickstepLauncher, LauncherState> = mock()
        val workspaceProfile: WorkspaceProfile = mock()
        val deviceProperties: DeviceProperties = mock()
        doReturn(Rect()).whenever(workspaceProfile).workspacePadding
        doReturn(workspaceProfile).whenever(deviceProfile).workspaceProfile
        doReturn(deviceProperties).whenever(deviceProfile).deviceProperties
        doReturn(workspaceStateAnim).whenever(workspace).stateTransitionAnimation
        doReturn(true).whenever(workspace).isOverlayShown
        doReturn(1f).whenever(workspace).scaleX
        doReturn(workspace).whenever(launcher).workspace
        doReturn(hotseat).whenever(launcher).hotseat
        doReturn(recentsView)
            .whenever(launcher)
            .getOverviewPanel<RecentsView<QuickstepLauncher, LauncherState>>()

        transitionManager = QuickstepTransitionManager(launcher)

        // 1. Trigger a fallback reveal animation while in NORMAL state.
        transitionManager.mHomeVisibilityChangeListener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )

        // 2. Transition Launcher to ALL_APPS (which cancels the running reveal animation).
        stateManager.goToState(ALL_APPS, /* animated= */ false)
        assertThat(stateManager.state).isEqualTo(ALL_APPS)

        // 3. Close an app while Launcher is in ALL_APPS and start the closing transition.
        val backAnimState =
            transitionManager.createWallpaperOpenAnimations(
                /* appTargets = */ emptyArray(),
                /* wallpapers = */ emptyArray(),
                /* nonAppTargets = */ emptyArray(),
                /* startRect = */ RectF(0f, 0f, 100f, 100f),
                /* startWindowCornerRadius = */ 0f,
                /* fromPredictiveBack = */ false,
            )
        backAnimState.start(stateManager)

        assertThat(stateManager.state).isEqualTo(ALL_APPS)
        stateManager.cancelAnimation()
    }
}
