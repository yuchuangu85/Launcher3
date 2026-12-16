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

package com.android.launcher3.util;

import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.UiDevice;

import com.android.launcher3.testing.shared.TestProtocol;

import org.junit.runner.Description;
import org.junit.runner.notification.Failure;
import org.junit.runner.notification.RunListener;

import java.io.File;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * A {@link RunListener} that saves logcat output when selected tests finish successfully.
 */
public class LogcatOnSuccessTestRunListener extends RunListener {
    private static final String TAG = "LogcatOnSuccess";

    private static final class TargetTest {
        final String tag;
        final String testName;

        TargetTest(String tag, String testName) {
            this.tag = tag;
            this.testName = testName;
        }
    }

    private static final Set<String> TARGET_TESTS = Stream.of(
            new TargetTest(
                    TestProtocol.TAG_PS_LOCK_FLAKY,
                    "com.android.quickstep.TaplPrivateSpaceTest#testPrivateSpaceLockingBehaviour"
            ),
            new TargetTest(
                    TestProtocol.TAG_REMOVE_OBSERVER_CRASH,
                    "com.android.launcher3.widget.AddWidgetConfigTest#testConfigCancelled"
            ),
            new TargetTest(
                    TestProtocol.TAG_KEYBOARD_QUICKSWITCH_FLAKY,
                    "com.android.quickstep.TaplTestsKeyboardQuickSwitch"
                            + "#testLaunchLastTask_fromHomeAllApps"
            )
    ).map(t -> t.testName).collect(Collectors.toSet());

    private volatile boolean mCurrentTestFailed = false;

    @Override
    public void testStarted(Description description) throws Exception {
        super.testStarted(description);
        mCurrentTestFailed = false;
    }

    @Override
    public void testFailure(Failure failure) throws Exception {
        super.testFailure(failure);
        mCurrentTestFailed = true;
    }

    @Override
    public void testAssumptionFailure(Failure failure) {
        super.testAssumptionFailure(failure);
        mCurrentTestFailed = true;
    }

    @Override
    public void testIgnored(Description description) throws Exception {
        super.testIgnored(description);
        mCurrentTestFailed = true;
    }

    @Override
    public void testFinished(Description description) throws Exception {
        super.testFinished(description);

        if (mCurrentTestFailed || description.getMethodName() == null) {
            return;
        }
        String testName = description.getClassName() + "#" + description.getMethodName();
        if (TARGET_TESTS.contains(testName)) {
            saveLogcat(testName);
        }
    }

    private void saveLogcat(String testName) {
        File out = new File(InstrumentationRegistry.getInstrumentation()
                .getTargetContext().getFilesDir(),
                "test_level-" + testName + "-logcat-on-success.txt");
        try {
            UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                    .executeShellCommand("logcat -d -f " + out.getAbsolutePath());
            Log.i(TAG, "Saved logcat on success for " + testName + " to " + out.getAbsolutePath());
        } catch (Exception e) {
            Log.e(TAG, "Failed to save logcat on success for " + testName, e);
        }
    }
}
