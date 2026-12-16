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

package com.android.quickstep.dagger;

import android.app.ActivityTaskManager;

import com.android.app.displaylib.DisplayRepository;
import com.android.app.displaylib.DisplaysWithDecorationsRepositoryCompat;
import com.android.app.displaylib.PerDisplayRepository;
import com.android.internal.policy.DesktopModeCompatPolicy;
import com.android.launcher3.LifecycleTracker;
import com.android.launcher3.dagger.LauncherAppComponent;
import com.android.launcher3.dagger.LauncherBaseAppComponent;
import com.android.launcher3.dagger.PerDisplayComponent;
import com.android.launcher3.model.WellbeingModel;
import com.android.launcher3.statehandlers.DesktopVisibilityController;
import com.android.launcher3.taskbar.CueBarInsightRendererService;
import com.android.launcher3.taskbar.TaskbarPopupController.TaskbarPopupShortcutFactoryProvider;
import com.android.launcher3.taskbar.TaskbarRunningTasksFilterFactory;
import com.android.launcher3.taskbar.TaskbarUiStateMonitor;
import com.android.launcher3.taskbar.bubbles.BubbleActivityStarter;
import com.android.launcher3.taskbar.customization.TaskbarFeatureEvaluator;
import com.android.launcher3.taskbar.handoff.HandoffSuggestionRepository;
import com.android.launcher3.taskbar.remoteapps.RemoteAppsPackageProvider;
import com.android.quickstep.FallbackActivityInterface;
import com.android.quickstep.LauncherActivityInterface;
import com.android.quickstep.OverviewComponentObserver;
import com.android.quickstep.RecentsAnimationDeviceState;
import com.android.quickstep.RecentsModel;
import com.android.quickstep.RotationTouchHelper;
import com.android.quickstep.SimpleOrientationTouchTransformer;
import com.android.quickstep.SystemDecorationChangeObserver;
import com.android.quickstep.SystemUiProxy;
import com.android.quickstep.TaskAnimationManager;
import com.android.quickstep.TaskIconCache;
import com.android.quickstep.TaskOverlayFactory;
import com.android.quickstep.TaskUtils;
import com.android.quickstep.TaskViewUtils;
import com.android.quickstep.TopTaskTracker;
import com.android.quickstep.cuebar.data.CueBarInsightProvider;
import com.android.quickstep.cuebar.data.repository.LiveDataIntentCreator;
import com.android.quickstep.input.QuickstepKeyGestureEventsManager;
import com.android.quickstep.inputconsumers.NavHandleLongPressHandler;
import com.android.quickstep.logging.SettingsChangeLogger;
import com.android.quickstep.sysuiconnection.SysUIConnectionTracker;
import com.android.quickstep.util.ActivityPreloadUtil;
import com.android.quickstep.util.AsyncClockEventDelegate;
import com.android.quickstep.util.ContextualSearchHapticManager;
import com.android.quickstep.util.ContextualSearchStateManager;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.quickstep.window.RecentsSurfaceTracker;
import com.android.wm.shell.shared.desktopmode.DesktopState;

import java.util.Set;

/**
 * Launcher Quickstep base component for Dagger injection.
 *
 * This class is not actually annotated as a Dagger component, since it is not used directly as one.
 * Doing so generates unnecessary code bloat.
 *
 * See {@link LauncherAppComponent} for the one actually used.
 */
public interface QuickstepBaseAppComponent extends LauncherBaseAppComponent {

    WellbeingModel getWellbeingModel();

    AsyncClockEventDelegate getAsyncClockEventDelegate();

    SystemUiProxy getSystemUiProxy();

    BubbleActivityStarter getBubbleActivityStarter();

    OverviewComponentObserver getOverviewComponentObserver();

    DesktopState getDesktopState();
    DesktopVisibilityController getDesktopVisibilityController();

    TopTaskTracker getTopTaskTracker();

    ContextualSearchHapticManager getContextualSearchHapticManager();

    ContextualSearchStateManager getContextualSearchStateManager();

    PerDisplayRepository<PerDisplayComponent> getPerDisplayComponentRepository();

    PerDisplayRepository<RecentsAnimationDeviceState> getRecentsAnimationDeviceStateRepository();

    PerDisplayRepository<TaskAnimationManager> getTaskAnimationManagerRepository();

    PerDisplayRepository<RotationTouchHelper> getRotationTouchHelperRepository();

    PerDisplayRepository<RecentsSurfaceManager> getRecentsSurfaceManagerRepository();

    PerDisplayRepository<RecentsSurfaceTracker> getRecentsSurfaceTrackerRepository();

    PerDisplayRepository<TaskbarFeatureEvaluator> getTaskbarFeatureEvaluatorRepository();

    RecentsModel getRecentsModel();

    SettingsChangeLogger getSettingsChangeLogger();

    SimpleOrientationTouchTransformer getSimpleOrientationTouchTransformer();

    SystemDecorationChangeObserver getSystemDecorationChangeObserver();

    DisplayRepository getDisplayRepository();
    NavHandleLongPressHandler getNavHandleLongPressHandler();

    DisplaysWithDecorationsRepositoryCompat getDisplaysWithDecorationsRepositoryCompat();

    /** Returns the factory for TaskbarRunningTasksFilter. */
    TaskbarRunningTasksFilterFactory getTaskbarRunningTasksFilterFactory();

    TaskOverlayFactory getTaskOverlayFactory();

    TaskbarPopupShortcutFactoryProvider getTaskbarPopupShortcutFactoryProvider();

    TaskbarUiStateMonitor getTaskbarUiStateMonitor();

    Set<LifecycleTracker> getLifecycleTrackers();

    QuickstepKeyGestureEventsManager getQuickstepKeyGestureEventsManager();

    DesktopModeCompatPolicy getDesktopModeCompatPolicy();

    FallbackActivityInterface getFallbackActivityInterface();

    LauncherActivityInterface getLauncherActivityInterface();

    /** Returns the singleton utility class for TaskView operations. */
    TaskViewUtils getTaskViewUtils();

    HandoffSuggestionRepository getHandoffSuggestionRepository();

    PerDisplayComponent.Factory getPerDisplayComponentFactory();

    /** Returns the provider for remote apps package. */
    RemoteAppsPackageProvider getRemoteAppsPackageProvider();

    /** Builder for creating a new SysUIConnectionComponent */
    SysUIConnectionComponent.Builder getSysUIConnectionComponentBuilder();
    /** Tracker for active SysUI connection */
    SysUIConnectionTracker getSysUIConnectionTracker();
    /** Utility class for preloading overview */
    ActivityPreloadUtil getActivityPreloadUtil();

    CueBarInsightProvider getCueBarInsightProvider();

    /** Returns the LiveDataIntentCreator for CueBar. */
    LiveDataIntentCreator getLiveDataIntentCreator();

    /** Returns the singleton {@link ActivityTaskManager} instance. */
    ActivityTaskManager getActivityTaskManager();

    /** Returns the singleton {@link TaskUtils} instance. */
    TaskUtils getTaskUtils();

    void inject(CueBarInsightRendererService service);

    TaskIconCache getTaskIconCache();
}
