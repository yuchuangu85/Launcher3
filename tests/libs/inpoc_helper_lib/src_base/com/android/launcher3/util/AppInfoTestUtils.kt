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

@file:JvmName("AppInfoTestUtils")
package com.android.launcher3.util

import android.content.ComponentName
import android.content.Intent
import android.os.Process
import android.os.UserHandle
import androidx.annotation.VisibleForTesting
import com.android.launcher3.model.data.AppInfo

@VisibleForTesting
@JvmOverloads
fun createAppInfo(
    componentName: ComponentName,
    title: CharSequence,
    user: UserHandle = Process.myUserHandle(),
    intent: Intent = Intent(Intent.ACTION_MAIN).setComponent(componentName)
): AppInfo {
    return AppInfo(componentName, title, user, intent)
}
