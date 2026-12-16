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
import android.app.ActivityOptions
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetManager.INVALID_APPWIDGET_ID
import android.appwidget.AppWidgetProviderInfo
import android.appwidget.AppWidgetProviderInfo.WIDGET_CATEGORY_SEARCHBOX
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL
import android.appwidget.AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER
import android.content.ActivityNotFoundException
import android.content.Context
import android.os.Process.myUserHandle
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.android.launcher3.BaseActivity
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.OnIDPChangeListener
import com.android.launcher3.LauncherConstants.ActivityCodes.REQUEST_RECONFIGURE_APPWIDGET
import com.android.launcher3.LauncherPrefChangeListener
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.KEY_SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.R
import com.android.launcher3.Utilities.allowBGLaunch
import com.android.launcher3.dagger.ApplicationContext
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.display.DisplayController
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.graphics.theme.ThemePreference
import com.android.launcher3.logging.DumpManager
import com.android.launcher3.logging.DumpManager.LauncherDumpable
import com.android.launcher3.qsb.OSEManager.Companion.OSE_LOOPER
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.widget.WidgetManagerHelper
import com.android.launcher3.widget.util.WidgetSizeHandler
import java.io.PrintWriter
import javax.inject.Inject

/**
 * Manager for default search widget
 *
 * Listens to OSEManager for any OSE changes and provides the updated widget configurations
 */
