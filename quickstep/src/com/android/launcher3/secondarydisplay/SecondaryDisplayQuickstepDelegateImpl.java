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
package com.android.launcher3.secondarydisplay;

import static androidx.lifecycle.Lifecycle.State.RESUMED;

import static com.android.launcher3.Flags.useLauncherInputTokenInRecentsWindow;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;
import static com.android.launcher3.util.OnboardingPrefs.ALL_APPS_VISITED_COUNT;
import static com.android.window.flags.Flags.delegateEmbeddedWindowFocusToHost;

import android.annotation.NonNull;
import android.annotation.Nullable;
import android.app.Activity;
import android.content.Context;
import android.util.Log;
import android.view.Display;
import android.view.KeyEvent;
import android.window.BackEvent;
import android.window.DesktopExperienceFlags;
import android.window.OnBackAnimationCallback;
import android.window.OnBackInvokedDispatcher;

import com.android.launcher3.appprediction.AppsDividerView;
import com.android.launcher3.appprediction.PredictionRowView;
import com.android.launcher3.dagger.ActivityContextSingleton;
import com.android.launcher3.model.data.PredictedContainerInfo;
import com.android.launcher3.taskbar.TaskbarActivityContext;
import com.android.launcher3.util.ContextTracker.ActivityTracker;
import com.android.launcher3.views.ActivityContext;
import com.android.quickstep.BaseContainerInterface;
import com.android.quickstep.OverviewComponentObserver;
import com.android.quickstep.sysuiconnection.SysUIConnectionTracker;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.quickstep.window.RecentsSurfaceManager;

import dagger.Lazy;

import javax.inject.Inject;

/**
 * Implementation of {@link SecondaryDisplayDelegate}.
 */
@ActivityContextSingleton
public final class SecondaryDisplayQuickstepDelegateImpl extends SecondaryDisplayDelegate {

    private static final String TAG = "SecondaryDisplayQuickstepDelegateImpl";

    private final ActivityContext mActivityContext;
    private final Context mContext;
    private final SysUIConnectionTracker mSysUIConnectionTracker;
    private final OverviewComponentObserver mOverviewComponentObserver;
    private final Lazy<ActivityTracker<SecondaryDisplayLauncher>> mSecondaryDisplayLauncherTracker;
    private final OnBackAnimationCallback mOnBackInvokedCallback = new OnBackAnimationCallback() {
        @Override
        public void onBackInvoked() {
            Log.d(TAG, "onBackInvoked, displayId=" + mContext.getDisplayId());
            RecentsSurfaceManager recentsSurfaceManager = getVisibleRecentsSurfaceManager();
            if (recentsSurfaceManager != null) {
                recentsSurfaceManager.getOnBackInvokedCallback().onBackInvoked();
            }
        }

        @Override
        public void onBackStarted(@NonNull BackEvent event) {
            Log.d(TAG, "onBackStarted, displayId=" + mContext.getDisplayId());
            RecentsSurfaceManager recentsSurfaceManager = getVisibleRecentsSurfaceManager();
            if (recentsSurfaceManager != null) {
                if (recentsSurfaceManager.getOnBackInvokedCallback()
                        instanceof OnBackAnimationCallback onBackAnimationCallback) {
                    onBackAnimationCallback.onBackStarted(event);
                }
            }
        }

        @Override
        public void onBackProgressed(@NonNull BackEvent event) {
            Log.d(TAG, "onBackProgressed, displayId=" + mContext.getDisplayId());
            RecentsSurfaceManager recentsSurfaceManager = getVisibleRecentsSurfaceManager();
            if (recentsSurfaceManager != null) {
                if (recentsSurfaceManager.getOnBackInvokedCallback()
                        instanceof OnBackAnimationCallback onBackAnimationCallback) {
                    onBackAnimationCallback.onBackProgressed(event);
                }
            }
        }
        @Override
        public void onBackCancelled() {
            Log.d(TAG, "onBackCancelled, displayId=" + mContext.getDisplayId());
            RecentsSurfaceManager recentsSurfaceManager = getVisibleRecentsSurfaceManager();
            if (recentsSurfaceManager != null) {
                if (recentsSurfaceManager.getOnBackInvokedCallback()
                        instanceof OnBackAnimationCallback onBackAnimationCallback) {
                    onBackAnimationCallback.onBackCancelled();
                }
            }
        }
    };


