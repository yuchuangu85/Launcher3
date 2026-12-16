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
import static com.android.launcher3.testing.shared.TestProtocol.NORMAL_STATE_ORDINAL;

import androidx.annotation.NonNull;
import androidx.test.uiautomator.UiObject2;

public final class HomeAllApps extends AllApps {

    HomeAllApps(LauncherInstrumentation launcher) {
        super(launcher);
    }

    /**
     * Swipes up or down to dismiss to Workspace.
     *
     * @param swipeDown Swipe all apps down to dismiss, otherwise swipe up to dismiss by going home.
     * @return the Workspace object.
     */
    @NonNull
    public Workspace switchToWorkspace(boolean swipeDown) {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c =
                     mLauncher.getContextTracker()
                             .addContextLayer("switch from all apps to workspace")) {
            UiObject2 allAppsContainer = verifyActiveContainer();

            final int startX = allAppsContainer.getVisibleCenter().x;
            final int startY = swipeDown ? getTopVisibleIconBounds(allAppsContainer).centerY()
                    : mLauncher.getDevice().getDisplayHeight();
            final int endY =
                    swipeDown ? mLauncher.getDevice().getDisplayHeight() : getTopVisibleIconBounds(
                            allAppsContainer).centerY();
            LauncherInstrumentation.log(
                    "switchToWorkspace: startY = " + startY + ", endY = " + endY
                            + ", slop = " + mLauncher.getTouchSlop()
                            + ", swipeDown = " + swipeDown);

            mLauncher.swipeToState(
                    startX,
                    startY,
                    startX,
                    endY,
                    5 /* steps */,
                    NORMAL_STATE_ORDINAL,
                    swipeDown ? LauncherInstrumentation.GestureScope.DONT_EXPECT_PILFER
                            : LauncherInstrumentation.GestureScope.EXPECT_PILFER);

            try (LauncherInstrumentation.Closable c1 =
                         mLauncher.getContextTracker().addContextLayer(
                    "swiped to workspace")) {
                return mLauncher.getWorkspace();
            }
        }
    }

    @Override
    protected LauncherInstrumentation.ContainerType getContainerType() {
        return LauncherInstrumentation.ContainerType.HOME_ALL_APPS;
    }

    @NonNull
    @Override
    public HomeAppIcon getAppIcon(String appName) {
        return (AllAppsAppIcon) super.getAppIcon(appName);
    }

    @NonNull
    @Override
    protected HomeAppIcon createAppIcon(UiObject2 icon) {
        return new AllAppsAppIcon(mLauncher, icon);
    }


    @Override
    protected int getAppsListRecyclerTopPadding() {
        return mLauncher.getLauncherProcessInfo().getAppsListRecyclerTopPadding();
    }

    @NonNull
    @Override
    public Qsb getQsb() {
        return new AllAppsQsb(mLauncher, verifyActiveContainer());
    }

    @Override
    protected int getAllAppsScroll() {
        return mLauncher.getLauncherProcessInfo().getAllAppsScroll();
    }

    @Override
    protected void verifyVisibleContainerOnDismiss() {
        mLauncher.getWorkspace();
    }

    @Override
    public boolean isHomeState() {
        return true;
    }

    /** Send the "back" gesture to go to workspace. */
    public Workspace pressBackToWorkspace() {
        try (LauncherInstrumentation.Closable e = mLauncher.eventsCheck();
             LauncherInstrumentation.Closable c = mLauncher.getContextTracker().addContextLayer(
                     "press back from all apps to workspace")) {
            mLauncher.runToState(
                    () -> mLauncher.pressBackImpl(),
                    NORMAL_STATE_ORDINAL,
                    "pressing back");
            return new Workspace(mLauncher);
        }
    }

    @Override
    protected void touchOutside(boolean tapRight, UiObject2 container) {
        mLauncher.runToState(
                () -> super.touchOutside(tapRight, container),
                NORMAL_STATE_ORDINAL,
                "touching outside");
    }

    @Override
    protected void pressMetaKey() {
        if (allAppsSurface()) {
            super.pressMetaKey();
            return;
        }
        mLauncher.runToState(
                () -> super.pressMetaKey(),
                NORMAL_STATE_ORDINAL,
                "pressing meta key");
    }
}
