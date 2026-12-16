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

package com.android.quickstep;

import static com.android.quickstep.TaskbarModeSwitchRule.Mode.ALL;
import static com.android.quickstep.TaskbarModeSwitchRule.Mode.PERSISTENT;
import static com.android.quickstep.TaskbarModeSwitchRule.Mode.TRANSIENT;

import static org.junit.Assume.assumeFalse;

import android.util.Log;

import com.android.launcher3.tapl.LauncherInstrumentation;
import com.android.launcher3.util.LauncherLeakTracker;
import com.android.launcher3.util.rule.FailureWatcher;

import org.junit.rules.TestRule;
import org.junit.runner.Description;
import org.junit.runners.model.Statement;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Test rule that allows executing a test multiple times with different conditions
 * ie. with transient taskbar enabled and disabled.
 * The test should be annotated with @TaskbarModeSwitch.
 */
public class TaskbarModeSwitchRule implements TestRule {

    static final String TAG = "TaskbarModeSwitchRule";

    public static final int WAIT_TIME_MS = 10000;

    public enum Mode {
        TRANSIENT, PERSISTENT, ALL
    }

    // Annotation for tests that need to be run with quickstep enabled and disabled.
    @Retention(RetentionPolicy.RUNTIME)
    @Target(ElementType.METHOD)
    public @interface TaskbarModeSwitch {
        Mode mode() default ALL;
    }

    private final LauncherInstrumentation mLauncher;

    public TaskbarModeSwitchRule(LauncherInstrumentation launcher) {
        mLauncher = launcher;
    }

    @Override
    public Statement apply(Statement base, Description description) {
        if (description.getAnnotation(TaskbarModeSwitch.class) == null) {
            return base;
        }
        Mode mode = description.getAnnotation(TaskbarModeSwitch.class).mode();
        return new Statement() {
            @Override
            public void evaluate() throws Throwable {
                // If the device is in desktop-first mode, and the taskbar mode is transient, report
                // assumption failure.
                assumeFalse("Transient taskbar is not supported on desktop-first mode.",
                        mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()
                                && mode == TRANSIENT);

                mLauncher.getLauncherProcessInfo().enableDebugTracing();

                final boolean wasTransientTaskbarMode =
                        mLauncher.getLauncherProcessInfo().isTransientTaskbar();
                try {
                    if (mode == TRANSIENT || mode == ALL) {
                        evaluateWithTransientTaskbar();
                    }
                    if (mode == PERSISTENT || mode == ALL) {
                        evaluateWithPersistentTaskbar();
                    }
                } catch (Throwable e) {
                    Log.e(TAG, "Error", e);
                    throw e;
                } finally {
                    Log.d(TAG, "In Finally block");
                    setTaskbarMode(mLauncher, wasTransientTaskbarMode, description);
                }
            }

            private void evaluateWithPersistentTaskbar() throws Throwable {
                setTaskbarMode(mLauncher, false, description);
                base.evaluate();
            }

            private void evaluateWithTransientTaskbar() throws Throwable {
                // Skip transient taskbar evaluation on desktop-first mode as it's not supported.
                if (mLauncher.getLauncherProcessInfo().isInDesktopFirstMode()) {
                    Log.i(TAG, "Skipping transient taskbar evaluation on desktop-first mode.");
                    return;
                }

                setTaskbarMode(mLauncher, true, description);
                base.evaluate();
            }
        };
    }

    /**
     * Forces the taskbar to behave in a different mode.
     */
    public static void setTaskbarMode(
            LauncherInstrumentation launcher,
            boolean expectTransientTaskbar,
            Description description
    ) {
        launcher.getLauncherProcessInfo().enableTransientTaskbar(expectTransientTaskbar);
        launcher.getLauncherProcessInfo().recreateTaskbar();
        assertTrue(
                launcher,
                "Couldn't set taskbar=" + expectTransientTaskbar,
                launcher.getLauncherProcessInfo().isTransientTaskbar() == expectTransientTaskbar,
                description
        );
        LauncherLeakTracker.checkDetectedLeaks(launcher);
    }

    private static void assertTrue(LauncherInstrumentation launcher, String message,
            boolean condition, Description description) {
        launcher.checkForAnomaly(true, true);
        if (!condition) {
            if (description != null) {
                FailureWatcher.onError(launcher, description);
            }
            throw new AssertionError(message);
        }
    }
}
