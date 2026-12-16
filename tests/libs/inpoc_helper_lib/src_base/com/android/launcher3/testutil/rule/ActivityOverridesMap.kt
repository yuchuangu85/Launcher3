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

package com.android.launcher3.testutil.rule

import android.app.Activity
import android.app.Application
import android.content.Context
import com.android.launcher3.Launcher
import com.android.launcher3.dragndrop.AddItemActivity
import com.android.launcher3.secondarydisplay.SecondaryDisplayLauncher
import com.android.launcher3.settings.SettingsActivity
import java.lang.ref.WeakReference

open class ActivityOverridesMap {

    open fun getOverriddenActivity(
        className: String,
        weakApp: WeakReference<Application>,
    ): Activity? {
        return when (className) {
            Launcher::class.java.name -> TestableLauncher(weakApp)
            SecondaryDisplayLauncher::class.java.name -> TestableSecondaryDisplayLauncher(weakApp)
            SettingsActivity::class.java.name -> TestableSettingsActivity(weakApp)
            AddItemActivity::class.java.name -> TestableAddItemActivity(weakApp)
            else -> null
        }
    }

    private class TestableLauncher(val weakApp: WeakReference<Application>) : Launcher() {

        override fun getApplicationContext(): Context =
            weakApp.get() ?: super.getApplicationContext()
    }

    private class TestableSecondaryDisplayLauncher(val weakApp: WeakReference<Application>) :
        SecondaryDisplayLauncher() {

        override fun getApplicationContext(): Context =
            weakApp.get() ?: super.getApplicationContext()
    }

    private class TestableSettingsActivity(val weakApp: WeakReference<Application>) :
        SettingsActivity() {

        override fun getApplicationContext(): Context =
            weakApp.get() ?: super.getApplicationContext()
    }

    private class TestableAddItemActivity(val weakApp: WeakReference<Application>) :
        AddItemActivity() {

        override fun getApplicationContext(): Context =
            weakApp.get() ?: super.getApplicationContext()
    }
}
