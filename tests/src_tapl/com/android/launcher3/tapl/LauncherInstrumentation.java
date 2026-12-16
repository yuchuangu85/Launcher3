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

package com.android.launcher3.tapl;

import static android.app.UiModeManager.MODE_NIGHT_NO;
import static android.app.UiModeManager.MODE_NIGHT_YES;
import static android.view.Display.DEFAULT_DISPLAY;
import static android.view.KeyEvent.ACTION_DOWN;
import static android.view.MotionEvent.ACTION_SCROLL;
import static android.view.MotionEvent.ACTION_UP;
import static android.view.MotionEvent.AXIS_GESTURE_SWIPE_FINGER_COUNT;
import static android.view.RoundedCorner.POSITION_BOTTOM_LEFT;
import static android.view.Surface.ROTATION_90;

import static androidx.test.platform.app.InstrumentationRegistry.getInstrumentation;

import static com.android.launcher3.Flags.enableTaskbarUiThread;
import static com.android.launcher3.tapl.BaseOverview.ToState;
import static com.android.launcher3.tapl.Folder.FOLDER_CONTENT_RES_ID;
import static com.android.launcher3.tapl.ImplicitCheck.ALL_APPS;
import static com.android.launcher3.tapl.ImplicitCheck.HOMESCREEN;
import static com.android.launcher3.tapl.ImplicitCheck.KEYBOARD_QUICK_SWITCH;
import static com.android.launcher3.tapl.ImplicitCheck.OVERVIEW;
import static com.android.launcher3.tapl.ImplicitCheck.SYSTEM;
import static com.android.launcher3.tapl.ImplicitCheck.TASKBAR;
import static com.android.launcher3.tapl.ImplicitCheck.WIDGET_PICKER;
import static com.android.launcher3.tapl.LauncherInstrumentation.ContainerType.SPLIT_SCREEN_SELECT;
import static com.android.launcher3.tapl.TestHelpers.getOverviewComponentName;
import static com.android.launcher3.tapl.TestHelpers.getOverviewPackageName;
import static com.android.launcher3.testing.shared.TestProtocol.NORMAL_STATE_ORDINAL;

import static org.junit.Assert.assertFalse;

import android.app.ActivityManager;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.app.UiModeManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.graphics.Insets;
import android.graphics.Point;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.os.SystemClock;
import android.os.Trace;
import android.text.TextUtils;
import android.util.Log;
import android.util.SparseArray;
import android.view.Display;
import android.view.InputDevice;
import android.view.InputEvent;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.Interpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Configurator;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.SearchCondition;
import androidx.test.uiautomator.Searchable;
import androidx.test.uiautomator.StaleObjectException;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.launcher3.testing.shared.ResourceUtils;
import com.android.launcher3.testing.shared.TestProtocol;
import com.android.systemui.shared.system.QuickStepContract;

import org.junit.Assert;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The main tapl object. The only object that can be explicitly constructed by the using code. It
 * produces all other objects.
 */
public final class LauncherInstrumentation {

    private static final String TAG = "Tapl";
    private static final int ZERO_BUTTON_STEPS_FROM_BACKGROUND_TO_HOME = 5;
    private static final int GESTURE_STEP_MS = 16;

    static final Pattern EVENT_PILFER_POINTERS = Pattern.compile("pilferPointers");
    static final Pattern EVENT_START = Pattern.compile("start:");
    private static final Pattern EVENT_KEY_BACK_UP =
            getKeyEventPattern("ACTION_UP", "KEYCODE_BACK");
    static final Pattern EVENT_ON_BACK_INVOKED = Pattern.compile("onBackInvoked");
    static final Pattern LAUNCH_TASKS_FROM_RECENTS = Pattern.compile("launchTasksFromRecents");

    private Boolean mIsLauncher3;
    private long mTestStartTime = -1;

    // Types for launcher containers that the user is interacting with. "Background" is a
    // pseudo-container corresponding to inactive launcher covered by another app.
    public enum ContainerType {
        WORKSPACE, HOME_ALL_APPS, OVERVIEW, SPLIT_SCREEN_SELECT, WIDGETS, FALLBACK_OVERVIEW,
        LAUNCHED_APP, TASKBAR_ALL_APPS
    }

    public enum NavigationModel {ZERO_BUTTON, THREE_BUTTON}

    // Defines whether the gesture recognition triggers pilfer.
    public enum GestureScope {
        DONT_EXPECT_PILFER,
        EXPECT_PILFER,
    }

    public enum TrackpadGestureType {
        NONE,
        TWO_FINGER,
        THREE_FINGER,
        FOUR_FINGER
    }

    // Base class for launcher containers.
    abstract static class VisibleContainer {
        protected final LauncherInstrumentation mLauncher;

        protected VisibleContainer(LauncherInstrumentation launcher) {
            mLauncher = launcher;
            launcher.setActiveContainer(this);
        }

        protected abstract ContainerType getContainerType();

        /**
         * Asserts that the launcher is in the mode matching 'this' object.
         *
         * @return UI object for the container.
         */
        final UiObject2 verifyActiveContainer() {
            mLauncher.assertTrue("Attempt to use a stale container",
                    this == getActiveContainer(mLauncher.mDisplayId));
            return mLauncher.verifyContainerType(getContainerType());
        }
    }

    public interface Closable extends AutoCloseable {
        void close();
    }

    static final String WORKSPACE_RES_ID = "workspace";
    private static final String APPS_RES_ID = "apps_view";
    private static final String OVERVIEW_RES_ID = "overview_panel";
    private static final String CONTEXT_MENU_RES_ID = "popup_container";
    private static final String OPEN_FOLDER_RES_ID = "folder_content";
    static final String TASKBAR_RES_ID = "taskbar_view";
    static final String TASKBAR_PINNING_SWITCH_RES_ID = "taskbar_pinning_switch";
    static final String TASKBAR_SWITCH_OPTION_RES_ID = "taskbar_switch_option";
    static final String TASKBAR_DIVIDER_CONTAINER_RES_ID = "taskbar_divider_container";
    private static final String SPLIT_PLACEHOLDER_RES_ID = "split_placeholder";
    static final String KEYBOARD_QUICK_SWITCH_RES_ID = "keyboard_quick_switch_view";
    static final String DESKTOP_MODE_CAPTION_RES_ID = "desktop_mode_caption";
    private static final String WIDGET_PICKER_MODULE_PACKAGE = "com.android.launcher3.widgetpicker";

    // Composable test tag served as resource ID.
    private static final String WIDGETS_CATALOG_RES_ID = "widgets_catalog";
    private static final BySelector WIDGET_PICKER_SELECTOR = By.res(WIDGET_PICKER_MODULE_PACKAGE,
            WIDGETS_CATALOG_RES_ID);
    public static final int WAIT_TIME_MS = 30000;
    static final long DEFAULT_POLL_INTERVAL = 1000;
    static final String SYSTEMUI_PACKAGE = "com.android.systemui";
    private static final String ANDROID_PACKAGE = "android";
    private static final String ASSISTANT_PACKAGE = "com.google.android.googlequicksearchbox";
    private static final String ASSISTANT_GO_HOME_RES_ID = "home_icon";

    private static final SparseArray<WeakReference<VisibleContainer>> sActiveContainer =
            new SparseArray<>(1);

    private static final Instrumentation INSTRUMENTATION = getInstrumentation();
    private static final UiDevice UI_DEVICE = UiDevice.getInstance(INSTRUMENTATION);
    private final UiModeManager mUiModeManager;
    private Integer mExpectedRotation = null;
    private boolean mExpectedRotationCheckEnabled = true;
    private Function<Long, String> mSystemHealthSupplier;

    private boolean mIgnoreTaskbarVisibility = false;

    private LogEventChecker mEventChecker;

    // UI anomaly checker provided by the test.
    private Runnable mTestAnomalyChecker;

    private boolean mCheckEventsForSuccessfulGestures = false;
    private Runnable mOnFailure;
    private Runnable mOnLauncherCrashed;

    private TrackpadGestureType mTrackpadGestureType = TrackpadGestureType.NONE;
    private int mPointerCount = 0;

    private boolean mWaitingForMotionUpEvent;

    private final int mDisplayId;
    private final boolean mIsLauncherTest;
    private final String mTargetLauncherPackageName;

    private final LauncherProcessInfo mLauncherProcessInfo;

    private final ContextTracker mContextTracker;

    private EnumSet<ImplicitCheck> mEnabledImplicitChecks = ImplicitCheck.ALL;

    private static Pattern getKeyEventPattern(String action, String keyCode) {
        return Pattern.compile("Key event: KeyEvent.*action=" + action + ".*keyCode=" + keyCode);
    }

    private static VisibleContainer getActiveContainer(int displayId) {
        WeakReference<VisibleContainer> container = sActiveContainer.get(displayId);
        if (container == null) {
            return null;
        }
        return container.get();
    }

    /**
     * Constructs the root of TAPL hierarchy. You get all other objects from it.
     */
    public LauncherInstrumentation() {
        this(DEFAULT_DISPLAY);
    }

    /**
     * Constructs the root of TAPL hierarchy. You get all other objects from it.
     */
    public LauncherInstrumentation(int displayId) {
        this(displayId, false);
    }

    /**
     * Constructs the root of TAPL hierarchy. You get all other objects from it.
     */
    public LauncherInstrumentation(boolean isLauncherTest) {
        this(DEFAULT_DISPLAY, isLauncherTest);
    }

    public LauncherInstrumentation(int displayId, boolean isLauncherTest) {
        mContextTracker = new ContextTracker();
        mDisplayId = displayId;
        mIsLauncherTest = isLauncherTest;
        mUiModeManager = (UiModeManager) INSTRUMENTATION.getContext()
                .getSystemService(Context.UI_MODE_SERVICE);

        // Launcher should run in test harness so that custom accessibility protocol between
        // Launcher and TAPL is enabled. In-process tests enable this protocol with a direct call
        // into Launcher.
        assertTrue("Device must run in a test harness. "
                        + "Run `adb root && adb shell setprop ro.test_harness 1 "
                        + "&& adb shell setprop persist.sys.test_harness 1` to enable it.",
                TestHelpers.isInLauncherProcess() || ActivityManager.isRunningInTestHarness());

        final String testPackage = getContext().getPackageName();
        mTargetLauncherPackageName = getLauncherPackageName();

        INSTRUMENTATION.getUiAutomation().grantRuntimePermission(
                testPackage, "android.permission.WRITE_SECURE_SETTINGS");

        mLauncherProcessInfo =
                new LauncherProcessInfo(mDisplayId, mTargetLauncherPackageName, isLauncherTest);
    }

    public LauncherProcessInfo getLauncherProcessInfo() {
        return mLauncherProcessInfo;
    }

    ContextTracker getContextTracker() {
        return mContextTracker;
    }

    /**
     * Sets the set of {@link ImplicitCheck} categories that should be performed during TAPL
     * operations.
     *
     * <p>Implicit checks are secondary assertions (such as verifying Taskbar presence when
     * entering Overview or checking that the device has not locked) that are not strictly
     * required for the test's explicit CUJ. Subteams or specific tests can use this to opt out of
     * unrelated checks or enable specific subsets of checks (e.g. using {@link ImplicitCheck#of}).
     *
     * @param enabledImplicitChecks the set of implicit check categories to enable, or
     *                              {@link ImplicitCheck#NONE} to disable all implicit checks.
     */
    public void setEnabledImplicitChecks(EnumSet<ImplicitCheck> enabledImplicitChecks) {
        this.mEnabledImplicitChecks = enabledImplicitChecks;
    }

    /**
     * Returns the set of {@link ImplicitCheck} categories currently enabled for this
     * instrumentation instance.
     *
     * <p>Defaults to {@link ImplicitCheck#ALL} unless modified via
     * {@link #setEnabledImplicitChecks(EnumSet)}.
     */
    public EnumSet<ImplicitCheck> getEnabledImplicitChecks() {
        return mEnabledImplicitChecks;
    }

    /**
     * Returns whether the given {@link ImplicitCheck} category is currently enabled.
     */
    boolean isImplicitCheckEnabled(ImplicitCheck implicitCheckType) {
        return getEnabledImplicitChecks().contains(implicitCheckType);
    }

    public void enableCheckEventsForSuccessfulGestures() {
        mCheckEventsForSuccessfulGestures = true;
    }

