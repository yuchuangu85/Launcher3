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
package com.android.launcher3.util;

import static android.view.KeyEvent.ACTION_DOWN;
import static android.view.MotionEvent.ACTION_UP;

import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;

import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.os.SystemClock;
import android.system.OsConstants;
import android.util.Log;
import android.view.InputDevice;
import android.view.KeyCharacterMap;
import android.view.KeyEvent;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class TestUtil {
    private static final String TAG = "TestUtil";

    /**
     * Utility method to run a task synchronously which converts checked exceptions to
     * RuntimeException.
     */
    public static void runOnExecutorSync(ExecutorService executor, UncheckedRunnable task) {
        var error = new Exception[1];
        try {
            executor.submit(() -> {
                try {
                    task.run();
                } catch (Exception e) {
                    error[0] = e;
                }
            }).get();
        } catch (Exception e) {
            convertToAndThrowUncheckedException(e);
        }
        if (error[0] != null) {
            convertToAndThrowUncheckedException(error[0]);
        }
    }

    private static void convertToAndThrowUncheckedException(Exception e) {
        if (e.getCause() instanceof RuntimeException re) {
            throw re;
        } else if (e.getCause() instanceof Error error) {
            throw error;
        } else if (e instanceof RuntimeException re) {
            throw re;
        } else {
            throw new RuntimeException(e);
        }
    }

    /** Runs the callback on the MAIN thread and returns the result. */
    public static <T> T getOnMainThread(final Callable<T> callback) {
        return getOnUiThread(MAIN_EXECUTOR, callback);
    }

    /** Runs the callback on the taskbar's ui thread and returns the result. */
    public static <T> T getOnTaskbarUiThread(final Callable<T> callback) {
        return getOnUiThread(getTaskbarUiThread(), callback);
    }

    private static <T> T getOnUiThread(
            LooperExecutor uiExecutor, final Callable<T> callback) {
        try {
            FutureTask<T> task = new FutureTask<>(callback);
            if (Looper.myLooper() == uiExecutor.getLooper()) {
                task.run();
            } else {
                new Handler(uiExecutor.getLooper()).post(task);
            }
            return task.get(TestConstants.DEFAULT_UI_TIMEOUT, TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            Log.e(TAG, "Timeout in getOnUiThread, sending SIGABRT", e);
            Process.sendSignal(Process.myPid(), OsConstants.SIGABRT);
            throw new RuntimeException(e);
        } catch (Throwable e) {
            throw new RuntimeException(e);
        }
    }

    /**
     * Consistent way to generate simple KeyEvents to interact with the Launcher activity.
     */
    public static KeyEvent createKeyEvent(int keyCode, int metaState, boolean actionDown) {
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

    /** Interface to indicate a runnable which can throw any exception. */
    public interface UncheckedRunnable {
        /** Method to run the task */
        void run() throws Exception;
    }
}
