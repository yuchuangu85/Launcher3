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

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager.MATCH_SYSTEM_ONLY
import android.content.pm.ResolveInfo
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import com.android.launcher3.R
import com.android.launcher3.concurrent.annotations.LightweightBackground
import com.android.launcher3.concurrent.annotations.LightweightBackgroundPriority.UI
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.icons.LauncherIconProvider
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.ListenableRef
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.SimpleBroadcastReceiver
import com.android.systemui.shared.system.ActivityManagerWrapper
import com.android.systemui.shared.system.TaskStackChangeListener
import com.android.systemui.shared.system.TaskStackChangeListeners
import javax.inject.Inject

@LauncherAppSingleton
class RemoteAppsPackageProvider(
    private val activityManagerWrapper: ActivityManagerWrapper,
    @param:ApplicationContext private val context: Context,
    @param:LightweightBackground(priority = UI) val backgroundExecutor: LooperExecutor,
    simpleBroadcastReceiverFactory: SimpleBroadcastReceiver.Factory,
    daggerSingletonTracker: DaggerSingletonTracker,
    private val iconProvider: LauncherIconProvider,
    private val packageName: String?,
    taskStackChangeListeners: TaskStackChangeListeners,
) {
    @Inject
    constructor(
        activityManagerWrapper: ActivityManagerWrapper,
        @ApplicationContext context: Context,
        @LightweightBackground(priority = UI) backgroundExecutor: LooperExecutor,
        simpleBroadcastReceiverFactory: SimpleBroadcastReceiver.Factory,
        daggerSingletonTracker: DaggerSingletonTracker,
        iconProvider: LauncherIconProvider,
        taskStackChangeListeners: TaskStackChangeListeners,
    ) : this(
        activityManagerWrapper,
        context,
        backgroundExecutor,
        simpleBroadcastReceiverFactory,
        daggerSingletonTracker,
        iconProvider,
        context.getString(R.string.remote_apps_package_name).takeIf { it.isNotEmpty() },
        taskStackChangeListeners,
    )

    private val mutablePackageInfo = MutableListenableRef<RemoteAppsPackageInfo?>(null)
    val packageInfo: ListenableRef<RemoteAppsPackageInfo?> = mutablePackageInfo.asListenable()

    init {
        initBroadcastReceiver(daggerSingletonTracker, simpleBroadcastReceiverFactory)
        initTaskStackChangeListener(daggerSingletonTracker, taskStackChangeListeners)
        update()
    }

    private fun initBroadcastReceiver(
        daggerSingletonTracker: DaggerSingletonTracker,
        simpleBroadcastReceiverFactory: SimpleBroadcastReceiver.Factory,
    ) {
        if (packageName == null) {
            return
        }

        val receiver =
            simpleBroadcastReceiverFactory.create(
                executor = backgroundExecutor,
                intentConsumer = { update() },
            )

        receiver.register(
            SimpleBroadcastReceiver.packageFilter(
                packageName,
                Intent.ACTION_PACKAGE_ADDED,
                Intent.ACTION_PACKAGE_CHANGED,
                Intent.ACTION_PACKAGE_REMOVED,
                Intent.ACTION_PACKAGE_REPLACED,
            )
        )

        daggerSingletonTracker.addCloseable(receiver)
    }

    private fun initTaskStackChangeListener(
        daggerSingletonTracker: DaggerSingletonTracker,
        listeners: TaskStackChangeListeners,
    ) {
        if (packageName == null) {
            return
        }

        val listener =
            object : TaskStackChangeListener {
                override fun onTaskStackChanged() = updateTaskList()
            }

        listeners.registerTaskStackListener(listener)
        daggerSingletonTracker.addCloseable { listeners.unregisterTaskStackListener(listener) }
    }

    @VisibleForTesting
    fun update() = backgroundExecutor.execute {
        if (packageName == null) {
            Log.e(TAG, "Failed to update due to missing package name")
            setPackageInfo(null)
            return@execute
        }

        val resolveInfo = findResolveInfo(packageName)
        if (resolveInfo == null) {
            Log.e(TAG, "Failed to update due to missing resolve info")
            setPackageInfo(null)
            return@execute
        }

        val icon = createIcon(resolveInfo)
        if (icon == null) {
            Log.e(TAG, "Failed to update due to missing icon")
            setPackageInfo(null)
            return@execute
        }

        val intent = createLaunchIntent(resolveInfo.activityInfo)
        val label = resolveInfo.loadLabel(context.packageManager)
        val packageInfo = RemoteAppsPackageInfo(icon, intent, label, createTaskList(intent))
        setPackageInfo(packageInfo)
    }

    @WorkerThread
    private fun updateTaskList() = backgroundExecutor.execute {
        val packageInfo = this.packageInfo.value
        if (packageInfo == null) {
            Log.e(TAG, "Failed to update task list due to missing package info")
            return@execute
        }
        setPackageInfo(packageInfo.copy(taskList = createTaskList(packageInfo.intent)))
    }

    @WorkerThread
    private fun findResolveInfo(packageName: String): ResolveInfo? {
        val intent = Intent(REMOTE_APPS_INTENT_ACTION).apply { setPackage(packageName) }
        val activities = context.packageManager.queryIntentActivities(intent, MATCH_SYSTEM_ONLY)
        return activities.firstOrNull()
    }

    private fun createLaunchIntent(activityInfo: ActivityInfo) =
        Intent(REMOTE_APPS_INTENT_ACTION).apply {
            component = ComponentName(activityInfo.packageName, activityInfo.name)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }

    @WorkerThread
    private fun createIcon(resolveInfo: ResolveInfo): RemoteAppsPackageIcon? {
        val icon = iconProvider.getIcon(resolveInfo.activityInfo) ?: return null

        val monochrome = createMonochromeIcon(icon)
        if (monochrome != null) {
            return monochrome
        }

        val fullBleed = icon.constantState ?: return null
        return RemoteAppsPackageIcon(constantState = fullBleed, isMonochrome = false)
    }

    private fun createMonochromeIcon(icon: Drawable?): RemoteAppsPackageIcon? {
        val monochrome = (icon as? AdaptiveIconDrawable)?.monochrome ?: return null
        if (monochrome.constantState == null) {
            return null
        }

        val extraInsetFraction = AdaptiveIconDrawable.getExtraInsetFraction()
        val insets = extraInsetFraction / (1.0f + 2.0f * extraInsetFraction)
        val icon = InsetDrawable(monochrome, -insets).constantState ?: return null

        return RemoteAppsPackageIcon(constantState = icon, isMonochrome = true)
    }

    @WorkerThread
    private fun createTaskList(intent: Intent): List<RemoteAppsPackageTask> {
        val runningTasks = activityManagerWrapper.getRunningTasks(false)

        if (runningTasks.isNullOrEmpty()) {
            return emptyList()
        }

        return buildList {
            runningTasks.forEach {
                when (intent.component) {
                    it.baseActivity,
                    it.topActivity ->
                        add(RemoteAppsPackageTask(taskId = it.taskId, displayId = it.displayId))
                }
            }
        }
    }

    private fun setPackageInfo(packageInfo: RemoteAppsPackageInfo?) {
        if (packageInfo != mutablePackageInfo.value) {
            mutablePackageInfo.dispatchValue(packageInfo)
        }
    }

    companion object {
        private const val TAG = "RemoteAppsPackageProvider"

        // Action to show the Remote Apps overlay panel.
        const val REMOTE_APPS_INTENT_ACTION = "android.launcher.action.SHOW_REMOTE_APPS_OVERLAY"

        // Whether the panel should be drawn floating over the icon, or fullscreen.
        const val EXTRA_IS_FULL_SCREEN = "extra_is_full_screen"
    }
}