    /** Returns the runnable that will be invoked upon assertion failures. */
    public Runnable getOnFailure() {
        return mOnFailure;
    }

    /** Sets a runnable that will be invoked upon assertion failures. */
    public void setOnFailure(Runnable onFailure) {
        mOnFailure = onFailure;
    }

    public void setOnLauncherCrashed(Runnable onLauncherCrashed) {
        mOnLauncherCrashed = onLauncherCrashed;
    }

    Context getContext() {
        return INSTRUMENTATION.getContext();
    }

    /**
     * Toggle night mode and returns the {@link UiModeManager.NightMode} that this method is
     * switching into.
     */
    @UiModeManager.NightMode
    public int toggleNightMode() throws IOException {
        int currentNightMode = getNightMode();
        int targetNightMode = currentNightMode == MODE_NIGHT_NO ? MODE_NIGHT_YES : MODE_NIGHT_NO;
        UI_DEVICE.executeShellCommand("cmd uimode night "
                + (targetNightMode == MODE_NIGHT_NO ? "no" : "yes"));
        return targetNightMode;
    }

    /** Return the current {@link UiModeManager.NightMode}. */
    @UiModeManager.NightMode
    public int getNightMode() {
        return mUiModeManager.getNightMode();
    }

    float getExactScreenCenterX() {
        return getLauncherProcessInfo().getRealDisplaySize().x / 2f;
    }

    void setActiveContainer(VisibleContainer container) {
        sActiveContainer.set(mDisplayId, new WeakReference<>(container));
    }

    /**
     * Sets the accesibility interactive timeout to be effectively indefinite (UI using this
     * accesibility timeout will not automatically dismiss if true).
     */
    void setIndefiniteAccessibilityInteractiveUiTimeout(boolean indefiniteTimeout) {
        final String cmd = indefiniteTimeout
                ? "settings put secure accessibility_interactive_ui_timeout_ms 10000"
                : "settings delete secure accessibility_interactive_ui_timeout_ms";
        logShellCommand(cmd);
    }

    /**
     * Retrieves a resource value from context that defines if nav bar can change position or if it
     * is fixed position regardless of device orientation.
     */
    private boolean getNavBarCanMove() {
        final Context baseContext = INSTRUMENTATION.getTargetContext();
        try {
            final Context ctx = getLauncherContext(baseContext);
            return getNavBarCanMove(ctx);
        } catch (Exception e) {
            fail(e.toString());
        }
        return false;
    }

    public NavigationModel getNavigationModel() {
        final Context baseContext = INSTRUMENTATION.getTargetContext();
        try {
            final Context ctx = getLauncherContext(baseContext);
            for (int i = 0; i < 100; ++i) {
                final int currentInteractionMode = getCurrentInteractionMode(ctx);
                final NavigationModel model = getNavigationModel(currentInteractionMode);
                log("Interaction mode = " + currentInteractionMode + " (" + model + ")");
                if (model != null) return model;
                Thread.sleep(100);
            }
            fail("Can't detect navigation mode");
        } catch (Exception e) {
            fail(e.toString());
        }
        return NavigationModel.THREE_BUTTON;
    }

    public static NavigationModel getNavigationModel(int currentInteractionMode) {
        if (QuickStepContract.isGesturalMode(currentInteractionMode)) {
            return NavigationModel.ZERO_BUTTON;
        } else if (QuickStepContract.isLegacyMode(currentInteractionMode)) {
            return NavigationModel.THREE_BUTTON;
        }
        return null;
    }

    static void log(String message) {
        Log.d(TAG, message);
    }

    public void dumpViewHierarchy() {
        try {
            Trace.beginSection("dumpViewHierarchy");
            final ByteArrayOutputStream stream = new ByteArrayOutputStream();
            UI_DEVICE.dumpWindowHierarchy(stream);
            stream.flush();
            stream.close();
            for (String line : stream.toString().split("\\r?\\n")) {
                Log.e(TAG, line.trim());
            }
        } catch (IOException e) {
            Log.e(TAG, "error dumping XML to logcat", e);
        } finally {
            Trace.endSection();
        }
    }

    public String getSystemAnomalyMessage(
            boolean ignoreNavmodeChangeStates, boolean ignoreOnlySystemUiViews) {
        try {
            {
                final StringBuilder sb = new StringBuilder();

                UiObject2 object =
                        UI_DEVICE.findObject(By.res("android", "alertTitle").pkg("android"));
                if (object != null) {
                    sb.append("TITLE: ").append(object.getText());
                }

                object = UI_DEVICE.findObject(By.res("android", "message").pkg("android"));
                if (object != null) {
                    sb.append(" PACKAGE: ").append(object.getApplicationPackage())
                            .append(" MESSAGE: ").append(object.getText());
                }

                if (sb.length() != 0) {
                    return "System alert popup is visible: " + sb;
                }
            }

            if (hasSystemUiObject("keyguard_status_view")) return "Phone is locked";

            if (!ignoreOnlySystemUiViews) {
                final String visibleApps = UI_DEVICE.findObjects(getAnyObjectSelector())
                        .stream()
                        .map(LauncherInstrumentation::getApplicationPackageSafe)
                        .distinct()
                        .filter(pkg -> pkg != null)
                        .collect(Collectors.joining(","));
                if (SYSTEMUI_PACKAGE.equals(visibleApps)) return "Only System UI views are visible";
            }
            if (!ignoreNavmodeChangeStates) {
                if (!UI_DEVICE.wait(Until.hasObject(getAnyObjectSelector()), WAIT_TIME_MS)) {
                    return "Screen is empty";
                }
            }

            final String navigationModeError = getNavigationModeMismatchError(true);
            if (navigationModeError != null) return navigationModeError;
        } catch (Throwable e) {
            Log.w(TAG, "getSystemAnomalyMessage failed", e);
        }

        return null;
    }

    private void checkForAnomaly() {
        checkForAnomaly(false, false);
    }

    /**
     * Allows the test to provide a pluggable anomaly checker. It’s supposed to throw an exception
     * if the check fails. The test may provide its own anomaly checker, for example, if it wants to
     * check for an anomaly that’s recognized by the standard TAPL anomaly checker, but wants a
     * custom error message, such as adding information whether the keyguard is seen for the first
     * time during the shard execution.
     */
    public void setAnomalyChecker(Runnable anomalyChecker) {
        mTestAnomalyChecker = anomalyChecker;
    }

    /**
     * Verifies that there are no visible UI anomalies. An "anomaly" is a state of UI that should
     * never happen during the text execution. Anomaly is something different from just “regular”
     * unexpected state of the Launcher such as when we see Workspace after swiping up to All Apps.
     * Workspace is a normal state. We can contrast this with an anomaly, when, for example, we see
     * a lock screen. Launcher tests can never bring the lock screen, so the very presence of the
     * lock screen is an indication that something went very wrong, and perhaps is caused by reasons
     * outside of the Launcher and its tests, perhaps, by a crash in System UI. Diagnosing anomalies
     * helps to understand faster whether the problem is in the Launcher or its tests, or outside.
     */
    public void checkForAnomaly(
            boolean ignoreNavmodeChangeStates, boolean ignoreOnlySystemUiViews) {
        if (!isImplicitCheckEnabled(SYSTEM)) return;

        try {
            Trace.beginSection("checkForAnomaly");
            if (mTestAnomalyChecker != null) mTestAnomalyChecker.run();

            final String systemAnomalyMessage =
                    getSystemAnomalyMessage(ignoreNavmodeChangeStates, ignoreOnlySystemUiViews);
            if (systemAnomalyMessage != null) {
                if (mOnFailure != null) mOnFailure.run();
                Assert.fail(formatSystemHealthMessage(formatErrorWithEvents(
                        "http://go/tapl : Tests are broken by a non-Launcher system error: "
                                + systemAnomalyMessage, false)));
            }
        } finally {
            Trace.endSection();
        }
    }

    private String getVisiblePackages() {
        final String apps = UI_DEVICE.findObjects(getAnyObjectSelector())
                .stream()
                .map(LauncherInstrumentation::getApplicationPackageSafe)
                .distinct()
                .filter(pkg -> pkg != null && !SYSTEMUI_PACKAGE.equals(pkg))
                .collect(Collectors.joining(", "));
        return !apps.isEmpty()
                ? "active app: " + apps
                : "the test doesn't see views from any app, including Launcher";
    }

    private static String getApplicationPackageSafe(UiObject2 object) {
        try {
            return object.getApplicationPackage();
        } catch (StaleObjectException e) {
            // We are looking at all object in the system; external ones can suddenly go away.
            return null;
        }
    }

    private String getVisibleStateMessage() {
        if (hasLauncherObject(CONTEXT_MENU_RES_ID)) return "Context Menu";
        if (hasLauncherObject(OPEN_FOLDER_RES_ID)) return "Open Folder";
        if (UI_DEVICE.hasObject(WIDGET_PICKER_SELECTOR)) {
            return "Widgets";
        }
        if (hasSystemLauncherObject(OVERVIEW_RES_ID)) return "Overview";
        if (hasLauncherObject(WORKSPACE_RES_ID)) return "Workspace";
        if (hasLauncherObject(APPS_RES_ID)) return "AllApps";
        if (hasLauncherObject(TASKBAR_RES_ID)) return "Taskbar";
        if (hasLauncherObject("wallpaper_carousel")) return "Launcher Settings Popup";
        if (UI_DEVICE.hasObject(By.pkg(getLauncherPackageName()).depth(0))) {
            return "<Launcher in invalid state>";
        }
        return "LaunchedApp (" + getVisiblePackages() + ")";
    }

    public void setSystemHealthSupplier(Function<Long, String> supplier) {
        this.mSystemHealthSupplier = supplier;
    }

    public void onTestStart() {
        mTestStartTime = System.currentTimeMillis();
    }

    public void onTestFinish() {
        mTestStartTime = -1;
    }

    private String formatSystemHealthMessage(String message) {
        final String testPackage = getContext().getPackageName();

        INSTRUMENTATION.getUiAutomation().grantRuntimePermission(
                testPackage, "android.permission.READ_LOGS");
        INSTRUMENTATION.getUiAutomation().grantRuntimePermission(
                testPackage, "android.permission.PACKAGE_USAGE_STATS");

        if (mTestStartTime > 0) {
            final String systemHealth = mSystemHealthSupplier != null
                    ? mSystemHealthSupplier.apply(mTestStartTime)
                    : TestHelpers.getSystemHealthMessage(getContext(), mTestStartTime);

            if (systemHealth != null) {
                message += ";\nPerhaps linked to system health problems:\n<<<<<<<<<<<<<<<<<<\n"
                        + systemHealth + "\n>>>>>>>>>>>>>>>>>>";
            }
        }
        Log.d(TAG, "About to throw the error: " + message, new Exception());
        return message;
    }

    private String formatErrorWithEvents(String message, boolean checkEvents) {
        if (mEventChecker != null) {
            final LogEventChecker eventChecker = mEventChecker;
            mEventChecker = null;
            if (checkEvents) {
                final String eventMismatch = eventChecker.verify(0);
                if (eventMismatch != null) {
                    message = message + ";\n" + eventMismatch;
                }
            } else {
                eventChecker.finishNoWait();
            }
        }

        dumpDiagnostics(message);

        log("Hierarchy dump for: " + message);
        dumpViewHierarchy();

        return message;
    }

    private void dumpDiagnostics(String message) {
        log("Diagnostics for failure: " + message);
        log("Input:");
        logShellCommand("dumpsys input");
        log("TIS:");
        logShellCommand("dumpsys activity service TouchInteractionService");
    }

    private void logShellCommand(String command) {
        try {
            for (String line : UI_DEVICE.executeShellCommand(command).split("\\n")) {
                SystemClock.sleep(10);
                log(line);
            }
        } catch (IOException e) {
            log("Failed to execute " + command);
        }
    }

    private void cleanUpInputStream() {
        if (!mWaitingForMotionUpEvent) {
            return;
        }
        long downTime = SystemClock.uptimeMillis();
        MotionEvent cleanUpEvent = getMotionEvent(
                downTime,
                downTime,
                MotionEvent.ACTION_UP,
                0,
                0,
                InputDevice.SOURCE_TOUCHSCREEN,
                Configurator.getInstance().getToolType());
        log("Test failed while a ACTION_UP event was still pending. "
                + "Cleaning up the input stream by sending an ACTION_UP event forcefully: "
                + "event= " + cleanUpEvent);

        injectEventUnchecked(cleanUpEvent);
        mWaitingForMotionUpEvent = false;
    }

