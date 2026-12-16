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

package com.android.quickstep.util

import android.content.Context
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.provider.Settings
import android.view.Display
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.NavigationMode
import com.android.window.flags.Flags
import com.android.wm.shell.shared.desktopmode.DesktopState
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class SystemWindowManagerProxyTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private val desktopState: DesktopState = mock()

    @Test
    @DisableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagDisabled_returnsSuper() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.THREE_BUTTONS)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_defaultDisplay_returnsSuper() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = Display.DEFAULT_DISPLAY)

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.NO_BUTTON)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_externalDisplay_trackpadConnected_returnsNoButton() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.NO_BUTTON)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_externalDisplay_trackpadDisconnected_returnsThreeButtons() {
        val mockTrackpadList = setUpMockTrackpad(connected = false)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.THREE_BUTTONS)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_externalDisplay_settingNever_returnsNoButton() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)
        Settings.Secure.putInt(
            mockContext.contentResolver,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE_NEVER,
        )

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.NO_BUTTON)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_externalDisplay_settingAlways_returnsThreeButtons() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)
        Settings.Secure.putInt(
            mockContext.contentResolver,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE_ALWAYS,
        )

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.THREE_BUTTONS)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_3BUTTON_NAV_ON_EXTERNAL_DISPLAY)
    fun systemWindowManagerProxy_getNavigationMode_flagEnabled_externalDisplay_settingAuto_returnsTrackpadMode() {
        val mockTrackpadList = setUpMockTrackpad(connected = true)
        val proxy = SystemWindowManagerProxy(desktopState, mockTrackpadList)
        val mockContext = setUpMockContextWithDisplay(displayId = 10)
        Settings.Secure.putInt(
            mockContext.contentResolver,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE_AUTO,
        )

        val mode = proxy.getNavigationMode(mockContext)
        assertThat(mode).isEqualTo(NavigationMode.NO_BUTTON)
    }

    private fun setUpMockTrackpad(connected: Boolean): ActiveTrackpadList {
        val mockTrackpadList: ActiveTrackpadList = mock()
        val trackpadConnectedRef: ListenableRef<Boolean> = mock()
        whenever(trackpadConnectedRef.value).doReturn(connected)
        whenever(mockTrackpadList.connected).doReturn(trackpadConnectedRef)
        return mockTrackpadList
    }

    private fun setUpMockContextWithDisplay(displayId: Int, gesturalMode: Boolean = true): Context {
        val mockContext: Context = mock()
        val mockDisplay: Display = mock()
        whenever(mockDisplay.displayId).doReturn(displayId)
        whenever(mockContext.display).doReturn(mockDisplay)
        val mockResources: android.content.res.Resources = mock()
        whenever(mockContext.resources).doReturn(mockResources)
        val contentResolver = ApplicationProvider.getApplicationContext<Context>().contentResolver
        whenever(mockContext.contentResolver).doReturn(contentResolver)
        Settings.Secure.putInt(
            contentResolver,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE,
            Settings.Secure.EXTERNAL_DISPLAY_NAVBAR_MODE_AUTO,
        )

        return mockContext
    }
}
