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

package com.android.launcher3.tapl;

import static android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
import static android.content.pm.PackageManager.DONT_KILL_APP;
import static android.content.pm.PackageManager.MATCH_ALL;
import static android.content.pm.PackageManager.MATCH_DISABLED_COMPONENTS;
import static android.view.Display.DEFAULT_DISPLAY;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.launcher3.testing.shared.TestProtocol.REQUEST_GET_SPLIT_SELECTION_ACTIVE;
import static com.android.launcher3.testing.shared.TestProtocol.REQUEST_INFO_DISPLAY_ID;
import static com.android.launcher3.testing.shared.TestProtocol.REQUEST_SHELL_DRAG_READY;
import static com.android.launcher3.testing.shared.TestProtocol.REQUEST_STASHED_TASKBAR_SCALE;
import static com.android.launcher3.testing.shared.TestProtocol.REQUEST_TASKBAR_FROM_NAV_THRESHOLD;
import static com.android.launcher3.testing.shared.TestProtocol.TEST_INFO_PARAM_INDEX;
import static com.android.launcher3.testing.shared.TestProtocol.TEST_INFO_RESPONSE_FIELD;

import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.fail;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.ContentProviderClient;
import android.content.ContentResolver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ProviderInfo;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.DeadObjectException;
import android.os.Parcelable;
import android.os.RemoteException;
import android.os.SystemClock;
import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.launcher3.testing.shared.TestProtocol;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Handles IPC communication with the Launcher's TestInfo provider for a specific display.
 */
public final class LauncherProcessInfo {
    private static final String TAG = "ContentProviderClientUtils";
    private static final String TEST_AUTHORITY_STRING_FORMAT = "%s.TestInfo";

    private static final Instrumentation sInstrumentation =
            InstrumentationRegistry.getInstrumentation();
    private static final UiDevice sUiDevice = UiDevice.getInstance(sInstrumentation);

    private final Uri mTestProviderUri;
    private final int mDisplayId;

    public LauncherProcessInfo(
            int displayId,
            String targetLauncherPackageName,
            boolean isLauncherTest) {
        this.mDisplayId = displayId;

        String testProviderAuthority =
                String.format(TEST_AUTHORITY_STRING_FORMAT, targetLauncherPackageName);
        mTestProviderUri = new Uri.Builder()
                .scheme(ContentResolver.SCHEME_CONTENT)
                .authority(testProviderAuthority)
                .build();
        PackageManager pm = getContext().getPackageManager();
        ProviderInfo pi = getProviderInfo(targetLauncherPackageName);
        assertNotNull("Cannot find content provider for " + testProviderAuthority, pi);
        ComponentName cn = new ComponentName(pi.packageName, pi.name);

        final int iterations = isLauncherTest ? 300 : 100;
        if (pm.getComponentEnabledSetting(cn) != COMPONENT_ENABLED_STATE_ENABLED) {
            if (TestHelpers.isInLauncherProcess()) {
                pm.setComponentEnabledSetting(cn, COMPONENT_ENABLED_STATE_ENABLED, DONT_KILL_APP);
            } else {
                try {
                    final int userId = getContext().getUserId();
                    final String launcherPidCommand = "pidof " + pi.packageName;
                    final String initialPid = sUiDevice.executeShellCommand(launcherPidCommand);

                    sUiDevice.executeShellCommand(
                            "pm enable --user " + userId + " " + cn.flattenToString());

                    // Wait for Launcher restart after enabling test provider.
                    for (int i = 0; i < iterations; ++i) {
                        final String currentPid = sUiDevice.executeShellCommand(launcherPidCommand)
                                .replaceAll("\\s", "");
                        if (!currentPid.isEmpty() && !currentPid.equals(initialPid)) break;
                        if (i == iterations - 1) {
                            fail("Launcher didn't restart after enabling test provider");
                        }
                        SystemClock.sleep(100);
                    }
                } catch (IOException e) {
                    fail(e.toString());
                }
            }

            // Wait for Launcher content provider to become enabled.
            for (int i = 0; i < iterations; ++i) {
                final ContentProviderClient testProvider = getContext().getContentResolver()
                        .acquireContentProviderClient(mTestProviderUri);
                if (testProvider != null) {
                    testProvider.close();
                    break;
                }
                if (i == iterations - 1) {
                    fail("Launcher content provider is still not enabled");
                }
                SystemClock.sleep(100);
            }
        }
    }

