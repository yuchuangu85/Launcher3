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

package com.android.launcher3;

import static com.android.launcher3.Flags.enableStrictMode;

import android.content.Context;
import android.os.StrictMode;
import android.util.Log;

import com.android.launcher3.graphics.BitmapCreationCheck;
import com.android.launcher3.logging.FileLog;

import javax.inject.Inject;

/**
 * Utility class to handle one time initializations of the main process
 */
public class MainProcessInitializer {

    @Inject
    public MainProcessInitializer() {
    }

    private static final boolean DEBUG_STRICT_MODE = false;

    protected void init(Context context) {
        // Match LawnchairMx: standalone launcher processes need hidden framework API access.
        try {
            org.chickenhook.restrictionbypass.Unseal.unseal();
            Log.i("MainProcessInitializer", "Unseal success!");
        } catch (Exception | LinkageError e) {
            Log.e("MainProcessInitializer", "Unseal failed", e);
        }
        FileLog.setDir(context.getApplicationContext().getFilesDir());

        if (BitmapCreationCheck.ENABLED) {
            BitmapCreationCheck.startTracking(context);
        }

        if (DEBUG_STRICT_MODE || (Utilities.IS_DEBUG_DEVICE && enableStrictMode())) {
            StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
                    .detectDiskReads()
                    .detectDiskWrites()
                    .detectNetwork()   // or .detectAll() for all detectable problems
                    .penaltyLog()
                    .build());
            StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder()
                    .detectLeakedSqlLiteObjects()
                    .detectLeakedClosableObjects()
                    .detectActivityLeaks()
                    .penaltyLog()
                    .penaltyDeath()
                    .build());
        }
    }
}
