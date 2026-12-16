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

package com.android.launcher3.qsb

import android.content.Context
import com.android.launcher3.qsb.OSEManager.OSEInfo

object OseDisplayInfo {

    /** Gets the app name for the [OSEInfo.pkg] */
    @JvmStatic
    fun OSEInfo.loadLabel(context: Context): CharSequence =
        pkg?.let { getAppName(context, it) } ?: ""

    /** Get app's name for the provided [pkg] */
    @JvmStatic
    fun getAppName(context: Context, pkg: String): CharSequence =
        runCatching {
                context.packageManager.let { it.getApplicationLabel(it.getApplicationInfo(pkg, 0)) }
            }
            .getOrDefault(pkg)
}
