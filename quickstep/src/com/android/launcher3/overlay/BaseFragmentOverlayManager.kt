/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.overlay

import android.os.Process
import android.text.TextUtils
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.qsb.OSEManager
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.SafeCloseable
import com.android.systemui.plugins.shared.LauncherOverlayManager

open class BaseFragmentOverlayManager(
    protected val overlayHost: OverlayHost,
    private val isOseAppSuspended: Boolean,
    protected val eventLog: EventLogArray,
    initLogTag: String = "BaseFragmentOverlayManager-init",
) : LauncherOverlayManager, AllAppsStore.OnUpdateListener {

    protected val oseInfo: OSEInfo
    private val oseListener: SafeCloseable
    private var lastToast: Toast? = null

    init {
        overlayHost.activityComponent.appsStore.addUpdateListener(this)

        val oseInfoRef = OSEManager.get(overlayHost.asContext()).oseInfo
        oseInfo = oseInfoRef.value
        oseListener = oseInfoRef.forEach(overlayHost.uiExecutor) { onOseChanged(it) }

        eventLog.addLog(initLogTag, hashCode())
    }

    @VisibleForTesting
    fun onOseChanged(oseInfo: OSEInfo) {
        if (oseInfo.overlayTarget?.componentName != this.oseInfo.overlayTarget?.componentName) {
            overlayHost.recreateOverlay()
            return
        }
        val iconProvider = overlayHost.asContext().appComponent.launcherAppState.iconProvider
        if (
            iconProvider.getStateForApp(oseInfo.overlayTarget?.applicationInfo) !=
                iconProvider.getStateForApp(this.oseInfo.overlayTarget?.applicationInfo)
        ) {
            overlayHost.recreateOverlay()
            return
        }

        // Detect if minus one app has been suspended or re-enabled.
        val newIsMinusOneAppSuspended =
            isOseAppSuspended(overlayHost.activityComponent.appsStore.apps, oseInfo.overlayPackage)
        if (newIsMinusOneAppSuspended != isOseAppSuspended) {
            overlayHost.recreateOverlay()
            return
        }
    }

    override fun onActivityDestroyed() {
        oseListener.close()
        overlayHost.activityComponent.appsStore.removeUpdateListener(this)
        overlayHost.onActivityDestroyed()
        eventLog.addLog("OverlayDestroyed", hashCode())
    }

    override fun onAppsUpdated() {
        val newIsOseAppSuspended =
            isOseAppSuspended(overlayHost.activityComponent.appsStore.apps, oseInfo.overlayPackage)
        if (newIsOseAppSuspended != isOseAppSuspended) {
            overlayHost.recreateOverlay()
        }
    }

    /** Show toast that minus one app has been suspended when user cannot swipe to it. */
    override fun onDisallowSwipeToMinusOnePage() {
        if (!isOseAppSuspended) {
            return
        }
        val pm = overlayHost.asContext().packageManager
        val appLabel = try {
            oseInfo.overlayTarget?.applicationInfo?.let { pm.getApplicationLabel(it).toString() }
        } catch (e: Exception) {
            null
        }
        val appName = appLabel?.takeIf { it.isNotEmpty() } ?: ""
        val context = overlayHost.asContext()
        val toastText = context.getString(R.string.ose_pkg_suspended_toast_hint, appName)

        lastToast?.cancel()
        lastToast =
            Toast.makeText(
                context,
                toastText,
                Toast.LENGTH_SHORT,
            )
        lastToast?.show()
        eventLog.addLog("Swipe to -1 is disallowed because $appName is suspended.")
    }

    companion object {

        fun getOverlay(
            overlayHost: OverlayHost,
            eventLog: EventLogArray,
        ): BaseFragmentOverlayManager {
            val oseInfo = OSEManager.get(overlayHost.asContext()).oseInfo.value
            val target = oseInfo.overlayTarget
            val isOseAppSuspended =
                isOseAppSuspended(overlayHost.activityComponent.appsStore.apps, oseInfo.overlayPackage)
            val minusOneAllowed = overlayHost.isOverlayAllowed()

            return if (
                    !isOseAppSuspended &&
                    target != null &&
                    minusOneAllowed
            ) {
                TaskFragmentOverlayManager(overlayHost, target, eventLog)
            } else {
                BaseFragmentOverlayManager(
                    overlayHost = overlayHost,
                    isOseAppSuspended = isOseAppSuspended,
                    eventLog = eventLog
                )
            }
        }

        @JvmStatic
        fun isOseAppSuspended(apps: Array<AppInfo>?, osePkgName: String?): Boolean {
            if (apps == null || osePkgName == null) {
                return false
            }
            for (app in apps) {
                if (
                    TextUtils.equals(app.targetPackage, osePkgName) &&
                        app.user == Process.myUserHandle()
                ) {
                    return app.isDisabled
                }
            }
            return false
        }
    }
}
