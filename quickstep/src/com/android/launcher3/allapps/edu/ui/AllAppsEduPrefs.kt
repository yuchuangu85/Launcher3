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

package com.android.launcher3.allapps.edu.ui

import android.content.Context
import android.content.SharedPreferences

/** Handles SharedPreferences for the All Apps education feature. */
class AllAppsEduPrefs(context: Context) {
    private val sharedPrefs: SharedPreferences =
        context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)

    var hasNegativeFeedback: Boolean
        get() = sharedPrefs.getBoolean(KEY_THUMBS_DOWN_SELECTED, false)
        set(value) = sharedPrefs.edit().putBoolean(KEY_THUMBS_DOWN_SELECTED, value).apply()

    companion object {
        const val PREF_NAME = "AllAppsEduPrefs"
        const val KEY_THUMBS_DOWN_SELECTED = "thumbs_down_selected"
    }
}
