/*
 * Copyright (C) 2022 The Android Open Source Project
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
package com.android.launcher3.taskbar.allapps;

import static com.android.launcher3.model.data.AppInfo.EMPTY_ARRAY;
import static com.android.window.flags.Flags.disableTaskbarIconMenuInSplitSelect;

import android.content.res.Resources;
import android.graphics.Rect;
import android.view.Gravity;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherModel;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.appprediction.PredictionRowView;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.model.data.AppInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.taskbar.TaskbarControllers;
import com.android.launcher3.taskbar.TaskbarUiState;
import com.android.launcher3.taskbar.overlay.TaskbarOverlayContext;
import com.android.launcher3.util.PackageUserKey;
import com.android.launcher3.views.BaseDragLayer;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Handles the all apps overlay window initialization, updates, and its data.
 * <p>
 * All apps is in an application overlay window instead of taskbar's navigation bar panel window,
 * because a navigation bar panel is higher than UI components that all apps should be below such as
 * the notification tray.
 * <p>
 * The all apps window is created and destroyed upon opening and closing all apps, respectively.
 * Application data may be bound while the window does not exist, so this controller will store
 * the models for the next all apps session.
 */
public final class TaskbarAllAppsController {

    @VisibleForTesting
    static final float MAX_DESKTOP_ALL_APPS_HEIGHT_DP = 1280f;
    @VisibleForTesting
    static final float DESKTOP_ALL_APPS_HEIGHT_RATIO = 2.0f / 3.0f;

    private TaskbarControllers mControllers;
    private TaskbarUiState mTaskbarUiState;
    private @Nullable TaskbarOverlayContext mOverlayContext;
    private @Nullable TaskbarAllAppsSlideInView mSlideInView;
    private @Nullable TaskbarAllAppsContainerView mAppsView;
    private @Nullable TaskbarSearchSessionController mSearchSessionController;

    // Application data models.
    private @NonNull AppInfo[] mApps = EMPTY_ARRAY;
    private int mAppsModelFlags;
    private @NonNull List<ItemInfo> mPredictedApps = Collections.emptyList();
    private boolean mDisallowGlobalDrag;
    private boolean mDisallowLongClick;
    private float mTaskbarAllAppsConnectedDisplayCustomHeightMultiple;
    private float mTaskbarAllAppsConnectedDisplayCustomHeightLimit;

    private Map<PackageUserKey, Integer> mPackageUserKeytoUidMap = Collections.emptyMap();

    /** Initialize the controller. */
    public void init(
            TaskbarControllers controllers, TaskbarUiState taskbarUiState, boolean allAppsVisible) {
        mControllers = controllers;
        mTaskbarUiState = taskbarUiState;
        Resources res = mControllers.taskbarActivityContext.getResources();
        mTaskbarAllAppsConnectedDisplayCustomHeightMultiple =
                res.getFloat(R.dimen.taskbar_all_apps_connected_display_custom_height_multiple);
        mTaskbarAllAppsConnectedDisplayCustomHeightLimit =
                res.getFloat(R.dimen.taskbar_all_apps_connected_display_custom_height_limit);

        /*
         * Recreate All Apps if it was open in the previous Taskbar instance (e.g. the configuration
         * changed).
         */
        if (allAppsVisible) {
            show(false);
        }
    }

    /** Clean up the controller. */
    public void onDestroy() {
        cleanUpOverlay();
    }

    /** Updates the current {@link AppInfo} instances. */
    public void setApps(@Nullable AppInfo[] apps, int flags, Map<PackageUserKey, Integer> map) {
        if (LauncherModel.useModelRepositoryBinding()) return;
        mApps = apps == null ? EMPTY_ARRAY : apps;
        mAppsModelFlags = flags;
        mPackageUserKeytoUidMap = map;
        if (mAppsView != null) {
            mAppsView.getAppsStore().setApps(mApps, mAppsModelFlags, mPackageUserKeytoUidMap);
        }
    }

    public void setDisallowGlobalDrag(boolean disableDragForOverviewState) {
        mDisallowGlobalDrag = disableDragForOverviewState;
    }