    void fail(String message) {
        fail(message, true);
    }

    private void fail(String message, boolean checkForAnomaly) {
        cleanUpInputStream();
        if (checkForAnomaly) {
            checkForAnomaly();
        }
        if (mOnFailure != null) mOnFailure.run();
        Assert.fail(formatSystemHealthMessage(formatErrorWithEvents(
                "http://go/tapl test failure: " + message + ";\nContext: "
                        + getContextTracker().getContextDescription() + "; now visible state is "
                        + getVisibleStateMessage() + "; displayId: " + mDisplayId, true)));
    }

    void assertTrue(String message, boolean condition) {
        if (!condition) {
            fail(message);
        }
    }

    void assertNotNull(String message, Object object) {
        assertTrue(message, object != null);
    }

    private void failEquals(String message, Object actual) {
        fail(message + ". " + "Actual: " + actual);
    }

    void assertEquals(String message, int expected, int actual) {
        if (expected != actual) {
            fail(message + " expected: " + expected + " but was: " + actual);
        }
    }

    void assertEquals(String message, String expected, String actual) {
        if (!TextUtils.equals(expected, actual)) {
            fail(message + " expected: '" + expected + "' but was: '" + actual + "'");
        }
    }

    void assertEquals(String message, long expected, long actual) {
        if (expected != actual) {
            fail(message + " expected: " + expected + " but was: " + actual);
        }
    }

    void assertNotEquals(String message, int unexpected, int actual) {
        if (unexpected == actual) {
            failEquals(message, actual);
        }
    }

    /**
     * Whether to ignore verifying the task bar visibility during instrumenting.
     *
     * @param ignoreTaskbarVisibility {@code true} will ignore the instrumentation implicitly
     *                                verifying the task bar visibility with
     *                                {@link VisibleContainer#verifyActiveContainer}.
     *                                {@code false} otherwise.
     */
    public void setIgnoreTaskbarVisibility(boolean ignoreTaskbarVisibility) {
        mIgnoreTaskbarVisibility = ignoreTaskbarVisibility;
    }

    /**
     * Set the trackpad gesture type of the interaction.
     *
     * @param trackpadGestureType whether it's not from trackpad, two-finger, three-finger, or
     *                            four-finger gesture.
     */
    public void setTrackpadGestureType(TrackpadGestureType trackpadGestureType) {
        mTrackpadGestureType = trackpadGestureType;
    }

    TrackpadGestureType getTrackpadGestureType() {
        return mTrackpadGestureType;
    }

    /**
     * Sets expected rotation.
     * TAPL periodically checks that Launcher didn't suddenly change the rotation to unexpected one.
     * Null parameter disables checks. The initial state is "no checks".
     */
    public void setExpectedRotation(Integer expectedRotation) {
        mExpectedRotation = expectedRotation;
    }

    public void setExpectedRotationCheckEnabled(boolean expectedRotationCheckEnabled) {
        mExpectedRotationCheckEnabled = expectedRotationCheckEnabled;
    }

    public boolean getExpectedRotationCheckEnabled() {
        return mExpectedRotationCheckEnabled;
    }

    public String getNavigationModeMismatchError(boolean waitForCorrectState) {
        if (mDisplayId != DEFAULT_DISPLAY) {
            // TODO(b/487920273): Add navigation mode check for external displays.
            return null;
        }
        final int waitTime = waitForCorrectState ? WAIT_TIME_MS : 0;
        final NavigationModel navigationModel = getNavigationModel();
        String resPackage = getSystemLauncherPackageName();
        final BySelector recentAppsSelector =
                By.res(resPackage, "recent_apps").displayId(mDisplayId);
        final BySelector homeSelector =
                By.res(resPackage, "home").displayId(mDisplayId);

        if (navigationModel == NavigationModel.THREE_BUTTON) {
            if (!UI_DEVICE.wait(Until.hasObject(recentAppsSelector), waitTime)) {
                return "Recents button not present in 3-button mode";
            }
            if (!UI_DEVICE.wait(Until.hasObject(homeSelector), waitTime)) {
                return "Home button not present in non-gestural mode";
            }
        } else {
            if (!UI_DEVICE.wait(Until.gone(recentAppsSelector), waitTime)) {
                return "Recents button is present in non-3-button mode";
            }
            if (!UI_DEVICE.wait(Until.gone(homeSelector), waitTime)) {
                return "Home button is present in gestural mode";
            }
        }
        return null;
    }

    /**
     * Whether the Taskbar is expected to be visible on the Workspace container
     * (Home screen and Widgets picker).
     */
    public boolean isTaskbarShownOnWorkspace() {
        return (is3PLauncher() && getLauncherProcessInfo().isLargeScreen())
                || getLauncherProcessInfo().isDesktopTaskbarShown();
    }

    /**
     * Whether the Taskbar is expected to be visible when All Apps is opened over the Home screen.
     */
    public boolean isTaskbarShownOnHomeAllApps() {
        return (is3PLauncher() && getLauncherProcessInfo().isLargeScreen()
                && !getLauncherProcessInfo().isTransientTaskbar())
                || getLauncherProcessInfo().isDesktopTaskbarShown();
    }

    /**
     * Whether the Taskbar is expected to be visible in Overview or Split-Screen Select.
     */
    public boolean isTaskbarShownInOverview() {
        return (getLauncherProcessInfo().isLargeScreen() && !is3PLauncher())
                || mDisplayId != DEFAULT_DISPLAY;
    }

    /**
     * Whether a persistent Taskbar is expected to be visible when an app is launched fullscreen.
     */
    public boolean isPersistentTaskbarShownInLaunchedApp() {
        if (!getLauncherProcessInfo().isLargeScreen()
                || getLauncherProcessInfo().isTransientTaskbar()) {
            return false;
        }
        if (!getLauncherProcessInfo().isInDesktopFirstMode()) {
            return true;
        }
        return getLauncherProcessInfo().getActiveDeskId() != -1;
    }

    UiObject2 verifyContainerType(ContainerType containerType) {
        waitForLauncherInitialized();

        if (isImplicitCheckEnabled(SYSTEM)) {
            if (mExpectedRotationCheckEnabled && mExpectedRotation != null) {
                assertEquals("Unexpected display rotation",
                        mExpectedRotation, UI_DEVICE.getDisplayRotation());
            }

            final String error = getNavigationModeMismatchError(true);
            assertTrue(error, error == null);
        }
        log("verifyContainerType: " + containerType);

        return verifyVisibleObjects(containerType);
    }

    private UiObject2 verifyVisibleObjects(ContainerType containerType) {
        try (Closable c = getContextTracker().addContextLayer(
                "but the current state is not " + containerType.name())) {
            switch (containerType) {
                case WORKSPACE:
                    verifyObjects(
                            /* hasWorkspace= */ true,
                            /* hasAllApps= */ false,
                            /* hasWidgets= */ false,
                            /* hasOverview= */ false,
                            /* hasSplitPlaceholder= */ false,
                            /* hasTaskbar= */ isTaskbarShownOnWorkspace());
                    return waitForLauncherObject(WORKSPACE_RES_ID);

                case WIDGETS:
                    verifyObjects(
                            /* hasWorkspace= */ false,
                            /* hasAllApps= */ false,
                            /* hasWidgets= */ true,
                            /* hasOverview= */ false,
                            /* hasSplitPlaceholder= */ false,
                            /* hasTaskbar= */ isTaskbarShownOnWorkspace());
                    return waitForObjectBySelector(WIDGET_PICKER_SELECTOR);

                case TASKBAR_ALL_APPS:
                    verifyObjects(
                            /* hasWorkspace= */ false,
                            /* hasAllApps= */ true,
                            /* hasWidgets= */ false,
                            /* hasOverview= */ false,
                            /* hasSplitPlaceholder= */ false,
                            /* hasTaskbar= */ getLauncherProcessInfo().isTransientTaskbar()
                                    ? false
                                    : null
                    );
                    return waitForLauncherObject(APPS_RES_ID);

                case HOME_ALL_APPS:
                    verifyObjects(
                            /* hasWorkspace= */ false,
                            /* hasAllApps= */ true,
                            /* hasWidgets= */ false,
                            /* hasOverview= */ false,
                            /* hasSplitPlaceholder= */
                            getLauncherProcessInfo().isSplitSelectionActive() ? null : false,
                            /* hasTaskbar= */ isTaskbarShownOnHomeAllApps());
                    return waitForLauncherObject(APPS_RES_ID);

                case OVERVIEW:
                case FALLBACK_OVERVIEW:
                case SPLIT_SCREEN_SELECT: {
                    boolean recentsSurfaceEnabled =
                            getLauncherProcessInfo().isRecentsSurfaceEnabled(is3PLauncher());
                    verifyObjects(
                            /* hasWorkspace= */ recentsSurfaceEnabled ? null : false,
                            /* hasAllApps= */ recentsSurfaceEnabled ? null : false,
                            /* hasWidgets= */ false,
                            /* hasOverview= */ true,
                            /* hasSplitPlaceholder= */ containerType == SPLIT_SCREEN_SELECT,
                            /* hasTaskbar= */ isTaskbarShownInOverview());
                    return waitForSystemLauncherObject(OVERVIEW_RES_ID);
                }

                case LAUNCHED_APP: {
                    boolean workspacePresent =
                            getLauncherProcessInfo().shouldShowHomeBehindDesktop()
                                    && getLauncherProcessInfo().getActiveDeskId() != -1;
                    Boolean hasWorkspace = workspacePresent;
                    if (!mIsLauncherTest && workspacePresent) {
                        hasWorkspace = null;
                    }
                    Boolean hasTaskbar =
                            !mIgnoreTaskbarVisibility && isPersistentTaskbarShownInLaunchedApp()
                                    ? true
                                    : null;
                    verifyObjects(
                            /* hasWorkspace= */ mIsLauncherTest ? hasWorkspace : null,
                            /* hasAllApps= */ false,
                            /* hasWidgets= */ false,
                            /* hasOverview= */ false,
                            /* hasSplitPlaceholder= */ false,
                            hasTaskbar);
                    return null;
                }

                default:
                    fail("Invalid state: " + containerType);
                    return null;
            }
        }
    }

    private void verifyObjects(
            Boolean hasWorkspace,
            Boolean hasAllApps,
            boolean hasWidgets,
            boolean hasOverview,
            Boolean hasSplitPlaceholder,
            Boolean hasTaskbar) {
        if (hasWorkspace != null && isImplicitCheckEnabled(HOMESCREEN)) {
            verifyLauncherObjectVisibility(WORKSPACE_RES_ID, hasWorkspace);
        }
        if (hasAllApps != null && isImplicitCheckEnabled(ALL_APPS)) {
            verifyLauncherObjectVisibility(APPS_RES_ID, hasAllApps);
        }
        if (isImplicitCheckEnabled(WIDGET_PICKER)) {
            verifyObjectVisibility(WIDGET_PICKER_SELECTOR, hasWidgets);
        }
        if (isImplicitCheckEnabled(OVERVIEW)) {
            verifySystemLauncherObjectVisibility(OVERVIEW_RES_ID, hasOverview);
            if (hasSplitPlaceholder != null) {
                verifySystemLauncherObjectVisibility(SPLIT_PLACEHOLDER_RES_ID, hasSplitPlaceholder);
            }
        }
        if (isImplicitCheckEnabled(KEYBOARD_QUICK_SWITCH)) {
            verifyLauncherObjectVisibility(KEYBOARD_QUICK_SWITCH_RES_ID, false);
        }
        if (hasTaskbar != null && isImplicitCheckEnabled(TASKBAR)) {
            verifySystemLauncherObjectVisibility(TASKBAR_RES_ID, hasTaskbar);
        }
    }

    public void waitForLauncherInitialized() {
        try {
            Trace.beginSection("waitForLauncherInitialized");
            for (int i = 0; i < 100; ++i) {
                if (getLauncherProcessInfo().isLauncherInitialized()) return;

                SystemClock.sleep(100);
            }
            checkForAnomaly();
            fail("Launcher didn't initialize");
        } finally {
            Trace.endSection();
        }
    }

