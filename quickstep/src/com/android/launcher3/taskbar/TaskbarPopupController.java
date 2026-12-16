/*
 * Copyright (C) 2021 The Android Open Source Project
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
package com.android.launcher3.taskbar;

import static com.android.launcher3.Flags.allAppsSurface;
import static com.android.launcher3.InvariantDeviceProfile.TYPE_DESKTOP;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS_PREDICTION;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT;
import static com.android.launcher3.model.data.AppInfo.COMPONENT_KEY_COMPARATOR;
import static com.android.launcher3.model.data.AppInfo.PACKAGE_KEY_COMPARATOR;
import static com.android.launcher3.popup.PopupEventLoggerKt.logEvent;
import static com.android.launcher3.popup.SystemShortcut.APP_INFO;
import static com.android.launcher3.popup.SystemShortcut.BUBBLE_SHORTCUT;
import static com.android.launcher3.popup.SystemShortcut.UNINSTALL_APP;
import static com.android.window.flags.Flags.enableOverflowButtonForTaskbarPinnedItems;

import android.view.View;

import androidx.annotation.AnyThread;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.Flags;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherModel;
import com.android.launcher3.allapps.AllAppsStore;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.model.WellbeingModel;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.TaskItemInfo;
import com.android.launcher3.popup.Popup;
import com.android.launcher3.popup.PopupCategory;
import com.android.launcher3.popup.PopupContainer;
import com.android.launcher3.popup.PopupContainerWithArrow;
import com.android.launcher3.popup.PopupController;
import com.android.launcher3.popup.PopupEvent;
import com.android.launcher3.popup.SystemShortcut;
import com.android.launcher3.popup.TaskbarPopupItemDragHandler;
import com.android.launcher3.popup.ui.PopupItem;
import com.android.launcher3.splitscreen.SplitShortcut;
import com.android.launcher3.util.ComponentKey;
import com.android.launcher3.views.ActivityContext;
import com.android.quickstep.util.SingleTask;
import com.android.wm.shell.shared.desktopmode.DesktopModeStatus;

import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import javax.inject.Inject;

/**
 * Implements interfaces required to show and allow interacting with a PopupContainerWithArrow.
 * Controls the long-press menu on Taskbar and AllApps icons.
 */