    private static Context getContext() {
        return sInstrumentation.getContext();
    }

    /**
     * Checks if the launcher package has a content provider and thus that
     * LauncherInstrumentation can be initialized without error.
     *
     * For example, this is useful for tests that are run on the headless system user (HSU).
     * The HSU uses the Login App as its launcher, which does not have a content
     * provider.
     */
    public static boolean isAvailable(String launcherPackage) {
        return getProviderInfo(launcherPackage) != null;
    }

    static ProviderInfo getProviderInfo(String launcherPackage) {
        String testProviderAuthority = String.format(TEST_AUTHORITY_STRING_FORMAT, launcherPackage);
        PackageManager pm = getContext().getPackageManager();
        return pm.resolveContentProvider(
                testProviderAuthority, MATCH_ALL | MATCH_DISABLED_COMPONENTS);
    }

    /**
     * Core method to call the Launcher's TestInfo provider.
     */
    private Bundle getTestInfo(String request, String arg, Bundle extra) {
        try (ContentProviderClient client = getInstrumentation().getContext()
                .getContentResolver().acquireContentProviderClient(mTestProviderUri)) {
            if (client == null) {
                throw new RuntimeException("Unable to acquire ContentProviderClient for "
                        + mTestProviderUri);
            }
            if (extra == null) {
                extra = new Bundle();
            }
            extra.putInt(REQUEST_INFO_DISPLAY_ID, mDisplayId);
            return client.call(request, arg, extra);
        } catch (DeadObjectException e) {
            throw new RuntimeException("Launcher crashed during request: " + request, e);
        } catch (RemoteException e) {
            throw new RuntimeException(e);
        }
    }

    private Bundle getTestInfo(String request, String arg) {
        return getTestInfo(request, arg, null);
    }

    private Bundle getTestInfo(String request) {
        return getTestInfo(request, null, null);
    }

    private Bundle getTestInfo(Intent request) {
        return getTestInfo(request.getAction(), null, request.getExtras());
    }

    Insets getTargetInsets() {
        return getTestInfoParcelable(TestProtocol.REQUEST_TARGET_INSETS, Insets.class);
    }

    Insets getWindowInsets() {
        return getTestInfoParcelable(TestProtocol.REQUEST_WINDOW_INSETS, Insets.class);
    }

    int getNumAllAppsColumns() {
        return getTestInfoInt(TestProtocol.REQUEST_NUM_ALL_APPS_COLUMNS);
    }

    public boolean isInDesktopFirstMode() {
        Bundle bundle = getTestInfo(TestProtocol.REQUEST_IS_IN_DESKTOP_FIRST_MODE,
                String.valueOf(mDisplayId));
        return bundle != null && bundle.getBoolean(TEST_INFO_RESPONSE_FIELD);
    }

