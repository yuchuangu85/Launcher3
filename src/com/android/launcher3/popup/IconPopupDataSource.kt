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

package com.android.launcher3.popup

import android.animation.ObjectAnimator
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Process
import android.security.Flags
import android.util.Log
import android.view.View
import androidx.annotation.VisibleForTesting
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.Flags.allAppsSurface
import com.android.launcher3.LauncherAnimUtils
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION
import com.android.launcher3.R
import com.android.launcher3.SecondaryDropTarget
import com.android.launcher3.mx.effects.MxIconDissolve
import com.android.launcher3.Utilities
import com.android.launcher3.concurrent.annotations.Background
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.logging.StatsLogManager.LauncherEvent
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.AppsListData.Companion.FLAG_PRIVATE_PROFILE_QUIET_MODE_ENABLED
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.AppsListRepository
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.mx.home.MxHomeOnlyMode
import com.android.launcher3.pm.UserCache
import com.android.launcher3.util.ApiWrapper
import com.android.launcher3.util.PackageManagerHelper
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.PredictedAppIcon
import com.android.launcher3.views.Snackbar
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor
import javax.inject.Inject

/** Popup action for AppIcon and deep shortcuts */
private const val TAG = "IconPopupDataSource"

class IconPopupDataSource
@Inject
constructor(
    private val activity: ActivityContext,
    private val homeRepo: HomeScreenRepository,
    @ApplicationContext private val context: Context,
    private val userCache: UserCache,
    @Background private val bgExecutor: Executor,
    private val allAppsRepo: AppsListRepository,
    private val apiWrapper: ApiWrapper,
) : PopupDataMapper {

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData> = buildList {

        // App Info
        if (PackageManagerHelper.parseTargetForAppInfo(itemInfo) != null) {
            add(
                PopupData(
                    iconResId = R.drawable.info_24px,
                    labelResId = R.string.app_info_drop_target_label,
                    category = PopupCategory.SYSTEM_SHORTCUT,
                    eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_APP_INFO_TAP,
                    type = "app_info",
                    popupAction = { activityContext, itemInfo, view ->
                        val sourceBounds = Utilities.getViewBounds(view)
                        PackageManagerHelper.startDetailsActivityForInfo(
                            view.context,
                            itemInfo,
                            sourceBounds,
                            activityContext.getActivityLaunchOptions(view, itemInfo).toBundle(),
                        )
                    },
                )
            )
        }

        // Remove
        if (
            (itemInfo.container == CONTAINER_DESKTOP ||
                itemInfo.container == CONTAINER_HOTSEAT ||
                itemInfo.container >= 0) &&
                MxHomeOnlyMode.canRemoveFromWorkspace(context, itemInfo)
        ) {
            add(PopupDataSource.removeDataSource)
        }

        getDoNotSuggestTarget(itemInfo)?.let { add(it) }
        getWidgetsTarget(itemInfo)?.let { add(it) }
        getUnInstallTarget(itemInfo)?.let { add(it) }
        getAppLockTarget(itemInfo)?.let { add(it) }
        getPrivateInstallTarget(itemInfo)?.let { add(it) }
        getHotseatPredictionData(itemInfo)?.let { add(it) }
        getWorkspacePinningData(itemInfo)?.let { add(it) }
    }

    @VisibleForTesting
    fun getWidgetsTarget(itemInfo: ItemInfo): PopupData? {
        if (!activity.content.isContainerSupported(CONTAINER_DESKTOP) && !allAppsSurface())
            return null
        val key = PackageUserKey.fromItemInfo(itemInfo) ?: return null
        if (homeRepo.allWidgets.value.findAllWidgetsForPackageUser(key).isEmpty()) return null
        return PopupData(
            iconResId = R.drawable.widgets_24px,
            labelResId = R.string.widget_button_text,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_WIDGETS_TAP,
            type = "widgets",
            popupAction = { activityContext, itemInfo, view ->
                AbstractFloatingView.closeAllOpenViews(activityContext)
                val intent =
                    Intent(Intent.ACTION_PICK)
                        .putExtra(Intent.EXTRA_PACKAGE_NAME, key.mPackageName)
                        .putExtra(Intent.EXTRA_USER, key.mUser)
                        .setPackage(activityContext.asContext().packageName)
                activityContext.startActivitySafely(view, intent, itemInfo)
            },
        )
    }

    @VisibleForTesting
    fun getDoNotSuggestTarget(itemInfo: ItemInfo): PopupData? {
        if (!itemInfo.isPredictedItem) return null
        return PopupData(
            iconResId = R.drawable.ic_block_no_shadow,
            labelResId = R.string.dismiss_prediction_label,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_DONT_SUGGEST_APP_TAP,
            type = "do_not_suggest",
            popupAction = { activityContext, itemInfo, _ ->
                Snackbar.show(
                    activityContext,
                    activityContext.asContext().getString(R.string.item_removed),
                    R.string.undo,
                    {},
                ) {
                    activityContext.statsLogManager
                        .logger()
                        .withItemInfo(itemInfo)
                        .log(LauncherEvent.LAUNCHER_DISMISS_PREDICTION_UNDO)
                }
            },
        )
    }

    @VisibleForTesting
    fun getUnInstallTarget(itemInfo: ItemInfo): PopupData? {
        val allowWorkspaceUninstall =
            LauncherPrefs.isHomeOnlyModeEnabled(context) &&
                (itemInfo.container == CONTAINER_DESKTOP ||
                    itemInfo.container == CONTAINER_HOTSEAT ||
                    itemInfo.container >= 0)
        if (itemInfo.container != CONTAINER_ALL_APPS && !allowWorkspaceUninstall) return null
        if (userCache.isUninstallDisabled(itemInfo.user)) return null
        val cn = SecondaryDropTarget.getUninstallTarget(context, itemInfo) ?: return null
        val isPrivate = userCache.getUserInfo(itemInfo.user).isPrivate
        return PopupData(
            iconResId = R.drawable.ic_uninstall_no_shadow,
            labelResId = R.string.uninstall_drop_target_label,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId =
                if (isPrivate) LauncherEvent.LAUNCHER_PRIVATE_SPACE_UNINSTALL_SYSTEM_SHORTCUT_TAP
                else LauncherEvent.LAUNCHER_ALLAPPS_UNINSTALL_TAP,
            type = "uninstall",
            popupAction = { activityContext, info, view ->
                MxIconDissolve.onPopupUninstall(activityContext, info, view, cn)
                SecondaryDropTarget.performUninstall(activityContext.asContext(), cn, info)
            },
        )
    }

    @VisibleForTesting
    fun getAppLockTarget(itemInfo: ItemInfo): PopupData? {
        if (!Flags.appLockApis()) return null
        if (!com.android.launcher3.Flags.enableAppLockShortcut()) return null
        if (itemInfo !is ItemInfoWithIcon) return null
        if (!itemInfo.isAppLockSupported) return null

        val packageName = itemInfo.targetComponent?.packageName ?: return null
        val appLockEnabled = itemInfo.isAppLockEnabled

        val appLockPendingIntentFuture: CompletableFuture<PendingIntent?> =
            CompletableFuture.supplyAsync(
                {
                    try {
                        context.packageManager.getEnableAppLockIntentForPackage(
                            packageName,
                            !appLockEnabled,
                        )
                    } catch (e: SecurityException) {
                        Log.e(TAG, "Failed to get App Lock intent for $packageName", e)
                        null
                    }
                },
                bgExecutor,
            )

        val clickAction: (ActivityContext, ItemInfo, View) -> Unit =
            { activityContext, info, view ->
                appLockPendingIntentFuture
                    .thenAcceptAsync(
                        { pendingIntent ->
                            if (pendingIntent != null) {
                                activityContext.sendPendingIntentWithAnimation(
                                    view,
                                    pendingIntent,
                                    info,
                                )
                            }
                        },
                        activityContext.uiExecutor,
                    )
                    .exceptionally { ex ->
                        Log.e(TAG, "Failed to get App Lock intent future for $packageName", ex)
                        null
                    }
            }

        if (appLockEnabled) {
            return PopupData(
                iconResId = R.drawable.ic_disable_app_lock_button,
                labelResId = R.string.disable_app_lock,
                category = PopupCategory.SYSTEM_SHORTCUT,
                eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_DISABLE_APP_LOCK_TAP,
                type = "app_lock",
                popupAction = clickAction,
            )
        } else {
            return PopupData(
                iconResId = R.drawable.ic_enable_app_lock_button,
                labelResId = R.string.enable_app_lock,
                category = PopupCategory.SYSTEM_SHORTCUT,
                eventId = LauncherEvent.LAUNCHER_SYSTEM_SHORTCUT_ENABLE_APP_LOCK_TAP,
                type = "app_lock",
                popupAction = clickAction,
            )
        }
    }

    @VisibleForTesting
    fun getPrivateInstallTarget(itemInfo: ItemInfo): PopupData? {
        if (itemInfo !is AppInfo) return null
        if (Process.myUserHandle() != itemInfo.user) return null
        if (!itemInfo.getContainerInfo().hasAllAppsContainer()) return null

        val allAppsState = allAppsRepo.appsListStateRef.value
        if (allAppsState.flags.and(FLAG_PRIVATE_PROFILE_QUIET_MODE_ENABLED) != 0) return null

        val privateProfileUser =
            userCache.userManagerState
                .getAllCachedInfos()
                .find { it.iconInfo.isPrivate }
                ?.iconInfo
                ?.user ?: return null
        val cn = itemInfo.targetComponent ?: return null

        // check if already installed
        if (allAppsState.apps.any { it.user == privateProfileUser && it.targetComponent == cn })
            return null

        // Do not show shortcut for settings
        if (
            context.resources
                .getStringArray(R.array.skip_private_profile_shortcut_packages)
                .contains(cn.packageName)
        )
            return null
        return PopupData(
            iconResId = R.drawable.ic_install_to_private,
            labelResId = R.string.install_private_system_shortcut_label,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId = LauncherEvent.LAUNCHER_PRIVATE_SPACE_INSTALL_SYSTEM_SHORTCUT_TAP,
            type = "install_to_private",
            popupAction = { activityContext, info, view ->
                activityContext.startActivitySafely(
                    view,
                    apiWrapper.getAppMarketActivityIntent(cn.packageName, privateProfileUser),
                    info,
                )
            },
        )
    }

    @VisibleForTesting
    fun getHotseatPredictionData(itemInfo: ItemInfo): PopupData? {
        if (itemInfo.container != CONTAINER_HOTSEAT_PREDICTION) return null
        if (userCache.getUserInfo(itemInfo.user).isPrivate) return null
        return PopupData(
            iconResId = R.drawable.keep_24px,
            labelResId = R.string.pin_prediction,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId = LauncherEvent.LAUNCHER_HOTSEAT_PREDICTION_PINNED,
            type = "pin_prediction",
        ) { activity, item, view ->
            if (view !is PredictedAppIcon) return@PopupData
            val workspaceItemInfo = WorkspaceItemInfo(item as WorkspaceItemInfo)
            activity.modelWriter.addItemToDatabase(
                workspaceItemInfo,
                CONTAINER_HOTSEAT,
                workspaceItemInfo.screenId,
                workspaceItemInfo.cellX,
                workspaceItemInfo.cellY,
            )
            ObjectAnimator.ofFloat(view, LauncherAnimUtils.getScaleProperty(), 1f, 0.8f, 1f).start()
            view.pin(workspaceItemInfo)
        }
    }

    @VisibleForTesting
    fun getWorkspacePinningData(itemInfo: ItemInfo): PopupData? {
        if (itemInfo !is ItemInfoWithIcon) return null
        if (itemInfo.runtimeStatusFlags.and(FLAG_NOT_PINNABLE) != 0) return null
        if (!itemInfo.isInAllApps) return null
        if (!activity.content.isContainerSupported(CONTAINER_DESKTOP) && !allAppsSurface())
            return null

        return PopupData(
            iconResId = R.drawable.ic_plus,
            labelResId = R.string.add_to_home_screen,
            category = PopupCategory.SYSTEM_SHORTCUT,
            eventId = LauncherEvent.LAUNCHER_TAP_TO_ADD_TO_HOME_SCREEN_FROM_ALL_APPS,
            type = "add_to_home",
        ) { activityContext, item, _ ->
            activityContext.addToWorkspace(item) {}
        }
    }
}
