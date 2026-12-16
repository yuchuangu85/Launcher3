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

package com.android.launcher3.qsb

import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Process.myUserHandle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.RemoteViews
import androidx.annotation.VisibleForTesting
import androidx.core.view.setPadding
import com.android.launcher3.BubbleTextView
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.LauncherAppWidgetInfo
import com.android.launcher3.popup.PopupContainer
import com.android.launcher3.util.ComponentKey
import com.android.launcher3.util.ListenableRefs.skip
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.ViewEx.registerLifecycleTask
import com.android.launcher3.widget.LauncherAppWidgetHostView
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject

/**
 * Renders the On-device search engine's widget [RemoteViews] based on [AppWidgetProviderInfo] by
 * listening to OSE changes through [OseWidgetManager]
 */
class OseWidgetView
@AssistedInject
constructor(
    @Assisted context: Context,
    @Assisted val autoUpdateTag: Boolean = true,
    val oseWidgetManager: OseWidgetManager,
    val optionsProvider: OseWidgetOptionsProvider,
    val oseManager: OSEManager,
    val roleApi: SearchRoleApi,
) : LauncherAppWidgetHostView(context) {

    init {
        layoutParams = ViewGroup.LayoutParams(MATCH_PARENT, 0)
        setPadding(0)
        activityContext.appWidgetHolder?.onViewCreationCallback?.accept(this)
        setOnLongClickListener {
            PopupContainer.showForMenuItems(
                activityContext,
                this,
                optionsProvider.getOptionItems(),
            ) != null
        }

        registerLifecycleTask {
            oseWidgetManager.providerInfo.forEach(activityContext.uiExecutor) {
                val currentInfo = appWidgetInfo
                if (currentInfo !== it) {
                    setAppWidget(INVALID_APPWIDGET_ID, it)
                    // If the provider itself has changed, reset current view, until a valid update
                    // is received
                    if (currentInfo?.provider != it?.provider) switchToErrorView()
                    if (autoUpdateTag) tag = getTagInfo(it)
                }
            }
        }

        registerLifecycleTask {
            oseWidgetManager.views.forEach(activityContext.uiExecutor) {
                if (lastRemoteViews !== it) updateAppWidget(it)
                Log.i(TAG, "updateAppWidget view=$it")
            }
        }
        // Delay the ripple effect on the widget view when swiping up from home screen
        // to go to all apps.
        setShouldDelayChildPressedState(true)

        setAppWidget(INVALID_APPWIDGET_ID, oseWidgetManager.providerInfo.value)
        val views = oseWidgetManager.views.value
        if (appWidgetInfo != null || views != null) {
            updateAppWidget(views)
        } else if (appWidgetInfo == null) {
            switchToErrorView()
        }
        if (autoUpdateTag) {
            tag = getTagInfo(appWidgetInfo)
            id = R.id.search_container_hotseat
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public override fun getErrorView(): View {
        val view = inflate(context, R.layout.ose_default_bubbletext_layout, null) as BubbleTextView
        val appsStore = activityContext.activityComponent.appsStore
        val updateListener = AllAppsStore.OnUpdateListener {
            val oseInfo = oseManager.oseInfo.value
            val osePkg: String? =
                when {
                    oseInfo.isOseConfigured -> oseInfo.pkg
                    else -> null
                }
            val appInfo =
                osePkg
                    ?.let {
                        appsStore.getApp(
                            ComponentKey(ComponentName(osePkg, ""), myUserHandle()),
                            AppInfo.PACKAGE_KEY_COMPARATOR,
                        )
                    }
                    ?.clone()

            if (appInfo == null) {
                view.tag = null
                view.applyIconAndLabel(
                    context.getDrawable(R.drawable.ic_allapps_search)!!.mutate().apply {
                        setTint(context.getColor(R.color.materialColorOnSurface))
                    },
                    "",
                    null,
                )
                // Since we don't have a valid appInfo, just open the search engine selection page
                // using RoleManager config intent
                view.setOnClickIntent(
                    roleApi.getRoleConfigIntent() ?: Intent(Intent.ACTION_WEB_SEARCH)
                )
            } else {
                appInfo.title = ""
                view.applyFromApplicationInfo(appInfo)
                view.setOnClickIntent(
                    when {
                        // Launch search intent.
                        oseInfo.supportsSearchIntent ->
                            Intent(Intent.ACTION_SEARCH).setPackage(appInfo.targetPackage)
                        // Launch main activity
                        else -> appInfo.intent
                    }
                )
            }
        }

        updateListener.onAppsUpdated()
        view.registerLifecycleTask {
            appsStore.addUpdateListener(updateListener)
            SafeCloseable { appsStore.removeUpdateListener(updateListener) }
        }
        view.registerLifecycleTask {
            oseManager.oseInfo.forEach(
                activityContext.uiExecutor,
                skip(1) { updateListener.onAppsUpdated() },
            )
        }
        return view
    }

    private fun View.setOnClickIntent(intent: Intent) = setOnClickListener {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (intent.action == Intent.ACTION_VIEW) {
            // Browser Intent and set the default browser package.
            val resolveInfo =
                runCatching {
                        context.packageManager.resolveActivity(
                            intent,
                            PackageManager.MATCH_DEFAULT_ONLY,
                        )
                    }
                    .getOrNull()
            resolveInfo?.activityInfo?.packageName.apply { intent.setPackage(this) }
        }
        activityContext.startActivitySafely(this, intent, tag as? ItemInfo)
    }

    private class QsbItemInfo : ItemInfo() {

        override fun getStableId() = STABLE_ID
    }

    @AssistedFactory
    interface Factory {

        fun createView(@Assisted context: Context, @Assisted autoUpdateTag: Boolean): OseWidgetView
    }

    companion object {
        private const val TAG = "OseWidgetView"

        private val STABLE_ID = Object()

        private fun getTagInfo(provider: AppWidgetProviderInfo?): ItemInfo {
            val info =
                provider?.let { LauncherAppWidgetInfo(INVALID_APPWIDGET_ID, it.provider) }
                    ?: QsbItemInfo()
            info.id = R.id.search_container_hotseat
            info.container = Favorites.CONTAINER_HOTSEAT
            return info
        }
    }
}
