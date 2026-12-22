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

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Process
import android.provider.Settings
import android.text.TextUtils
import android.view.View
import android.widget.Toast
import com.android.launcher3.Flags
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherState
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.config.FeatureFlags
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider
import com.android.launcher3.homescreenfiles.HomeScreenFilesUpdate
import com.android.launcher3.homescreenfiles.HomeScreenFilesUtils
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.IGNORE
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_ENABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_ALL_APPS_TAP_OR_LONGPRESS
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_CREATE_NEW_FOLDER_BUTTON_TAP_OR_LONGPRESS
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_ENABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_NOTIFICATION_DOT_TOGGLE_DISABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_NOTIFICATION_DOT_TOGGLE_ENABLED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_PASTE_BUTTON_TAP_OR_LONGPRESS
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SETTINGS_BUTTON_TAP_OR_LONGPRESS
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WIDGETSTRAY_BUTTON_TAP_OR_LONGPRESS
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemCoordinates
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.organizer.ui.view.FolderCreatorActivity
import com.android.launcher3.organizer.ui.view.OrganizerActivity
import com.android.launcher3.popup.PopupCategory.SYSTEM_SHORTCUT
import com.android.launcher3.popup.ui.StringContainer.FixedString
import com.android.launcher3.qsb.OseDisplayInfo.loadLabel
import com.android.launcher3.testing.TestLogging
import com.android.launcher3.testing.shared.TestProtocol
import com.android.launcher3.util.PackageUserKey
import com.android.launcher3.util.SettingsCache
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.views.OptionsPopupView.OptionItem
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.WidgetManagerHelper
import com.android.launcher3.widgetpicker.datasource.WidgetCreatorAppPackageProvider

/** Class to create default set of long-press options. */
object WorkspaceLongPressOptions {

    @JvmStatic
    @JvmOverloads
    fun getAll(ctx: Context, addA11yTargets: Boolean = false): List<PopupData> = buildList {
        if (Flags.enableWidgetsSectionInOptionsMenu()) {
            addCreateCustomWidgetOption(ctx)
        }
        if (Flags.enablePapercutHitContextMenuChanges()) {
            addHomeScreenFilesOptions(ctx)
            addWidgetsOption(ctx)
            addWallpaperOption()
            addNotificationDotToggle(ctx)
            addAddNewAppsToggle(ctx)
            addAlwaysShowTaskbarToggle(ctx)
        } else {
            addWallpaperOption()
            addWidgetsOption(ctx)
            addEditHomeScreenOption()
            addAllAppsOption(ctx)
            addPrivateSpaceOption(ctx)
            addFolderCreationOption()
            addHomeOrganizerOption()
            addSettingsOption()
            addHomeScreenFilesOptions(ctx)
        }
        if (addA11yTargets) addOverlayTarget(ctx)
    }

    private fun MutableList<PopupData>.addCreateCustomWidgetOption(ctx: Context) {
        val componentName =
            WidgetCreatorAppPackageProvider.INSTANCE.get(ctx)?.componentChanges?.value ?: return
        val pkgName = componentName.packageName

        add(
            PopupData(
                R.drawable.ic_widget,
                R.string.create_a_custom_widget,
                SYSTEM_SHORTCUT,
                IGNORE,
            ) { ac, _, _ ->
                val launcher =
                    ActivityContext.lookupContextNoThrow<Launcher>(ac.asContext())
                        ?: return@PopupData
                val providerInfo =
                    WidgetManagerHelper(launcher)
                        .getAllProviders(PackageUserKey(pkgName, Process.myUserHandle()))
                        .firstOrNull { it.configure != null } ?: return@PopupData

                val launcherProviderInfo =
                    LauncherAppWidgetProviderInfo.fromProviderInfo(launcher, providerInfo)
                val pendingAddItemInfo =
                    PendingAddWidgetInfo(launcherProviderInfo, Favorites.CONTAINER_DESKTOP)
                launcher.accessibilityDelegate?.addToWorkspace(
                    pendingAddItemInfo,
                    /* accessibility= */ false,
                    /* finishCallback= */ null,
                )
            }
        )
    }

