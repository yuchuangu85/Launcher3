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

package com.android.launcher3.allapps.edu.ui

import android.content.Context
import androidx.lifecycle.Lifecycle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.OnboardingPrefs
import kotlin.time.Duration.Companion.days
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class AllAppsEduSwipeOrchestratorTest {

    @get:Rule val scenario = LauncherActivityScenarioRule<QuickstepLauncher>()

    private lateinit var orchestrator: AllAppsEduSwipeOrchestrator
    private lateinit var prefs: LauncherPrefs

    @Before
    fun setUp() {
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            orchestrator = AllAppsEduSwipeOrchestrator(l)
            prefs = LauncherPrefs.get(l)
        }
        clearPrefs()
        // Initialize NON_RESTORED_INITIAL_TIMESTAMP so device is not "too old"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.NON_RESTORED_INITIAL_TIMESTAMP, System.currentTimeMillis())
        }
    }

    @After
    fun tearDown() {
        clearPrefs()
    }

    private fun clearPrefs() {
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            val p = LauncherPrefs.get(l)
            p.remove(
                LauncherPrefs.NON_RESTORED_INITIAL_TIMESTAMP,
                LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS,
            )
            OnboardingPrefs.ALL_APPS_VISITED_COUNT.set(0, l)
            l.getSharedPreferences(AllAppsEduPrefs.PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .commit()
        }
    }

    private fun swipeOnLastPage() {
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            orchestrator.onPull(0.1f, 0.5f)
            orchestrator.onRelease()
        }
    }

    private fun getTimestamps(): String {
        return scenario.getFromLauncher { l: QuickstepLauncher ->
            LauncherPrefs.get(l).get(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS)
        }!!
    }

    private fun assertTipShown(previousTimestamps: String = "") {
        val current = getTimestamps()
        assertTrue("Tip was not shown. Current: $current", current != previousTimestamps)
    }

    private fun assertTipNotShown(previousTimestamps: String = "") {
        val current = getTimestamps()
        assertEquals("Tip was unexpectedly shown", previousTimestamps, current)
    }

    @Test
    fun showTip_afterTwoSwipesOnLastPage() {
        swipeOnLastPage()

        assertTipNotShown()

        swipeOnLastPage()

        assertTipShown()
    }

    @Test
    fun notShowTip_twiceInSameDay() {
        swipeOnLastPage()
        swipeOnLastPage()
        assertTipShown()

        val initialTimestamps = getTimestamps()

        // Swipe 2 more times
        swipeOnLastPage()
        swipeOnLastPage()

        // Should not show again, timestamps should not change
        assertTipNotShown(initialTimestamps)
    }

    @Test
    fun showTip_againAfterOneDay() {
        val now = System.currentTimeMillis()
        val old1 = now - 2.days.inWholeMilliseconds // 2 days ago, so > 1 day
        val timestamps = "$old1"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, timestamps)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipShown(timestamps)
    }

    @Test
    fun showTip_againAfterOneWeek() {
        val now = System.currentTimeMillis()
        val old1 = now - 8.days.inWholeMilliseconds // 8 days ago
        val old2 = now - 9.days.inWholeMilliseconds // 9 days ago
        val timestamps = "$old1,$old2"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, timestamps)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipShown(timestamps)
    }

    @Test
    fun notShowTip_ifNegativeFeedbackSelected() {
        scenario.executeOnLauncher { l ->
            l.getSharedPreferences(AllAppsEduPrefs.PREF_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(AllAppsEduPrefs.KEY_THUMBS_DOWN_SELECTED, true)
                .commit()
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun notShowTip_ifDeviceTooOld() {
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            val oldTime = System.currentTimeMillis() - 15.days.inWholeMilliseconds
            prefs.put(LauncherPrefs.NON_RESTORED_INITIAL_TIMESTAMP, oldTime)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun notShowTip_ifAllAppsHistoryTooHigh() {
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            OnboardingPrefs.ALL_APPS_VISITED_COUNT.set(5, l)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun notShowTip_ifLifetimeLimitReached() {
        val now = System.currentTimeMillis()
        val old1 = now - 10.days.inWholeMilliseconds
        val old2 = now - 11.days.inWholeMilliseconds
        val old3 = now - 12.days.inWholeMilliseconds
        val timestamps = "$old1,$old2,$old3"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, timestamps)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown(timestamps)
    }

    @Test
    fun notShowTip_ifDailyLimitReached() {
        val now = System.currentTimeMillis()
        val timestamps = "$now"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, timestamps)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown(timestamps)
    }

    @Test
    fun notShowTip_ifWeeklyLimitReached() {
        val now = System.currentTimeMillis()
        val old1 = now - 2.days.inWholeMilliseconds
        val old2 = now - 3.days.inWholeMilliseconds
        val timestamps = "$old1,$old2"
        scenario.executeOnLauncher { l: QuickstepLauncher ->
            prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, timestamps)
        }

        swipeOnLastPage()
        swipeOnLastPage()

        assertTipNotShown(timestamps)
    }

    @Test
    fun notShowTip_ifMaxSwipeIntervalExceeded() {
        swipeOnLastPage()
        Thread.sleep(3500)
        swipeOnLastPage()

        assertTipNotShown()

        // Next swipe should show it because it's the second swipe in the new sequence
        swipeOnLastPage()

        assertTipShown()
    }

    @Test
    fun overscrollAttempt_resetsSwipeCountAfterInterval() {
        swipeOnLastPage()
        Thread.sleep(3500)
        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun overscrollAttempt_resetsSwipeCountAfterActivityStopped() {
        swipeOnLastPage()

        scenario.executeOnLauncher { l ->
            orchestrator.onActivityStopped(l)
        }

        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun overscrollAttempt_resetsSwipeCountAfterActivityPaused() {
        swipeOnLastPage()

        scenario.executeOnLauncher { l ->
            orchestrator.onActivityPaused(l)
        }

        swipeOnLastPage()

        assertTipNotShown()
    }

    @Test
    fun overscrollAttempt_resetsSwipeCountAfterWindowFocusLost() {
        swipeOnLastPage()

        scenario.executeOnLauncher { _ ->
            orchestrator.resetTimestamps()
        }

        swipeOnLastPage()

        assertTipNotShown()
    }
}