    @VisibleForTesting
    public boolean isDisallowGlobalDrag() {
        if (!disableTaskbarIconMenuInSplitSelect()) {
            return mDisallowGlobalDrag;
        }
        return mControllers.taskbarInteractionPolicyController.getDisallowGlobalDrag();
    }

    public void setDisallowLongClick(boolean disallowLongClick) {
        mDisallowLongClick = disallowLongClick;
    }

    @VisibleForTesting
    public boolean isDisallowLongClick() {
        if (!disableTaskbarIconMenuInSplitSelect()) {
            return mDisallowLongClick;
        }
        return mControllers.taskbarInteractionPolicyController.getDisallowLongClick();
    }

    /** Updates the current predictions. */
    public void setPredictedApps(List<ItemInfo> predictedApps) {
        mPredictedApps = predictedApps;
        if (mAppsView != null) {
            mAppsView.getFloatingHeaderView()
                    .findFixedRowByType(PredictionRowView.class)
                    .setPredictedApps(mPredictedApps);
        }
        if (mSearchSessionController != null) {
            mSearchSessionController.setZeroStatePredictedItems(predictedApps);
        }
    }

    /** Toggles visibility of {@link TaskbarAllAppsContainerView} in the overlay window. */
    public void toggle() {
        toggle(false);
    }

    /** Toggles visibility of {@link TaskbarAllAppsContainerView} with the keyboard for search. */
    public void toggleSearch() {
        toggle(true);
    }

    private void toggle(boolean showKeyboard) {
        if (isOpen()) {
            mSlideInView.close(true);
        } else {
            mControllers.taskbarEduTooltipController.hide();
            mControllers.taskbarPopupController.maybeCloseMultiInstanceMenu();
            if (Flags.fixNotificationShadeIntegration()) {
                mControllers.taskbarActivityContext.collapseSysUiPanels();
            }
            show(true, showKeyboard);
        }
    }

    /** Closes the All Apps slide-in view. */
    public void close(boolean animate) {
        if (mSlideInView != null) {
            mSlideInView.close(animate);
        }
    }

    /**
     * Sets the slide-in progress of the all apps view.
     *
     * @param progress 1 is open, 0 is closed.
     */
    public void setSlideInProgress(float progress) {
        if (mSlideInView != null) {
            mSlideInView.setAnimationPlayFraction(progress);
        }
    }

    /** Returns {@code true} if All Apps is open. */
    public boolean isOpen() {
        return mSlideInView != null && mSlideInView.isOpen();
    }

    private void show(boolean animate) {
        show(animate, false);
    }

