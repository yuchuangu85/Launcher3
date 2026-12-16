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

package com.android.app.tracing

public object TrackGroupUtils {
    public const val DELIMITER: String = "##"

    /**
     * Returns the legacy track name by joining the group and track name with the legacy delimiter
     * "##".
     */
    @JvmStatic
    public fun getLegacyTrackName(trackName: String, trackGroup: String?): String {
        return if (trackGroup != null) "$trackGroup$DELIMITER$trackName" else trackName
    }

    /** Deprecated version. Use [getLegacyTrackName] instead, noting the swapped argument order. */
    @JvmStatic
    @Deprecated("Use getLegacyTrackName instead")
    public fun trackGroup(groupName: String, trackName: String): String {
        return getLegacyTrackName(trackName, groupName)
    }
}
