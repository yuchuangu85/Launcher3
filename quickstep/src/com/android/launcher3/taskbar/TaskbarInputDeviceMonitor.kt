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
import com.android.launcher3.util.Executors

/**
 * Monitors connected input devices to check if a physical keyboard or pointer device is connected.
 *
 * TODO(b/516832898): Consider making this class a singleton, moving it to util package, matching
 *   the pattern of ActiveTrackpadList (e.g. MutableListenableRef) and injecting it.
 */
class TaskbarInputDeviceMonitor(
    private val context: Context,
    private val onStateChanged: (Boolean) -> Unit,
) : InputManager.InputDeviceListener {

    private val inputManager = context.getSystemService(InputManager::class.java)!!
    private val handler = Executors.getTaskbarUiThread().handler

    var isKeyboardOrPointerConnected: Boolean = false
        private set

    init {
        inputManager.registerInputDeviceListener(this, handler)
        isKeyboardOrPointerConnected = checkCurrentState()
    }

    fun destroy() {
        inputManager.unregisterInputDeviceListener(this)
    }

    override fun onInputDeviceAdded(deviceId: Int) {
        updateState()
    }

    override fun onInputDeviceRemoved(deviceId: Int) {
        updateState()
    }

    override fun onInputDeviceChanged(deviceId: Int) {
        updateState()
    }

    private fun updateState() {
        val newState = checkCurrentState()
        if (newState != isKeyboardOrPointerConnected) {
            isKeyboardOrPointerConnected = newState
            onStateChanged(isKeyboardOrPointerConnected)
        }
    }

    private fun checkCurrentState(): Boolean {
        return inputManager.inputDeviceIds.any { id ->
            val device = inputManager.getInputDevice(id)
            device != null && device.isEnabled && (isPointer(device) || isPhysicalKeyboard(device))
        }
    }

    private fun isPointer(device: InputDevice): Boolean {
        return device.supportsSource(InputDevice.SOURCE_MOUSE) ||
            device.supportsSource(InputDevice.SOURCE_TOUCHPAD)
    }

    private fun isPhysicalKeyboard(device: InputDevice): Boolean {
        return device.supportsSource(InputDevice.SOURCE_KEYBOARD) &&
            !device.isVirtual &&
            device.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
    }
}
