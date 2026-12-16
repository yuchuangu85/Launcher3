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

package com.android.launcher3.dagger;

import android.content.Context;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherAppState;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.MainProcessInitializer;
import com.android.launcher3.RemoveAnimationSettingsTracker;
import com.android.launcher3.appfunctions.workspace.WorkspaceAppFunctions;
import com.android.launcher3.automation.AutomationRepository;
import com.android.launcher3.backuprestore.LauncherRestoreEventLogger;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.folder.FolderNameSuggestionLoader;
import com.android.launcher3.graphics.GlowMaskCache;
import com.android.launcher3.graphics.GridCustomizationsProxy;
import com.android.launcher3.graphics.ThemeManager;
import com.android.launcher3.graphics.theme.ThemePreference;
import com.android.launcher3.homescreenfiles.FileOperationServiceProxy;
import com.android.launcher3.homescreenfiles.HomeScreenFilesProvider;
import com.android.launcher3.icons.IconChangeTracker;
import com.android.launcher3.icons.LauncherIcons.IconPool;
import com.android.launcher3.logging.DumpManager;
import com.android.launcher3.logging.StatsLogManager;
import com.android.launcher3.model.GridSizeMigrationLogic;
import com.android.launcher3.model.ItemInstallQueue;
import com.android.launcher3.model.LayoutParserFactory;
import com.android.launcher3.model.LoaderCursor.LoaderCursorFactory;
import com.android.launcher3.model.ModelProxyProvider;
import com.android.launcher3.model.ModelWriterFactory;
import com.android.launcher3.model.TestableModelState;
import com.android.launcher3.model.repository.HomeScreenRepository;
import com.android.launcher3.model.repository.StringCacheRepository;
import com.android.launcher3.notification.NotificationRepository;
import com.android.launcher3.organizer.OrganizerComponent;
import com.android.launcher3.pm.InstallSessionHelper;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.provider.RestoreDbTaskHandler;
import com.android.launcher3.qsb.OSEManager;
import com.android.launcher3.qsb.OseWidgetManager;
import com.android.launcher3.qsb.OseWidgetOptionsProvider;
import com.android.launcher3.qsb.QsbWidgetFactory;
import com.android.launcher3.qsb.SearchRoleApi;
import com.android.launcher3.testing.TestInformationHandler;
import com.android.launcher3.util.ApiWrapper;
import com.android.launcher3.util.DaggerSingletonTracker;
import com.android.launcher3.util.DefaultsValueProvider;
import com.android.launcher3.util.DynamicResource;
import com.android.launcher3.util.InstantAppResolver;
import com.android.launcher3.util.LayoutImportExportHelper;
import com.android.launcher3.util.ListenableRef;
import com.android.launcher3.util.LockedUserState;
import com.android.launcher3.util.MSDLPlayerWrapper;
import com.android.launcher3.util.PackageManagerHelper;
import com.android.launcher3.util.PluginManagerWrapper;
import com.android.launcher3.util.ScreenOnTracker;
import com.android.launcher3.util.SettingsCache;
import com.android.launcher3.util.TaskbarModeUtil;
import com.android.launcher3.util.VibratorWrapper;
import com.android.launcher3.util.WallpaperColorHints;
import com.android.launcher3.util.WindowBlurStateConstants;
import com.android.launcher3.util.coroutines.ProductionDispatchers;
import com.android.launcher3.util.window.RefreshRateTracker;
import com.android.launcher3.util.window.WindowManagerProxy;
import com.android.launcher3.widget.LauncherAppWidgetHostView;
import com.android.launcher3.widget.LauncherWidgetHolder.WidgetHolderFactory;
import com.android.launcher3.widget.WidgetHostProvider;
import com.android.launcher3.widget.custom.CustomWidgetManager;
import com.android.launcher3.widget.util.WidgetSizeHandler;
import com.android.launcher3.widgetpicker.WidgetPickerComposeWrapper;
import com.android.launcher3.widgetpicker.datasource.WidgetCreatorAppPackageProvider;

import dagger.BindsInstance;

import javax.inject.Named;

/**
 * Launcher base component for Dagger injection.
 *
 * This class is not actually annotated as a Dagger component, since it is not used directly as one.
 * Doing so generates unnecessary code bloat.
 *
 * See {@link LauncherAppComponent} for the one actually used by AOSP.
 */
