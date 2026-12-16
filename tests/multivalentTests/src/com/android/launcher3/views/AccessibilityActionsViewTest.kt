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

package com.android.launcher3.views

import android.app.Activity
import android.app.Instrumentation.ActivityResult
import android.content.Intent
import androidx.test.espresso.intent.Intents
import androidx.test.espresso.intent.Intents.intended
import androidx.test.espresso.intent.Intents.intending
import androidx.test.espresso.intent.matcher.IntentMatchers.hasAction
import androidx.test.espresso.intent.matcher.IntentMatchers.hasComponent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.android.launcher3.Launcher
import org.junit.After
import com.android.launcher3.R
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.Utilities.enableRunningInTestHarnessForTests
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.junit.MockitoJUnit

@LargeTest
@RunWith(AndroidJUnit4::class)
class AccessibilityActionsViewTest {
    @get:Rule(order = 0) val mockito = MockitoJUnit.rule()
    @get:Rule(order = 1) val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @Before
    fun setUp() {
        enableRunningInTestHarnessForTests()
        Intents.init()
        intending(hasAction(Intent.ACTION_APPLICATION_PREFERENCES)).respondWith(
            ActivityResult(Activity.RESULT_OK, null)
        )
        intending(hasAction(Intent.ACTION_SET_WALLPAPER)).respondWith(
            ActivityResult(Activity.RESULT_OK, null)
        )
        intending(hasAction(Intent.ACTION_PICK)).respondWith(
            ActivityResult(Activity.RESULT_OK, null)
        )
        intending(hasComponent("com.android.launcher3.organizer.ui.view.FolderCreatorActivity")).respondWith(
            ActivityResult(Activity.RESULT_OK, null)
        )
        intending(hasComponent("com.android.launcher3.organizer.ui.view.OrganizerActivity")).respondWith(
            ActivityResult(Activity.RESULT_OK, null)
        )
    }

    @After
    fun tearDown() {
        Intents.release()
    }

    @Test
    fun testCustomActionsAreHandled() {
        val intentVerificationMap: Map<Int, () -> Unit> = mapOf(
            R.string.styles_wallpaper_button_text to { intended(hasAction(Intent.ACTION_SET_WALLPAPER)) },
            R.string.widget_button_text to { intended(hasAction(Intent.ACTION_PICK)) },
            R.string.settings_folder_creation to { intended(hasComponent("com.android.launcher3.organizer.ui.view.FolderCreatorActivity")) },
            R.string.settings_home_organizer to { intended(hasComponent("com.android.launcher3.organizer.ui.view.OrganizerActivity")) },
            R.string.settings_button_text to { intended(hasAction(Intent.ACTION_APPLICATION_PREFERENCES)) }
        )

        val performedActions = mutableListOf<Int>()

        launcherActivity.executeOnLauncher { launcher ->
            val actionsView = launcher.findViewById<AccessibilityActionsView>(R.id.accessibility_action_view)
            val info = actionsView.createAccessibilityNodeInfo()

            // Custom actions added by Launcher have IDs in the application resource range (>= 0x7f000000)
            val customActions = info.actionList.filter { it.id >= 0x7f000000 }

            assertTrue("No custom actions found", customActions.isNotEmpty())

            for (action in customActions) {
                val handled = actionsView.performAccessibilityAction(action.id, null)
                assertTrue("Action ${action.label} (id: ${action.id}) not handled", handled)
                performedActions.add(action.id)
            }
        }

        // Verify intents on the test runner thread
        for (actionId in performedActions) {
            intentVerificationMap[actionId]?.invoke()
        }
    }
}
