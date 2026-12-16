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

package com.android.launcher3.settings

import android.content.Context
import android.content.Intent
import androidx.preference.PreferenceFragmentCompat

/** Utility class for some settings related methods */
object SettingsUtils {

    // Intent extra to indicate the pref-key of the root screen when opening the settings activity
    const val EXTRA_FRAGMENT_ROOT_KEY: String = PreferenceFragmentCompat.ARG_PREFERENCE_ROOT

    /** Creates an intent, which opens the settings at the provided root [key] */
    @JvmStatic
    fun createSettingsIntent(context: Context, key: String) =
        Intent(Intent.ACTION_APPLICATION_PREFERENCES)
            .setPackage(context.packageName)
            .putExtra(EXTRA_FRAGMENT_ROOT_KEY, key)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
}
