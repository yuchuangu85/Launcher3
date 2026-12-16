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

package com.android.app.displaylib.wireless.domain

import com.android.app.displaylib.wireless.data.WirelessDisplaysRepository
import com.android.app.displaylib.wireless.shared.model.WirelessDisplay
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionResult
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus.CONNECTED
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus.CONNECTING
import com.android.app.displaylib.wireless.shared.model.WirelessDisplaysUiType
import kotlinx.coroutines.flow.StateFlow

class WirelessDisplaysInteractor(private val repository: WirelessDisplaysRepository) {

    val availableWirelessDisplays: StateFlow<List<WirelessDisplay>>
        get() = repository.availableWirelessDisplays

    val isAnyWirelessDisplayConnected: Boolean
        get() = availableWirelessDisplays.value.any { it.connectionStatus == CONNECTED }

    val isAnyWirelessDisplayConnecting: Boolean
        get() = availableWirelessDisplays.value.any { it.connectionStatus == CONNECTING }

    fun registerVisibleUi(type: WirelessDisplaysUiType) {
        repository.registerVisibleUi(type)
    }

    fun unregisterVisibleUi(type: WirelessDisplaysUiType) {
        repository.unregisterVisibleUi(type)
    }

    suspend fun connect(displayId: String): WirelessDisplayConnectionResult {
        return repository.connect(displayId)
    }

    suspend fun disconnect(displayId: String) {
        repository.disconnect(displayId)
    }
}
