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

package com.android.launcher3.util;

import android.util.Log;

import androidx.test.platform.app.InstrumentationRegistry;

import com.android.launcher3.Utilities;
import com.android.launcher3.tapl.LauncherInstrumentation;

import com.android.launcher3.testing.shared.TestProtocol;
import org.junit.runner.Description;
import org.junit.runner.notification.RunListener;
import org.mockito.Mockito;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;

public class GlobalTestRunListener extends RunListener {
    private static final String TAG = "GlobalTestRunListener";

    @Override
    public void testRunStarted(Description description) throws Exception {
        // Enable debug tracing in the Launcher code for all unit tests.
        TestProtocol.sDebugTracing = true;

        super.testRunStarted(description);
    }

  /**
     * See {@link RunListener#testFinished} which executes per atomic test.
     * {@link RunListener#testSuiteFinished} which executes per test suite. Test suite = test class
     * in this context.
     * {@link RunListener#testRunFinished} which executes after everything (all test suites) is
     * completed.
     */
    @Override
    public void testSuiteStarted(Description description) throws Exception {
        Utilities.enableRunningInTestHarnessForTests();
        super.testSuiteStarted(description);
    }

    @SuppressWarnings("MockNotUsedInProduction")
    private void performMockitoCleanup() {
        // The invocation of Mockito.when(...) prior to clearInlineMocks() is required
        // to force Mockito to initialize its thread-local state. Without this,
        // clearInlineMocks() might fail or not clean up properly on threads that haven't
        // interacted with Mockito yet, causing mocks to leak across test cases.
        Callable<?> dummyMock = Mockito.mock(Callable.class);
        try {
            Mockito.when(dummyMock.call()).thenReturn(null);
        } catch (Exception e) {
            Log.w(TAG, "Failed to prime Mockito state", e);
        }
        Mockito.framework().clearInlineMocks();
    }

    @Override
    public void testSuiteFinished(Description description) throws Exception {
        // This method runs after every test class and will clear mocks after every test class
        // execution is completed.
        InstrumentationRegistry.getInstrumentation().runOnMainSync(new Runnable() {
            @Override
            public void run() {
                performMockitoCleanup();
            }
        });
        for (ExecutorService executor: Executors.getAllExecutorsForTesting()) {
            TestUtil.runOnExecutorSync(executor, () -> {
                performMockitoCleanup();
            });
        }
        performMockitoCleanup();
        try {
            LauncherLeakTracker.checkDetectedLeaks(new LauncherInstrumentation());
        } catch (Throwable e) {
            Log.e(TAG, "Error checking detected leaks", e);
            LauncherLeakTracker.setSavedLeak(e.getMessage(), description.getDisplayName());
        }

        Log.d(TAG, "testSuiteFinished: " + description.getDisplayName());
        super.testSuiteFinished(description);
    }

    @Override
    public void testFinished(Description description) throws Exception {
        // Clear all remaining Executor jobs before moving to next test. This prevents async jobs
        // completing in other tests and causing problems/flakes/failures.
        for (ExecutorService executor: Executors.getAllExecutorsForTesting()) {
            TestUtil.runOnExecutorSync(executor, () -> {});
        }
        super.testFinished(description);
    }
}
