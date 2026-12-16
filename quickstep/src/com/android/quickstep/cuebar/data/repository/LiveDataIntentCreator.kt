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

package com.android.quickstep.cuebar.data.repository

import android.content.Intent
import android.os.Bundle
import javax.inject.Inject

/** Interface for creating an Intent to request live data updates. */
interface LiveDataIntentCreator {
    /**
     * Creates the intent to broadcast for Live Data updates.
     *
     * @param liveDataQueryBundle The bundle containing the data required to build the intent.
     * @param hintId The ContentHint.hintId of the RichCardHint used in RichCard.
     * @return A fully formed Intent to be broadcasted, or null if creation fails.
     */
    fun createLiveDataIntent(liveDataQueryBundle: Bundle, hintId: String): Intent?

    class Default @Inject constructor() : LiveDataIntentCreator {
        override fun createLiveDataIntent(liveDataQueryBundle: Bundle, hintId: String): Intent? =
            null
    }
}
