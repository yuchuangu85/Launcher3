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

package com.android.launcher3.settings

import android.app.ActionBar
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import android.util.AttributeSet
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.Flags
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SettingsActivityTest {

    private companion object {
        const val TAG = "SettingsActivityTest"
        const val VALID_PREFERENCE_ROOT = "app_list_search_settings"
    }

    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val limitDevicesRule = LimitDevicesRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_asTaskRoot_doesNotShowBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = false)
    }

    @Test
    @SkipOnDeviceless
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_notAsTaskRoot_showsBackButton() {
        verifyBackButton(isTaskRoot = false, expectShow = true)
    }

    @Test
    @DisableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagDisabled_asTaskRoot_showsBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = true)
    }

    @Test
    @SkipOnDeviceless
    @DisableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagDisabled_notAsTaskRoot_showsBackButton() {
        verifyBackButton(isTaskRoot = false, expectShow = true)
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_asTaskRoot_withFragmentArgs_doesNotShowBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = false) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_ARGS, Bundle())
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_asTaskRoot_withHighlightKey_doesNotShowBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = false) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, "some_key")
        }
    }

    @Test
    @SkipOnDeviceless
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_notAsTaskRoot_withFragmentArgs_showsBackButton() {
        verifyBackButton(isTaskRoot = false, expectShow = true) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_ARGS, Bundle())
        }
    }

    @Test
    @SkipOnDeviceless
    @EnableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagEnabled_notAsTaskRoot_withHighlightKey_showsBackButton() {
        verifyBackButton(isTaskRoot = false, expectShow = true) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, "some_key")
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagDisabled_asTaskRoot_withFragmentArgs_showsBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = true) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_ARGS, Bundle())
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_HIDE_BACK_BUTTON_SETTINGS)
    fun testOnCreate_flagDisabled_asTaskRoot_withHighlightKey_showsBackButton() {
        verifyBackButton(isTaskRoot = true, expectShow = true) {
            it.putExtra(SettingsActivity.EXTRA_FRAGMENT_HIGHLIGHT_KEY, "some_key")
        }
    }

    @Test
    @SkipOnDeviceless
    fun testOnCreate_noExtras_doesNotShowBackButton() {
        verifyBackButton(isTaskRoot = false, expectShow = false) {
            // No extras
        }
    }

    private fun verifyBackButton(
        isTaskRoot: Boolean,
        expectShow: Boolean,
        intentConfigurator: (Intent) -> Unit = {
            it.putExtra(SettingsUtils.EXTRA_FRAGMENT_ROOT_KEY, VALID_PREFERENCE_ROOT)
        },
    ) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val app = instrumentation.targetContext.applicationContext as android.app.Application

        // SettingsActivity utilizes material design components like AppBarLayout and
        // CollapsingToolbarLayout which enforce that the current context theme inherits
        // from Theme.AppCompat (or defines AppCompat attributes like colorPrimary).
        // Since SettingsActivity is a platform activity styled with Theme.DeviceDefault.Settings,
        // it crashes during layout inflation under instrumentation runs.
        // We bypass the theme check validation by registering a custom LayoutInflater.Factory2
        // on the activity right after it is created (during super.onCreate) to replace the Material
        // headers with standard FrameLayouts.
        val callback =
            object : android.app.Application.ActivityLifecycleCallbacks {
                override fun onActivityCreated(
                    activity: android.app.Activity,
                    savedInstanceState: Bundle?,
                ) {
                    if (activity is SettingsActivity) {
                        val inflater = activity.layoutInflater
                        val original = inflater.factory2
                        try {
                            LayoutInflater::class.java.getDeclaredField("mFactorySet").apply {
                                isAccessible = true
                                set(inflater, false)
                            }
                        } catch (e: Exception) {}
                        inflater.factory2 =
                            object : LayoutInflater.Factory2 {
                                override fun onCreateView(
                                    parent: View?,
                                    name: String,
                                    context: Context,
                                    attrs: AttributeSet,
                                ): View? {
                                    if (
                                        name.endsWith("AppBarLayout") ||
                                            name.endsWith("CollapsingToolbarLayout")
                                    ) {
                                        return FrameLayout(context, attrs)
                                    }
                                    return original?.onCreateView(parent, name, context, attrs)
                                }

                                override fun onCreateView(
                                    name: String,
                                    context: Context,
                                    attrs: AttributeSet,
                                ): View? {
                                    if (
                                        name.endsWith("AppBarLayout") ||
                                            name.endsWith("CollapsingToolbarLayout")
                                    ) {
                                        return FrameLayout(context, attrs)
                                    }
                                    return original?.onCreateView(name, context, attrs)
                                }
                            }
                    }
                }

                override fun onActivityStarted(activity: android.app.Activity) {}

                override fun onActivityResumed(activity: android.app.Activity) {}

                override fun onActivityPaused(activity: android.app.Activity) {}

                override fun onActivityStopped(activity: android.app.Activity) {}

                override fun onActivitySaveInstanceState(
                    activity: android.app.Activity,
                    outState: Bundle,
                ) {}

                override fun onActivityDestroyed(activity: android.app.Activity) {}
            }
        app.registerActivityLifecycleCallbacks(callback)

        try {
            if (isTaskRoot) {
                val intent = Intent(context, SettingsActivity::class.java).apply(intentConfigurator)
                ActivityScenario.launch<SettingsActivity>(intent).use { scenario ->
                    scenario.onActivity { activity -> verifyActionBar(activity, expectShow) }
                }
            } else {
                val baseIntent =
                    Intent(context, SettingsActivity::class.java).apply {
                        putExtra(SettingsUtils.EXTRA_FRAGMENT_ROOT_KEY, VALID_PREFERENCE_ROOT)
                    }

                // Launch a root activity instance first to build a natural task stack
                ActivityScenario.launch<SettingsActivity>(baseIntent).use { scenario ->
                    val monitor =
                        instrumentation.addMonitor(SettingsActivity::class.java.name, null, false)
                    scenario.onActivity { rootActivity ->
                        val intent =
                            Intent(rootActivity, SettingsActivity::class.java)
                                .apply(intentConfigurator)
                        // Ensure the intent doesn't clear the task or force a new task root
                        intent.removeFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        rootActivity.startActivity(intent)
                    }

                    // Pump loopers synchronously on Robolectric, or await system response on-device
                    instrumentation.waitForIdleSync()
                    val secondActivity =
                        (monitor.lastActivity
                            ?: instrumentation.waitForMonitorWithTimeout(monitor, 5000))
                            as? SettingsActivity
                    Log.d(TAG, "Launched second SettingsActivity: $secondActivity")

                    try {
                        assertThat(secondActivity).isNotNull()
                        instrumentation.runOnMainSync {
                            verifyActionBar(secondActivity!!, expectShow)
                        }
                    } finally {
                        secondActivity?.finish()
                        instrumentation.removeMonitor(monitor)
                    }
                }
            }
        } finally {
            app.unregisterActivityLifecycleCallbacks(callback)
        }
    }

    private fun verifyActionBar(activity: SettingsActivity, expectShow: Boolean) {
        val actionBar = activity.actionBar
        if (actionBar != null) {
            val displayOptions = actionBar.displayOptions
            val isShown = (displayOptions and ActionBar.DISPLAY_HOME_AS_UP) != 0
            assertThat(isShown).isEqualTo(expectShow)
        }
    }
}
