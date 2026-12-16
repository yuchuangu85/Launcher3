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

import android.graphics.Rect
import android.os.RemoteException
import android.os.UserHandle
import android.view.InsetsState
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.quickstep.HomeVisibilityState.VisibilityChangeListener
import com.android.wm.shell.shared.IHomeTransitionListener
import com.android.wm.shell.shared.IShellTransitions
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class HomeVisibilityStateTest {

    private val transitions: IShellTransitions = mock()
    private val listenerCaptor = argumentCaptor<IHomeTransitionListener>()
    private val mockListener: VisibilityChangeListener = mock()

    private lateinit var homeVisibilityState: HomeVisibilityState

    @Before
    fun setUp() {
        homeVisibilityState = HomeVisibilityState()
    }

    private fun initAndGetCapturedListener(): IHomeTransitionListener {
        homeVisibilityState.init(transitions)
        verify(transitions)
            .setHomeTransitionListener(listenerCaptor.capture(), eq(UserHandle.myUserId()))
        return listenerCaptor.firstValue
    }

    private fun flushMainExecutor() {
        MAIN_EXECUTOR.submit {}.get()
    }

    @Test
    fun defaultState() {
        assertThat(homeVisibilityState.isHomeVisible).isTrue()
        assertThat(homeVisibilityState.isHomeBehindDesktop).isFalse()
        assertThat(homeVisibilityState.navbarInsetPosition).isEqualTo(0)
    }

    @Test
    fun init_nullTransitions_doesNotThrow() {
        homeVisibilityState.init(null)
    }

    @Test
    fun init_remoteException_handledGracefully() {
        whenever(transitions.setHomeTransitionListener(any(), any()))
            .thenThrow(RemoteException("test"))
        homeVisibilityState.init(transitions)
    }

    @Test
    fun onHomeVisibilityChanged_visibilityChanged_notifiesListeners() {
        val transitionListener = initAndGetCapturedListener()
        homeVisibilityState.addListener(mockListener)

        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ false,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ true,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        assertThat(homeVisibilityState.isHomeVisible).isFalse()
        assertThat(homeVisibilityState.isHomeBehindDesktop).isTrue()
        verify(mockListener).onHomeVisibilityChanged(eq(false), eq(false), eq(true), eq(true))
    }

    @Test
    fun onHomeVisibilityChanged_skipHomeRevealAnimationFalse_propagatesToListener() {
        val transitionListener = initAndGetCapturedListener()
        homeVisibilityState.addListener(mockListener)

        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ false,
            /* keyguardGoingAwayOrWaking = */ true,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        assertThat(homeVisibilityState.isHomeVisible).isFalse()
        assertThat(homeVisibilityState.isHomeBehindDesktop).isFalse()
        verify(mockListener).onHomeVisibilityChanged(eq(false), eq(true), eq(false), eq(false))
    }

    @Test
    fun onHomeVisibilityChanged_visibilityUnchanged_doesNotNotifyIfHandleDesktopChangesFalse() {
        val transitionListener = initAndGetCapturedListener()
        whenever(mockListener.handleDesktopVisibilityOnlyChanges()).thenReturn(false)
        homeVisibilityState.addListener(mockListener)

        // isHomeVisible is initially true; send isVisible = true
        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ true,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        verify(mockListener, never()).onHomeVisibilityChanged(any(), any(), any(), any())
    }

    @Test
    fun onHomeVisibilityChanged_visibilityUnchanged_notifiesIfHandleDesktopChangesTrue() {
        val transitionListener = initAndGetCapturedListener()
        whenever(mockListener.handleDesktopVisibilityOnlyChanges()).thenReturn(true)
        homeVisibilityState.addListener(mockListener)

        // isHomeVisible is initially true; send isVisible = true
        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ true,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ true,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        verify(mockListener).onHomeVisibilityChanged(eq(true), eq(false), eq(true), eq(true))
    }

    @Test
    fun removeListener_noLongerNotified() {
        val transitionListener = initAndGetCapturedListener()
        homeVisibilityState.addListener(mockListener)
        homeVisibilityState.removeListener(mockListener)

        transitionListener.onHomeVisibilityChanged(
            /* isVisible = */ false,
            /* keyguardGoingAwayOrWaking = */ false,
            /* behindDesktop = */ false,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        verify(mockListener, never()).onHomeVisibilityChanged(any(), any(), any(), any())
    }

    @Test
    fun onDisplayInsetsChanged_updatesNavbarInsetPosition() {
        val transitionListener = initAndGetCapturedListener()
        val insetsState = InsetsState()
        val displayFrame = Rect(0, 0, 1080, 2400)
        insetsState.displayFrame = displayFrame

        transitionListener.onDisplayInsetsChanged(insetsState)

        assertThat(homeVisibilityState.navbarInsetPosition).isEqualTo(2400)
    }

    @Test
    fun toString_returnsExpectedFormat() {
        assertThat(homeVisibilityState.toString())
            .isEqualTo("{HomeVisibilityState isHomeVisible=true}")
    }
}