    Parcelable executeAndWaitForLauncherEvent(
            Runnable command,
            UiAutomation.AccessibilityEventFilter eventFilter,
            Supplier<String> message,
            String actionName) {
        return executeAndWaitForEvent(
                command,
                e -> mTargetLauncherPackageName.equals(e.getPackageName())
                        && eventFilter.accept(e),
                message,
                actionName);
    }

    Parcelable executeAndWaitForEvent(Runnable command,
            UiAutomation.AccessibilityEventFilter eventFilter, Supplier<String> message,
            String actionName) {
        try (LauncherInstrumentation.Closable c = getContextTracker().addContextLayer(actionName)) {
            try {
                final AccessibilityEvent event =
                        INSTRUMENTATION.getUiAutomation().executeAndWaitForEvent(
                                command, eventFilter, WAIT_TIME_MS);
                assertNotNull("executeAndWaitForEvent returned null (this can't happen)", event);
                final Parcelable parcelableData = event.getParcelableData();
                event.recycle();
                return parcelableData;
            } catch (TimeoutException e) {
                fail(message.get());
                return null;
            }
        }
    }

    void executeAndWaitForLauncherToYieldFocus(Runnable command, String actionName) {
        String messageToWait =
                getLauncherProcessInfo().isInDesktopFirstMode()
                        && getLauncherProcessInfo().shouldShowHomeBehindDesktop()
                    ? TestProtocol.LAUNCHER_ACTIVITY_LOST_WINDOW_FOCUS_MESSAGE
                    : TestProtocol.LAUNCHER_ACTIVITY_STOPPED_MESSAGE;
        String errorMessage = getLauncherProcessInfo().shouldShowHomeBehindDesktop()
                ? "Launcher activity did not lose top resumed state"
                : "Launcher activity didn't stop";
        executeAndWaitForLauncherEvent(
                command,
                event -> messageToWait
                        .equals(event.getClassName().toString()),
                () -> errorMessage,
                actionName);
    }

    void executeAndWaitForLauncherStop(Runnable command, String actionName) {
        executeAndWaitForLauncherEvent(
                command,
                event -> TestProtocol.LAUNCHER_ACTIVITY_STOPPED_MESSAGE
                        .equals(event.getClassName().toString()),
                () -> "Launcher activity didn't stop",
                actionName);
    }

    /**
     * Execute command and wait for signal indicating overview exit. This varies based on where
     * overview is switching to (desktop task / desk or a fullscreen app) and if home (Launcher) is
     * shown behind desktop tasks or not.
     *
     * @param command the command to run
     * @param actionName name identifier of the action, for debugging purpose
     * @param toState the exiting state
     */
    void executeAndWaitForOverviewExit(
            Runnable command, String actionName, ToState toState) {
        if (toState == ToState.HOME
                || (toState == ToState.DESK
                && getLauncherProcessInfo().shouldShowHomeBehindDesktop())) {
            // When switching to a desktop task (closing overview) and Home is being shown behind
            // desktop tasks, Launcher will remain in the current resumed state.
            // Therefore, LAUNCHER_ACTIVITY_STOPPED_MESSAGE would not be sent.
            runToState(command, NORMAL_STATE_ORDINAL, actionName);
        } else {
            executeAndWaitForLauncherStop(command, actionName);
        }
    }

    /**
     * Get the resource ID of visible floating view.
     */
    private Optional<String> getFloatingResId() {
        if (hasLauncherObject(CONTEXT_MENU_RES_ID)) {
            return Optional.of(CONTEXT_MENU_RES_ID);
        }
        if (hasLauncherObject(FOLDER_CONTENT_RES_ID)) {
            return Optional.of(FOLDER_CONTENT_RES_ID);
        }
        return Optional.empty();
    }

    /**
     * Using swiping up gesture to dismiss closable floating views, such as Menu or Folder Content.
     */
    private void swipeUpToCloseFloatingView() {
        final Point displaySize = getLauncherProcessInfo().getRealDisplaySize();

        final Optional<String> floatingRes = getFloatingResId();

        if (!floatingRes.isPresent()) {
            return;
        }

        if (isLauncher3()) {
            gestureToDismissPopup(displaySize);
        } else {
            runToState(() -> gestureToDismissPopup(displaySize), NORMAL_STATE_ORDINAL, "swiping");
        }

        try (LauncherInstrumentation.Closable c1 = getContextTracker().addContextLayer(
                String.format("Swiped up from floating view %s to home", floatingRes.get()))) {
            waitUntilLauncherObjectGone(floatingRes.get());
            waitForLauncherObject(getAnyObjectSelector());
        }
    }

    private void gestureToDismissPopup(Point displaySize) {
        linearGesture(
                displaySize.x / 2, displaySize.y - 1,
                displaySize.x / 2, 0,
                ZERO_BUTTON_STEPS_FROM_BACKGROUND_TO_HOME,
                false, GestureScope.EXPECT_PILFER);
    }

    /**
     * @return the Workspace object.
     * @deprecated use goHome().
     * Presses nav bar home button.
     */
    @Deprecated
    public Workspace pressHome() {
        return goHome();
    }

    /**
     * Goes to home from immersive fullscreen app by first swiping up to bring navbar, and then
     * performing {@code goHome()} action.
     *
     * @return the Workspace object.
     */
    public Workspace goHomeFromImmersiveFullscreenApp() {
        final boolean navBarCanMove = getNavBarCanMove();
        if (getNavigationModel() == NavigationModel.ZERO_BUTTON || !navBarCanMove) {
            // in gesture nav we can swipe up at the bottom to bring the navbar handle
            final Point displaySize = getLauncherProcessInfo().getRealDisplaySize();
            linearGesture(
                    displaySize.x / 2, displaySize.y - 1,
                    displaySize.x / 2, 0,
                    ZERO_BUTTON_STEPS_FROM_BACKGROUND_TO_HOME,
                    false, GestureScope.EXPECT_PILFER);
        } else {
            // in 3 button nav we swipe up on the side edge of the screen to bring the navbar
            final boolean rotated90degrees = UI_DEVICE.getDisplayRotation() == ROTATION_90;
            final Point displaySize = getLauncherProcessInfo().getRealDisplaySize();
            final int startX = rotated90degrees ? displaySize.x : 0;
            final int endX = rotated90degrees ? 0 : displaySize.x;
            linearGesture(
                    startX, displaySize.y / 2,
                    endX, displaySize.y / 2,
                    ZERO_BUTTON_STEPS_FROM_BACKGROUND_TO_HOME,
                    false, GestureScope.EXPECT_PILFER);
        }
        return goHome();
    }


    private String goHomeUnchecked() {
        waitForLauncherInitialized();
        // Click home, then wait for any accessibility event, then wait until accessibility events
        // stop.
        // We need waiting for any accessibility event generated after pressing Home because
        // otherwise waitForIdle may return immediately in case when there was a big enough
        // pause in accessibility events prior to pressing Home.
        boolean isThreeFingerTrackpadGesture =
                mTrackpadGestureType == TrackpadGestureType.THREE_FINGER;
        final String action;
        if (getNavigationModel() == NavigationModel.ZERO_BUTTON || isThreeFingerTrackpadGesture) {
            checkForAnomaly(false, true);

            final Point displaySize = getLauncherProcessInfo().getRealDisplaySize();

            // CLose floating views before going back to home.
            swipeUpToCloseFloatingView();

            boolean onHomeFor3PLauncher = is3PLauncher()
                    && UI_DEVICE.getCurrentPackageName().equals(getLauncherPackageName());
            boolean onHomeFor1PLauncher = hasLauncherObject(WORKSPACE_RES_ID)
                    && !(getLauncherProcessInfo().isRecentsSurfaceEnabled(is3PLauncher())
                        && hasSystemLauncherObject(OVERVIEW_RES_ID))
                    && !enableTaskbarUiThread();
            boolean isHomeBehindDesktopAndOverviewActive =
                    getLauncherProcessInfo().isInDesktopFirstMode()
                    && getLauncherProcessInfo().shouldShowHomeBehindDesktop()
                    && hasSystemLauncherObject(OVERVIEW_RES_ID);
            if (onHomeFor1PLauncher || onHomeFor3PLauncher) {
                // The workspace is visible on the accessibility hierarchy under the recents window
                log(action = "already at home");
            } else if (isHomeBehindDesktopAndOverviewActive) {
                action = "touching outside tasks to go home";
                new Overview(this).touchOutsideFirstTask();
            } else {
                action = "swiping up to home";

                int startY = isThreeFingerTrackpadGesture ? displaySize.y * 3 / 4
                        : displaySize.y - 1;
                int endY = isThreeFingerTrackpadGesture ? displaySize.y / 4 : displaySize.y / 2;
                swipeToState(
                        displaySize.x / 2, startY,
                        displaySize.x / 2, endY,
                        ZERO_BUTTON_STEPS_FROM_BACKGROUND_TO_HOME, NORMAL_STATE_ORDINAL,
                        GestureScope.EXPECT_PILFER);
            }
        } else {
            log("Hierarchy before clicking home:");
            dumpViewHierarchy();
            action = "clicking home button";
            runToState(
                    getHomeButton()::click,
                    NORMAL_STATE_ORDINAL,
                    !hasLauncherObject(WORKSPACE_RES_ID)
                            && (hasLauncherObject(APPS_RES_ID)
                            || hasSystemLauncherObject(OVERVIEW_RES_ID)),
                    action);
        }

        return action;
    }

    /**
     * Goes to home by swiping up in zero-button mode or pressing Home button.
     * Calling it after another TAPL call is safe because all TAPL methods wait for the animations
     * to finish.
     * When calling it after a non-TAPL method, make sure that all animations have already
     * completed, otherwise it may detect the current state (for example "Application" or "Home")
     * incorrectly.
     * The method expects either app or Launcher to be active when it's called. Other states, such
     * as visible notification shade are not supported.
     *
     * @return the Workspace object.
     */
    public Workspace goHome() {
        try (LauncherInstrumentation.Closable e = eventsCheck();
             LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("switch to home")) {
            String action = goHomeUnchecked();

            try (LauncherInstrumentation.Closable c1 = getContextTracker().addContextLayer(
                    "performed action to switch to Home - " + action)) {
                return getWorkspace();
            }
        }
    }

    /**
     * Goes to home by swiping up in zero-button mode or pressing Home button.
     * Calling it after another TAPL call is safe because all TAPL methods wait for the animations
     * to finish.
     * When calling it after a non-TAPL method, make sure that all animations have already
     * completed, otherwise it may detect the current state (for example "Application" or "Home")
     * incorrectly.
     * The method expects either app or Launcher to be active when it's called. Other states, such
     * as visible notification shade are not supported.
     *
     * @return the LaunchedAppState object.
     */
    public LaunchedAppState goHomeFor3PLauncher() {
        try (LauncherInstrumentation.Closable e = eventsCheck();
             LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("switch to home on 3P")) {
            String action = goHomeUnchecked();

            try (LauncherInstrumentation.Closable c1 = getContextTracker().addContextLayer(
                    "performed action to switch to Home - " + action)) {
                return getLaunchedAppState();
            }
        }
    }

    /**
     * Goes to home by swiping up in zero-button mode or pressing Home button.
     * Calling it after another TAPL call is safe because all TAPL methods wait for the animations
     * to finish.
     * When calling it after a non-TAPL method, make sure that all animations have already
     * completed, otherwise it may detect the current state (for example "Application" or "Home")
     * incorrectly.
     * The method expects either app or Launcher to be active when it's called. Other states, such
     * as visible notification shade are not supported.
     * See also goHome(), goHomeFor3PLauncher()
     *
     * @return the Background object.
     */
    public Background goHomeForAnyLauncher() {
        if (is3PLauncher()) {
            return goHomeFor3PLauncher();
        } else {
            return goHome();
        }
    }

    /**
     * Press navbar back button or swipe back if in gesture navigation mode.
     */
    public void pressBack() {
        try (Closable e = eventsCheck(); Closable c =
                getContextTracker().addContextLayer("press back")) {
            pressBackImpl();
        }
    }

    void pressBackImpl() {
        pressBackImpl(true);
    }

