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

package com.android.launcher3.settings;

import static com.google.common.truth.Truth.assertWithMessage;

import android.content.res.Resources;
import android.platform.test.annotations.RequiresFlagsDisabled;
import android.platform.test.annotations.RequiresFlagsEnabled;
import android.platform.test.flag.junit.CheckFlagsRule;
import android.platform.test.flag.junit.DeviceFlagsValueProvider;
import android.view.View;

import androidx.test.uiautomator.By;
import androidx.test.uiautomator.BySelector;
import androidx.test.uiautomator.Direction;
import androidx.test.uiautomator.UiObject2;
import androidx.test.uiautomator.Until;

import com.android.launcher3.Flags;
import com.android.launcher3.Launcher;
import com.android.launcher3.util.ui.AbstractLauncherUiTest;

import org.junit.Rule;
import org.junit.Test;

public final class SettingsActivityUiTest extends AbstractLauncherUiTest<Launcher, View> {

    private static final String VALID_PREFERENCE_ROOT = "app_list_search_settings";

    @Rule
    public final CheckFlagsRule checkFlagsRule = DeviceFlagsValueProvider.createCheckFlagsRule();

    @Test
    @RequiresFlagsEnabled(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    public void testLaunchAsTaskRoot_doesNotShowBackButton() throws Exception {
        launchSettingsActivityAsTaskRoot();

        // Verify back button is NOT displayed
        UiObject2 backButton = findBackButton();
        assertWithMessage("Back button when launched as task root")
                .that(backButton)
                .isNull();
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    public void testLaunchAsTaskRoot_flagDisabled_showsBackButton() throws Exception {
        launchSettingsActivityAsTaskRoot();

        // Verify back button IS displayed
        UiObject2 backButton = findBackButtonWithTimeout();
        assertWithMessage("Back button when launched as task root (flag disabled)")
                .that(backButton)
                .isNotNull();
    }

    @Test
    @RequiresFlagsDisabled(Flags.FLAG_ENABLE_PAPERCUT_HIT_CONTEXT_MENU_CHANGES)
    public void testLaunchNotAsTaskRoot_showsBackButton() throws Exception {
        launchSettingsActivityFromWorkspace();

        String launcherPackage = mDevice.getLauncherPackageName();
        Resources launcherRes = mTargetContext.getPackageManager()
                .getResourcesForApplication(launcherPackage);

        // Verify back button is NOT displayed on main screen
        assertWithMessage("Back button on main settings screen")
                .that(findBackButton())
                .isNull();

        // Tap "Apps list settings" to open sub-screen
        int appListTextId = launcherRes.getIdentifier(
                "app_list_pref_screen_title", "string", launcherPackage);
        String appListText = launcherRes.getString(appListTextId);

        int subScreenTextId = launcherRes.getIdentifier(
                "app_list_pref_screen_enable_two_line_title", "string", launcherPackage);
        String subScreenText = launcherRes.getString(subScreenTextId);

        UiObject2 settingsList = mDevice.wait(
                Until.findObject(By.res("android", "list")), DEFAULT_UI_TIMEOUT);
        if (settingsList == null) {
            settingsList = mDevice.wait(Until.findObject(By.scrollable(true)), DEFAULT_UI_TIMEOUT);
        }
        assertWithMessage("Settings list").that(settingsList).isNotNull();

        UiObject2 appListTextNode = settingsList.scrollUntil(
                Direction.DOWN,
                Until.findObject(By.text(appListText)));
        assertWithMessage("Apps list settings option").that(appListTextNode).isNotNull();

        UiObject2 clickTarget = appListTextNode;
        while (clickTarget != null && !clickTarget.isClickable()) {
            clickTarget = clickTarget.getParent();
        }
        assertWithMessage("Clickable preference item").that(clickTarget).isNotNull();
        mDevice.waitForIdle();
        clickTarget.click();

        // Wait until the sub-screen is shown, looking for its preference title
        assertWithMessage("Sub-screen preference title visible")
                .that(mDevice.wait(Until.hasObject(By.text(subScreenText)), DEFAULT_UI_TIMEOUT))
                .isTrue();

        // Assert (without timeout) that the back button is showing
        UiObject2 backButton = findBackButton();
        assertWithMessage("Back button on sub-screen settings")
                .that(backButton)
                .isNotNull();
    }

    private void launchHomeApp() {
        mLauncher.goHome();
    }

    private void launchSettingsActivityAsTaskRoot() throws Exception {
        String launcherPackage = mDevice.getLauncherPackageName();
        String command = "am start --user current -a android.intent.action.APPLICATION_PREFERENCES "
                + "-p " + launcherPackage + " "
                + "-f 0x10008000 " // FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TASK
                + "--es :settings:fragment_args_key " + VALID_PREFERENCE_ROOT;
        mDevice.executeShellCommand(command);

        assertWithMessage("SettingsActivity visible")
                .that(mDevice.wait(Until.hasObject(By.res(launcherPackage, "content_frame")),
                        DEFAULT_UI_TIMEOUT))
                .isTrue();
    }

    private void launchSettingsActivityFromWorkspace() throws Exception {
        launchHomeApp();
        String launcherPackage = mDevice.getLauncherPackageName();

        // Long click workspace to open menu
        UiObject2 workspace = mDevice.findObject(By.res(launcherPackage, "workspace"));
        assertWithMessage("Workspace").that(workspace).isNotNull();
        workspace.longClick();

        // Tap "Home settings"
        Resources launcherRes = mTargetContext.getPackageManager()
                .getResourcesForApplication(launcherPackage);
        int settingsTextId = launcherRes.getIdentifier(
                "settings_button_text", "string", launcherPackage);
        String homeSettingsText = launcherRes.getString(settingsTextId);

        UiObject2 homeSettings = mDevice.wait(
                Until.findObject(By.text(homeSettingsText)), DEFAULT_UI_TIMEOUT);
        assertWithMessage("Home settings option in workspace menu").that(homeSettings).isNotNull();
        homeSettings.click();

        // Wait for main SettingsActivity to be visible
        assertWithMessage("SettingsActivity visible")
                .that(mDevice.wait(Until.hasObject(By.res(launcherPackage, "content_frame")),
                        DEFAULT_UI_TIMEOUT))
                .isTrue();
        mDevice.waitForIdle();
    }

    private BySelector findBackButtonSelector() {
        Resources sysRes = Resources.getSystem();
        int upId = sysRes.getIdentifier("action_bar_up_description", "string", "android");
        String upDesc = sysRes.getString(upId);
        return By.desc(upDesc).pkg(mDevice.getLauncherPackageName());
    }

    private UiObject2 findBackButton() {
        return mDevice.findObject(findBackButtonSelector());
    }

    private UiObject2 findBackButtonWithTimeout() {
        return findBackButtonWithTimeout(DEFAULT_UI_TIMEOUT);
    }

    private UiObject2 findBackButtonWithTimeout(long timeout) {
        return mDevice.wait(Until.findObject(findBackButtonSelector()), timeout);
    }
}
