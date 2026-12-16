/*
 * Copyright (C) 2023 The Android Open Source Project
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
package com.android.launcher3.util

import android.content.Context
import android.content.Intent
import android.os.Process
import android.os.UserManager
import androidx.annotation.AnyThread
import androidx.annotation.VisibleForTesting
import com.android.launcher3.Flags.enableRestoreWaitForWidgetIdRemapping
import com.android.launcher3.concurrent.annotations.LightweightBackground
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.logging.FileLog
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.util.SimpleBroadcastReceiver.Companion.actionsFilter
import java.util.concurrent.Executor
import javax.inject.Inject

@LauncherAppSingleton
class LockedUserState
@Inject
constructor(
    @ApplicationContext private val context: Context,
    @LightweightBackground(priority = UI) private val uiHelperExecutor: LooperExecutor,
    @Ui private val uiExecutor: LooperExecutor,
    private val restoreStateManager: RestoreStateManager,
    lifeCycle: DaggerSingletonTracker,
) {

    /**
     * Captures the actual OS user unlocked state when the Launcher process started. This can be
     * `true` while [isUserUnlocked] is still `false`.
     */
    val isUserUnlockedAtLauncherStartup: Boolean

    /**
     * Indicates whether Launcher is in a "user usable" state where loaders are safe to execute.
     * This may briefly remain `false` even after the OS user unlocked occurs.
     */
    var isUserUnlocked = false
        private set(value) {
            field = value
            if (value) {
                notifyUserUnlocked()
            }
        }

    @VisibleForTesting
    var isWaitingForWidgetIdMapping = false
        private set

    @VisibleForTesting val timeoutRunnable = Runnable { onWidgetIdMappingWaitFinished() }

    private var widgetIdMappingCallbackCloseable: SafeCloseable? = null

    private val mUserUnlockedActions = ThreadSafeRunnableList()

    @VisibleForTesting
    val userUnlockedReceiver =
        SimpleBroadcastReceiver(context, uiHelperExecutor, uiExecutor) {
            if (Intent.ACTION_USER_UNLOCKED == it.action) {
                if (isWaitingForWidgetIdMapping) {
                    FileLog.d(
                        TAG,
                        "Skipping OS user unlocked update while waiting for widget restore.",
                    )
                } else {
                    isUserUnlocked = true
                }
            }
        }

    init {
        // 1) when user reboots devices, launcher process starts at lock screen and both
        // isUserUnlocked and isUserUnlockedAtLauncherStartup are init as false. After user unlocks
        // screen, isUserUnlocked will be updated to true via Intent.ACTION_USER_UNLOCKED,
        // yet isUserUnlockedAtLauncherStartup will remains as false.
        // 2) when launcher process restarts after user has unlocked screen,
        // an ongoing deferred restore may trump real unlocked state so Launcher is not yet
        // considered user-usable, but isUserUnlockedAtLauncherStartup will be true; once a variable
        // is true it will not change.
        val isUnlocked = checkIsUserUnlocked()
        isWaitingForWidgetIdMapping =
            isUnlocked && // Guard CE storage access in restoreStateManager while locked
                enableRestoreWaitForWidgetIdRemapping() &&
                restoreStateManager.isDeferredRestore(withPendingWidgetIdMapping = false)
        isUserUnlocked = isUnlocked && !isWaitingForWidgetIdMapping
        isUserUnlockedAtLauncherStartup = isUnlocked
        if (!isUserUnlocked) {
            FileLog.d(TAG, "Starting as locked.")
            userUnlockedReceiver.register(actionsFilter(Intent.ACTION_USER_UNLOCKED)) {
                // If user is unlocked while registering broadcast receiver, we should update
                // [isUserUnlocked], which will call [notifyUserUnlocked] in setter
                if (checkIsUserUnlocked()) {
                    uiExecutor.execute {
                        if (isWaitingForWidgetIdMapping) {
                            FileLog.d(
                                TAG,
                                "Skipping OS user unlocked update while waiting for widget restore.",
                            )
                        } else {
                            isUserUnlocked = true
                        }
                    }
                }
            }
        }
        if (isWaitingForWidgetIdMapping) {
            widgetIdMappingCallbackCloseable =
                restoreStateManager.addOnAppWidgetIdMappingCallback {
                    if (restoreStateManager.isDeferredRestore(withPendingWidgetIdMapping = true)) {
                        uiExecutor.execute { onWidgetIdMappingWaitFinished() }
                    }
                }
            uiExecutor.handler.postDelayed(timeoutRunnable, TIMEOUT_APP_WIDGETS_RESTORED_MS)
            lifeCycle.addCloseable(
                SafeCloseable {
                    widgetIdMappingCallbackCloseable?.close()
                    widgetIdMappingCallbackCloseable = null
                    uiExecutor.handler.removeCallbacks(timeoutRunnable)
                }
            )
        }
        lifeCycle.addCloseable(userUnlockedReceiver)
    }

    private fun checkIsUserUnlocked() =
        context.getSystemService(UserManager::class.java)!!.isUserUnlocked(Process.myUserHandle())

    private fun RestoreStateManager.isDeferredRestore(
        withPendingWidgetIdMapping: Boolean
    ) = isPending() && isDeferred() && hasPendingAppWidgetIdMapping() == withPendingWidgetIdMapping

    private fun notifyUserUnlocked() {
        FileLog.d(TAG, "notifyUserUnlocked")
        mUserUnlockedActions.complete()
        userUnlockedReceiver.close()
    }

    private fun onWidgetIdMappingWaitFinished() {
        if (!isWaitingForWidgetIdMapping) return
        isWaitingForWidgetIdMapping = false
        widgetIdMappingCallbackCloseable?.close()
        widgetIdMappingCallbackCloseable = null
        uiExecutor.handler.removeCallbacks(timeoutRunnable)
        if (checkIsUserUnlocked()) {
            isUserUnlocked = true
        }
    }

    /**
     * Adds a `Runnable` to be executed when a user is unlocked. If the user is already unlocked,
     * this runnable will run immediately.
     */
    @JvmOverloads
    @AnyThread
    fun runOnUserUnlocked(executor: Executor = uiExecutor, action: Runnable) =
        mUserUnlockedActions.addTask(executor, action)

    /** Removes a previously queued `Runnable` to be run when the user is unlocked. */
    @AnyThread
    fun removeOnUserUnlockedRunnable(action: Runnable) = mUserUnlockedActions.removeTask(action)

    companion object {

        private const val TAG = "LockedUserState"

        private const val TIMEOUT_APP_WIDGETS_RESTORED_MS = 6000L

        @JvmStatic fun get(context: Context): LockedUserState = context.appComponent.lockedUserState
    }
}
