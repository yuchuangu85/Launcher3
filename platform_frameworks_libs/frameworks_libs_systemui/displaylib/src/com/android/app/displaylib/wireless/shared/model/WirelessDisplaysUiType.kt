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

package com.android.app.displaylib.wireless.shared.model

enum class WirelessDisplaysUiType {
    /**
     * A minimal UI that only needs to know about current connections, if they exist. (e.g. QS Tile,
     * Status Indicator).
     */
    MINIMAL,
    /**
     * A full UI that needs to know about all available wireless displays, even not connected ones.
     * (e.g. devices list).
     */
    FULL,
}