    private fun MutableList<PopupData>.addWallpaperOption() {
        add(
            PopupData(
                R.drawable.ic_palette,
                R.string.styles_wallpaper_button_text,
                SYSTEM_SHORTCUT,
                IGNORE,
            ) { ac, _, v ->
                startWallpaperPicker(ac, v)
            }
        )
    }

    private fun MutableList<PopupData>.addWidgetsOption(ctx: Context) {
        if (ctx.resources.getBoolean(R.bool.config_widgets_enabled)) {
            add(
                PopupData(
                    R.drawable.ic_widget,
                    if (Flags.enablePapercutHitContextMenuChanges()) R.string.browse_widgets
                    else R.string.widget_button_text,
                    SYSTEM_SHORTCUT,
                    LAUNCHER_WIDGETSTRAY_BUTTON_TAP_OR_LONGPRESS,
                ) { ac, _, _ ->
                    openWidgetPicker(ac.asContext())
                }
            )
        }
    }

    private fun MutableList<PopupData>.addEditHomeScreenOption() {
        if (FeatureFlags.MULTI_SELECT_EDIT_MODE.get()) {
            add(
                PopupData(
                    R.drawable.enter_home_gardening_icon,
                    R.string.edit_home_screen,
                    SYSTEM_SHORTCUT,
                    LAUNCHER_SETTINGS_BUTTON_TAP_OR_LONGPRESS,
                ) { ac, _, _ ->
                    (ac as? Launcher)?.stateManager?.goToState(LauncherState.EDIT_MODE)
                }
            )
        }
    }

    private fun MutableList<PopupData>.addAllAppsOption(ctx: Context) {
        if (LauncherPrefs.isHomeOnlyModeEnabled(ctx)) return
        add(
            PopupData(
                R.drawable.ic_apps,
                R.string.all_apps_button_label,
                SYSTEM_SHORTCUT,
                LAUNCHER_ALL_APPS_TAP_OR_LONGPRESS,
            ) { ac, _, _ ->
                (ac as? Launcher)?.apply {
                    activityComponent.keyboardStateManager.launchedFromA11y = true
                    stateManager.goToState(LauncherState.ALL_APPS)
                }
            }
        )
    }

    private fun MutableList<PopupData>.addPrivateSpaceOption(ctx: Context) {
        val launcher = ActivityContext.lookupContextNoThrow<Launcher>(ctx) ?: return
        if (!launcher.canOpenPrivateSpaceEntry()) return
        add(
            PopupData(
                R.drawable.ic_lock,
                R.string.private_space_label,
                SYSTEM_SHORTCUT,
                IGNORE,
            ) { ac, _, _ ->
                ActivityContext.lookupContextNoThrow<Launcher>(ac.asContext())?.openPrivateSpace()
            }
        )
    }

    private fun MutableList<PopupData>.addFolderCreationOption() {
        if (Flags.condoPlanner()) {
            add(
                PopupData(
                    R.drawable.ic_create_app_groups,
                    R.string.settings_folder_creation,
                    SYSTEM_SHORTCUT,
                    LAUNCHER_SETTINGS_BUTTON_TAP_OR_LONGPRESS,
                ) { ac, _, _ ->
                    ac.asContext()
                        .startActivity(
                            Intent(ac.asContext(), FolderCreatorActivity::class.java)
                                .setPackage(ac.asContext().packageName)
                        )
                }
            )
        }
    }

