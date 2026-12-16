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
package com.android.launcher3.provider

import android.content.Context
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.logging.FileLog
import com.android.launcher3.model.DeviceGridState
import com.android.launcher3.util.IntArray as LIntArray
import com.android.launcher3.util.SafeCloseable
import javax.inject.Inject

/** Encapsulates the handling of the persisted state of Restore operation. */
class RestoreStateManager @Inject constructor(private val launcherPrefs: LauncherPrefs) {
    fun isPending() = launcherPrefs.has(LauncherPrefs.RESTORE_DEVICE)

    fun isDeferred() = launcherPrefs.get(LauncherPrefs.IS_RESTORE_DEFERRED)

    fun isRestoredDeviceMultiDisplay() =
        launcherPrefs.get(LauncherPrefs.RESTORE_DEVICE) == InvariantDeviceProfile.TYPE_MULTI_DISPLAY

    fun removeRestoreFlag() {
        launcherPrefs.remove(LauncherPrefs.RESTORE_DEVICE)
    }

    fun removeRestoreFlagSync() {
        launcherPrefs.removeSync(LauncherPrefs.RESTORE_DEVICE)
    }

    /**
     * Registers a callback to be notified when restored app widget ID mapping is received and
     * written to preferences. Returns a [SafeCloseable] to unregister the callback.
     */
    fun addOnAppWidgetIdMappingCallback(callback: Runnable): SafeCloseable {
        val prefListener = LauncherPrefChangeListener { callback.run() }
        launcherPrefs.addListener(
            prefListener,
            LauncherPrefs.APP_WIDGET_IDS,
            LauncherPrefs.OLD_APP_WIDGET_IDS,
        )
        return SafeCloseable {
            launcherPrefs.removeListener(
                prefListener,
                LauncherPrefs.APP_WIDGET_IDS,
                LauncherPrefs.OLD_APP_WIDGET_IDS,
            )
        }
    }

    fun hasPendingAppWidgetIdMapping() =
        launcherPrefs.has(LauncherPrefs.APP_WIDGET_IDS, LauncherPrefs.OLD_APP_WIDGET_IDS)

    fun getAppWidgetIds(): IntArray =
        LIntArray.fromConcatString(launcherPrefs.get(LauncherPrefs.APP_WIDGET_IDS)).toArray()

    fun getOldAppWidgetIds(): IntArray =
        LIntArray.fromConcatString(launcherPrefs.get(LauncherPrefs.OLD_APP_WIDGET_IDS)).toArray()

    fun removeAppWidgetIdMapping() {
        launcherPrefs.remove(LauncherPrefs.APP_WIDGET_IDS, LauncherPrefs.OLD_APP_WIDGET_IDS)
    }

    companion object {
        private const val TAG = "RestoreStateManager"

        @JvmStatic
        fun isPending(context: Context) =
            LauncherPrefs.get(context).has(LauncherPrefs.RESTORE_DEVICE)

        /** Marks the DB state as pending restoration */
        @JvmStatic
        fun setPending(context: Context, isDeferred: Boolean) {
            val deviceGridState = DeviceGridState(context)
            FileLog.d(
                TAG,
                "restore initiated from backup: DeviceGridState=$deviceGridState, isDeferred=$isDeferred",
            )

            LauncherPrefs.get(context)
                .putSync(
                    LauncherPrefs.RESTORE_DEVICE.to(deviceGridState.deviceType),
                    LauncherPrefs.IS_FIRST_LOAD_AFTER_RESTORE.to(true),
                    LauncherPrefs.IS_RESTORE_DEFERRED.to(isDeferred),
                )
        }
    }
}
