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

import android.content.Context
import android.hardware.input.InputManager
import android.view.InputDevice
import android.view.InputDevice.SOURCE_KEYBOARD
import android.view.InputDevice.SOURCE_MOUSE
import android.view.InputDevice.SOURCE_TOUCHSCREEN
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class TaskbarInputDeviceMonitorTest {

    private val inputManager = mock<InputManager>()
    private val context =
        mock<Context> { on { getSystemService(InputManager::class.java) } doReturn inputManager }

    private val listenerCaptor = argumentCaptor<InputManager.InputDeviceListener>()
    private val stateChanges = mutableListOf<Boolean>()
    private val onStateChanged: (Boolean) -> Unit = { stateChanges.add(it) }

    private lateinit var monitor: TaskbarInputDeviceMonitor

    @Before
    fun setUp() {
        stateChanges.clear()
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf())
        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)
        verify(inputManager).registerInputDeviceListener(listenerCaptor.capture(), any())
    }

    @Test
    fun init_noDevices_reportsFalse() {
        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
        assertThat(stateChanges).isEmpty()
    }

    @Test
    fun init_withPointerConnected_reportsTrue() {
        monitor.destroy() // Clean up setup monitor

        mockDevice(1, enabled = true, source = SOURCE_MOUSE)
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)

        assertThat(monitor.isKeyboardOrPointerConnected).isTrue()
        assertThat(stateChanges).isEmpty()
    }

    @Test
    fun init_withPhysicalKeyboardConnected_reportsTrue() {
        monitor.destroy()

        mockDevice(
            1,
            enabled = true,
            source = SOURCE_KEYBOARD,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
        )
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)

        assertThat(monitor.isKeyboardOrPointerConnected).isTrue()
    }

    @Test
    fun init_withVirtualKeyboardConnected_reportsFalse() {
        monitor.destroy()

        mockDevice(
            1,
            enabled = true,
            source = SOURCE_KEYBOARD,
            virtual = true,
            keyboardType = InputDevice.KEYBOARD_TYPE_ALPHABETIC,
        )
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)

        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
    }

    @Test
    fun init_withNonAlphabeticKeyboardConnected_reportsFalse() {
        monitor.destroy()

        mockDevice(
            1,
            enabled = true,
            source = SOURCE_KEYBOARD,
            keyboardType = InputDevice.KEYBOARD_TYPE_NON_ALPHABETIC,
        )
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)

        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
    }

    @Test
    fun deviceAdded_pointer_triggersCallbackWithTrue() {
        mockDevice(1, enabled = true, source = SOURCE_MOUSE)
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        listenerCaptor.firstValue.onInputDeviceAdded(1)

        assertThat(monitor.isKeyboardOrPointerConnected).isTrue()
        assertThat(stateChanges).containsExactly(true)
    }

    @Test
    fun deviceAdded_nonRelevantDevice_doesNotTriggerCallback() {
        mockDevice(1, enabled = true, source = SOURCE_TOUCHSCREEN)
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        listenerCaptor.firstValue.onInputDeviceAdded(1)

        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
        assertThat(stateChanges).isEmpty()
    }

    @Test
    fun deviceRemoved_pointer_triggersCallbackWithFalse() {
        monitor.destroy()

        mockDevice(1, enabled = true, source = SOURCE_MOUSE)
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        val newListenerCaptor = argumentCaptor<InputManager.InputDeviceListener>()
        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)
        verify(inputManager, times(2))
            .registerInputDeviceListener(newListenerCaptor.capture(), any())

        assertThat(monitor.isKeyboardOrPointerConnected).isTrue()

        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf())
        whenever(inputManager.getInputDevice(1)).thenReturn(null)

        newListenerCaptor.lastValue.onInputDeviceRemoved(1)

        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
        assertThat(stateChanges).containsExactly(false)
    }

    @Test
    fun deviceChanged_disabledPointer_triggersCallbackWithFalse() {
        monitor.destroy()

        mockDevice(1, enabled = true, source = SOURCE_MOUSE)
        whenever(inputManager.inputDeviceIds).thenReturn(intArrayOf(1))

        val newListenerCaptor = argumentCaptor<InputManager.InputDeviceListener>()
        monitor = TaskbarInputDeviceMonitor(context, onStateChanged)
        verify(inputManager, times(2))
            .registerInputDeviceListener(newListenerCaptor.capture(), any())

        assertThat(monitor.isKeyboardOrPointerConnected).isTrue()

        // Disable the device by mocking it again with enabled = false
        mockDevice(1, enabled = false, source = SOURCE_MOUSE)

        newListenerCaptor.lastValue.onInputDeviceChanged(1)

        assertThat(monitor.isKeyboardOrPointerConnected).isFalse()
        assertThat(stateChanges).containsExactly(false)
    }

    @Test
    fun destroy_unregistersListener() {
        monitor.destroy()
        verify(inputManager).unregisterInputDeviceListener(eq(listenerCaptor.firstValue))
    }

    private fun mockDevice(
        id: Int,
        enabled: Boolean,
        source: Int,
        virtual: Boolean = false,
        keyboardType: Int = InputDevice.KEYBOARD_TYPE_NONE,
    ): InputDevice {
        val deviceId = if (virtual) -java.lang.Math.abs(id) else id
        val device =
            InputDevice.Builder()
                .setId(deviceId)
                .setEnabled(enabled)
                .setSources(source)
                .setKeyboardType(keyboardType)
                .build()
        whenever(inputManager.getInputDevice(id)).thenReturn(device)
        whenever(inputManager.getInputDevice(deviceId)).thenReturn(device)
        return device
    }
}
