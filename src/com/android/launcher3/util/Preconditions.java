/*
 * Copyright (C) 2016 The Android Open Source Project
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

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.MODEL_EXECUTOR;

import android.os.Looper;

import com.android.launcher3.BuildConfig;

/** A set of utility methods for thread verification. */
public class Preconditions {

    public static void assertWorkerThread() {
        assertLooper(MODEL_EXECUTOR);
    }

    public static void assertUIThread() {
        assertLooper(MAIN_EXECUTOR);
    }

    public static void assertThreadOnExecutor(LooperExecutor looperExecutor) {
        assertLooper(looperExecutor);
    }

    public static void assertTaskbarUiThread() {
        assertLooper(Executors.getTaskbarUiThread());
    }

    public static void assertNonUiThread() {
        if (BuildConfig.IS_STUDIO_BUILD && Looper.getMainLooper() == Looper.myLooper()) {
            throw new IllegalStateException("Called from wrong thread.");
        }
    }

    private static void assertLooper(LooperExecutor expected) {
        if (!BuildConfig.IS_STUDIO_BUILD) return;
        if (Looper.myLooper() != expected.getLooper()) {
            throw new IllegalStateException("Called from wrong thread. Expected thread: "
                    + expected.getLooper() + " calling thread: " + Looper.myLooper());
        }
    }
}
