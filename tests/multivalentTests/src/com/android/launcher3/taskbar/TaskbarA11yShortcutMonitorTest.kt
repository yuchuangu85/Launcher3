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

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarA11yShortcutMonitorTest {

    private val accessibilityManager = mock<AccessibilityManager>()
    private val contentResolver = mock<ContentResolver>()
    private val context =
        mock<Context> {
            on { getSystemService(AccessibilityManager::class.java) } doReturn accessibilityManager
            on { contentResolver } doReturn this@TaskbarA11yShortcutMonitorTest.contentResolver
        }

    private val observerCaptor = argumentCaptor<ContentObserver>()
    private var changeCount = 0
    private val onChange: () -> Unit = { changeCount++ }

    private lateinit var monitor: TaskbarA11yShortcutMonitor
    private val settingUri = Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_BUTTON_TARGETS)

    @Before
    fun setUp() {
        changeCount = 0
        monitor = TaskbarA11yShortcutMonitor(context, onChange)
        verify(contentResolver)
            .registerContentObserver(eq(settingUri), eq(false), observerCaptor.capture())
    }

    @Test
    fun init_registersObserver() {
        verify(contentResolver)
            .registerContentObserver(eq(settingUri), eq(false), eq(observerCaptor.firstValue))
    }

    @Test
    fun hasMultipleA11yShortcuts_lessThanTwoTargets_returnsFalse() {
        whenever(accessibilityManager.getAccessibilityShortcutTargets(UserShortcutType.SOFTWARE))
            .thenReturn(listOf("target1"))

        assertThat(monitor.hasMultipleA11yShortcuts()).isFalse()
    }

    @Test
    fun hasMultipleA11yShortcuts_twoTargets_returnsTrue() {
        whenever(accessibilityManager.getAccessibilityShortcutTargets(UserShortcutType.SOFTWARE))
            .thenReturn(listOf("target1", "target2"))

        assertThat(monitor.hasMultipleA11yShortcuts()).isTrue()
    }

    @Test
    fun hasMultipleA11yShortcuts_moreThanTwoTargets_returnsTrue() {
        whenever(accessibilityManager.getAccessibilityShortcutTargets(UserShortcutType.SOFTWARE))
            .thenReturn(listOf("target1", "target2", "target3"))

        assertThat(monitor.hasMultipleA11yShortcuts()).isTrue()
    }

    @Test
    fun hasMultipleA11yShortcuts_emptyTargets_returnsFalse() {
        whenever(accessibilityManager.getAccessibilityShortcutTargets(UserShortcutType.SOFTWARE))
            .thenReturn(emptyList())

        assertThat(monitor.hasMultipleA11yShortcuts()).isFalse()
    }

    @Test
    fun settingChanged_triggersCallback() {
        assertThat(changeCount).isEqualTo(0)

        observerCaptor.firstValue.onChange(false, settingUri)

        assertThat(changeCount).isEqualTo(1)
    }

    @Test
    fun destroy_unregistersObserver() {
        monitor.destroy()

        verify(contentResolver).unregisterContentObserver(eq(observerCaptor.firstValue))
    }
}