public class TaskbarPopupController implements TaskbarControllers.LoggableTaskbarController,
        PopupController {

    private static final SystemShortcut.Factory<BaseTaskbarContext> WIDGETS_FACTORY =
            new SystemShortcut.WidgetsFactory<>();

    private static final SystemShortcut.Factory<BaseTaskbarContext> PAUSE_APP_FACTORY =
            new WellbeingModel.WellbeingShortcutFactory<>();

    private static final SystemShortcut.Factory<BaseTaskbarContext> WIDGETS =
            (context, itemInfo, originalView) -> {
                if (!allAppsSurface()) {
                    return null;
                }
                if (itemInfo.container != CONTAINER_ALL_APPS
                        && itemInfo.container != CONTAINER_ALL_APPS_PREDICTION) {
                    return null;
                }
                return WIDGETS_FACTORY.getShortcut(context, itemInfo, originalView);
            };

    private static final SystemShortcut.Factory<BaseTaskbarContext> ADD_TO_HOME_SCREEN =
            (context, itemInfo, originalView) -> {
                if (!context.canAddWorkspaceShortcut() || !allAppsSurface()) {
                    return null;
                }
                if (itemInfo.container != CONTAINER_ALL_APPS
                        && itemInfo.container != CONTAINER_ALL_APPS_PREDICTION) {
                    return null;
                }
                return new SystemShortcut.AddToHomeScreen<>(context, itemInfo, originalView);
            };

    private static final SystemShortcut.Factory<BaseTaskbarContext> PAUSE_APP =
            (context, itemInfo, originalView) -> {
                if (!allAppsSurface()) {
                    return null;
                }
                if (itemInfo.container != CONTAINER_ALL_APPS
                        && itemInfo.container != CONTAINER_ALL_APPS_PREDICTION) {
                    return null;
                }
                return PAUSE_APP_FACTORY.getShortcut(context, itemInfo, originalView);
            };

    private final TaskbarActivityContext mContext;

    // Initialized in init.
    private TaskbarControllers mControllers;
    private AppInfo[] mAppInfosList = AppInfo.EMPTY_ARRAY;
    private ManageWindowsTaskbarShortcut<BaseTaskbarContext> mManageWindowsTaskbarShortcut;

    public TaskbarPopupController(TaskbarActivityContext context) {
        mContext = context;
    }

    public void init(TaskbarControllers controllers) {
        mControllers = controllers;
    }

    public void onDestroy() {
        cleanUpMultiInstanceMenuReference();
    }

    /** Closes the multi-instance menu if it is enabled and currently open. */
    public void maybeCloseMultiInstanceMenu() {
        if (Flags.enableMultiInstanceMenuTaskbar() && mManageWindowsTaskbarShortcut != null) {
            mManageWindowsTaskbarShortcut.closeMultiInstanceMenu();
            cleanUpMultiInstanceMenuReference();
        }
    }

    /** Releases the reference to the Taskbar multi-instance menu */
    public void cleanUpMultiInstanceMenuReference() {
        mManageWindowsTaskbarShortcut = null;
    }

    // Create a Stream of all applicable system shortcuts
    @VisibleForTesting
    Stream<SystemShortcut.Factory<BaseTaskbarContext>> getSystemShortcuts() {
        // append split options to APP_INFO shortcut if not in Desktop Windowing mode, the order
        // here will reflect in the popup
        ArrayList<SystemShortcut.Factory<BaseTaskbarContext>> shortcuts = new ArrayList<>();
        shortcuts.add(castFactory(mContext.getActivityComponent().getPinToTaskbarShortcut()));
        shortcuts.add(castFactory(APP_INFO));
        shortcuts.add(PAUSE_APP);
        shortcuts.add(WIDGETS);
        shortcuts.add(ADD_TO_HOME_SCREEN);
        LauncherComponentProvider.get(mContext).getTaskbarPopupShortcutFactoryProvider()
                .getSupportedShortcuts().forEach(f -> shortcuts.add(castFactory(f)));
        if (Flags.enableDesktopAllAppsUninstall()) {
            shortcuts.add((context, itemInfo, originalView) -> {
                if (itemInfo.container != CONTAINER_ALL_APPS) {
                    return null;
                }
                if (InvariantDeviceProfile.INSTANCE.get(context).deviceType != TYPE_DESKTOP) {
                    return null;
                }
                return castFactory(UNINSTALL_APP).getShortcut(context, itemInfo, originalView);
            });
        }
        shortcuts.add(SplitShortcut.getShortcutFactory());
        if (mControllers.taskbarActivityContext.areAppBubblesSupported()) {
            shortcuts.add(castFactory(BUBBLE_SHORTCUT));
        }

        if (Flags.enableMultiInstanceMenuTaskbar()
                && DesktopModeStatus.canEnterDesktopMode(mContext)
                && !mControllers.taskbarStashController.isInOverview()) {
            maybeCloseMultiInstanceMenu();
            shortcuts.addAll(getMultiInstanceMenuOptions().toList());
        }

        if (!mControllers.taskbarStashController.isInOverview()
                && mControllers.taskbarDesktopModeController.shouldShowDesktopTasksInTaskbar(
                        mContext.getDisplayId())) {
            shortcuts.add(createCloseAppTaskbarShortcutFactory());
        }
        return shortcuts.stream();
    }

    @Override
    public void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(prefix + "TaskbarPopupController:");
    }

    @Nullable
    @Override
    public Popup show(@NonNull View view) {
        if (PopupController.shouldUseInjectablePopupController()) {
            BaseTaskbarContext context = ActivityContext.lookupContext(view.getContext());
            return context.getActivityComponent().getPopupController().show(view);
        }
        if (view instanceof FolderIcon folder) {
            return showPopupContainerForFolder(folder);
        }

        BubbleTextView icon = (BubbleTextView) view;
        BaseTaskbarContext context = ActivityContext.lookupContext(icon.getContext());
        if (PopupContainer.getOpen(context) != null) {
            // There is already an items container open, so don't open this one.
            icon.clearFocus();
            return null;
        }

        ItemInfo itemInfo = PopupController.getItemInfoForDragFromViewTag(context, icon.getTag());
        if (itemInfo == null) return null;

        PopupContainerWithArrow<BaseTaskbarContext> container;
        int deepShortcutCount = mContext.getActivityComponent()
                .getPopupDataProvider().getShortcutCountForItem(itemInfo);
        // TODO(b/198438631): add support for INSTALL shortcut factory
        final ItemInfo finalInfo = itemInfo;
        List<SystemShortcut<BaseTaskbarContext>> systemShortcuts = getSystemShortcuts()
                .map(s -> s.getShortcut(context, finalInfo, icon))
                .filter(Objects::nonNull)
                .collect(Collectors.toList());

        container = PopupContainerWithArrow.create(context, /* originalView */ icon,
                /*itemInfo */ itemInfo,
                /* updateIconUi */ false);
        container.setDeepShortcutDragHandler(new TaskbarDeepShortcutDragHandler(context));
        if (Flags.expandableLongPressMenu()) {
            List<PopupItem> systemShortcutPopups =
                    systemShortcuts.stream().map(shortcut -> new PopupItem(
                            shortcut.getIconResId(),
                            shortcut.getLabel(),
                            () -> {
                                shortcut.onClick(icon);
                                return kotlin.Unit.INSTANCE;
                            },
                            shortcut.mIsCollapsible
                                    ? PopupCategory.SYSTEM_SHORTCUT
                                    : PopupCategory.SYSTEM_SHORTCUT_FIXED)
                    ).toList();
            container.showComposePopup(
                    systemShortcutPopups,
                    deepShortcutCount);
        } else {
            // TODO (b/198438631): configure for taskbar/context
            container.populateAndShowRows(deepShortcutCount, systemShortcuts);
        }
        container.setItemDragHandler(new TaskbarPopupItemDragHandler(mContext));
        context.getDragController().addDragSessionListener(container);
        container.requestFocus();

        // Make focusable to receive back events
        context.onPopupVisibilityChanged(true);
        container.addOnCloseCallback(() -> {
            context.getDragLayer().post(() -> context.onPopupVisibilityChanged(false));
        });

        logEvent(context.getStatsLogManager(), itemInfo.itemType, PopupEvent.OPEN);

        return container;
    }

    private PopupContainerWithArrow<BaseTaskbarContext> showPopupContainerForFolder(
            FolderIcon folder) {
        if (!(folder.getTag() instanceof ItemInfo itemInfo)
                || itemInfo.container != CONTAINER_HOTSEAT) {
            return null;
        }
        BaseTaskbarContext context = ActivityContext.lookupContext(folder.getContext());
        PopupContainerWithArrow<BaseTaskbarContext> container = PopupContainerWithArrow.create(
                context, /* originalView */ folder,
                /*itemInfo */ itemInfo,
                /* updateIconUi */ false);
        // TODO (b/198438631): configure for taskbar/context
        SystemShortcut.Factory<BaseTaskbarContext> pinShortcutFactory =
                castFactory(mContext.getActivityComponent().getPinToTaskbarShortcut());
        SystemShortcut<BaseTaskbarContext> pinShortcut =
                pinShortcutFactory.getShortcut(context, itemInfo, folder);
        if (pinShortcut == null) return null;

        container.showSystemShortcuts(List.of(pinShortcut));
        container.requestFocus();

        // Make focusable to receive back events
        context.onPopupVisibilityChanged(true);
        container.addOnCloseCallback(() -> {
            context.getDragLayer().post(() -> context.onPopupVisibilityChanged(false));
        });

        logEvent(context.getStatsLogManager(), itemInfo.itemType, PopupEvent.OPEN);

        return container;
    }

    /**
     * Set the list of AppInfos to be able to pull from later
     */
    public void setApps(AppInfo[] apps) {
        mAppInfosList = apps;
    }

    /**
     * Finds and returns an AppInfo object from a list, using its ComponentKey for identification.
     * Based off of {@link com.android.launcher3.allapps.AllAppsStore#getApp(ComponentKey)}
     * since we cannot access AllAppsStore from here.
     */
    public AppInfo getApp(ComponentKey key) {
        if (key == null) {
            return null;
        }
        if (LauncherModel.useModelRepositoryBinding()) {
            AllAppsStore appsStore = mContext.getActivityComponent().getAppsStore();
            AppInfo app = appsStore.getApp(key);
            if (app != null) {
                return app;
            }

            return appsStore.getApp(key, AppInfo.PACKAGE_KEY_COMPARATOR);
        }

        AppInfo tempInfo = new AppInfo();
        tempInfo.componentName = key.componentName;
        tempInfo.user = key.user;
        int index = Arrays.binarySearch(mAppInfosList, tempInfo, COMPONENT_KEY_COMPARATOR);
        if (index < 0) {
            index = Arrays.binarySearch(mAppInfosList, tempInfo, PACKAGE_KEY_COMPARATOR);
        }
        return index < 0 ? null : mAppInfosList[index];
    }

    /**
     * Returns a stream of Multi Instance menu options if an app supports it.
     */
    Stream<SystemShortcut.Factory<BaseTaskbarContext>> getMultiInstanceMenuOptions() {
        SystemShortcut.Factory<BaseTaskbarContext> newWindowFactory =
                createNewWindowShortcutFactory();
        if (Flags.enableTaskbarIconDesktopClicks()) {
            return Stream.of(newWindowFactory);
        }
        return Stream.of(newWindowFactory, createManageWindowsShortcutFactory());
    }

    /**
     * Creates a factory function representing a "New Window" menu item only if the calling app
     * supports multi-instance.
     * @return A factory function to be used in populating the long-press menu.
     */
    SystemShortcut.Factory<BaseTaskbarContext> createNewWindowShortcutFactory() {
        return (context, itemInfo, originalView) -> {
            if (shouldShowMultiInstanceOptions(itemInfo)) {
                return new NewWindowTaskbarShortcut<>(context, itemInfo, originalView);
            }
            return null;
        };
    }

    /**
     * Creates a factory function representing a "Manage Windows" menu item only if the calling app
     * supports multi-instance. This menu item shows the open instances of the calling app.
     * @return A factory function to be used in populating the long-press menu.
     */
    public SystemShortcut.Factory<BaseTaskbarContext> createManageWindowsShortcutFactory() {
        return (context, itemInfo, originalView) -> {
            if (!isAppRunning(itemInfo) || !shouldShowMultiInstanceOptions(itemInfo)) {
                return null;
            }
            mManageWindowsTaskbarShortcut = new ManageWindowsTaskbarShortcut<>(
                    context, itemInfo, originalView, mControllers);
            return mManageWindowsTaskbarShortcut;
        };
    }

    /**
     * Toggle the multi-instance menu on and off for the given icon view.
     */
    public void toggleMultiInstanceMenu(View originalView) {
        if (isManageWindowsViewOpen()) {
            maybeCloseMultiInstanceMenu();
            return;
        }

        Object tag = originalView.getTag();
        ItemInfo itemInfo = null;

        if (tag instanceof ItemInfo) {
            itemInfo = (ItemInfo) tag;
        } else if (tag instanceof SingleTask singleTask) {
            itemInfo = singleTask.makeWorkspaceItem(mContext);
        }

        if (itemInfo == null) {
            return;
        }

        if (mManageWindowsTaskbarShortcut != null) {
            mManageWindowsTaskbarShortcut.closeMultiInstanceMenu();
        }
        mManageWindowsTaskbarShortcut = new ManageWindowsTaskbarShortcut<>(
                mContext, itemInfo, originalView, mControllers);
        mManageWindowsTaskbarShortcut.activate();
    }

    public boolean isManageWindowsViewOpen() {
        return mManageWindowsTaskbarShortcut != null
                && mManageWindowsTaskbarShortcut.isMultiInstanceMenuOpen();
    }

    /**
     * Creates a factory function representing a "Close" menu item only if the calling app
     * is in Desktop Mode.
     * @return A factory function to be used in populating the long-press menu.
     */
    @Nullable
    @VisibleForTesting
    SystemShortcut.Factory<BaseTaskbarContext> createCloseAppTaskbarShortcutFactory() {
        return (context, itemInfo, originalView) -> {
            if (!isAppRunning(itemInfo)) {
                return null;
            }
            return new CloseAppTaskbarShortcut<>(context, itemInfo, originalView, mControllers);
        };
    }

    /**
     * Determines whether to show multi-instance options for a given item.
     */
    private boolean shouldShowMultiInstanceOptions(ItemInfo itemInfo) {
        ComponentKey key = itemInfo.getComponentKey();
        AppInfo app = getApp(key);
        // When a running tasks icon is associated with an item info by looking it up in appsStore,
        // it ends up having CONTAINER_ALL_APPS item info even if it's at the unpinned running apps
        // area. Adding a TaskItemInfo check to avoid running apps being filtered out.
        return app != null && app.supportsMultiInstance()
                && (itemInfo instanceof TaskItemInfo || itemInfo.container != CONTAINER_ALL_APPS);
    }

    /**
     * Determines whether the app is running or not.
     *
     * @return true if the app is running, false otherwise.
     */
    private boolean isAppRunning(ItemInfo itemInfo) {
        return mControllers.taskbarRecentAppsController
                .getTaskbarItemState(itemInfo)
                .getRunningAppState() != BubbleTextView.RunningAppState.NOT_RUNNING;
    }

    /**
     * @return whether the taskbar can have the overflow icon to accommodate pinned apps that
     * can't fit in taskbar.
     */
    @AnyThread
    public static boolean canPinAppsOverflow() {
        return enableOverflowButtonForTaskbarPinnedItems();
    }

    private static SystemShortcut.Factory<BaseTaskbarContext> castFactory(
            SystemShortcut.Factory factory) {
        return (SystemShortcut.Factory<BaseTaskbarContext>) factory;
    }

    /**
     * Class to provide additional long-press options in taskbar
     * TODO (b/510028415) Temporary workaround until injectablePopupController is released
     */
    public static class TaskbarPopupShortcutFactoryProvider {

        @Inject
        public TaskbarPopupShortcutFactoryProvider() { }

        /** Returns additional shortcuts for taskbar popup */
        public List<SystemShortcut.Factory<ActivityContext>> getSupportedShortcuts() {
            return Collections.emptyList();
        }
    }
}
