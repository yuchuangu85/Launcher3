package com.android.launcher3.mx.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.TYPE_PHONE
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.ADD_NEW_APPS_TO_HOME
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.R
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_QSB_WIDGET_SETTINGS_TAP
import com.android.launcher3.mx.effects.MxPageEffect
import com.android.launcher3.mx.effects.MxPageEffects
import com.android.launcher3.mx.grid.MxGridSettings
import com.android.launcher3.mx.grid.MxGridSettings.GridSize
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.settings.SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY
import com.android.launcher3.util.PackageManagerHelper.loadPackageName
import com.android.launcher3.util.SettingsCache
import com.android.launcher3.util.SettingsCache.NOTIFICATION_BADGING_URI

/** Notification dots state, matching the old NotificationDotsPreference. */
enum class NotificationDotsState { ON, OFF, MISSING_ACCESS }

/** Reads and writes the values shown on the MX settings page. */
class MxSettingsRepository(private val context: Context) {

    private val prefs = LauncherPrefs.get(context)
    private val idp = InvariantDeviceProfile.INSTANCE.get(context)
    private val component = LauncherComponentProvider.get(context)

    // Grid

    val isGridSupported: Boolean
        get() = idp.deviceType == TYPE_PHONE && !idp.isFixedLandscape &&
            MxGridSettings.baseSize != null

    val currentGrid: GridSize
        get() = MxGridSettings.read(prefs) ?: MxGridSettings.baseSize
            ?: GridSize(idp.numColumns, idp.numRows)

    val defaultGrid: GridSize?
        get() = MxGridSettings.baseSize

    val hotseatCount: Int
        get() = idp.numShownHotseatIcons

    fun applyGrid(size: GridSize) = MxGridSettings.write(prefs, size)

    // Page transition

    var pageEffect: MxPageEffect
        get() = MxPageEffect.fromKey(prefs.get(MxPageEffects.PAGE_EFFECT))
        set(value) = prefs.put(MxPageEffects.PAGE_EFFECT to value.key)

    var edgeBounce: Boolean
        get() = prefs.get(MxPageEffects.EDGE_BOUNCE)
        set(value) = prefs.put(MxPageEffects.EDGE_BOUNCE to value)

    // Notification dots

    val isNotificationDotsSupported: Boolean
        get() = context.resources.getBoolean(R.bool.config_notification_dots_enabled)

    fun notificationDotsState(): NotificationDotsState {
        val enabled = SettingsCache.INSTANCE.get(context).getValue(NOTIFICATION_BADGING_URI)
        if (!enabled) return NotificationDotsState.OFF
        val listeners =
            Settings.Secure.getString(context.contentResolver, NOTIFICATION_ENABLED_LISTENERS)
        val me = ComponentName(context, NotificationListener::class.java)
        val hasAccess = listeners != null &&
            (listeners.contains(me.flattenToString()) ||
                listeners.contains(me.flattenToShortString()))
        return if (hasAccess) NotificationDotsState.ON else NotificationDotsState.MISSING_ACCESS
    }

    fun notificationSettingsIntent(): Intent {
        val extras = Bundle().apply { putString(EXTRA_FRAGMENT_HIGHLIGHT_KEY, "notification_badging") }
        return Intent("android.settings.NOTIFICATION_SETTINGS")
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, extras)
    }

    fun notificationAccessIntent(): Intent {
        val cn = ComponentName(context, NotificationListener::class.java).flattenToString()
        val args = Bundle().apply { putString(EXTRA_FRAGMENT_HIGHLIGHT_KEY, cn) }
        return Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(EXTRA_FRAGMENT_HIGHLIGHT_KEY, cn)
            .putExtra(EXTRA_SHOW_FRAGMENT_ARGS, args)
    }

    // Add new apps to home

    var addNewAppsToHome: Boolean
        get() = prefs.get(ADD_NEW_APPS_TO_HOME)
        set(value) = prefs.put(ADD_NEW_APPS_TO_HOME to value)

    // Search bar

    val isSearchBarSectionSupported: Boolean
        get() = Flags.enableFixedQsbAtBottom()

    fun searchProviderIntent(): Intent? = component.searchRoleApi.getRoleConfigIntent()

    fun searchProviderLabel(): CharSequence {
        val pkg = component.oseManager.oseInfo.value.pkg
        return loadPackageName(context, pkg) ?: context.getText(R.string.search_provider_none)
    }

    var showSearchBar: Boolean
        get() = prefs.get(SHOW_QSB_ON_HOMESCREEN)
        set(value) = prefs.put(SHOW_QSB_ON_HOMESCREEN to value)

    fun canCustomizeSearchBar(): Boolean =
        component.oseWidgetOptionsProvider.getWidgetReconfigureAction() != null &&
            (!Flags.enableFixedQsbAtBottom() || showSearchBar)

    fun customizeSearchBar(activity: Activity) {
        StatsLogManager.newInstance(activity).logger().log(LAUNCHER_QSB_WIDGET_SETTINGS_TAP)
        component.oseWidgetOptionsProvider.getWidgetReconfigureAction()?.invoke(activity)
    }

    private companion object {
        /** Hidden field Settings.Secure.ENABLED_NOTIFICATION_LISTENERS. */
        const val NOTIFICATION_ENABLED_LISTENERS = "enabled_notification_listeners"
        const val EXTRA_SHOW_FRAGMENT_ARGS = ":settings:show_fragment_args"
    }
}