public interface LauncherBaseAppComponent {
    DaggerSingletonTracker getDaggerSingletonTracker();
    ApiWrapper getApiWrapper();
    CustomWidgetManager getCustomWidgetManager();
    /** Returns the {@link WidgetCreatorAppPackageProvider} instance. */
    WidgetCreatorAppPackageProvider getWidgetCreatorAppPackageProvider();
    DynamicResource getDynamicResource();
    InstallSessionHelper getInstallSessionHelper();
    ItemInstallQueue getItemInstallQueue();
    RefreshRateTracker getRefreshRateTracker();
    ScreenOnTracker getScreenOnTracker();
    SettingsCache getSettingsCache();
    PackageManagerHelper getPackageManagerHelper();
    PluginManagerWrapper getPluginManagerWrapper();
    VibratorWrapper getVibratorWrapper();
    MSDLPlayerWrapper getMSDLPlayerWrapper();
    WindowManagerProxy getWmProxy();
    LauncherPrefs getLauncherPrefs();
    ThemeManager getThemeManager();
    UserCache getUserCache();
    DisplayController getDisplayController();
    WallpaperColorHints getWallpaperColorHints();
    LockedUserState getLockedUserState();
    InvariantDeviceProfile getIDP();
    IconPool getIconPool();
    RemoveAnimationSettingsTracker getRemoveAnimationSettingsTracker();
    LauncherAppState getLauncherAppState();
    GridCustomizationsProxy getGridCustomizationsProxy();
    FolderNameSuggestionLoader getFolderNameSuggestionLoader();
    LoaderCursorFactory getLoaderCursorFactory();
    WidgetHolderFactory getWidgetHolderFactory();
    WidgetHostProvider getWidgetHostProvider();
    RefreshRateTracker getFrameRateProvider();
    InstantAppResolver getInstantAppResolver();
    DumpManager getDumpManager();
    StatsLogManager.StatsLogManagerFactory getStatsLogManagerFactory();
    /** Returns the instance of LauncherRestoreEventLogger. */
    LauncherRestoreEventLogger getRestoreEventLogger();
    ActivityContextComponent.Builder getActivityContextComponentBuilder();
    WidgetPickerComposeWrapper getWidgetPickerComposeWrapper();
    WidgetSizeHandler getWidgetSizeHandler();
    MainProcessInitializer getMainProcessInitializer();
    /** Returns the factory for creating LauncherAppWidgetHostView */
    LauncherAppWidgetHostView.Factory getWidgetViewFactory();

    OseWidgetManager getOseWidgetManager();
    OSEManager getOseManager();
    OseWidgetOptionsProvider getOseWidgetOptionsProvider();
    SearchRoleApi getSearchRoleApi();

    TestInformationHandler getTestInformationHandler();
    TaskbarModeUtil getTaskbarModeUtil();
    ProductionDispatchers getProductionDispatchers();

    /** Utility class for importing/exporting launcher layout */
    LayoutImportExportHelper getLayoutImportExportHelper();
    /** Returns the layout parser factory for default layout parsing */
    LayoutParserFactory getLayoutParserFactory();
    /** Returns the model writer factory */
    ModelWriterFactory getModelWriterFactory();
    /** Returns new [ModelProxyProvider] */
    ModelProxyProvider getModelProxyProvider();

    @VisibleForTesting
    GridSizeMigrationLogic createNewGridSizeMigrationLogic();
    /** Returns reference to various model objects used for test verification */
    TestableModelState getTestableModelState();

    NotificationRepository getNotificationRepository();
    HomeScreenFilesProvider getHomeScreenFilesProvider();
    FileOperationServiceProxy getFileOperationServiceProxy();

    /** Preferences for icon theme */
    ThemePreference getThemePreference();

    /** Tracker for any app icon changes */
    IconChangeTracker getIconChangeTracker();

    /** Factory for qsb inflation */
    QsbWidgetFactory getQsbWidgetFactory();

    /** Tracker for cross window blur enabled state */
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE) ListenableRef<Boolean> getWindowBlurState();

    /** Returns the StringCacheRepoRepository */
    StringCacheRepository getStringCacheRepoRepository();

    /**  Repository for automated packages information */
    AutomationRepository getAutomationRepository();

    /** Repository for workspace data */
    HomeScreenRepository getHomeScreenRepository();

    /** Returns the WorkspaceAppFunctions instance */
    WorkspaceAppFunctions getWorkspaceAppFunctions();

    /** Provider for default values */
    DefaultsValueProvider getDefaultsValueProvider();

    /** Builder for organizer component */
    OrganizerComponent.Builder getOrganizerComponentBuilder();

    /** Caches BitmapShaders for glow effects */
    GlowMaskCache getGlowMaskCache();

    /** RestoreDbTaskFactory used in testing, otherwise, it is injected normally **/
    @VisibleForTesting
    RestoreDbTaskHandler getRestoreDbTaskFactory();

    /** Builder for LauncherBaseAppComponent. */
    interface Builder {
        @BindsInstance Builder appContext(@ApplicationContext Context context);
        @BindsInstance Builder iconsDbName(@Nullable @Named("ICONS_DB") String dbFileName);
        @BindsInstance Builder setSafeModeEnabled(@Named("SAFE_MODE") boolean safeModeEnabled);
        LauncherBaseAppComponent build();
    }
}
