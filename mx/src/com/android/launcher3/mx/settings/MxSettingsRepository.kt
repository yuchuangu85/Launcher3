package com.android.launcher3.mx.settings

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteException
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.InvariantDeviceProfile.TYPE_TABLET
import com.android.launcher3.LauncherAppState
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherPrefs.Companion.ADD_NEW_APPS_TO_HOME
import com.android.launcher3.LauncherPrefs.Companion.SHOW_QSB_ON_HOMESCREEN
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.R
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.deviceprofile.parser.DeviceTypedMap
import com.android.launcher3.graphics.ThemeManager
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_QSB_WIDGET_SETTINGS_TAP
import com.android.launcher3.mx.drawer.MxDrawerCategoryMode
import com.android.launcher3.mx.effects.MxPageEffect
import com.android.launcher3.mx.effects.MxPageEffects
import com.android.launcher3.mx.effects.MxRemovalAction
import com.android.launcher3.mx.effects.MxRemovalEffect
import com.android.launcher3.mx.effects.MxRemovalEffectPrefs
import com.android.launcher3.mx.folder.MxFolderOpenMode
import com.android.launcher3.mx.folder.MxFolderStyle
import com.android.launcher3.mx.feedback.MxHapticFeedback
import com.android.launcher3.mx.glass.MxDrawerBlur
import com.android.launcher3.mx.glass.MxDrawerBlurStyle
import com.android.launcher3.mx.glass.MxGlass
import com.android.launcher3.mx.glass.MxGlassStyle
import com.android.launcher3.mx.grid.MxGridSettings
import com.android.launcher3.mx.grid.MxGridSettings.GridSize
import com.android.launcher3.mx.icons.MxIconShapes
import com.android.launcher3.mx.icons.MxIconSize
import com.android.launcher3.shapes.IconShapeModel
import com.android.launcher3.notification.NotificationListener
import com.android.launcher3.settings.SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.PackageManagerHelper.loadPackageName
import com.android.launcher3.util.SettingsCache
import com.android.launcher3.util.SettingsCache.NOTIFICATION_BADGING_URI
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext

/** Notification dots state, matching the old NotificationDotsPreference. */
enum class NotificationDotsState { ON, OFF, MISSING_ACCESS }

/** Reads and writes the values shown on the MX settings page. */
class MxSettingsRepository(private val context: Context) {

    private val prefs = LauncherPrefs.get(context)
    private val idp = InvariantDeviceProfile.INSTANCE.get(context)
    private val component = LauncherComponentProvider.get(context)

    // Grid

    val isGridSupported: Boolean
        get() = MxGridSettings.supports(idp) && MxGridSettings.baseSize != null

    val currentGrid: GridSize
        get() = GridSize(idp.numColumns, idp.numRows)

    val defaultGrid: GridSize?
        get() = MxGridSettings.baseSize

    /** Returns a message resource to show for either success or a rejected change. */
    suspend fun applyGrid(size: GridSize): Int {
        if (!isGridSupported) return R.string.mx_grid_apply_failed
        val deviceType = idp.deviceType
        val source = currentGrid
        if (deviceType == TYPE_TABLET && (size.columns < source.columns || size.rows < source.rows)) {
            val fits = try {
                withContext(MODEL_EXECUTOR.asCoroutineDispatcher()) {
                    LauncherAppState.getInstance(context).model.modelDbController.query(
                        arrayOf(Favorites._ID),
                        "${Favorites.CONTAINER} = ? AND (${Favorites.SPANX} > ? OR ${Favorites.SPANY} > ?)",
                        arrayOf(
                            Favorites.CONTAINER_DESKTOP.toString(),
                            size.columns.toString(),
                            size.rows.toString(),
                        ),
                        null,
                    ).use { !it.moveToFirst() }
                }
            } catch (error: SQLiteException) {
                Log.w("MxSettingsRepository", "Could not check desktop item sizes", error)
                return R.string.mx_grid_apply_failed
            }
            if (!fits) return R.string.mx_grid_items_too_large
        }
        if (!isGridSupported || idp.deviceType != deviceType || currentGrid != source) {
            return R.string.mx_grid_apply_failed
        }
        MxGridSettings.write(prefs, deviceType, size)
        return R.string.mx_grid_applied
    }

