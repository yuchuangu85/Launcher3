/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.quickstep.util

import android.content.Context
import android.content.Intent
import android.os.Trace
import com.android.app.displaylib.PerDisplayRepository
import com.android.launcher3.concurrent.annotations.Ui
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.util.DaggerSingletonObject
import com.android.launcher3.util.LockedUserState
import com.android.launcher3.util.PostUnlockObject
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.RecentsAnimationDeviceState
import com.android.systemui.shared.system.ActivityManagerWrapper
import java.util.concurrent.Executor
import javax.inject.Inject

/** Utility class for preloading overview */
@LauncherAppSingleton
class ActivityPreloadUtil
@Inject
constructor(
    private val lockedUserState: LockedUserState,
    private val deviceStateRepo: PerDisplayRepository<RecentsAnimationDeviceState>,
    private val overviewComponentObserver: PostUnlockObject<OverviewComponentObserver>,
    @Ui private val uiExecutor: Executor,
    private val activityManagerWrapper: ActivityManagerWrapper,
    private val restoreStateManager: RestoreStateManager,
) {
    fun preloadOverviewForSUWAllSet(context: Context) {
        preloadOverview(context, fromInit = false, forSUWAllSet = true)
    }

    fun preloadOverviewForTIS(context: Context, fromInit: Boolean) {
        preloadOverview(context, fromInit = fromInit, forSUWAllSet = false)
    }

    private fun preloadOverview(context: Context, fromInit: Boolean, forSUWAllSet: Boolean) {
        Trace.beginSection("preloadOverview(fromInit=$fromInit, forSUWAllSet=$forSUWAllSet)")

        try {
            if (!lockedUserState.isUserUnlocked) return
            val overviewComponentObserver = overviewComponentObserver.getIfReady() ?: return
            val deviceState = deviceStateRepo[context.displayId] ?: return

            // Prevent the overview from being started before the real home on first boot
            if (deviceState.isButtonNavMode && !overviewComponentObserver.isHomeAndOverviewSame)
                return

            // Preloading while a restore is pending may cause launcher to start the restore too
            // early
            if (
                (restoreStateManager.isPending() && !forSUWAllSet) ||
                    !deviceState.isUserSetupComplete
            )
                return

            // The activity has been created before the initialization of overview service. It is
            // usually happens when booting or launcher is the top activity, so we should already
            // have the latest state.
            if (
                fromInit &&
                    overviewComponentObserver
                        .getContainerInterface(context.displayId)
                        ?.createdContainer != null
            )
                return

            val overviewIntent = Intent(overviewComponentObserver.overviewIntentIgnoreSysUiState)
            uiExecutor.execute {
                ActiveGestureProtoLogProxy.logPreloadRecentsAnimation()
                activityManagerWrapper.preloadRecentsActivity(overviewIntent)
            }
        } finally {
            Trace.endSection()
        }
    }

    companion object {
        @JvmField val INSTANCE = DaggerSingletonObject(LauncherAppComponent::getActivityPreloadUtil)
    }
}
