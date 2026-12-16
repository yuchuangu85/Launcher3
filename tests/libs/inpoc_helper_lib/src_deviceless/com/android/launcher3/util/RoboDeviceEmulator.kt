/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.util

import android.platform.uiautomatorhelpers.DeviceHelpers
import com.android.launcher3.util.launcheremulator.LauncherCustomizer
import com.android.launcher3.util.launcheremulator.models.DeviceEmulationData
import com.android.launcher3.util.launcheremulator.models.EmulationParams

object RoboDeviceEmulator {

    /**
     * Helper method to setup emulation. This is called via reflection so that it can run in the
     * test sandbox
     */
    @Throws(Exception::class)
    @JvmStatic
    fun updateDevice(deviceName: String) {
        LauncherCustomizer.applyAll(
            DeviceHelpers.context,
            EmulationParams(DeviceEmulationData.getDevice(deviceName)),
        )
    }
}
