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

package com.android.launcher3.organizer.data.repository

import android.content.Context
import com.android.launcher3.DeviceProfile
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.organizer.OrganizerScope
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Repository for observing [DeviceProfile] changes in the Organizer. */
@OrganizerScope
class DeviceProfileRepository @Inject constructor(private val idp: InvariantDeviceProfile) {
    private val _deviceProfile = MutableStateFlow<DeviceProfile?>(null)
    val deviceProfile = _deviceProfile.asStateFlow()

    /** Updates the repository with the latest [DeviceProfile] derived from the given [Context]. */
    fun update(context: Context) {
        _deviceProfile.value = idp.getDeviceProfile(context)
    }
}
