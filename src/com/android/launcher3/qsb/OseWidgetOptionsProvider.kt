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

import android.app.Activity
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE
import android.util.Log
import androidx.preference.Preference
import androidx.preference.Preference.OnPreferenceClickListener
import com.android.launcher3.Flags
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.R
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.popup.PopupCategory
import com.android.launcher3.popup.PopupData
import com.android.launcher3.settings.SettingsActivity.HOME_SEARCH_BAR_SETTINGS
import com.android.launcher3.settings.SettingsUtils.createSettingsIntent
import com.android.launcher3.util.ActivityLifecycleCallbacksAdapter
import com.android.launcher3.util.RunnableList
import javax.inject.Inject

/** Provides option items when QSB is long pressed. */
open class OseWidgetOptionsProvider
@Inject
constructor(
    private val oseWidgetManager: OseWidgetManager,
    protected val oseManager: OSEManager,
    protected val prefs: LauncherPrefs,
) {

    /** If any customization option is available provide the main settings link */
    open fun getOptionItems(): List<PopupData> =
        if (
            Flags.enableFixedQsbAtBottom() ||
                getWidgetReconfigureAction() != null ||
                oseManager.oseInfo.value.isOseConfigured
        )
            listOf(
                PopupData(
                    iconResId = R.drawable.ic_allapps_search,
                    labelResId = R.string.search_bar_settings,
                    category = PopupCategory.SYSTEM_SHORTCUT_FIXED,
                    eventId = StatsLogManager.LauncherEvent.LAUNCHER_QSB_SEARCH_SETTINGS_TAP,
                ) { activityContext, _, _ ->
                    activityContext.asContext().let {
                        it.startActivity(createSettingsIntent(it, HOME_SEARCH_BAR_SETTINGS))
                    }
                }
            )
        else emptyList()

    /**
     * Checks whether the widget supports configuration. A widget supports configuration if it has a
     * configuration activity
     *
     * @return a callback that can be used to launch this configuration, null otherwise
     */
    fun getWidgetReconfigureAction(): ((Activity) -> Boolean)? {
        val providerInfo = oseWidgetManager.providerInfo.value
        if (DEBUG) Log.i(TAG, "Current provider info $providerInfo")

        if (providerInfo?.configure == null) return null
        if ((providerInfo.widgetFeatures and WIDGET_FEATURE_RECONFIGURABLE) == 0) return null

        return { oseWidgetManager.startConfigActivity(it) }
    }

    /** Binds the visible state of [preference] to the availability of customize option */
    fun bindWidgetReconfigureOption(activity: Activity, preference: Preference) {
        val cleanup = RunnableList()
        activity.registerActivityLifecycleCallbacks(
            object : ActivityLifecycleCallbacksAdapter {

                override fun onActivityDestroyed(activity: Activity) {
                    cleanup.executeAllAndDestroy()
                }
            }
        )
        preference.onPreferenceClickListener = OnPreferenceClickListener {
            StatsLogManager.newInstance(activity)
                .logger()
                .log(StatsLogManager.LauncherEvent.LAUNCHER_QSB_WIDGET_SETTINGS_TAP)
            getWidgetReconfigureAction()?.invoke(activity) ?: false
        }

        fun updateEnabledState() {
            preference.isVisible =
                getWidgetReconfigureAction() != null &&
                    (!Flags.enableFixedQsbAtBottom() || prefs.get(SHOW_QSB_ON_HOMESCREEN))
        }

        cleanup.add(
            oseWidgetManager.providerInfo.forEach(activity.mainExecutor) { updateEnabledState() }::
                close
        )

        if (Flags.enableFixedQsbAtBottom()) {
            val prefListener = LauncherPrefChangeListener { updateEnabledState() }
            prefs.addListener(prefListener, SHOW_QSB_ON_HOMESCREEN)
            cleanup.add { prefs.removeListener(prefListener, SHOW_QSB_ON_HOMESCREEN) }
        }
    }

    companion object {
        private const val TAG = "SearchWidgetOptionsProvider"
        private const val DEBUG = false
    }
}
