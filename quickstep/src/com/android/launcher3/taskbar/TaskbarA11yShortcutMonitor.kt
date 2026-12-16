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

package com.android.launcher3.taskbar

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.android.internal.accessibility.common.ShortcutConstants.UserShortcutType
import com.android.launcher3.util.Executors

/** Monitors accessibility shortcut targets changes and checks if there are multiple targets. */
class TaskbarA11yShortcutMonitor(private val context: Context, private val onChange: () -> Unit) {
    private val accessibilityManager = context.getSystemService(AccessibilityManager::class.java)!!
    private val contentResolver = context.contentResolver
    private val settingUri = Settings.Secure.getUriFor(Settings.Secure.ACCESSIBILITY_BUTTON_TARGETS)

    private val observer =
        object : ContentObserver(Executors.getTaskbarUiThread().handler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                onChange()
            }
        }

    init {
        contentResolver.registerContentObserver(settingUri, false, observer)
    }

    fun destroy() {
        contentResolver.unregisterContentObserver(observer)
    }

    fun hasMultipleA11yShortcuts(): Boolean {
        val targets =
            accessibilityManager.getAccessibilityShortcutTargets(UserShortcutType.SOFTWARE)
        return targets != null && targets.size >= 2
    }
}
