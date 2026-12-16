/*
 * Copyright (C) 2018 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not
 * use this file except in compliance with the License. You may obtain a copy of
 * the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS, WITHOUT
 * WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied. See the
 * License for the specific language governing permissions and limitations under
 * the License.
 */

package com.android.quickstep;

import static com.android.launcher3.util.ui.ActivityStartUtils.getAppPackageName;
import static com.android.quickstep.fallback.RecentsStateUtilsKt.hasEquivalentRecentsState;
import static com.android.quickstep.fallback.RecentsStateUtilsKt.toLauncherState;

import static org.junit.Assert.assertTrue;

import androidx.annotation.Nullable;
import androidx.test.uiautomator.By;
import androidx.test.uiautomator.Until;

import com.android.launcher3.LauncherState;
import com.android.launcher3.tapl.LaunchedAppState;
import com.android.launcher3.tapl.LauncherInstrumentation;
import com.android.launcher3.tapl.TestHelpers;
import com.android.launcher3.uioverrides.QuickstepLauncher;
import com.android.launcher3.util.TestConstants;
import com.android.launcher3.util.ui.AbstractLauncherUiTest;
import com.android.quickstep.util.ExternalDisplayTestRule;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.window.RecentsSurfaceManager;
import com.android.quickstep.window.RecentsSurfaceTracker;
import com.android.quickstep.window.RecentsSurfaceFlags;

import org.junit.Rule;
import org.junit.rules.RuleChain;
import org.junit.rules.TestRule;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Base class for all instrumentation tests that deal with Quickstep.
 */
public abstract class AbstractQuickStepTest
        extends AbstractLauncherUiTest<QuickstepLauncher, RecentsView<?, ?>> {

    @Rule
    public ExternalDisplayTestRule mExternalDisplayTestRule =
            new ExternalDisplayTestRule(this::onTestDisplayChanged);
    @Override
    protected TestRule getRulesInsideActivityMonitor() {
        return RuleChain.
                outerRule(new NavigationModeSwitchRule(mLauncher)).
                around(new TaskbarModeSwitchRule(mLauncher)).
                around(super.getRulesInsideActivityMonitor());
    }

    @Override
    protected void onLauncherActivityClose(QuickstepLauncher launcher) {
        super.onLauncherActivityClose(launcher);
        if (RecentsSurfaceFlags.enableLauncherOverviewInWindow.isTrue()) {
            executeOnRecentsSurfaceIfPresent(
                    recentsSurface -> recentsSurface.getStateManager().moveToRestState());
        }
        RecentsView recentsView = launcher.getOverviewPanel();
        if (recentsView != null) {
            recentsView.finishRecentsAnimation(false /* toHome */, null);
        }
    }

    @Nullable
    private RecentsSurfaceManager getRecentsSurfaceManager() {
        RecentsSurfaceTracker recentsSurfaceTracker =
                RecentsSurfaceTracker.REPOSITORY_INSTANCE.get(mTargetContext).get(mDisplayId);
        return recentsSurfaceTracker == null ? null : recentsSurfaceTracker.getCreatedContext();
    }

    // Cannot be used in TaplTests after injecting any gesture using Tapl because this can hide
    // flakiness.
    protected void waitForRecentsSurfaceCondition(String
            message, Function<RecentsSurfaceManager, Boolean> condition) {
        waitForRecentsSurfaceCondition(message, condition, TestConstants.DEFAULT_UI_TIMEOUT);
    }

    // Cannot be used in TaplTests after injecting any gesture using Tapl because this can hide
    // flakiness.
    protected void waitForRecentsSurfaceCondition(
            String message, Function<RecentsSurfaceManager, Boolean> condition, long timeout) {
        verifyKeyguardInvisible();
        if (!TestHelpers.isInLauncherProcess()) return;
        mLauncher.waitForCondition(message, timeout, () -> getFromRecentsSurface(condition));
    }

    protected <T> T getFromRecentsSurfaceIfPresent(Function<RecentsSurfaceManager, T> f) {
        if (!TestHelpers.isInLauncherProcess()) return null;
        return getFromRecentsSurface(recentsSurfaceManager ->
                recentsSurfaceManager == null ? null : f.apply(recentsSurfaceManager));
    }

    protected <T> T getFromRecentsSurface(Function<RecentsSurfaceManager, T> f) {
        if (!TestHelpers.isInLauncherProcess()) return null;
        return getOnUiThread(() -> f.apply(getRecentsSurfaceManager()));
    }

    protected void executeOnRecentsSurfaceIfPresent(Consumer<RecentsSurfaceManager> f) {
        if (!TestHelpers.isInLauncherProcess()) return;
        getFromRecentsSurfaceIfPresent(recentsSurfaceManager -> {
            f.accept(recentsSurfaceManager);
            return null;
        });
    }

    @Override
    protected boolean isInState(Supplier<LauncherState> state) {
        if (!TestHelpers.isInLauncherProcess()) return true;
        if (!RecentsSurfaceFlags.enableLauncherOverviewInWindow.isTrue()
                || !hasEquivalentRecentsState(state.get())) {
            return super.isInState(state);
        }
        return getFromRecentsSurface(recentsSurfaceManager ->
                recentsSurfaceManager != null && toLauncherState(
                        recentsSurfaceManager.getStateManager().getState()) == state.get());
    }

    @Override
    protected void waitForState(
            boolean forInitialization, String message, Supplier<LauncherState> state) {
        if (!TestHelpers.isInLauncherProcess()) return;
        if (!RecentsSurfaceFlags.enableLauncherOverviewInWindow.isTrue()
                || !hasEquivalentRecentsState(state.get())
                || (forInitialization
                && getRecentsSurfaceManager() == null)) {
            super.waitForState(forInitialization, message, state);
            return;
        }
        waitForRecentsSurfaceCondition(message, recentsSurfaceManager ->
                recentsSurfaceManager != null && toLauncherState(
                        recentsSurfaceManager.getStateManager().getState()) == state.get());
    }

    @Override
    protected boolean useNullOverview() {
        return super.useNullOverview()
                && !RecentsSurfaceFlags.enableLauncherOverviewInWindow.isTrue();
    }

    protected void assertTestActivityIsRunning(int activityNumber, String message) {
        assertTrue(message, mDevice.wait(
                Until.hasObject(By.displayId(mDisplayId).pkg(getAppPackageName())
                        .text("TestActivity" + activityNumber)),
                TestConstants.DEFAULT_UI_TIMEOUT));
    }

    protected LaunchedAppState getAndAssertLaunchedApp() {
        final LaunchedAppState launchedAppState = mLauncher.getLaunchedAppState();
        executeOnLauncher(launcher -> assertTrue(
                "Launcher activity is the top activity; expecting another activity to be the top "
                        + "one",
                isInLaunchedApp(launcher)));
        return launchedAppState;
    }

    private void onTestDisplayChanged(int displayId) {
        if (displayId == mDisplayId) return;
        mDisplayId = displayId;
        mLauncher = new LauncherInstrumentation(mDisplayId, /* isLauncherTest= */ true);
    }
}
