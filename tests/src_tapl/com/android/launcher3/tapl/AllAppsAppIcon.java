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

package com.android.launcher3.tapl;

import static com.android.launcher3.Flags.allAppsSurface;

import androidx.test.uiautomator.UiObject2;

import java.util.regex.Pattern;

/**
 * App icon in all apps.
 */
final class AllAppsAppIcon extends HomeAppIcon {

    private static final Pattern LONG_CLICK_EVENT = Pattern.compile("onAllAppsItemLongClick");
    private static final Pattern RIGHT_CLICK_EVENT = Pattern.compile("onAllAppsItemRightClick");

    AllAppsAppIcon(LauncherInstrumentation launcher, UiObject2 icon) {
        super(launcher, icon);
    }

    @Override
    protected Pattern getLongClickEvent() {
        return LONG_CLICK_EVENT;
    }

    @Override
    protected Pattern getRightClickEvent() {
        return RIGHT_CLICK_EVENT;
    }

    @Override
    protected boolean launcherStopsAfterLaunch() {
        // When `all_apps_surface` is enabled, the All Apps drawer runs on a separate overlay,
        // causing Launcher to lose focus immediately when the drawer opens. Since focus was already
        // lost, launching an app will not trigger another focus-yield event.
        //
        // This workaround won't be needed once `HomeAllApps` is deprecated and migrated to
        // `TaskbarAllApps`, as `TaskbarAllApps` returns a `TaskbarAppIcon` which already overrides
        // the same method to return `false`.
        return !allAppsSurface();
    }
}