@LauncherAppSingleton
class OseWidgetManager
@Inject
constructor(
    @ApplicationContext private val context: Context,
    oseManager: OSEManager,
    private val widgetHost: QsbAppWidgetHost,
    private val sizeHandler: WidgetSizeHandler,
    private val idp: InvariantDeviceProfile,
    private val displayController: DisplayController,
    tracker: DaggerSingletonTracker,
    themePreference: ThemePreference,
    prefs: LauncherPrefs,
    dumpManager: DumpManager,
) : LauncherDumpable {

    private val mutableState = QsbAppWidgetHost.MutableState()

    val providerInfo = mutableState.providerInfo.asListenable()
    val views = mutableState.views.asListenable()

    private var oseWidgetHiddenFlags = 0
    private val oseWidgetHidden
        get() = oseWidgetHiddenFlags != 0

    private val executor = OSE_LOOPER

    init {
        if (Flags.enableFixedQsbAtBottom()) {
            // Update it before handleOseInfoUpdate
            setWidgetHiddenFlag(REASON_TO_HIDE_PREF, !prefs.get(SHOW_QSB_ON_HOMESCREEN))
            val prefListener = LauncherPrefChangeListener {
                if (KEY_SHOW_QSB_ON_HOMESCREEN == it) {
                    if (
                        setWidgetHiddenFlag(REASON_TO_HIDE_PREF, !prefs.get(SHOW_QSB_ON_HOMESCREEN))
                    ) {
                        handleOseInfoUpdate(oseManager.oseInfo.value)
                    }
                }
            }
            prefs.addListener(prefListener, SHOW_QSB_ON_HOMESCREEN)
            tracker.addCloseable { prefs.removeListener(prefListener, SHOW_QSB_ON_HOMESCREEN) }
        }

        setWidgetHiddenFlag(
            REASON_TO_HIDE_DESKTOP_FIRST_TASKBAR,
            isQsbHiddenByDesktopFirstTaskbar(),
        )

        val displayListenerClosable =
            displayController.listenable?.forEachChange(executor) {
                displayInfo: LauncherDisplayInfo,
                flags: Int ->
                if (
                    displayInfo == displayController.info &&
                        setWidgetHiddenFlag(
                            REASON_TO_HIDE_DESKTOP_FIRST_TASKBAR,
                            isQsbHiddenByDesktopFirstTaskbar(),
                        )
                ) {
                    handleOseInfoUpdate(oseManager.oseInfo.value)
                }
            }
        if (displayListenerClosable != null) {
            tracker.addCloseable(displayListenerClosable)
        }

        tracker.addCloseable(widgetHost.addCallbacks(mutableState))
        tracker.addCloseable(oseManager.oseInfo.forEach(executor, this::handleOseInfoUpdate))

        val idpListener = OnIDPChangeListener {
            if (
                setWidgetHiddenFlag(
                    REASON_TO_HIDE_DESKTOP_FIRST_TASKBAR,
                    isQsbHiddenByDesktopFirstTaskbar(),
                )
            ) {
                handleOseInfoUpdate(oseManager.oseInfo.value)
            }
            updateWidgetSizeAsync()
        }
        idp.addOnChangeListener(idpListener)
        tracker.addCloseable(themePreference.forEach(executor) { updateWidgetSizeAsync() })
        tracker.addCloseable { idp.removeOnChangeListener(idpListener) }
        tracker.addCloseable(dumpManager.register(this))
    }

    private fun setWidgetHiddenFlag(flag: Int, value: Boolean): Boolean {
        val wasHidden = oseWidgetHidden
        oseWidgetHiddenFlags =
            if (value) oseWidgetHiddenFlags or flag else oseWidgetHiddenFlags and flag.inv()
        return oseWidgetHidden != wasHidden
    }

    private fun isQsbHiddenByDesktopFirstTaskbar(): Boolean {
        val displayInfo = displayController.info
        if (!displayInfo.showDesktopTaskbarForFreeformDisplay) {
            return false
        }
        val profile = idp.getDeviceProfile(displayInfo.context)
        return profile.deviceProperties.taskbarConfiguration.isTaskbarPresent &&
            profile.hotseatProfile.isQsbInline
    }

    private fun handleOseInfoUpdate(info: OSEInfo) {
        // If the home screen widget is hidden, delete any bound widget
        if (oseWidgetHidden) {
            widgetHost.setActiveWidget(INVALID_APPWIDGET_ID, null)
            dispatchNullValues()
            return
        }

        // If the package is null, leave it to the current value as the OSEManager
        // may not have initialized yet
        val providerPkg =
            if (info.pkg != null) {
                info.pkg
            } else {
                // When defaultSearchPackage is disabled oseInfo pkg is null.
                widgetHost.setActiveWidget(INVALID_APPWIDGET_ID, null)
                dispatchNullValues()
                return
            }
        val searchWidget = findSearchWidgetForPackage(context, providerPkg)

        val currentWidgetId = widgetHost.getBoundWidgetId()
        val currentInfo =
            if (currentWidgetId != INVALID_APPWIDGET_ID)
                AppWidgetManager.getInstance(context).getAppWidgetInfo(currentWidgetId)
            else null

        // Everything is in order
        if (currentInfo?.provider == searchWidget?.provider) {
            widgetHost.setActiveWidget(currentWidgetId, currentInfo)
            updateWidgetSizeAsync()
            return
        }

        // If there is no possible search widget, switch to a null view
        if (searchWidget == null) {
            widgetHost.setActiveWidget(INVALID_APPWIDGET_ID, null)
            dispatchNullValues()
            return
        }

        // Try to bind a new search widget
        val widgetId = widgetHost.allocateAppWidgetId()
        val bindSuccess =
            AppWidgetManager.getInstance(context)
                .bindAppWidgetIdIfAllowed(widgetId, searchWidget.provider)

        if (bindSuccess) {
            widgetHost.setActiveWidget(widgetId, searchWidget)
            updateWidgetSizeAsync()
        } else {
            widgetHost.deleteAppWidgetId(widgetId)
            widgetHost.setActiveWidget(INVALID_APPWIDGET_ID, null)
            dispatchNullValues()
        }
    }

    private fun updateWidgetSizeAsync() {
        val widgetId = widgetHost.getActiveWidgetId()
        if (widgetId != INVALID_APPWIDGET_ID) {
            sizeHandler.updateHotseatQsbSizeRangesAsync(widgetId, executor)
        }
    }

    private fun dispatchNullValues() {
        if (mutableState.providerInfo.value != null) mutableState.providerInfo.dispatchValue(null)
        if (mutableState.views.value != null) mutableState.views.dispatchValue(null)
    }

    override fun dump(prefix: String, writer: PrintWriter, args: Array<String>?) {
        writer.println("$prefix OseWidgetManager:")
        writer.println("$prefix   providerInfo: ${providerInfo.value}")
        writer.println("$prefix   views: ${views.value}")
        writer.println("$prefix   oseWidgetHiddenFlags: $oseWidgetHiddenFlags")
    }

    fun startConfigActivity(activity: Activity): Boolean {
        val widgetId = widgetHost.getActiveWidgetId()
        if (widgetId == 0) {
            Log.e(TAG, "Couldn't find a valid widgetId")
            return false
        }
        try {
            val options =
                if (activity is BaseActivity) {
                    activity
                        .makeDefaultActivityOptions(-1 /* SPLASH_SCREEN_STYLE_UNDEFINED */)
                        .toBundle()
                } else {
                    allowBGLaunch(ActivityOptions.makeBasic()).toBundle()
                }
            widgetHost.startAppWidgetConfigureActivityForResult(
                activity,
                widgetId,
                0,
                REQUEST_RECONFIGURE_APPWIDGET,
                options,
            )
            return true
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, R.string.activity_not_found, Toast.LENGTH_SHORT).show()
        } catch (e: SecurityException) {
            Log.e(TAG, "Security Exception", e)
        }
        return false
    }

    companion object {
        private const val TAG = "OseWidgetManager"

        private const val REASON_TO_HIDE_PREF = 1
        private const val REASON_TO_HIDE_DESKTOP_FIRST_TASKBAR = 1 shl 1

        @VisibleForTesting
        fun findSearchWidgetForPackage(context: Context, pkg: String): AppWidgetProviderInfo? {
            val allEligibleWidgets =
                WidgetManagerHelper(context)
                    .getAllProviders(PackageUserKey(pkg, myUserHandle()))
                    .filter {
                        it.configure == null ||
                            ((it.widgetFeatures and WIDGET_FEATURE_CONFIGURATION_OPTIONAL) != 0)
                    }
            val allSearchBoxWidgets = allEligibleWidgets.filter {
                (it.widgetCategory and WIDGET_CATEGORY_SEARCHBOX) != 0
            }
            return allSearchBoxWidgets.firstOrNull {
                // If multiple search box widgets are available, choose the widget that is
                // not hidden from the picker
                (it.widgetFeatures and WIDGET_FEATURE_HIDE_FROM_PICKER) == 0
            } ?: allSearchBoxWidgets.firstOrNull() ?: allEligibleWidgets.firstOrNull()
        }
    }
}
