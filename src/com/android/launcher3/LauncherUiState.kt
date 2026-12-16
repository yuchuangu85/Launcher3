/*
 * Copyright (C) 2025 The Android Open Source Project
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

import com.android.launcher3.util.MutableListenableRef

/** Expose Launcher Ui State to Taskbar. */
class LauncherUiState {

    private val _deviceProfileRef = MutableListenableRef<DeviceProfile?>(null)
    private val _isTopResumedActivityRef = MutableListenableRef(false)
    private val _isResumedActivityRef = MutableListenableRef(false)
    private val _taskbarAlignmentChannelAlphaRef = MutableListenableRef(0f)

    @Volatile private var _activityFlags = 0

    @Volatile var launcherState: LauncherState = LauncherState.NORMAL
    @Volatile var isOverlayShown = false
    @Volatile var isTaskbarStashedInApp = false

    val splitScreenUiState = SplitScreenUiState()
    val deviceProfileRef = _deviceProfileRef.asListenable()
    val isTopResumedActivityRef = _isTopResumedActivityRef.asListenable()
    val isResumedActivityRef = _isResumedActivityRef.asListenable()
    val taskbarAlignmentChannelAlphaRef = _taskbarAlignmentChannelAlphaRef.asListenable()

    val isResumed: Boolean
        get() = (_activityFlags and BaseActivity.ACTIVITY_STATE_RESUMED) != 0

    fun setDeviceProfile(deviceProfile: DeviceProfile) {
        _deviceProfileRef.diffAndDispatch(deviceProfile)
    }

    fun setActivityFlag(flags: Int) {
        _activityFlags = flags
    }

    fun setIsTopResumedActivity(isTopResumedActivity: Boolean) {
        _isTopResumedActivityRef.diffAndDispatch(isTopResumedActivity)
    }

    fun setIsResumedActivity(isResumedActivity: Boolean) {
        _isResumedActivityRef.diffAndDispatch(isResumedActivity)
    }

    fun setTaskbarAlignmentChannelAlpha(alpha: Float) {
        _taskbarAlignmentChannelAlphaRef.diffAndDispatch(alpha)
    }

    private fun <T> MutableListenableRef<T>.diffAndDispatch(newValue: T) {
        if (value != newValue) {
            dispatchValue(newValue)
        }
    }
}
