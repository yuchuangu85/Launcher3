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

package com.google.android.msdl.domain

import android.os.Vibrator
import android.os.multisensory.MultisensoryManager
import com.google.android.msdl.data.model.MSDLToken
import com.google.android.msdl.logging.MSDLEvent
import java.util.concurrent.Executor
import java.util.concurrent.Executors

class PlatformMultisensoryDelegate
@JvmOverloads
constructor(
    multisensoryManager: MultisensoryManager,
    vibrator: Vibrator,
    executor: Executor = Executors.newSingleThreadExecutor(),
) : MultisensoryDelegate(multisensoryManager, vibrator, executor) {

    override fun playToken(token: MSDLToken, properties: InteractionProperties?) {
        if (properties is InteractionProperties.DynamicVibrationScale) {
            playDynamicHaptics(token, properties)
        } else {
            val withAudio =
                if (properties is InteractionProperties.SoundControlProperties) {
                    properties.playAudio
                } else {
                    true
                }
            executor.execute {
                multisensoryManager.playToken(
                    token.toMultisensoryTokenConstant(),
                    withAudio,
                    /* vibrationAttributes= */ properties?.vibrationAttributes,
                )
            }
            logger.addEvent(MSDLEvent(token, properties))
        }
    }
}
