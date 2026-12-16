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

package com.android.app.displaylib.wireless.data

import com.android.app.displaylib.wireless.shared.model.WirelessDisplay
import com.android.app.displaylib.wireless.shared.model.WirelessDisplayConnectionResult
import com.android.app.displaylib.wireless.shared.model.WirelessDisplaysUiType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** A placeholder implementation of [WirelessDisplaysRepository] that does nothing. */
class NoOpWirelessDisplaysRepository : WirelessDisplaysRepository {
    override val availableWirelessDisplays: StateFlow<List<WirelessDisplay>> =
        MutableStateFlow(emptyList<WirelessDisplay>()).asStateFlow()

    override fun registerVisibleUi(type: WirelessDisplaysUiType) {}

    override fun unregisterVisibleUi(type: WirelessDisplaysUiType) {}

    override suspend fun connect(displayId: String) = WirelessDisplayConnectionResult.Success

    override suspend fun disconnect(displayId: String) {}
}
