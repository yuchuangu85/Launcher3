/*
 * Copyright (C) 2018 The Android Open Source Project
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
package com.android.launcher3.uioverrides.states;

import static com.android.launcher3.logging.StatsLogManager.LAUNCHER_STATE_BACKGROUND;

import android.graphics.Color;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Launcher;
import com.android.launcher3.LauncherUiState;
import com.android.launcher3.allapps.AllAppsTransitionController;
import com.android.launcher3.statehandlers.DepthController;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.views.ActivityContext;
import com.android.quickstep.fallback.RecentsState;
import com.android.quickstep.util.LayoutUtils;
import com.android.quickstep.views.RecentsView;

/**
 * State indicating that the Launcher is behind an app
 */
public class BackgroundAppState extends OverviewState {

    private static final int STATE_FLAGS = FLAG_DISABLE_RESTORE_ABSOLUTE
            | FLAG_RECENTS_VIEW_VISIBLE
            | FLAG_WORKSPACE_INACCESSIBLE
            | FLAG_NON_INTERACTIVE
            | FLAG_CLOSE_POPUPS
            | FLAG_SKIP_STATE_ANNOUNCEMENT;

    public BackgroundAppState(int id) {
        this(id, LAUNCHER_STATE_BACKGROUND);
    }

    protected BackgroundAppState(int id, int logContainer) {
        super(id, logContainer, STATE_FLAGS);
    }

    @Override
    public float getVerticalProgress(Launcher launcher) {
        if (launcher.getDeviceProfile().isVerticalBarLayout()) {
            return super.getVerticalProgress(launcher);
        }
        RecentsView recentsView = launcher.getOverviewPanel();
        int transitionLength = LayoutUtils.getShelfTrackingDistance(
                launcher,
                launcher.getDeviceProfile(),
                recentsView.getPagedOrientationHandler(),
                recentsView.getContainerInterface());
        AllAppsTransitionController controller = launcher.getAllAppsController();
        float scrollRange = Math.max(controller.getShiftRange(), 1);
        float progressDelta = (transitionLength / scrollRange);
        return super.getVerticalProgress(launcher) + progressDelta;
    }

    @Override
    public float[] getOverviewScaleAndOffset(Launcher launcher) {
        return RecentsState.BACKGROUND_APP.getOverviewScaleAndOffset((QuickstepLauncher) launcher);
    }

    @Override
    public float getOverviewFullscreenProgress() {
        return 1;
    }

    @Override
    public PageAlphaProvider getWorkspacePageAlphaProvider(Launcher launcher) {
        if (((QuickstepLauncher) launcher).shouldUseWorkspaceFadeAnimation()) {
            return NORMAL.getWorkspacePageAlphaProvider(launcher);
        }
        return super.getWorkspacePageAlphaProvider(launcher);
    }

    @Override
    public int getVisibleElements(LauncherUiState launcherUiState) {
        return super.getVisibleElements(launcherUiState)
                & ~OVERVIEW_ACTIONS
                & ~CLEAR_ALL_BUTTON
                & ~VERTICAL_SWIPE_INDICATOR
                & ~ADD_DESK_BUTTON;
    }

    @Override
    public boolean displayOverviewTasksAsGrid(DeviceProfile deviceProfile) {
        return false;
    }

    @Override
    public boolean showTaskThumbnailSplash() {
        return true;
    }

    @Override
    public boolean isInOverview() {
        return false;
    }

    @Override
    protected float getDepthUnchecked(ActivityContext context) {
        if (Launcher.getLauncher(context.asContext()).areDesktopTasksVisible()) {
            // Don't blur the background while desktop tasks are visible
            return DepthController.DEPTH_0_PERCENT;
        } else {
            return DepthController.DEPTH_70_PERCENT;
        }
    }

    @Override
    public int getWorkspaceScrimColor(Launcher launcher) {
        return Color.TRANSPARENT;
    }

    @Override
    public boolean disallowTaskbarGlobalDrag() {
        // Enable global drag in overview
        return false;
    }

    @Override
    public boolean allowTaskbarInitialSplitSelection() {
        // Disallow split select from taskbar items in overview
        return false;
    }

}