    private fun MutableList<PopupData>.addHomeOrganizerOption() {
        if (Flags.condoPlanner() || Flags.condoPlannerJustOverview()) {
            add(
                PopupData(
                    R.drawable.condo_planner_icon,
                    R.string.settings_home_organizer,
                    SYSTEM_SHORTCUT,
                    LAUNCHER_SETTINGS_BUTTON_TAP_OR_LONGPRESS,
                ) { ac, _, _ ->
                    val launcher = ac as? Launcher
                    val currentScreenId =
                        launcher?.workspace?.let { it.getScreenIdForPageIndex(it.currentPage) }
                            ?: -1
                    ac.asContext()
                        .startActivity(
                            Intent(ac.asContext(), OrganizerActivity::class.java)
                                .setPackage(ac.asContext().packageName)
                                .putExtra(
                                    OrganizerActivity.EXTRA_MODE,
                                    OrganizerActivity.MODE_WORKSPACE,
                                )
                                .putExtra(
                                    OrganizerActivity.EXTRA_CURRENT_SCREEN_ID,
                                    currentScreenId,
                                )
                        )
                }
            )
        }
    }

    private fun MutableList<PopupData>.addSettingsOption() {
        add(
            PopupData(
                R.drawable.ic_setting,
                R.string.settings_button_text,
                SYSTEM_SHORTCUT,
                LAUNCHER_SETTINGS_BUTTON_TAP_OR_LONGPRESS,
            ) { ac, _, _ ->
                TestLogging.recordEvent(TestProtocol.SEQUENCE_MAIN, "start: startSettings")
                ac.asContext()
                    .startActivity(
                        Intent(Intent.ACTION_APPLICATION_PREFERENCES)
                            .setPackage(ac.asContext().packageName)
                            .addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                            )
                    )
            }
        )
    }

    private fun MutableList<PopupData>.addHomeScreenFilesOptions(ctx: Context) {
        HomeScreenFilesProvider.INSTANCE[ctx].run {
            ActivityContext.lookupContextNoThrow<Launcher>(ctx) ?: return
            if (canCreateNewFolder()) {
                add(
                    PopupData(
                        R.drawable.ic_create_new_folder,
                        R.string.create_new_folder_button_text,
                        SYSTEM_SHORTCUT,
                        LAUNCHER_CREATE_NEW_FOLDER_BUTTON_TAP_OR_LONGPRESS,
                    ) { activityContext, _, _ ->
                        createNewFolder(activityContext)
                    }
                )
            }

            if (HomeScreenFilesUtils.canPasteFromClipboard(ctx)) {
                add(
                    PopupData(
                        R.drawable.ic_paste,
                        R.string.settings_paste_button_text,
                        SYSTEM_SHORTCUT,
                        LAUNCHER_PASTE_BUTTON_TAP_OR_LONGPRESS,
                    ) { activityContext, _, _ ->
                        HomeScreenFilesUtils.pasteFromClipboard(activityContext)
                    }
                )
            }
        }
    }

    private fun MutableList<PopupData>.addNotificationDotToggle(ctx: Context) {
        add(
            PopupData(
                R.drawable.ic_notifications_unread_filled,
                R.string.notification_dots_service_title,
                SYSTEM_SHORTCUT,
                IGNORE,
                HOME_SETTING_TOGGLE_TYPE,
                PopupToggleState(
                    isChecked = {
                        SettingsCache.INSTANCE.get(ctx)
                            .getValue(SettingsCache.NOTIFICATION_BADGING_URI)
                    },
                    enableEventId = LAUNCHER_NOTIFICATION_DOT_TOGGLE_ENABLED,
                    disableEventId = LAUNCHER_NOTIFICATION_DOT_TOGGLE_DISABLED,
                ),
            ) { activityContext, _, _ ->
                val context = activityContext.asContext()
                val currentValue =
                    SettingsCache.INSTANCE.get(context)
                        .getValue(SettingsCache.NOTIFICATION_BADGING_URI)
                Settings.Secure.putInt(
                    context.contentResolver,
                    SETTING_NOTIFICATION_BADGING,
                    if (currentValue) 0 else 1,
                )
            }
        )
    }

    private fun MutableList<PopupData>.addAddNewAppsToggle(ctx: Context) {
        add(
            PopupData(
                R.drawable.ic_apps,
                R.string.add_new_apps_to_home_screen,
                SYSTEM_SHORTCUT,
                IGNORE,
                HOME_SETTING_TOGGLE_TYPE,
                PopupToggleState(
                    isChecked = { LauncherPrefs.get(ctx).get(LauncherPrefs.ADD_NEW_APPS_TO_HOME) },
                    enableEventId = LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_ENABLED,
                    disableEventId = LAUNCHER_ADD_NEW_APPS_TO_HOME_SCREEN_TOGGLE_DISABLED,
                ),
            ) { activityContext, _, _ ->
                val context = activityContext.asContext()
                val currentValue =
                    LauncherPrefs.get(context).get(LauncherPrefs.ADD_NEW_APPS_TO_HOME)
                LauncherPrefs.get(context).put(LauncherPrefs.ADD_NEW_APPS_TO_HOME, !currentValue)
            }
        )
    }

    private fun MutableList<PopupData>.addAlwaysShowTaskbarToggle(ctx: Context) {
        add(
            PopupData(
                R.drawable.ic_visibility_filled,
                R.string.always_show_taskbar,
                SYSTEM_SHORTCUT,
                IGNORE,
                HOME_SETTING_TOGGLE_TYPE,
                PopupToggleState(
                    isChecked = {
                        LauncherPrefs.get(ctx).get(LauncherPrefs.TASKBAR_PINNING_IN_DESKTOP_MODE)
                    },
                    enableEventId = LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_ENABLED,
                    disableEventId = LAUNCHER_DESKTOP_MODE_TASKBAR_PINNED_TOGGLE_DISABLED,
                ),
            ) { activityContext, _, _ ->
                val context = activityContext.asContext()
                val currentValue =
                    LauncherPrefs.get(context).get(LauncherPrefs.TASKBAR_PINNING_IN_DESKTOP_MODE)
                LauncherPrefs.get(context)
                    .put(LauncherPrefs.TASKBAR_PINNING_IN_DESKTOP_MODE, !currentValue)
            }
        )
    }

    private fun MutableList<PopupData>.addOverlayTarget(ctx: Context) {
        val launcher = ActivityContext.lookupContextNoThrow<Launcher>(ctx) ?: return
        if (launcher.workspace.currentPage > 0) return
        if (!launcher.workspace.hasOverlay()) return
        val oseLabel = ctx.appComponent.oseManager.oseInfo.value.loadLabel(ctx)
        add(
            PopupData(
                R.string.scroll_to_minus_one_action,
                R.drawable.ic_chevron_start,
                FixedString(ctx.getString(R.string.scroll_to_minus_one_action, oseLabel)),
                SYSTEM_SHORTCUT,
                IGNORE,
                HOME_SETTING_TOGGLE_TYPE,
            ) { _, _, _ ->
                launcher.overlayManager.openOverlay()
            }
        )
    }

    @JvmStatic
    fun getAllAsOptionItems(context: Context): List<OptionItem> =
        getAll(context).map {
            OptionItem(it.label.getText(context), context.getDrawable(it.iconResId), it.eventId) { v
                ->
                it.popupAction.invoke(ActivityContext.lookupContext(v.context), ItemInfo(), v)
                true
            }
        }

    /**
     * Event handler for the wallpaper picker button that appears after a long press on the home
     * screen.
     */
    private fun startWallpaperPicker(ac: ActivityContext, v: View) {
        val launcher = ac as? Launcher ?: return
        if (!Utilities.isWallpaperAllowed(launcher)) {
            val message =
                if (launcher.stringCache != null) launcher.stringCache!!.disabledByAdminMessage
                else launcher.getString(R.string.msg_disabled_by_admin)
            Toast.makeText(launcher, message, Toast.LENGTH_SHORT).show()
            return
        }
        val intent =
            Intent(Intent.ACTION_SET_WALLPAPER)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK)
                .putExtra(EXTRA_WALLPAPER_OFFSET, launcher.workspace.wallpaperOffsetForCenterPage)
                .putExtra(EXTRA_WALLPAPER_LAUNCH_SOURCE, "app_launched_launcher")
                .putExtra(EXTRA_WALLPAPER_FLAVOR, "focus_wallpaper")
        if (launcher.resources.getBoolean(R.bool.desktop_form_factor)) {
            intent.putExtra(EXTRA_WALLPAPER_DESTINATION, DESTINATION_WALLPAPER_CATEGORIES)
        }
        val pickerPackage = launcher.getString(R.string.wallpaper_picker_package)
        if (!TextUtils.isEmpty(pickerPackage)) {
            intent.setPackage(pickerPackage)
        }
        launcher.startActivitySafely(
            v,
            intent,
            WorkspaceItemInfo().also {
                it.intent = intent
                it.container = Favorites.CONTAINER_SETTINGS
            },
        )
    }

    private fun createNewFolder(activityContext: ActivityContext) {
        val launcher = activityContext as? Launcher ?: return

        // NOTE: This causes the launcher to auto-scroll to the new file system folder once created
        // provided that no further touch interaction occurs during the async operation.
        launcher.resetLastTouchUpTime()

        HomeScreenFilesProvider.INSTANCE[launcher].createNewFolder(
                HomeScreenFilesUpdate.Extras.builder()
                    .findSpaceStartingFrom(WorkspaceItemCoordinates(launcher.currentScreenId))
                    .build()
            )
            .whenComplete { result: Boolean?, throwable: Throwable? ->
                if (throwable != null || result != true) {
                    launcher.runOnUiThread {
                        Toast.makeText(launcher, R.string.something_went_wrong, Toast.LENGTH_SHORT)
                            .show()
                    }
                }
            }
    }

    /** Opens the widget picker UI. Returns true if opened. */
    @JvmStatic
    fun openWidgetPicker(ctx: Context): Boolean {
        if (ctx.packageManager.isSafeMode) {
            Toast.makeText(ctx, R.string.safemode_widget_error, Toast.LENGTH_SHORT).show()
            return false
        } else if (ctx is Activity) {
            val intent = Intent(Intent.ACTION_PICK)
            intent.setPackage(ctx.packageName)
            ctx.startActivity(intent)
        } else {
            val intent =
                Intent(Intent.ACTION_MAIN).apply {
                    addCategory(Intent.CATEGORY_HOME)
                    setPackage(ctx.packageName)
                    putExtra(Launcher.EXTRA_OPEN_WIDGET_PICKER, true)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
            ctx.startActivity(intent)
        }
        return true
    }

    /** Returns the ID of the currently displayed screen. */
    private val Launcher.currentScreenId
        get() = workspace.run { getScreenIdForPageIndex(currentPage) }

    // An intent extra to indicate the horizontal scroll of the wallpaper.
    private const val EXTRA_WALLPAPER_OFFSET = "com.android.launcher3.WALLPAPER_OFFSET"
    private const val EXTRA_WALLPAPER_FLAVOR = "com.android.launcher3.WALLPAPER_FLAVOR"
    // An intent extra to indicate the launch source by launcher.
    private const val EXTRA_WALLPAPER_LAUNCH_SOURCE = "com.android.wallpaper.LAUNCH_SOURCE"
    private const val EXTRA_WALLPAPER_DESTINATION = "destination"
    private const val DESTINATION_WALLPAPER_CATEGORIES = "wallpaper_categories"
    private const val SETTING_NOTIFICATION_BADGING = "notification_badging"

    const val HOME_SETTING_TOGGLE_TYPE = "home_setting_toggle"
}
