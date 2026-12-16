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

package com.android.quickstep;

import static com.google.common.truth.Truth.assertWithMessage;

import static org.junit.Assume.assumeTrue;

import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.util.Log;
import android.view.KeyEvent;

import androidx.test.filters.LargeTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.UiDevice;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.launcher3.Flags;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.regex.Pattern;

@LargeTest
@RequiresFlagsEnabled(Flags.FLAG_FIX_NOTIFICATION_SHADE_INTEGRATION)
public final class NotificationBarIntegrationTest extends AbstractQuickStepTest {

    private static final String TAG = NotificationBarIntegrationTest.class.getSimpleName();

    private static final String SYSUI_PKG = "com.android.systemui";

    @Rule
    public final CheckFlagsRule mCheckFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    private final String mLauncherPackage = UiDevice
            .getInstance(InstrumentationRegistry.getInstrumentation())
            .getLauncherPackageName();

    @Before
    public void prepareDevice() throws Exception {
        mDevice.wakeUp();
        mDevice.executeShellCommand("wm dismiss-keyguard");
    }

    @After
    public void cleanUpDevice() throws Exception {
        collapseNotificationShade();
    }

    @Test
    public void testNotificationShadeDismissal_shelfButton() throws Exception {
        launchNotificationShade();
        assumeNotificationShadeDoesntTakeFullScreen();

        launchAllAppsUsingShelfButton();

        assertNotificationShadeNotShowing();
        assertAllAppsShowing();
    }

    @Test
    public void testNotificationShadeDismissal_keyboardShortcut() throws Exception {
        launchNotificationShade();

        launchAllAppsUsingKeyboardShortcut();

        assertNotificationShadeNotShowing();
        assertAllAppsShowing();
    }

    @Test
    public void testNotificationShadeDismissal_swipeUp() throws Exception {
        launchNotificationShade();
        assumeNotificationShadeDoesntTakeFullScreen();

        launchAllAppsUsingSwipeUp();

        assertNotificationShadeNotShowing();
        assertAllAppsShowing();
    }

    @Test
    public void testAllAppsShadeDismissal() throws Exception {
        launchAllAppsUsingKeyboardShortcut();

        launchNotificationShade();

        assertAllAppsNotShowing();
        // It's possible that the it's not showing because the notification share is covering it,
        // so we need to collapse to make sure
        closeNotificationShade();
        assertAllAppsNotShowing();
    }

    private void launchNotificationShade() throws Exception {
        mDevice.executeShellCommand("cmd statusbar expand-notifications");

        assertNotificationShadeShowing();
    }

    private void closeNotificationShade() throws Exception {
        mDevice.executeShellCommand("cmd statusbar collapse");

        assertNotificationShadeNotShowing();
    }

    private void collapseNotificationShade() throws Exception {
        mDevice.executeShellCommand("cmd statusbar collapse");

        assertNotificationShadeNotShowing();
    }

    private void launchAllAppsUsingShelfButton() throws Exception {
        Log.d(TAG, "launchAllAppsUsingShelfButton()");
        UiObject2 launcherButton = mDevice.wait(
                Until.findObject(By.desc(Pattern.compile("Launcher|Apps list|All apps|Apps"))),
                DEFAULT_UI_TIMEOUT);
        assertWithMessage("Launcher button on shelf").that(launcherButton).isNotNull();

        launcherButton.click();

        mDevice.wait(
                Until.gone(By.res(SYSUI_PKG, "notification_stack_scroller")),
                DEFAULT_UI_TIMEOUT);

        boolean allAppsShown = mDevice.wait(
                Until.hasObject(By.res(mLauncherPackage, "apps_view")),
                DEFAULT_UI_TIMEOUT);
        if (!allAppsShown) {
            launcherButton = mDevice.wait(
                    Until.findObject(By.desc(Pattern.compile("Launcher|Apps list|All apps|Apps"))),
                    DEFAULT_UI_TIMEOUT);
            assertWithMessage("Launcher button on shelf after closing shade").that(launcherButton)
                    .isNotNull();

            launcherButton.click();
        }
    }

    private void launchAllAppsUsingKeyboardShortcut() throws Exception {
        Log.d(TAG, "launchAllAppsUsingKeyboardShortcut()");
        mDevice.pressKeyCode(KeyEvent.KEYCODE_ALL_APPS);
    }

    private void launchAllAppsUsingSwipeUp() throws Exception {
        Log.d(TAG, "launchAllAppsUsingSwipeUp()");
        int width = mDevice.getDisplayWidth();
        int height = mDevice.getDisplayHeight();
        int x = width / 2;

        mDevice.swipe(x, height - 200, x, height - 800, 12);

        mDevice.wait(
                Until.gone(By.res(SYSUI_PKG, "notification_stack_scroller")),
                DEFAULT_UI_TIMEOUT);

        boolean allAppsShownSwipe = mDevice.wait(
                Until.hasObject(By.res(mLauncherPackage, "apps_view")),
                DEFAULT_UI_TIMEOUT);
        if (!allAppsShownSwipe) {
            mDevice.swipe(x, height - 200, x, height - 800, 12);
        }
    }

    private void assertAllAppsShowing() {
        assertShowing(mLauncherPackage, "apps_view");
    }

    private void assertAllAppsNotShowing() {
        assertNotShowing(mLauncherPackage, "apps_view");
    }

    private void assertNotificationShadeShowing() {
        assertShowing(SYSUI_PKG, "notification_stack_scroller");
    }

    private void assertNotificationShadeNotShowing() {
        assertNotShowing(SYSUI_PKG, "notification_stack_scroller");
    }

    private void assertShowing(String packageName, String resId) {
        assertWithMessage("Showing of resource %s:%s", packageName, resId)
                .that(mDevice.wait(Until.hasObject(By.res(packageName, resId)), DEFAULT_UI_TIMEOUT))
                .isTrue();
    }

    private void assertNotShowing(String packageName, String resId) {
        assertWithMessage("Absence of resource %s:%s", packageName, resId)
                .that(mDevice.wait(Until.gone(By.res(packageName, resId)), DEFAULT_UI_TIMEOUT))
                .isTrue();
    }

    private void assumeNotificationShadeDoesntTakeFullScreen() {
        UiObject2 shade = mDevice.wait(
                Until.findObject(By.res(SYSUI_PKG, "notification_stack_scroller")),
                DEFAULT_UI_TIMEOUT);
        assumeTrue("Notification shade is not showing", shade != null);

        int displayWidth = mDevice.getDisplayWidth();
        int displayHeight = mDevice.getDisplayHeight();
        android.graphics.Rect shadeBounds = shade.getVisibleBounds();

        boolean coversFullScreen = shadeBounds.width() >= displayWidth - 50
                && shadeBounds.height() >= displayHeight - 200;

        assumeTrue("Notification shade covers the full screen", !coversFullScreen);
    }
}