    @Inject
    public SecondaryDisplayQuickstepDelegateImpl(ActivityContext activityContext,
            OverviewComponentObserver overviewComponentObserver,
            Lazy<ActivityTracker<SecondaryDisplayLauncher>> secondaryDisplayLauncherTracker) {
        mContext = activityContext.asContext();
        mActivityContext = activityContext;
        mSysUIConnectionTracker = SysUIConnectionTracker.get(activityContext.asContext());
        mOverviewComponentObserver = overviewComponentObserver;
        mSecondaryDisplayLauncherTracker = secondaryDisplayLauncherTracker;
        mSysUIConnectionTracker.onConnected(activityContext, c -> onTISConnected());
    }

    @Override
    void updateAppDivider() {
        mActivityContext.getAppsView().getFloatingHeaderView()
                .findFixedRowByType(AppsDividerView.class)
                .setShowAllAppsLabel(!ALL_APPS_VISITED_COUNT.hasReachedMax(mContext));
        ALL_APPS_VISITED_COUNT.increment(mContext);
    }

    @Override
    public void setPredictedApps(PredictedContainerInfo info) {
        mActivityContext.getAppsView().getFloatingHeaderView()
                .findFixedRowByType(PredictionRowView.class)
                .setPredictedApps(info.getContents());
    }

    @Override
    boolean enableTaskbarConnectedDisplays() {
        return DesktopExperienceFlags.ENABLE_TASKBAR_CONNECTED_DISPLAYS.isTrue();
    }

    @Override
    void openAllAppsForDisplay(int displayId) {
        var conn = mSysUIConnectionTracker.getActiveComponent().getValue();
        if (conn == null) return;
        TaskbarActivityContext currentDisplayTaskbarContext =
                conn.getTaskbarManager().getTaskbarForDisplay(displayId);
        if (currentDisplayTaskbarContext != null) {
            getTaskbarUiThread().execute(currentDisplayTaskbarContext::openTaskbarAllApps);
        }
    }

    @Override
    void updateStashControllerStateFlags(int displayId, boolean isVisible) {
        if (displayId == Display.DEFAULT_DISPLAY) {
            return;
        }

        var conn = mSysUIConnectionTracker.getActiveComponent().getValue();
        if (conn == null) return;
        conn.getTaskbarManager().updateStashControllerLauncherStateFlag(displayId, isVisible);
    }

    @Override
    boolean dispatchKeyEvent(KeyEvent event) {
        if (useLauncherInputTokenInRecentsWindow() && delegateEmbeddedWindowFocusToHost()) {
            return false;
        }
        RecentsSurfaceManager recentsSurfaceManager = getVisibleRecentsSurfaceManager();
        if (recentsSurfaceManager != null) {
            return recentsSurfaceManager.dispatchKeyEvent(event);
        }
        return false;
    }

    @Nullable
    RecentsSurfaceManager getVisibleRecentsSurfaceManager() {
        BaseContainerInterface<?, ?> baseContainerInterface =
                mOverviewComponentObserver.getContainerInterface(mContext.getDisplayId());
        if (baseContainerInterface != null) {
            RecentsViewContainer container = baseContainerInterface.getCreatedContainer();
            if (container instanceof RecentsSurfaceManager recentsSurfaceManager
                    && recentsSurfaceManager.isRecentsViewVisible()) {
                return recentsSurfaceManager;
            }
        }
        return null;
    }

    @Override
    void onCreate(SecondaryDisplayLauncher secondaryDisplayLauncher) {
        mSecondaryDisplayLauncherTracker.get().handleCreate(secondaryDisplayLauncher);
        if (useLauncherInputTokenInRecentsWindow() && delegateEmbeddedWindowFocusToHost()) return;
        if (mActivityContext instanceof Activity activity) {
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                    mOnBackInvokedCallback);
        }
    }

    @Override
    void onDestroy(SecondaryDisplayLauncher secondaryDisplayLauncher) {
        mSecondaryDisplayLauncherTracker.get().onContextDestroyed(secondaryDisplayLauncher);
        if (useLauncherInputTokenInRecentsWindow() && delegateEmbeddedWindowFocusToHost()) return;
        if (mActivityContext instanceof Activity activity) {
            activity.getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                    mOnBackInvokedCallback);
        }
    }

    private void onTISConnected() {
        boolean isVisible = mActivityContext.getLifecycle().getCurrentState().isAtLeast(RESUMED);
        int displayId = mActivityContext.asContext().getDisplay().getDisplayId();
        updateStashControllerStateFlags(displayId, isVisible);
    }
}