    void pressBackImpl(boolean expectBackEvent) {
        waitForLauncherInitialized();
        final boolean launcherVisible = isLauncherContainerVisible();
        boolean isThreeFingerTrackpadGesture =
                mTrackpadGestureType == TrackpadGestureType.THREE_FINGER;
        if (getNavigationModel() == NavigationModel.ZERO_BUTTON
                || isThreeFingerTrackpadGesture) {
            final Point displaySize = getLauncherProcessInfo().getRealDisplaySize();
            int startX = isThreeFingerTrackpadGesture ? displaySize.x / 4 : 0;
            int endX = isThreeFingerTrackpadGesture ? displaySize.x * 3 / 4 : displaySize.x / 2;
            linearGesture(startX, displaySize.y / 4, endX, displaySize.y / 4,
                    10, false, GestureScope.DONT_EXPECT_PILFER);
        } else {
            waitForNavigationUiObject("back").click();
        }
        if (expectBackEvent && launcherVisible) {
            if (getLauncherProcessInfo().isPredictiveBackSwipeEnabled()) {
                expectEvent(TestProtocol.SEQUENCE_MAIN, EVENT_ON_BACK_INVOKED);
            } else {
                expectEvent(TestProtocol.SEQUENCE_MAIN, EVENT_KEY_BACK_UP);
            }
        }
    }

    private static BySelector getAnyObjectSelector() {
        return By.textStartsWith("");
    }

    boolean isLauncherContainerVisible() {
        final String[] containerResources = {WORKSPACE_RES_ID, OVERVIEW_RES_ID, APPS_RES_ID};
        return Arrays.stream(containerResources).anyMatch(
                r -> r.equals(OVERVIEW_RES_ID) ? hasSystemLauncherObject(r) : hasLauncherObject(r));
    }

    /**
     * Gets the Workspace object if the current state is "active home", i.e. workspace. Fails if the
     * launcher is not in that state.
     *
     * @return Workspace object.
     */
    @NonNull
    public Workspace getWorkspace() {
        try (LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("get workspace object")) {
            return new Workspace(this);
        }
    }

    /**
     * Gets the LaunchedApp object if another app is active. Fails if the launcher is not in that
     * state.
     *
     * @return LaunchedApp object.
     */
    @NonNull
    public LaunchedAppState getLaunchedAppState() {
        return new LaunchedAppState(this);
    }

    /**
     * Gets the Widgets object if the current state is showing all widgets. Fails if the launcher is
     * not in that state.
     *
     * @return Widgets object.
     */
    @NonNull
    public Widgets getAllWidgets() {
        try (LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("get widgets")) {
            return new Widgets(this);
        }
    }

    /**
     * Gets the Overview object if the current state is showing the overview panel. Fails if the
     * launcher is not in that state.
     *
     * @return Overview object.
     */
    @NonNull
    public Overview getOverview() {
        try (LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("get overview")) {
            return new Overview(this);
        }
    }

    /**
     * Gets the homescreen All Apps object if the current state is showing the all apps panel opened
     * by swiping from workspace. Fails if the launcher is not in that state. Please don't call this
     * method if App Apps was opened by swiping up from Overview, as it won't fail and will return
     * an incorrect object.
     *
     * @return Home All Apps object.
     */
    @NonNull
    public HomeAllApps getAllApps() {
        try (LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("get all apps object")) {
            return new HomeAllApps(this);
        }
    }

    /**
     * Returns the bubble bar.
     * The bubble bar must already be visible when calling this method.
     */
    BubbleBar getBubbleBar() {
        try (LauncherInstrumentation.Closable c =
                     getContextTracker().addContextLayer("get the bubble bar")) {
            return new BubbleBar(this);
        }
    }

    LaunchedAppState assertAppLaunched(@NonNull String expectedPackageName) {
        return assertAppLaunched(expectedPackageName, null);
    }

    LaunchedAppState assertAppLaunched(
            @NonNull String expectedPackageName, @Nullable String expectedVisibleText) {
        BySelector selector = By.pkg(expectedPackageName);
        if (expectedVisibleText != null) {
            selector = selector.text(expectedVisibleText);
        }
        assertTrue("App didn't start: (" + selector + ")",
                UI_DEVICE.wait(Until.hasObject(selector),
                        LauncherInstrumentation.WAIT_TIME_MS));
        return new LaunchedAppState(this);
    }

    private void verifySystemLauncherObjectVisibility(String resId, boolean isVisible) {
        if (isVisible) {
            waitForSystemLauncherObject(resId);
        } else {
            waitUntilSystemLauncherObjectGone(resId);
        }
    }

    private void verifyLauncherObjectVisibility(String resId, boolean isVisible) {
        if (isVisible) {
            waitForLauncherObject(resId);
        } else {
            waitUntilLauncherObjectGone(resId);
        }
    }

    private void verifyObjectVisibility(BySelector selector, boolean isVisible) {
        if (isVisible) {
            waitForObjectBySelector(selector);
        } else {
            waitUntilGoneBySelector(selector);
        }
    }

    void waitUntilLauncherObjectGone(String resId) {
        waitUntilGoneBySelector(getLauncherObjectSelector(resId));
    }

    void waitUntilOverviewObjectGone(String resId) {
        waitUntilGoneBySelector(getOverviewObjectSelector(resId));
    }

    void waitUntilSystemLauncherObjectGone(String resId) {
        if (is3PLauncher()) {
            waitUntilOverviewObjectGone(resId);
        } else {
            waitUntilLauncherObjectGone(resId);
        }
    }

    void waitUntilLauncherObjectGone(BySelector selector) {
        waitUntilGoneBySelector(makeLauncherSelector(selector));
    }

    private void waitUntilGoneBySelector(BySelector launcherSelector) {
        assertTrue("Unexpected launcher object visible: " + launcherSelector,
                UI_DEVICE.wait(Until.gone(launcherSelector),
                        WAIT_TIME_MS));
    }

    private boolean hasSystemUiObject(String resId) {
        return UI_DEVICE.hasObject(By.res(SYSTEMUI_PACKAGE, resId));
    }

    @NonNull
    UiObject2 waitForSystemUiObject(String resId) {
        final UiObject2 object = UI_DEVICE.wait(
                Until.findObject(By.res(SYSTEMUI_PACKAGE, resId)), WAIT_TIME_MS);
        assertNotNull("Can't find a systemui object with id: " + resId, object);
        return object;
    }

    @NonNull
    UiObject2 waitForSystemUiObject(BySelector selector) {
        final UiObject2 object = TestHelpers.wait(
                Until.findObject(selector), WAIT_TIME_MS);
        assertNotNull("Can't find a systemui object with selector: " + selector, object);
        return object;
    }

    void waitUntilSystemUiObjectGone(String resId) {
        BySelector systemObjectSelector = By.res(SYSTEMUI_PACKAGE, resId);
        assertTrue("Unexpected system object visible: " + systemObjectSelector,
                UI_DEVICE.wait(Until.gone(systemObjectSelector), WAIT_TIME_MS));
    }

    @NonNull
    private UiObject2 getHomeButton() {
        if (mUiModeManager.getCurrentModeType() == Configuration.UI_MODE_TYPE_CAR) {
            return waitForAssistantHomeButton();
        } else {
            return waitForNavigationUiObject("home");
        }
    }

    /* Assistant Home button is present when system is in car mode. */
    @NonNull
    UiObject2 waitForAssistantHomeButton() {
        final UiObject2 object = UI_DEVICE.wait(
                Until.findObject(
                        By.res(ASSISTANT_PACKAGE, ASSISTANT_GO_HOME_RES_ID).displayId(mDisplayId)),
                WAIT_TIME_MS);
        assertNotNull(
                "Can't find an assistant UI object with id: " + ASSISTANT_GO_HOME_RES_ID, object);
        return object;
    }

    @NonNull
    UiObject2 waitForNavigationUiObject(String resId) {
        String resPackage = getSystemLauncherPackageName();
        final UiObject2 object = UI_DEVICE.wait(
                Until.findObject(By.res(resPackage, resId).displayId(mDisplayId)), WAIT_TIME_MS);
        assertNotNull("Can't find a navigation UI object with id: " + resId, object);
        return object;
    }

