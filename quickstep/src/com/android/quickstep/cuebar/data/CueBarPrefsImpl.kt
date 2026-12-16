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

package com.android.quickstep.cuebar.data

import com.android.cuebar.data.CueBarPrefs
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.ListenableStream
import com.android.launcher3.util.MutableListenableStream
import com.android.launcher3.util.OnboardingPrefs
import com.android.launcher3.util.SafeCloseable
import javax.inject.Inject

@LauncherAppSingleton
class CueBarPrefsImpl @Inject constructor(
    private val launcherPrefs: LauncherPrefs,
    daggerSingletonTracker: DaggerSingletonTracker,
) : CueBarPrefs {
    private val firstTimeKey = OnboardingPrefs.AMBIENT_CUE_FIRST_TIME_SHOWN_AT
    private val longPressKey = OnboardingPrefs.AMBIENT_CUE_LONG_PRESS_SEEN
    private val _changes = MutableListenableStream<String>()

    override var firstTimeShownAt: Long
        get() = launcherPrefs.get(firstTimeKey)
        set(value) = launcherPrefs.put(firstTimeKey, value)

    override var longPressSeen: Boolean
        get() = launcherPrefs.get(longPressKey)
        set(value) = launcherPrefs.put(longPressKey, value)

    override val changes: ListenableStream<String> = _changes

    init {
        val prefListener = LauncherPrefChangeListener { key -> _changes.dispatchValue(key) }
        launcherPrefs.addListener(prefListener, firstTimeKey, longPressKey)
        daggerSingletonTracker.addCloseable(
            SafeCloseable {
                launcherPrefs.removeListener(prefListener, firstTimeKey, longPressKey)
            }
        )
    }
}
