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

package com.android.launcher3.taskbar.remoteapps

import android.util.Log
import com.android.launcher3.taskbar.TaskbarControllers
import com.android.launcher3.taskbar.TaskbarViewController
import com.android.launcher3.util.Executors.getTaskbarUiThread
import com.android.launcher3.util.SafeCloseable

/** Controller for the remote apps button in the taskbar. */
class TaskbarRemoteAppsController(private val packageProvider: RemoteAppsPackageProvider) {
    private lateinit var taskbarViewController: TaskbarViewController
    private var packageAvailabilityListener: SafeCloseable? = null

    fun init(taskbarControllers: TaskbarControllers) {
        taskbarViewController = taskbarControllers.taskbarViewController
        packageAvailabilityListener =
            packageProvider.packageInfo.forEach(getTaskbarUiThread()) { packageInfo ->
                Log.d(TAG, "Package available: ${packageInfo != null}")
                taskbarViewController.updateRemoteAppsButton(packageInfo)
            }
    }

    fun onDestroy() {
        packageAvailabilityListener?.close()
        packageAvailabilityListener = null
    }

    private companion object {
        const val TAG = "TaskbarRemoteAppsController"
    }
}