    @Nullable
    UiObject2 findObjectInContainer(UiObject2 container, String resName) {
        try {
            return container.findObject(getLauncherObjectSelector(resName));
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    @Nullable
    UiObject2 findObjectInContainer(UiObject2 container, BySelector selector) {
        try {
            return container.findObject(selector);
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    @NonNull
    List<UiObject2> getObjectsInContainer(UiObject2 container, String resName) {
        try {
            return container.findObjects(getLauncherObjectSelector(resName));
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    @NonNull
    UiObject2 waitForObjectInContainer(UiObject2 container, String resName) {
        try {
            final UiObject2 object = container.wait(
                    Until.findObject(getLauncherObjectSelector(resName)),
                    WAIT_TIME_MS);
            assertNotNull("Can't find a view in Launcher, id: " + resName + " in container: "
                    + container.getResourceName(), object);
            return object;
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    void waitForObjectEnabled(UiObject2 object, String waitReason) {
        try {
            assertTrue("Timed out waiting for object to be enabled for " + waitReason + " "
                            + object.getResourceName(),
                    object.wait(Until.enabled(true), WAIT_TIME_MS));
        } catch (StaleObjectException e) {
            fail("The object disappeared from screen");
        }
    }

    void waitForObjectFocused(UiObject2 object, String waitReason) {
        try {
            assertTrue("Timed out waiting for object to be focused for " + waitReason + " "
                            + object.getResourceName(),
                    object.wait(Until.focused(true), WAIT_TIME_MS));
        } catch (StaleObjectException e) {
            fail("The object disappeared from screen");
        }
    }

    @NonNull
    UiObject2 waitForObjectInContainer(UiObject2 container, BySelector selector) {
        return waitForObjectsInContainer(container, selector).get(0);
    }

    @NonNull
    List<UiObject2> waitForObjectsInContainer(
            UiObject2 container, BySelector selector) {
        try {
            final List<UiObject2> objects = container.wait(
                    Until.findObjects(selector),
                    WAIT_TIME_MS);
            assertNotNull("Can't find views in Launcher, id: " + selector + " in container: "
                    + container.getResourceName(), objects);
            assertTrue("Can't find views in Launcher, id: " + selector + " in container: "
                    + container.getResourceName(), objects.size() > 0);
            return objects;
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    /**
     * Waits for and returns the {@link UiObject2} within the {@code container} that matches any of
     * the selectors in {@code matchAnySelectors}.
     *
     * @param matchAnySelectors the {@link BySelector} list to match
     * @return the found {@link UiObject2}
     */
    @NonNull
    List<UiObject2> waitForAnyObjectsInContainer(
            UiObject2 container,
            List<BySelector> matchAnySelectors) {
        try {
            var searchConditions = new SearchCondition<List<UiObject2>>() {
                @Override
                public List<UiObject2> apply(Searchable searchable) {
                    for (BySelector selector : matchAnySelectors) {
                        List<UiObject2> objects = searchable.findObjects(selector);
                        if (!objects.isEmpty()) {
                            return objects;
                        }
                    }
                    return new ArrayList<>();
                }
            };
            final List<UiObject2> objects = container.wait(searchConditions, WAIT_TIME_MS);
            assertNotNull("Can't find views in Launcher in selectors: " + matchAnySelectors
                    + " in container: " + container.getResourceName(), objects);
            assertFalse("Can't find views in Launcher in selectors: " + matchAnySelectors
                    + " in container:" + container.getResourceName(), objects.isEmpty());
            return objects;
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    List<UiObject2> getChildren(UiObject2 container) {
        try {
            return container.getChildren();
        } catch (StaleObjectException e) {
            fail("The container disappeared from screen");
            return null;
        }
    }

    private boolean hasLauncherObject(String resId) {
        return UI_DEVICE.hasObject(getLauncherObjectSelector(resId));
    }

    boolean hasSystemLauncherObject(String resId) {
        return UI_DEVICE.hasObject(is3PLauncher() ? getOverviewObjectSelector(resId)
                : getLauncherObjectSelector(resId));
    }

    boolean hasLauncherObject(BySelector selector) {
        return UI_DEVICE.hasObject(makeLauncherSelector(selector));
    }

    private BySelector makeLauncherSelector(BySelector selector) {
        return By.copy(selector).pkg(getLauncherPackageName());
    }

    @NonNull
    UiObject2 waitForOverviewObject(String resName) {
        return waitForObjectBySelector(getOverviewObjectSelector(resName));
    }

    @NonNull
    UiObject2 waitForLauncherObject(String resName) {
        return waitForObjectBySelector(getLauncherObjectSelector(resName));
    }

    public void waitForTaskbarToShow() {
        waitForSystemLauncherObject(TASKBAR_RES_ID);
    }

    @NonNull
    UiObject2 waitForSystemLauncherObject(String resName) {
        return is3PLauncher() ? waitForOverviewObject(resName)
                : waitForLauncherObject(resName);
    }

    @NonNull
    UiObject2 waitForLauncherObject(BySelector selector) {
        return waitForObjectBySelector(makeLauncherSelector(selector));
    }

    @NonNull
    UiObject2 tryWaitForLauncherObject(BySelector selector, long timeout) {
        return tryWaitForObjectBySelector(makeLauncherSelector(selector), timeout);
    }

    @NonNull
    UiObject2 waitForAndroidObject(String resId) {
        final UiObject2 object = TestHelpers.wait(
                Until.findObject(By.res(ANDROID_PACKAGE, resId)), WAIT_TIME_MS);
        assertNotNull("Can't find a android object with id: " + resId, object);
        return object;
    }

    @NonNull
    List<UiObject2> waitForObjectsBySelector(BySelector selector) {
        final List<UiObject2> objects = UI_DEVICE.wait(Until.findObjects(selector), WAIT_TIME_MS);
        assertNotNull("Can't find any view in Launcher, selector: " + selector, objects);
        return objects;
    }

    UiObject2 waitForObjectBySelector(BySelector selector) {
        final UiObject2 object = UI_DEVICE.wait(Until.findObject(selector), WAIT_TIME_MS);
        assertNotNull("Can't find a view in Launcher, selector: " + selector, object);
        return object;
    }

    private UiObject2 tryWaitForObjectBySelector(BySelector selector, long timeout) {
        return UI_DEVICE.wait(Until.findObject(selector), timeout);
    }

    BySelector getLauncherObjectSelector(String resName) {
        final BySelector selector = By.res(getLauncherPackageName(), resName);
        selector.displayId(mDisplayId);
        return selector;
    }

    BySelector getOverviewObjectSelector(String resName) {
        final BySelector selector = By.res(getOverviewPackageName(), resName);
        selector.displayId(mDisplayId);
        return selector;
    }

    /**
     * This function returns the package name for the system Launcher and should only be used
     * for cases where the System Launcher package is needed even after changing to a 3P Launcher.
     *
     * See also getLauncherPackageName().
     *
     * @return Returns the package name for the System Launcher
     */
    public static String getSystemLauncherPackageName() {
        return getOverviewComponentName().getPackageName();
    }

    static String getLauncherPackageName() {
        return UI_DEVICE.getLauncherPackageName();
    }

    /** @return true if the current default Launcher is preinstalled Launcher */
    public static boolean is3PLauncher() {
        return !getSystemLauncherPackageName().equals(getLauncherPackageName());
    }

    @NonNull
    public UiDevice getDevice() {
        return UI_DEVICE;
    }

    static String eventListToString(List<Integer> actualEvents) {
        if (actualEvents.isEmpty()) return "no events";

        return "["
                + actualEvents.stream()
                .map(state -> TestProtocol.stateOrdinalToString(state))
                .collect(Collectors.joining(", "))
                + "]";
    }

    void runToState(Runnable command, int expectedState, boolean requireEvent, String actionName) {
        if (requireEvent) {
            runToState(command, expectedState, actionName);
        } else {
            command.run();
        }
    }

    /** Run an action and wait for the specified Launcher state. */
    public void runToState(Runnable command, int expectedState, String actionName) {
        final List<Integer> actualEvents = new ArrayList<>();
        executeAndWaitForLauncherEvent(
                command,
                event -> isSwitchToStateEvent(event, expectedState, actualEvents),
                () -> "Failed to receive an event for the state change: expected ["
                        + TestProtocol.stateOrdinalToString(expectedState)
                        + "], actual: " + eventListToString(actualEvents),
                actionName);
    }

    boolean isSwitchToStateEvent(
            AccessibilityEvent event, int expectedState, List<Integer> actualEvents) {
        if (!TestProtocol.SWITCHED_TO_STATE_MESSAGE.equals(event.getClassName())) return false;

        final Bundle parcel = (Bundle) event.getParcelableData();
        final int actualState = parcel.getInt(TestProtocol.STATE_FIELD);
        actualEvents.add(actualState);
        return actualState == expectedState;
    }

    void swipeToState(int startX, int startY, int endX, int endY, int steps, int expectedState,
            GestureScope gestureScope) {
        runToState(
                () -> linearGesture(startX, startY, endX, endY, steps, false, gestureScope),
                expectedState,
                "swiping");
    }

    int getBottomGestureSize() {
        return Math.max(getLauncherProcessInfo().getWindowInsets().bottom,
                ResourceUtils.getNavbarSize(
                        ResourceUtils.NAVBAR_BOTTOM_GESTURE_SIZE, getResources())) + 1;
    }

    int getBottomGestureMarginInContainer(UiObject2 container) {
        final int bottomGestureStartOnScreen = getBottomGestureStartOnScreen();
        return getVisibleBounds(container).bottom - bottomGestureStartOnScreen;
    }

    int getRightGestureMarginInContainer(UiObject2 container) {
        final int rightGestureStartOnScreen = getRightGestureStartOnScreen();
        return getVisibleBounds(container).right - rightGestureStartOnScreen;
    }

    int getBottomGestureStartOnScreen() {
        return getLauncherProcessInfo().getRealDisplaySize().y - getBottomGestureSize();
    }

    int getRightGestureStartOnScreen() {
        return getLauncherProcessInfo().getRealDisplaySize().x
                - getLauncherProcessInfo().getWindowInsets().right - 1;
    }


    /** Scrolls up by given distance within the container. */
    void scrollUpByDistance(UiObject2 container, int distance) {
        scrollUpByDistance(container, distance, 0);
    }

    /** Scrolls up by given distance within the container considering the given bottom padding. */
    void scrollUpByDistance(UiObject2 container, int distance, int bottomPadding) {
        final Rect containerRect = getVisibleBounds(container);
        final int bottomGestureMarginInContainer = getBottomGestureMarginInContainer(container);
        scroll(
                container,
                Direction.UP,
                new Rect(
                        0,
                        containerRect.height() - bottomGestureMarginInContainer - distance,
                        0,
                        bottomGestureMarginInContainer + bottomPadding),
                /* steps= */ 10,
                /* slowDown= */ true);
    }

    void scrollDownByDistance(UiObject2 container, int distance) {
        scrollDownByDistance(container, distance, 0);
    }

    void scrollDownByDistance(UiObject2 container, int distance, int bottomPadding) {
        final Rect containerRect = getVisibleBounds(container);
        final int bottomGestureMarginInContainer = getBottomGestureMarginInContainer(container);
        scroll(
                container,
                Direction.DOWN,
                new Rect(
                        0,
                        containerRect.height() - distance - bottomGestureMarginInContainer,
                        0,
                        bottomGestureMarginInContainer + bottomPadding),
                /* steps= */ 10,
                /* slowDown= */ true);
    }

    void scrollLeftByDistance(UiObject2 container, int distance) {
        final Rect containerRect = getVisibleBounds(container);
        final int rightGestureMarginInContainer = getRightGestureMarginInContainer(container);
        final int leftGestureMargin =
                getLauncherProcessInfo().getTargetInsets().left + getEdgeSensitivityWidth();
        scroll(
                container,
                Direction.LEFT,
                new Rect(leftGestureMargin,
                        0,
                        Math.max(containerRect.width() - distance - leftGestureMargin,
                                rightGestureMarginInContainer),
                        0),
                10,
                true);
    }

    void scroll(
            UiObject2 container, Direction direction, Rect margins, int steps, boolean slowDown) {
        final Rect rect = getVisibleBounds(container);
        if (margins != null) {
            rect.left += margins.left;
            rect.top += margins.top;
            rect.right -= margins.right;
            rect.bottom -= margins.bottom;
        }

        final int startX;
        final int startY;
        final int endX;
        final int endY;

        switch (direction) {
            case UP: {
                startX = endX = rect.centerX();
                startY = rect.top;
                endY = rect.bottom - 1;
            }
            break;
            case DOWN: {
                startX = endX = rect.centerX();
                startY = rect.bottom - 1;
                endY = rect.top;
            }
            break;
            case LEFT: {
                startY = endY = rect.centerY();
                startX = rect.left;
                endX = rect.right - 1;
            }
            break;
            case RIGHT: {
                startY = endY = rect.centerY();
                startX = rect.right - 1;
                endX = rect.left;
            }
            break;
            default:
                fail("Unsupported direction");
                return;
        }

        executeAndWaitForLauncherEvent(
                () -> linearGesture(
                        startX, startY, endX, endY, steps, slowDown,
                        GestureScope.DONT_EXPECT_PILFER),
                event -> TestProtocol.SCROLL_FINISHED_MESSAGE.equals(event.getClassName()),
                () -> "Didn't receive a scroll end message: " + startX + ", " + startY
                        + ", " + endX + ", " + endY,
                "scrolling");
    }

    void pointerScroll(float pointerX, float pointerY, Direction direction) {
        executeAndWaitForLauncherEvent(
                () -> injectEvent(getPointerMotionEvent(
                        ACTION_SCROLL, pointerX, pointerY, direction)),
                event -> TestProtocol.SCROLL_FINISHED_MESSAGE.equals(event.getClassName()),
                () -> "Didn't receive a scroll end message: " + direction + " scroll from ("
                        + pointerX + ", " + pointerY + ")",
                "scrolling");
    }

    // Inject a swipe gesture. Inject exactly 'steps' motion points, incrementing event time by a
    // fixed interval each time.
    public void linearGesture(int startX, int startY, int endX, int endY, int steps,
            boolean slowDown, GestureScope gestureScope) {
        log("linearGesture: " + startX + ", " + startY + " -> " + endX + ", " + endY);
        final long downTime = SystemClock.uptimeMillis();
        final Point start = new Point(startX, startY);
        final Point end = new Point(endX, endY);
        long currentTime = downTime;
        sendPointer(downTime, currentTime, MotionEvent.ACTION_DOWN, start, gestureScope);
        try {
            if (mTrackpadGestureType != TrackpadGestureType.NONE) {
                currentTime += GESTURE_STEP_MS;
                sendPointer(downTime, currentTime,
                        getPointerAction(MotionEvent.ACTION_POINTER_DOWN, 1),
                        start, gestureScope);
                if (mTrackpadGestureType == TrackpadGestureType.THREE_FINGER
                        || mTrackpadGestureType == TrackpadGestureType.FOUR_FINGER) {
                    currentTime += GESTURE_STEP_MS;
                    sendPointer(downTime, currentTime,
                            getPointerAction(MotionEvent.ACTION_POINTER_DOWN, 2),
                            start, gestureScope);
                    if (mTrackpadGestureType == TrackpadGestureType.FOUR_FINGER) {
                        currentTime += GESTURE_STEP_MS;
                        sendPointer(downTime, currentTime,
                                getPointerAction(MotionEvent.ACTION_POINTER_DOWN, 3),
                                start, gestureScope);
                    }
                }
            }
            currentTime = movePointer(
                    start, end, steps, false, downTime, currentTime, slowDown, gestureScope);
        } finally {
            if (mTrackpadGestureType != TrackpadGestureType.NONE) {
                for (int i = mPointerCount; i >= 2; i--) {
                    currentTime += GESTURE_STEP_MS;
                    sendPointer(downTime, currentTime,
                            getPointerAction(MotionEvent.ACTION_POINTER_UP, i - 1),
                            start, gestureScope);
                }
            }
            currentTime += GESTURE_STEP_MS;
            sendPointer(downTime, currentTime, MotionEvent.ACTION_UP, end, gestureScope);
        }
    }

    private static int getPointerAction(int action, int index) {
        return action + (index << MotionEvent.ACTION_POINTER_INDEX_SHIFT);
    }

    long movePointer(Point start, Point end, int steps, boolean isDecelerating, long downTime,
            long startTime, boolean slowDown, GestureScope gestureScope) {
        long endTime = movePointer(downTime, startTime, steps * GESTURE_STEP_MS,
                isDecelerating, start, end, gestureScope);
        if (slowDown) {
            endTime = movePointer(downTime, endTime + GESTURE_STEP_MS, 5 * GESTURE_STEP_MS, end,
                    end, gestureScope);
        }
        return endTime;
    }

    void waitForIdle() {
        UI_DEVICE.waitForIdle();
    }

    int getTouchSlop() {
        return ViewConfiguration.get(getContext()).getScaledTouchSlop();
    }

    public Resources getResources() {
        return getContext().getResources();
    }

    private static MotionEvent getPointerMotionEvent(
            int action, float x, float y, Direction direction) {
        MotionEvent.PointerCoords[] coordinates = new MotionEvent.PointerCoords[1];
        coordinates[0] = new MotionEvent.PointerCoords();
        coordinates[0].x = x;
        coordinates[0].y = y;
        boolean isVertical = direction == Direction.UP || direction == Direction.DOWN;
        boolean isForward = direction == Direction.RIGHT || direction == Direction.DOWN;
        coordinates[0].setAxisValue(
                isVertical ? MotionEvent.AXIS_VSCROLL : MotionEvent.AXIS_HSCROLL,
                isForward ? 1f : -1f);

        MotionEvent.PointerProperties[] properties = new MotionEvent.PointerProperties[1];
        properties[0] = new MotionEvent.PointerProperties();
        properties[0].id = 0;
        properties[0].toolType = MotionEvent.TOOL_TYPE_MOUSE;

        final long downTime = SystemClock.uptimeMillis();
        return MotionEvent.obtain(
                downTime,
                downTime,
                action,
                /* pointerCount= */ 1,
                properties,
                coordinates,
                /* metaState= */ 0,
                /* buttonState= */ 0,
                /* xPrecision= */ 1f,
                /* yPrecision= */ 1f,
                /* deviceId= */ 0,
                /* edgeFlags= */ 0,
                InputDevice.SOURCE_CLASS_POINTER,
                /* flags= */ 0);
    }

    private static MotionEvent getTrackpadMotionEvent(long downTime, long eventTime,
            int action, float x, float y, int pointerCount, TrackpadGestureType gestureType) {
        MotionEvent.PointerProperties[] pointerProperties =
                new MotionEvent.PointerProperties[pointerCount];
        MotionEvent.PointerCoords[] pointerCoords = new MotionEvent.PointerCoords[pointerCount];
        boolean isMultiFingerGesture = gestureType != TrackpadGestureType.TWO_FINGER;
        for (int i = 0; i < pointerCount; i++) {
            pointerProperties[i] = getPointerProperties(i);
            pointerCoords[i] = getPointerCoords(x, y);
            if (isMultiFingerGesture) {
                pointerCoords[i].setAxisValue(AXIS_GESTURE_SWIPE_FINGER_COUNT,
                        gestureType == TrackpadGestureType.THREE_FINGER ? 3 : 4);
            }
        }
        return MotionEvent.obtain(downTime, eventTime, action, pointerCount, pointerProperties,
                pointerCoords, 0, 0, 1.0f, 1.0f, 0, 0,
                InputDevice.SOURCE_MOUSE | InputDevice.SOURCE_CLASS_POINTER, 0, 0,
                isMultiFingerGesture ? MotionEvent.CLASSIFICATION_MULTI_FINGER_SWIPE
                        : MotionEvent.CLASSIFICATION_TWO_FINGER_SWIPE);
    }

    private static MotionEvent getMotionEvent(long downTime, long eventTime, int action,
            float x, float y, int source, int toolType) {
        return MotionEvent.obtain(downTime, eventTime, action, 1,
                new MotionEvent.PointerProperties[]{getPointerProperties(0, toolType)},
                new MotionEvent.PointerCoords[]{getPointerCoords(x, y)},
                0, 0, 1.0f, 1.0f, 0, 0, source, 0);
    }

    private static MotionEvent.PointerProperties getPointerProperties(int pointerId) {
        return getPointerProperties(pointerId, Configurator.getInstance().getToolType());
    }

    private static MotionEvent.PointerProperties getPointerProperties(int pointerId, int toolType) {
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = pointerId;
        properties.toolType = toolType;
        return properties;
    }

    private static MotionEvent.PointerCoords getPointerCoords(float x, float y) {
        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.pressure = 1;
        coords.size = 1;
        coords.x = x;
        coords.y = y;
        return coords;
    }

    public void sendPointer(long downTime, long currentTime, int action, Point point,
            GestureScope gestureScope) {
        sendPointer(downTime, currentTime, action, point, gestureScope,
                InputDevice.SOURCE_TOUCHSCREEN, false);
    }

    private void injectEvent(InputEvent event) {
        if (event instanceof MotionEvent motionEvent) {
            switch (motionEvent.getAction()) {
                case MotionEvent.ACTION_DOWN:
                    assertTrue("Attempting to inject a second ACTION_DOWN event before a "
                                    + "ACTION_UP event: " + event,
                            !mWaitingForMotionUpEvent);
                    mWaitingForMotionUpEvent = true;
                    break;
                case MotionEvent.ACTION_CANCEL:
                case MotionEvent.ACTION_UP:
                    assertTrue("Attempting to inject an unexpected ACTION_UP event: " + event,
                            mWaitingForMotionUpEvent);
                    mWaitingForMotionUpEvent = false;

                    break;
                default:
                    // Nothing to do
                    break;
            }
        }
        assertTrue("injectInputEvent failed: event=" + event, injectEventUnchecked(event));
    }

    private boolean injectEventUnchecked(InputEvent event) {
        boolean result = INSTRUMENTATION.getUiAutomation().injectInputEvent(event, true, false);

        // Only MotionEvents need to be recycled.
        if (event instanceof MotionEvent motionEvent) {
            motionEvent.recycle();
        }

        return result;
    }

    public void sendPointer(long downTime, long currentTime, int action, Point point,
            GestureScope gestureScope, int source) {
        sendPointer(downTime, currentTime, action, point, gestureScope, source, false);
    }

    public void sendPointer(long downTime, long currentTime, int action, Point point,
            GestureScope gestureScope, int source, boolean isRightClick) {
        sendPointer(
                downTime,
                currentTime,
                action,
                point,
                gestureScope,
                source,
                isRightClick,
                Configurator.getInstance().getToolType());
    }

    public void sendPointer(long downTime, long currentTime, int action, Point point,
            GestureScope gestureScope, int source, boolean isRightClick, int toolType) {
        final boolean hasTIS = getLauncherProcessInfo().hasTIS();
        int pointerCount = mPointerCount;

        boolean isTrackpadGesture = mTrackpadGestureType != TrackpadGestureType.NONE;
        switch (action & MotionEvent.ACTION_MASK) {
            case MotionEvent.ACTION_DOWN:
                if (isTrackpadGesture) {
                    mPointerCount = 1;
                    pointerCount = mPointerCount;
                }
                break;
            case MotionEvent.ACTION_UP:
                if (hasTIS && gestureScope == GestureScope.EXPECT_PILFER) {
                    expectEvent(TestProtocol.SEQUENCE_PILFER, EVENT_PILFER_POINTERS);
                }
                break;
            case MotionEvent.ACTION_POINTER_DOWN:
                mPointerCount++;
                pointerCount = mPointerCount;
                break;
            case MotionEvent.ACTION_POINTER_UP:
                // When the gesture is handled outside, it's cancelled within launcher.
                mPointerCount--;
                break;
        }

        final MotionEvent event = isTrackpadGesture
                ? getTrackpadMotionEvent(
                downTime, currentTime, action, point.x, point.y, pointerCount,
                mTrackpadGestureType)
                : getMotionEvent(downTime, currentTime, action, point.x, point.y, source, toolType);
        int button = isRightClick ? MotionEvent.BUTTON_SECONDARY : MotionEvent.BUTTON_PRIMARY;
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_MOVE
                || action == MotionEvent.ACTION_BUTTON_PRESS) {
            event.setButtonState(event.getButtonState() | button);
        }
        if (action == MotionEvent.ACTION_BUTTON_PRESS
                || action == MotionEvent.ACTION_BUTTON_RELEASE) {
            event.setActionButton(button);
        }
        event.setDisplayId(mDisplayId);
        injectEvent(event);
    }

    private KeyEvent createKeyEvent(int keyCode, int metaState, boolean actionDown) {
        long eventTime = SystemClock.uptimeMillis();
        return KeyEvent.obtain(
                eventTime,
                eventTime,
                actionDown ? ACTION_DOWN : ACTION_UP,
                keyCode,
                /* repeat= */ 0,
                metaState,
                KeyCharacterMap.VIRTUAL_KEYBOARD,
                /* scancode= */ 0,
                /* flags= */ 0,
                InputDevice.SOURCE_KEYBOARD,
                /* characters =*/ null);
    }

    /**
     * Sends a {@link KeyEvent} with {@link ACTION_DOWN} for the given key codes without sending
     * a {@link KeyEvent} with {@link ACTION_UP}.
     */
    public void pressAndHoldKeyCode(int keyCode, int metaState) {
        injectEvent(createKeyEvent(keyCode, metaState, true));
    }


    /**
     * Sends a {@link KeyEvent} with {@link ACTION_UP} for the given key codes.
     */
    public void unpressKeyCode(int keyCode, int metaState) {
        injectEvent(createKeyEvent(keyCode, metaState, false));
    }

    public long movePointer(long downTime, long startTime, long duration, Point from, Point to,
            GestureScope gestureScope) {
        return movePointer(downTime, startTime, duration, false, from, to, gestureScope);
    }

    public long movePointer(long downTime, long startTime, long duration, boolean isDecelerating,
            Point from, Point to, GestureScope gestureScope) {
        log("movePointer: " + from + " to " + to);
        final Point point = new Point();
        long steps = duration / GESTURE_STEP_MS;

        long currentTime = startTime;
        Interpolator interpolator;
        if (isDecelerating) {
            interpolator = new DecelerateInterpolator();
        } else {
            interpolator = new LinearInterpolator();
        }
        int xDiff = to.x - from.x;
        int yDiff = to.y - from.y;
        for (long i = 0; i < steps; ++i) {
            sleep(GESTURE_STEP_MS);
            currentTime += GESTURE_STEP_MS;

            final float progress = (currentTime - startTime) / (float) duration;
            float interpolatedProgress = interpolator.getInterpolation(progress);
            point.x = from.x + (int) (interpolatedProgress * xDiff);
            point.y = from.y + (int) (interpolatedProgress * yDiff);

            sendPointer(downTime, currentTime, MotionEvent.ACTION_MOVE, point, gestureScope);
        }

        return currentTime;
    }

    public static int getCurrentInteractionMode(Context context) {
        return getSystemIntegerRes(context, "config_navBarInteractionMode");
    }

    /**
     * Retrieve the resource value that defines if nav bar can moved or if it is fixed position.
     */
    private static boolean getNavBarCanMove(Context context) {
        return getSystemBooleanRes(context, "config_navBarCanMove");
    }

    @NonNull
    UiObject2 clickAndGet(
            @NonNull final UiObject2 target, @NonNull String resName, Pattern longClickEvent) {
        final Point targetCenter = target.getVisibleCenter();
        final long downTime = SystemClock.uptimeMillis();
        // Use stylus secondary button press to prevent using the exteded long press timeout rule
        // unnecessarily
        sendPointer(downTime, downTime, MotionEvent.ACTION_DOWN, targetCenter,
                GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_TOUCHSCREEN,
                /* isRightClick= */ true, MotionEvent.TOOL_TYPE_STYLUS);
        sendPointer(downTime, downTime, MotionEvent.ACTION_BUTTON_PRESS, targetCenter,
                GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_TOUCHSCREEN,
                /* isRightClick= */ true, MotionEvent.TOOL_TYPE_STYLUS);
        try {
            expectEvent(TestProtocol.SEQUENCE_MAIN, longClickEvent);
            final UiObject2 result = waitForLauncherObject(resName);
            return result;
        } finally {
            sendPointer(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_BUTTON_RELEASE,
                    targetCenter, GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_TOUCHSCREEN,
                    /* isRightClick= */ true, MotionEvent.TOOL_TYPE_STYLUS);
            sendPointer(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, targetCenter,
                    GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_TOUCHSCREEN,
                    /* isRightClick= */ true, MotionEvent.TOOL_TYPE_STYLUS);
        }
    }

    @NonNull
    UiObject2 rightClickAndGet(
            @NonNull final UiObject2 target, @NonNull String resName, Pattern rightClickEvent) {
        final Point targetCenter = target.getVisibleCenter();
        final long downTime = SystemClock.uptimeMillis();
        sendPointer(downTime, downTime, MotionEvent.ACTION_DOWN, targetCenter,
                GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_MOUSE,
                /* isRightClick= */ true);
        sendPointer(downTime, downTime, MotionEvent.ACTION_BUTTON_PRESS, targetCenter,
                GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_MOUSE,
                /* isRightClick= */ true);
        try {
            expectEvent(TestProtocol.SEQUENCE_MAIN, rightClickEvent);
            final UiObject2 result = waitForLauncherObject(resName);
            return result;
        } finally {
            sendPointer(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_BUTTON_RELEASE,
                    targetCenter, GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_MOUSE,
                    /* isRightClick= */ true);
            sendPointer(downTime, SystemClock.uptimeMillis(), ACTION_UP, targetCenter,
                    GestureScope.DONT_EXPECT_PILFER, InputDevice.SOURCE_MOUSE,
                    /* isRightClick= */ true);
        }
    }

    private static boolean getSystemBooleanRes(Context context, String resName) {
        Resources res = context.getResources();
        int resId = res.getIdentifier(resName, "bool", "android");

        if (resId != 0) {
            return res.getBoolean(resId);
        } else {
            Log.e(TAG, "Failed to get system resource ID. Incompatible framework version?");
            return false;
        }
    }

    private static int getSystemIntegerRes(Context context, String resName) {
        Resources res = context.getResources();
        int resId = res.getIdentifier(resName, "integer", "android");

        if (resId != 0) {
            return res.getInteger(resId);
        } else {
            Log.e(TAG, "Failed to get system resource ID. Incompatible framework version?");
            return -1;
        }
    }

    private static int getSystemDimensionResId(Context context, String resName) {
        Resources res = context.getResources();
        int resId = res.getIdentifier(resName, "dimen", "android");

        if (resId != 0) {
            return resId;
        } else {
            Log.e(TAG, "Failed to get system resource ID. Incompatible framework version?");
            return -1;
        }
    }

    static void sleep(int duration) {
        SystemClock.sleep(duration);
    }

    int getEdgeSensitivityWidth() {
        try {
            final Context context = INSTRUMENTATION.getTargetContext().createPackageContext(
                    getLauncherPackageName(), 0);
            return context.getResources().getDimensionPixelSize(
                    getSystemDimensionResId(context, "config_backGestureInset")) + 1;
        } catch (PackageManager.NameNotFoundException e) {
            fail("Can't get edge sensitivity: " + e);
            return 0;
        }
    }

    int getActionCornerPadding() {
        return getDisplayBottomCornerRadius()
                + getLauncherProcessInfo().getTaskbarActionCornerPadding();
    }

    int getDisplayBottomCornerRadius() {
        final Display display = Objects.requireNonNull(
                        getContext().getSystemService(DisplayManager.class))
                .getDisplay(DEFAULT_DISPLAY);
        return display.getRoundedCorner(POSITION_BOTTOM_LEFT).getRadius();
    }

    // TODO(b/270393900): Remove with ENABLE_ALL_APPS_SEARCH_IN_TASKBAR flag cleanup.

    public String getRootedUiSurfacesList() {
        return String.join(", ", getLauncherProcessInfo().getUiSurfaces());
    }

    /** Returns whether no leaked UI surfaces are detected. */
    public boolean noLeakedUiSurfaces() {
        final String[] uiSurfaces = getLauncherProcessInfo().getUiSurfaces();

        for (String surface : uiSurfaces) {
            if (surface.contains("(destroyed)")) {
                return false;
            }
        }
        return true;
    }

    public Closable eventsCheck() {
        if (mEventChecker != null) {
            // Nested call, do nothing.
            return () -> {};
        }
        getLauncherProcessInfo().disableSensorRotation();
        final Integer initialPid = getLauncherProcessInfo().getPid();
        final LogEventChecker eventChecker = new LogEventChecker(this);
        eventChecker.setLogExclusionRule(event -> {
            Matcher matcher = Pattern.compile("KeyEvent.*flags=0x([0-9a-fA-F]+)").matcher(event);
            if (matcher.find()) {
                long keyEventFlags = Long.parseLong(matcher.group(1), 16);
                // ignore KeyEvents with FLAG_CANCELED
                return (keyEventFlags & KeyEvent.FLAG_CANCELED) != 0;
            }
            return false;
        });

        if (eventChecker.start()) mEventChecker = eventChecker;

        return () -> {
            if (initialPid != null && initialPid.intValue() != getLauncherProcessInfo().getPid()) {
                if (mOnLauncherCrashed != null) mOnLauncherCrashed.run();
                checkForAnomaly();
                Assert.fail(
                        formatSystemHealthMessage(
                                formatErrorWithEvents("Launcher crashed", false)));
            }

            if (mEventChecker != null) {
                mEventChecker = null;
                if (mCheckEventsForSuccessfulGestures) {
                    final String message = eventChecker.verify(WAIT_TIME_MS);
                    if (message != null) {
                        dumpDiagnostics(message);
                        checkForAnomaly();
                        Assert.fail(formatSystemHealthMessage(
                                "http://go/tapl : successful gesture produced " + message));
                    }
                } else {
                    eventChecker.finishNoWait();
                }
            }
        };
    }

    /** Returns whether the Launcher is a Launcher3 one */
    public boolean isLauncher3() {
        if (mIsLauncher3 == null) {
            mIsLauncher3 = "com.android.launcher3".equals(getLauncherPackageName());
        }
        return mIsLauncher3;
    }

    void expectEvent(String sequence, Pattern expected) {
        if (mEventChecker != null) {
            mEventChecker.expectPattern(sequence, expected);
        } else {
            Log.d(TAG, "Expecting: " + sequence + " / " + expected);
        }
    }

    Rect getVisibleBounds(UiObject2 object) {
        try {
            return object.getVisibleBounds();
        } catch (StaleObjectException e) {
            fail("Object disappeared from screen");
            return null;
        } catch (Throwable t) {
            fail(t.toString());
            return null;
        }
    }

    float getWindowCornerRadius() {
        // Return a larger corner radius to ensure gesture calculated from the radius are offset to
        // prevent overlapping
        final float tmpBuffer = 100f;
        final Resources resources = getResources();
        if (!supportsRoundedCornersOnWindows(resources)) {
            Log.d(TAG, "No rounded corners");
            return tmpBuffer;
        }

        // Radius that should be used in case top or bottom aren't defined.
        float defaultRadius = ResourceUtils.getDimenByName("rounded_corner_radius", resources, 0);

        float topRadius = ResourceUtils.getDimenByName("rounded_corner_radius_top", resources, 0);
        if (topRadius == 0f) {
            topRadius = defaultRadius;
        }
        float bottomRadius = ResourceUtils.getDimenByName(
                "rounded_corner_radius_bottom", resources, 0);
        if (bottomRadius == 0f) {
            bottomRadius = defaultRadius;
        }

        // Always use the smallest radius to make sure the rounded corners will
        // completely cover the display.
        Log.d(TAG, "Rounded corners top: " + topRadius + " bottom: " + bottomRadius);
        return Math.max(topRadius, bottomRadius) + tmpBuffer;
    }

    private Context getLauncherContext(Context baseContext)
            throws PackageManager.NameNotFoundException {
        // Workaround, use constructed context because both the instrumentation context and the
        // app context are not constructed with resources that take overlays into account
        return baseContext.createPackageContext(getLauncherPackageName(), 0);
    }

    private static boolean supportsRoundedCornersOnWindows(Resources resources) {
        return ResourceUtils.getBoolByName(
                "config_supportsRoundedCornersOnWindows", resources, false);
    }

    /**
     * Taps outside container to dismiss, centered vertically and halfway to the edge of the screen.
     *
     * @param container container to be dismissed
     * @param tapRight  tap on the right of the container if true, or left otherwise
     */
    void touchOutsideContainer(UiObject2 container, boolean tapRight) {
        touchOutsideContainer(container, tapRight, true);
    }

    /**
     * Taps outside the container, to the right or left, and centered vertically.
     *
     * @param tapRight      if true touches to the right of the container, otherwise touches on left
     * @param halfwayToEdge if true touches halfway to the screen edge, if false touches 1 px from
     *                      container
     */
    void touchOutsideContainer(UiObject2 container, boolean tapRight, boolean halfwayToEdge) {
        try (LauncherInstrumentation.Closable c = getContextTracker().addContextLayer(
                "tap outside container on the " + (tapRight ? "right" : "left"))) {
            Rect containerBounds = getVisibleBounds(container);

            int x;
            if (halfwayToEdge) {
                x = tapRight
                        ? (containerBounds.right
                            + getLauncherProcessInfo().getRealDisplaySize().x) / 2
                        : containerBounds.left / 2;
            } else {
                x = tapRight
                        ? containerBounds.right + 1
                        : containerBounds.left - 1;
            }
            // If IME is visible and overlaps the container bounds, touch above it.
            final Insets systemGestureRegion = getLauncherProcessInfo().getSystemGestureRegion();
            int bottomBound = Math.min(
                    containerBounds.bottom,
                    getLauncherProcessInfo().getRealDisplaySize().y - systemGestureRegion.bottom);
            int y = (bottomBound + containerBounds.top) / 2;
            // Do not tap in the status bar.
            y = Math.max(y, systemGestureRegion.top);

            final long downTime = SystemClock.uptimeMillis();
            final Point tapTarget = new Point(x, y);
            sendPointer(downTime, downTime, MotionEvent.ACTION_DOWN, tapTarget,
                    LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
            sendPointer(downTime, downTime + GESTURE_STEP_MS, MotionEvent.ACTION_UP, tapTarget,
                    LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER);
        }
    }

    /**
     * Waits until a particular condition is true. Based on WaitMixin.
     */
    boolean waitAndGet(BooleanSupplier condition, long timeout, long interval) {
        long startTime = SystemClock.uptimeMillis();

        boolean result = condition.getAsBoolean();
        for (long elapsedTime = 0; !result; elapsedTime = SystemClock.uptimeMillis() - startTime) {
            if (elapsedTime >= timeout) {
                break;
            }
            SystemClock.sleep(interval);
            result = condition.getAsBoolean();
        }
        return result;
    }

    /** Executes a runnable and waits for the wallpaper-open animation completion. */
    public void executeAndWaitForWallpaperAnimation(Runnable r, String actionName) {
        executeAndWaitForLauncherEvent(
                () -> r.run(),
                event -> TestProtocol.WALLPAPER_OPEN_ANIMATION_FINISHED_MESSAGE
                        .equals(event.getClassName().toString()),
                () -> "Didn't detect finishing wallpaper-open animation",
                actionName);
    }

    /**
     * Waits for the provided condition to be true, otherwise fails with the provided message
     */
    public void waitForCondition(String errorMessage, long timeout, Callable<Boolean> condition) {
        waitForCondition(() -> errorMessage, timeout, condition);
    }

    /**
     * Waits for the provided condition to be true, otherwise fails with the provided message
     */
    public void waitForCondition(
            Supplier<String> errorMessage, long timeout, Callable<Boolean> condition) {
        waitForCondition(errorMessage, timeout, condition, true);
    }

    /**
     * Waits for the provided condition to be true, otherwise fails with the provided message
     */
    public void waitForCondition(
            Supplier<String> errorMessage, long timeout, Callable<Boolean> condition,
            boolean checkForAnomaly) {
        if (!UI_DEVICE.wait(d -> {
            try {
                return condition.call();
            } catch (Throwable t) {
                throw new RuntimeException(t);
            }
        }, timeout)) {
            if (checkForAnomaly) {
                checkForAnomaly(false, false);
            }
            fail(errorMessage.get(), checkForAnomaly);
        }
    }

    /**
     * Whether or not this instrumentation is for the primary/default display
     */
    boolean isDefaultDisplay() {
        return mDisplayId == DEFAULT_DISPLAY;
    }
}
