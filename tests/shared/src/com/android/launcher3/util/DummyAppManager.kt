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

package com.android.launcher3.util

import android.content.pm.LauncherApps
import android.os.FileUtils
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import androidx.test.uiautomator.UiDevice
import java.io.FileOutputStream
import java.util.concurrent.CountDownLatch
import org.junit.Assert

object DummyAppManager {

    const val DUMMY_PACKAGE: String = "com.example.android.aardwolf"
    const val DUMMY_CLASS_NAME: String = "com.example.android.aardwolf.Activity1"

    @JvmStatic
    fun uninstallDummyApp() {
        UiDevice.getInstance(getInstrumentation())
            .executeShellCommand("pm uninstall $DUMMY_PACKAGE")
    }

    /**
     * Returns the current user ID. Returns 0 by default, if there is no current user.
     *
     * @return a current user ID
     */
    @JvmStatic
    fun getCurrentUserId(): Int {
        val instrumentation = getInstrumentation()
        val result =
            UiDevice.getInstance(instrumentation).executeShellCommand("am get-current-user")
        return kotlin.runCatching { result.trim { it <= ' ' }.toInt() }.getOrElse { 0 }
    }

    @JvmStatic
    @JvmOverloads
    fun installDummyAppForUser(userId: Int = getCurrentUserId()) {
        val instrumentation = getInstrumentation()
        // Copy apk from resources to a local file and install from there.
        val resources = instrumentation.context.resources
        val apkFilename = instrumentation.targetContext.filesDir.path + "/dummy_app.apk"

        PackageInstallCheck().use { pic ->
            resources
                .openRawResource(
                    resources.getIdentifier(
                        "aardwolf_dummy_app",
                        "raw",
                        instrumentation.context.packageName,
                    )
                )
                .use { input ->
                    FileOutputStream(apkFilename).use { out -> FileUtils.copy(input, out) }
                }

            val result =
                UiDevice.getInstance(instrumentation)
                    .executeShellCommand(
                        (String.format(
                            "pm install -i %s --user ",
                            instrumentation.context.packageName,
                        ) + userId + " " + apkFilename)
                    )
            Assert.assertTrue(
                "Failed to install wellbeing test apk; make sure the device is rooted",
                "Success" == result.replace("\\s+".toRegex(), ""),
            )
            pic.mAddWait.await()
        }
    }

    private class PackageInstallCheck : LauncherApps.Callback(), AutoCloseable {
        val mAddWait: CountDownLatch = CountDownLatch(1)
        val mLauncherApps: LauncherApps =
            getInstrumentation().targetContext.getSystemService(LauncherApps::class.java)!!

        init {
            mLauncherApps.registerCallback(this, Handler(Looper.getMainLooper()))
        }

        fun verifyPackage(packageName: String) {
            if (DUMMY_PACKAGE == packageName) {
                mAddWait.countDown()
            }
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            verifyPackage(packageName)
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            verifyPackage(packageName)
        }

        override fun onPackageRemoved(packageName: String, user: UserHandle) {}

        override fun onPackagesAvailable(
            packageNames: Array<String>,
            user: UserHandle,
            replacing: Boolean,
        ) {
            for (packageName in packageNames) {
                verifyPackage(packageName)
            }
        }

        override fun onPackagesUnavailable(
            packageNames: Array<String>,
            user: UserHandle,
            replacing: Boolean,
        ) {}

        override fun close() {
            mLauncherApps.unregisterCallback(this)
        }
    }
}