    // App placement

    var homeOnlyMode: Boolean
        get() = prefs.get(LauncherPrefs.HOME_ONLY_MODE)
        set(value) = prefs.put(LauncherPrefs.HOME_ONLY_MODE to value)

    var drawerCategoryMode: MxDrawerCategoryMode
        get() = MxDrawerCategoryMode.fromKey(prefs.get(MxDrawerCategoryMode.PREF))
        set(value) = prefs.put(MxDrawerCategoryMode.PREF to value.key)

    // Page transition

    var pageEffect: MxPageEffect
        get() = MxPageEffect.fromKey(prefs.get(MxPageEffects.PAGE_EFFECT))
        set(value) = prefs.put(MxPageEffects.PAGE_EFFECT to value.key)

    var edgeBounce: Boolean
        get() = prefs.get(MxPageEffects.EDGE_BOUNCE)
        set(value) = prefs.put(MxPageEffects.EDGE_BOUNCE to value)

    var deleteEffect: MxRemovalEffect
        get() = MxRemovalEffectPrefs.read(prefs, MxRemovalAction.DELETE)
        set(value) = MxRemovalEffectPrefs.write(prefs, MxRemovalAction.DELETE, value)

    var uninstallEffect: MxRemovalEffect
        get() = MxRemovalEffectPrefs.read(prefs, MxRemovalAction.UNINSTALL)
        set(value) = MxRemovalEffectPrefs.write(prefs, MxRemovalAction.UNINSTALL, value)

    var lastRemovalEditAction: MxRemovalAction
        get() = MxRemovalEffectPrefs.readLastEditAction(prefs)
        set(value) = MxRemovalEffectPrefs.writeLastEditAction(prefs, value)

    fun setBothRemovalEffects(effect: MxRemovalEffect) {
        MxRemovalEffectPrefs.writeBoth(prefs, effect)
    }

    var undoRewindEnabled: Boolean
        get() = MxRemovalEffectPrefs.isUndoRewindEnabled(prefs)
        set(value) = MxRemovalEffectPrefs.setUndoRewindEnabled(prefs, value)

    var hapticFeedbackEnabled: Boolean
        get() = prefs.get(MxHapticFeedback.ENABLED)
        set(value) = prefs.put(MxHapticFeedback.ENABLED to value)

    // Icon shape: ThemeManager owns regeneration and model rebinds for this preference.

    val iconShapeOptions: List<IconShapeModel>
        get() = MxIconShapes.options

    var iconShapeKey: String
        get() = MxIconShapes.resolve(prefs.get(ThemeManager.PREF_ICON_SHAPE)).key
        set(value) = prefs.put(ThemeManager.PREF_ICON_SHAPE to MxIconShapes.resolve(value).key)

    // Icon size: InvariantDeviceProfile rebuilds the device profiles when this preference changes.

    var iconSizePercent: Int
        get() = MxIconSize.read(prefs)
        set(value) = MxIconSize.write(prefs, value)

    /** Predefined workspace icon size in dp, used to preview the scaled size. */
    val baseIconSizeDp: Float
        get() = idp.iconSize[DeviceTypedMap.INDEX_DEFAULT]

    var folderStyle: MxFolderStyle
        get() = MxFolderStyle.fromKey(prefs.get(MxFolderStyle.PREF))
        set(value) = prefs.put(MxFolderStyle.PREF to value.key)

    var folderOpenMode: MxFolderOpenMode
        get() = MxFolderOpenMode.fromKey(prefs.get(MxFolderOpenMode.PREF))
        set(value) = prefs.put(MxFolderOpenMode.PREF to value.key)

    var folderGlass: MxGlassStyle
        get() = MxGlassStyle.fromKey(prefs.get(MxGlass.STYLE))
        set(value) = prefs.put(MxGlass.STYLE to value.key)

    var drawerBlurStyle: MxDrawerBlurStyle
        get() = MxDrawerBlurStyle.fromKey(prefs.get(MxDrawerBlur.STYLE))
        set(value) = prefs.put(MxDrawerBlur.STYLE to value.key)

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
