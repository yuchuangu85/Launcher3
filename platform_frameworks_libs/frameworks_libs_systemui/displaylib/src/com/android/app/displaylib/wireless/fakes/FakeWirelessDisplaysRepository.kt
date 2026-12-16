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

package com.android.app.displaylib.wireless.fakes

import com.android.app.displaylib.wireless.data.WirelessDisplaysRepository
import com.android.app.displaylib.wireless.shared.model.WirelessDisplay
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionResult
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionResult.Failure
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionResult.Success
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus.CONNECTED
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus.CONNECTING
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionStatus.DISCONNECTED
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayType
import com.android.app.displaylib.wireless.shared.model.WirelessDisplaysUiType
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class FakeWirelessDisplaysRepository(
    private val coroutineScope: CoroutineScope,
    private val devices: List<WirelessDisplay> = allFakeDevices,
    private val activeScanDelay: Duration = 1.5.seconds,
    private val connectionDelay: Duration = 1.seconds,
) : WirelessDisplaysRepository {

    var forceConnectionFailures = false

    override val availableWirelessDisplays: MutableStateFlow<List<WirelessDisplay>> =
        MutableStateFlow(emptyList())

    /** Helper property for tests to easily read or set the list of available devices. */
    var fakeAvailableDisplays: List<WirelessDisplay>
        get() = availableWirelessDisplays.value
        set(value) {
            availableWirelessDisplays.value = value
        }

    val visibleUiTypes = mutableListOf<WirelessDisplaysUiType>()

    override fun registerVisibleUi(type: WirelessDisplaysUiType) {
        visibleUiTypes += type

        // We only perform an active scan for "FULL" ui types
        if (type == WirelessDisplaysUiType.FULL && availableWirelessDisplays.value.isEmpty()) {
            coroutineScope.launch {
                delay(activeScanDelay)
                availableWirelessDisplays.value = devices
            }
        }
    }

    override fun unregisterVisibleUi(type: WirelessDisplaysUiType) {
        visibleUiTypes -= type
    }

    override suspend fun connect(displayId: String): WirelessDisplayConnectionResult {
        if (!availableWirelessDisplays.value.any { it.id == displayId }) {
            return Failure("Display with id $displayId not found")
        }
        setConnectionStatus(displayId, CONNECTING)
        delay(connectionDelay)
        if (forceConnectionFailures) {
            setConnectionStatus(displayId, DISCONNECTED)
            return Failure("Connection forced to fail")
        }
        setConnectionStatus(displayId, CONNECTED)
        return Success
    }

    override suspend fun disconnect(displayId: String) {
        setConnectionStatus(displayId, DISCONNECTED)
    }

    private fun setConnectionStatus(
        displayId: String,
        connectionStatus: WirelessDisplayConnectionStatus,
    ) {
        availableWirelessDisplays.value =
            availableWirelessDisplays.value.map {
                if (it.id == displayId) {
                    it.copy(connectionStatus = connectionStatus)
                } else {
                    it
                }
            }
    }

    companion object {
        val fakeTv =
            WirelessDisplay(
                id = "fake_tv_id",
                name = "Living Room TV",
                connectionStatus = DISCONNECTED,
                type = WirelessDisplayType.TV,
                isSuggested = true,
            )
        val fakeTablet =
            WirelessDisplay(
                id = "fake_tablet_id",
                name = "Kitchen Tablet",
                connectionStatus = DISCONNECTED,
                type = WirelessDisplayType.ANDROID_TABLET,
                isSuggested = true,
            )
        val fakeLaptop =
            WirelessDisplay(
                id = "fake_laptop_id",
                name = "Office Laptop",
                connectionStatus = DISCONNECTED,
                type = WirelessDisplayType.ANDROID_LAPTOP,
                isSuggested = false,
            )
        val fakeUnknown =
            WirelessDisplay(
                id = "fake_unknown_id",
                name = "Other Display",
                connectionStatus = DISCONNECTED,
                type = WirelessDisplayType.UNKNOWN,
                isSuggested = false,
            )

        val allFakeDevices = listOf(fakeTv, fakeTablet, fakeLaptop, fakeUnknown)
    }
}