    /**
     * Shows the all apps view. If the all apps view is already open, this method does nothing.
     *
     * @param animate whether to animate the show ({@code false} if user-controlled or recreating)
     * @param showKeyboard whether to show the keyboard when all apps is open
     */
    public void show(boolean animate, boolean showKeyboard) {
        if (mAppsView != null) {
            return;
        }
        // Explicitly close the keyboard quick switch view to prevent it showing below the All
        // apps view.
        mControllers.keyboardQuickSwitchController.closeQuickSwitchView();
        mOverlayContext = mControllers.taskbarOverlayController.requestWindow();

        // Initialize search session for All Apps.
        mSearchSessionController = TaskbarSearchSessionController.newInstance(mOverlayContext);
        mOverlayContext.setSearchSessionController(mSearchSessionController);
        mSearchSessionController.setZeroStatePredictedItems(mPredictedApps);
        mSearchSessionController.startLifecycle();

        mSlideInView = (TaskbarAllAppsSlideInView) mOverlayContext.getLayoutInflater().inflate(
                R.layout.taskbar_all_apps_sheet, mOverlayContext.getDragLayer(), false);

        // Height proportional to screen height (2/3) starting from the taskbar in desktops
        DeviceProfile dp = mOverlayContext.getDeviceProfile();
        boolean isDesktopDevice = dp.inv.deviceType == InvariantDeviceProfile.TYPE_DESKTOP;

        if (isDesktopDevice || !mOverlayContext.isPrimaryDisplay()) {
            int screenHeight = dp.getDeviceProperties().getHeightPx();
            int maxAllAppsHeight =
                    Utilities.dpToPx(MAX_DESKTOP_ALL_APPS_HEIGHT_DP, mOverlayContext);
            int allAppsHeight =
                    Math.min(maxAllAppsHeight,
                                    (int) (screenHeight * DESKTOP_ALL_APPS_HEIGHT_RATIO));
            BaseDragLayer.LayoutParams lp =
                    (BaseDragLayer.LayoutParams) mSlideInView.getLayoutParams();
            // Retrieve layout paddings. padding.top represents the top spacing offset of the All
            // Apps container, which is subtracted from the container bounds during layout to
            // position the visible sheet. We add padding.top to the container height so the visible
            // card is exactly 2/3rds.
            Rect padding = dp.getAllAppsProfile().getPadding();
            lp.height = Math.min(screenHeight, allAppsHeight + padding.top + padding.bottom);
            lp.gravity = Gravity.BOTTOM;
        }

        // Ensures All Apps gets touch events in case it is not the top floating view. Floating
        // views above it may not be able to intercept the touch, so All Apps should try to.
        mOverlayContext.getDragLayer().addTouchController(mSlideInView);
        mSlideInView.addOnCloseListener(this::cleanUpOverlay);
        TaskbarAllAppsViewController viewController = new TaskbarAllAppsViewController(
                mOverlayContext,
                mTaskbarUiState,
                mSlideInView,
                mControllers,
                mSearchSessionController,
                showKeyboard);

        viewController.show(animate);
        mAppsView = mOverlayContext.getAppsView();
        if (!LauncherModel.useModelRepositoryBinding()) {
            mAppsView.getAppsStore().setApps(mApps, mAppsModelFlags, mPackageUserKeytoUidMap);
        }
        mAppsView.getFloatingHeaderView()
                .findFixedRowByType(PredictionRowView.class)
                .setPredictedApps(mPredictedApps);
        // 1 alternative that would be more work:
        // Create a shared drag layer between taskbar and taskbarAllApps so that when dragging
        // starts and taskbarAllApps can close, but the drag layer that the view is being dragged in
        // doesn't also close
        if (!disableTaskbarIconMenuInSplitSelect()) {
            mOverlayContext.getDragController().setDisallowGlobalDrag(mDisallowGlobalDrag);
            mOverlayContext.getDragController().setDisallowLongClick(mDisallowLongClick);
        }

        if (Flags.enableCloseSystemWindowsOnShowTaskbarAllApps()) {
            LauncherComponentProvider
                    .get(mOverlayContext.asContext())
                    .getTaskUtils()
                    .closeSystemWindowsAsync("allApps");
        }
    }

    private void cleanUpOverlay() {
        if (Flags.allAppsSurface() && mControllers != null) {
            mControllers.uiController.onTaskbarAllAppsClosed();
        }
        // Floating search bar is added to the drag layer in ActivityAllAppsContainerView onAttach;
        // removed here as this is a special case that we remove the all apps panel.
        if (mAppsView != null && mOverlayContext != null
                && mAppsView.getSearchUiDelegate().isSearchBarFloating()) {
            mAppsView.getSearchUiDelegate().onDestroySearchBar();
            mOverlayContext.getDragLayer().removeView(mAppsView.getSearchView());
        }
        if (mSearchSessionController != null) {
            mSearchSessionController.onDestroy();
            mSearchSessionController = null;
        }
        if (mOverlayContext != null) {
            mOverlayContext.getDragLayer().removeTouchController(mSlideInView);
            mOverlayContext.setSearchSessionController(null);
            mOverlayContext = null;
        }
        mSlideInView = null;
        mAppsView = null;
        mTaskbarUiState.setTaskbarAllAppsOpen(false);
    }

    @Nullable
    public TaskbarAllAppsContainerView getAppsView() {
        return mAppsView;
    }

    @VisibleForTesting
    public int getTaskbarAllAppsTopPadding() {
        // Allow null-pointer since this should only be null if the apps view is not showing.
        return mAppsView.getActiveRecyclerView().getClipBounds().top;
    }

    @VisibleForTesting
    public int getTaskbarAllAppsScroll() {
        // Allow null-pointer since this should only be null if the apps view is not showing.
        return mAppsView.getActiveRecyclerView().computeVerticalScrollOffset();
    }

}