    public boolean isLargeScreen() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_LARGE_SCREEN);
    }

    int getHomeToAllAppsSwipeHeight() {
        return getTestInfoInt(TestProtocol.REQUEST_HOME_TO_ALL_APPS_SWIPE_HEIGHT);
    }

    int getSwipeToOverviewHeight() {
        return getTestInfoInt(TestProtocol.REQUEST_SWIPE_TO_OVERVIEW_HEIGHT);
    }

    Rect getOverviewTaskSize() {
        return getTestInfoParcelable(TestProtocol.REQUEST_GET_OVERVIEW_TASK_SIZE, Rect.class);
    }

    int[] getWorkspaceCellLayoutSize() {
        return getTestInfo(TestProtocol.REQUEST_WORKSPACE_CELL_LAYOUT_SIZE)
                .getIntArray(TEST_INFO_RESPONSE_FIELD);
    }

    Point getHotseatCellCenter(int cellIndex) {
        return getTestInfo(
                new Intent(TestProtocol.REQUEST_HOTSEAT_CELL_CENTER)
                        .putExtra(TEST_INFO_PARAM_INDEX, cellIndex))
                .getParcelable(TEST_INFO_RESPONSE_FIELD, Point.class);
    }

    public Integer getPid() {
        Bundle bundle = getTestInfo(TestProtocol.REQUEST_PID);
        return bundle != null ? bundle.getInt(TEST_INFO_RESPONSE_FIELD) : null;
    }

    /**
     * Freezes updating app list upon app install/uninstall/update.
     */
    void freezeAppList() {
        getTestInfo(TestProtocol.REQUEST_FREEZE_APP_LIST);
    }

    /**
     * Resumes updating app list upon app install/uninstall/update.
     */
    void unfreezeAppList() {
        getTestInfo(TestProtocol.REQUEST_UNFREEZE_APP_LIST);
    }

    int getFreezeAppsListFlags() {
        final Bundle testInfo = getTestInfo(TestProtocol.REQUEST_APP_LIST_FREEZE_FLAGS);
        return testInfo == null ? 0 : testInfo.getInt(TEST_INFO_RESPONSE_FIELD);
    }


    int getAppsListRecyclerTopPadding() {
        return getTestInfoInt(TestProtocol.REQUEST_ALL_APPS_TOP_PADDING);
    }

    int getAllAppsScroll() {
        return getTestInfoInt(TestProtocol.REQUEST_APPS_LIST_SCROLL_Y);
    }

    int getStartDragThreshold() {
        return getTestInfoInt(TestProtocol.REQUEST_START_DRAG_THRESHOLD);
    }

    int getIconHeight() {
        return getTestInfoInt(TestProtocol.REQUEST_ICON_HEIGHT);
    }

    boolean isShellDragReady() {
        return getTestInfo(REQUEST_SHELL_DRAG_READY)
                .getBoolean(TEST_INFO_RESPONSE_FIELD, false);
    }

    int getWorkspaceCurrentPageIndex() {
        return getTestInfoInt(TestProtocol.REQUEST_WORKSPACE_CURRENT_PAGE_INDEX);
    }

    Point getWorkspaceColumnRows() {
        return getTestInfoParcelable(TestProtocol.REQUEST_WORKSPACE_COLUMNS_ROWS, Point.class);
    }

    Point getWorkspaceCellCenter(int cellX, int cellY, int spanX, int spanY) {
        return getTestInfo(
                new Intent(TestProtocol.REQUEST_WORKSPACE_CELL_CENTER)
                        .putExtra(TestProtocol.TEST_INFO_PARAM_CELL_SPAN,
                                new Rect(cellX, cellY, cellX + spanX, cellY + spanY)))
                .getParcelable(TEST_INFO_RESPONSE_FIELD, Point.class);
    }

    public List<ComponentName> getRecentTasks() {
        ArrayList<ComponentName> tasks = new ArrayList<>();
        ArrayList<String> components = getTestInfo(TestProtocol.REQUEST_RECENT_TASKS_LIST)
                .getStringArrayList(TEST_INFO_RESPONSE_FIELD);
        if (components != null) {
            for (String s : components) {
                tasks.add(ComponentName.unflattenFromString(s));
            }
        }
        return tasks;
    }

    /** Reinitializes the workspace to its default layout. */
    public void reinitializeLauncherData() {
        getTestInfo(TestProtocol.REQUEST_REINITIALIZE_DATA);
    }

    /** Clears the workspace, leaving it empty. */
    public void clearLauncherData() {
        getTestInfo(TestProtocol.REQUEST_CLEAR_DATA);
    }

    public void setEnableRotation(boolean on) {
        getTestInfo(TestProtocol.REQUEST_ENABLE_ROTATION, Boolean.toString(on));
    }

    /** Shows the taskbar if it is hidden, otherwise does nothing. */
    public boolean showTaskbarIfHidden() {
        return getTestInfo(TestProtocol.REQUEST_UNSTASH_TASKBAR_IF_STASHED,
                String.valueOf(mDisplayId)).getBoolean(TEST_INFO_RESPONSE_FIELD);
    }

    public boolean isTransientTaskbar() {
        return getTestInfo(TestProtocol.REQUEST_IS_TRANSIENT_TASKBAR,
                String.valueOf(mDisplayId)).getBoolean(
                TEST_INFO_RESPONSE_FIELD);
    }

    // TODO(b/377678992): update access modifier once ag/37092345 is reverted
    public void waitForModelQueueCleared() {
        getTestInfo(TestProtocol.REQUEST_MODEL_QUEUE_CLEARED);
    }
    Insets getSystemGestureRegion() {
        return getTestInfoParcelable(TestProtocol.REQUEST_SYSTEM_GESTURE_REGION, Insets.class);
    }

    public boolean isTwoPanels() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_TWO_PANELS);
    }

    public boolean isDesktop() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_DESKTOP);
    }

    /**
     * Returns {@code true} if desktop mode is supported on launcher's current display id,
     * {@code false} otherwise.
     */
    boolean isDesktopModeSupported() {
        Bundle bundle = getTestInfo(
                TestProtocol.REQUEST_FLAG_IS_DESKTOP_MODE_SUPPORTED, String.valueOf(mDisplayId));
        return bundle != null && bundle.getBoolean(TEST_INFO_RESPONSE_FIELD);
    }

    public int getActiveDeskId() {
        return getTestInfo(TestProtocol.REQUEST_GET_ACTIVE_DESK_ID, String.valueOf(mDisplayId))
                .getInt(TEST_INFO_RESPONSE_FIELD);
    }

    public boolean isRunningTaskDesktop() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_RUNNING_TASK_DESKTOP);
    }


    int getDeskId(Rect taskVisibleBounds) {
        Bundle extras = new Bundle();
        extras.putParcelable(TEST_INFO_RESPONSE_FIELD, taskVisibleBounds);
        return getTestInfo(TestProtocol.REQUEST_GET_DESK_ID, null, extras)
                .getInt(TEST_INFO_RESPONSE_FIELD);
    }

    boolean isLauncherActivityStarted() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_LAUNCHER_LAUNCHER_ACTIVITY_STARTED);
    }

    public boolean isRecentsSurfaceEnabled(boolean is3P) {
        if (mDisplayId != DEFAULT_DISPLAY) {
            // The recents window is always enabled on connected displays
            return true;
        }

        String req =
                is3P
                        ? TestProtocol.REQUEST_IS_FALLBACK_RECENTS_SURFACE_ENABLED
                        : TestProtocol.REQUEST_IS_LAUNCHER_RECENTS_SURFACE_ENABLED;
        return getTestInfoBoolean(req);
    }

    boolean isPredictiveBackSwipeEnabled() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_PREDICTIVE_BACK_SWIPE_ENABLED);
    }

    boolean hasTIS() {
        return getTestInfoBoolean(TestProtocol.REQUEST_HAS_TIS);
    }

    Rect getOverviewGridTaskSize() {
        return getTestInfoParcelable(TestProtocol.REQUEST_GET_OVERVIEW_GRID_TASK_SIZE, Rect.class);
    }

    int getOverviewPageSpacing() {
        return getTestInfoInt(TestProtocol.REQUEST_GET_OVERVIEW_PAGE_SPACING);
    }

    public int getOverviewCurrentPageIndex() {
        return getTestInfoInt(TestProtocol.REQUEST_GET_OVERVIEW_CURRENT_PAGE_INDEX);
    }

    public int getOverviewFirstTaskViewIndex() {
        return getTestInfoInt(TestProtocol.REQUEST_GET_OVERVIEW_FIRST_TASKVIEW_INDEX);
    }

    int getBubbleBarDropTargetSize() {
        return getTestInfoInt(TestProtocol.REQUEST_GET_BUBBLE_BAR_DROP_TARGET_SIZE);
    }

    void collapseBubbleBar() {
        getTestInfo(TestProtocol.REQUEST_COLLAPSE_BUBBLE_BAR);
    }

    public void showBubbleBarIfHidden() {
        getTestInfo(TestProtocol.REQUEST_UNSTASH_BUBBLE_BAR_IF_STASHED);
    }

    /**
     * Whether the desktop/freeform mode taskbar is configured to stay permanently visible
     * behind windows on home.
     */
    public boolean isDesktopTaskbarShown() {
        return getTestInfo(TestProtocol.REQUEST_TASKBAR_SHOWN_ON_HOME,
                String.valueOf(mDisplayId)).getBoolean(
                TEST_INFO_RESPONSE_FIELD);
    }

    /** Whether the homescreen is always shown behind freeform windows in desktop mode. */
    boolean shouldShowHomeBehindDesktop() {
        return getTestInfoBoolean(TestProtocol.REQUEST_SHOULD_SHOW_HOME_BEHIND_DESKTOP);
    }

    public boolean isImeDocked() {
        return getTestInfoBoolean(TestProtocol.REQUEST_TASKBAR_IME_DOCKED);
    }

    /** Returns the taskbar action corner padding. */
    int getTaskbarActionCornerPadding() {
        return getTestInfoInt(TestProtocol.REQUEST_TASKBAR_ACTION_CORNER_PADDING);
    }

    /** Returns the taskbar unstash input area. */
    int getTaskbarUnstashInputArea() {
        return getTestInfoInt(TestProtocol.REQUEST_TASKBAR_UNSTASHED_INPUT_AREA);
    }

    /** Enables fixed landscape mode if supported on device */
    public void setFixedLandscape(boolean on) {
        getTestInfo(TestProtocol.REQUEST_ENABLE_FIXED_LANDSCAPE, Boolean.toString(on));
    }

    /** Enables/disables detecting events not from the test. */
    public void setEnableRegisterEventNotFromTest(boolean enable) {
        getTestInfo(
                TestProtocol.REQUEST_ENABLE_REGISTER_EVENT_NOT_FROM_TEST, Boolean.toString(enable));
    }

    public boolean hadNontestEvents() {
        return getTestInfoBoolean(TestProtocol.REQUEST_GET_HAD_NONTEST_EVENTS);
    }

    /** Blocks the taskbar from automatically stashing based on time. */
    public void enableBlockTimeout(boolean enable) {
        getTestInfo(
                enable
                        ? TestProtocol.REQUEST_ENABLE_BLOCK_TIMEOUT
                        : TestProtocol.REQUEST_DISABLE_BLOCK_TIMEOUT);
    }

    /** Enables transient taskbar for testing purposes only. */
    public void enableTransientTaskbar(boolean enable) {
        getTestInfo(
                enable
                        ? TestProtocol.REQUEST_ENABLE_TRANSIENT_TASKBAR
                        : TestProtocol.REQUEST_DISABLE_TRANSIENT_TASKBAR);
    }

    int getTaskbarFromNavThreshold() {
        return getTestInfoInt(REQUEST_TASKBAR_FROM_NAV_THRESHOLD);
    }

    float getStashedTaskbarScale() {
        return getTestInfo(REQUEST_STASHED_TASKBAR_SCALE)
                .getFloat(TEST_INFO_RESPONSE_FIELD);
    }

    int getTaskbarAllAppsTopPadding() {
        return getTestInfoInt(TestProtocol.REQUEST_TASKBAR_ALL_APPS_TOP_PADDING);
    }

    int getTaskbarAppsListScrollY() {
        return getTestInfoInt(TestProtocol.REQUEST_TASKBAR_APPS_LIST_SCROLL_Y);
    }

    int getWidgetsScrollY() {
        return getTestInfoInt(TestProtocol.REQUEST_WIDGETS_SCROLL_Y);
    }

    /**
     * Set the upper limit for max number of icons in the taskbar. Setting `maxIconsLimit` to -1
     * resets previously set limitation.
     */
    public void limitMaxNumberOfTaskbarIcons(int maxIconsLimit) {
        getTestInfo(
                TestProtocol.REQUEST_LIMIT_MAX_TASKBAR_ICON_NUMBER, String.valueOf(maxIconsLimit));
    }

    /** Mark tool tip of Overview action buttons as seen. */
    public void markOverviewSelectTipSeen() {
        getTestInfo(TestProtocol.REQUEST_MARK_OVERVIEW_SELECT_TIP_SEEN);
    }

    public void enableDebugTracing() {
        getTestInfo(TestProtocol.REQUEST_ENABLE_DEBUG_TRACING);
    }

    public void disableDebugTracing() {
        getTestInfo(TestProtocol.REQUEST_DISABLE_DEBUG_TRACING);
    }

    void disableSensorRotation() {
        getTestInfo(TestProtocol.REQUEST_MOCK_SENSOR_ROTATION);
    }

    public void forceGc() {
        // GC the system & sysui first before gc'ing launcher
        logShellCommand("cmd statusbar run-gc");
        getTestInfo(TestProtocol.REQUEST_FORCE_GC);
    }

    String[] getUiSurfaces() {
        return getTestInfo(TestProtocol.REQUEST_GET_UI_SURFACES)
                .getStringArray(TEST_INFO_RESPONSE_FIELD);
    }

    ArrayList<String> getTestEvents() {
        return getTestInfo(TestProtocol.REQUEST_GET_TEST_EVENTS)
                .getStringArrayList(TEST_INFO_RESPONSE_FIELD);
    }

    public void injectTestInsights() {
        getTestInfo(TestProtocol.INJECT_TEST_INSIGHTS);
    }

    boolean startEventLogging() {
        return getTestInfo(TestProtocol.REQUEST_START_EVENT_LOGGING) != null;
    }

    void stopEventLogging() {
        getTestInfo(TestProtocol.REQUEST_STOP_EVENT_LOGGING);
    }

    /** Stops the live tile. */
    public void finishRecentsAnimation() {
        getTestInfo(TestProtocol.REQUEST_FINISH_RECENTS_ANIMATION);
    }

    int getCellLayoutBoarderHeight() {
        return getTestInfoInt(TestProtocol.REQUEST_CELL_LAYOUT_BOARDER_HEIGHT);
    }

    /** Returns the magnetic detach threshold when dismissing a task view. */
    int getMagneticDetachThreshold() {
        return getTestInfoInt(TestProtocol.REQUEST_DISMISS_MAGNETIC_DETACH_THRESHOLD);
    }

    /** Refreshes the known overview target in TIS. */
    public void refreshOverviewTarget() {
        getTestInfo(TestProtocol.REQUEST_REFRESH_OVERVIEW_TARGET);
    }

    /**
     * Recreates the taskbar (outside of tests this is done for certain configuration changes).
     * The expected behavior is that the taskbar retains its current state after being recreated.
     * For example, if taskbar is currently stashed, it should still be stashed after recreating.
     */
    public void recreateTaskbar() {
        getTestInfo(TestProtocol.REQUEST_RECREATE_TASKBAR);
    }

    public List<String> getHotseatIconNames() {
        return getTestInfo(TestProtocol.REQUEST_HOTSEAT_ICON_NAMES)
                .getStringArrayList(TEST_INFO_RESPONSE_FIELD);
    }

    public List<String> getHotseatPinnedIconNames() {
        return getTestInfo(TestProtocol.REQUEST_PINNED_HOTSEAT_ICON_NAMES)
                .getStringArrayList(TestProtocol.TEST_INFO_RESPONSE_FIELD);
    }

    public List<String> getTaskbarPinnedIconNames() {
        return getTestInfo(TestProtocol.REQUEST_PINNED_TASKBAR_ICON_NAMES)
                .getStringArrayList(TestProtocol.TEST_INFO_RESPONSE_FIELD);
    }

    public void injectFakeTrackpad() {
        getTestInfo(TestProtocol.REQUEST_INJECT_FAKE_TRACKPAD);
    }

    public void ejectFakeTrackpad() {
        getTestInfo(TestProtocol.REQUEST_EJECT_FAKE_TRACKPAD);
    }

    /** Remove all bubbles. */
    public void removeAllBubbles() {
        getTestInfo(TestProtocol.REQUEST_REMOVE_ALL_BUBBLES);
    }

    /** Returns the bounds of the display as a Point where x is width and y is height. */
    Point getRealDisplaySize() {
        return getTestInfoParcelable(TestProtocol.REQUEST_DISPLAY_BOUNDS, Point.class);
    }

    public int getActivitiesCreated() {
        return getTestInfoInt(TestProtocol.REQUEST_GET_ACTIVITIES_CREATED_COUNT);
    }

    boolean isSplitSelectionActive() {
        return getTestInfoBoolean(REQUEST_GET_SPLIT_SELECTION_ACTIVE);
    }

    boolean isLauncherInitialized() {
        return getTestInfoBoolean(TestProtocol.REQUEST_IS_LAUNCHER_INITIALIZED);
    }

    private boolean getTestInfoBoolean(String testProtocolKey) {
        return getTestInfo(testProtocolKey).getBoolean(TEST_INFO_RESPONSE_FIELD);
    }

    private int getTestInfoInt(String testProtocolKey) {
        return getTestInfo(testProtocolKey).getInt(TEST_INFO_RESPONSE_FIELD);
    }

    private <T extends Parcelable> T getTestInfoParcelable(String testProtocolKey, Class<T> clazz) {
        return getTestInfo(testProtocolKey).getParcelable(TEST_INFO_RESPONSE_FIELD, clazz);
    }

    private void logShellCommand(String command) {
        try {
            for (String line : sUiDevice.executeShellCommand(command).split("\\n")) {
                SystemClock.sleep(10);
                Log.d(TAG, line);
            }
        } catch (IOException e) {
            Log.d(TAG, "Failed to execute " + command);
        }
    }
}
