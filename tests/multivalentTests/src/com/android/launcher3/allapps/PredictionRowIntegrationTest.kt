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

package com.android.launcher3.allapps

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.MediumTest
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherState
import com.android.launcher3.Utilities.findViewByPredicate
import com.android.launcher3.appprediction.PredictionRowView
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import org.junit.Assert
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@MediumTest
@RunWith(AndroidJUnit4::class)
class PredictionRowIntegrationTest {

    @get:Rule var launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @Test
    fun predictionRow_presentAndMatchingColumns() {
        launcherActivity.initializeActivity()
        launcherActivity.goToState(LauncherState.ALL_APPS)
        launcherActivity.executeOnLauncher { launcher ->
            val predictionRowView: PredictionRowView<*>? =
                findViewByPredicate(launcher.dragLayer, { it is PredictionRowView<*> })
            Assert.assertTrue(
                "Prediction row is not present in the hierarchy",
                predictionRowView != null,
            )
            Assert.assertTrue(
                "The number of predicted apps is not the same as the number of all apps " +
                    "columns",
                predictionRowView?.childCount ==
                    launcher.deviceProfile.allAppsProfile.numShownAllAppsColumns,
            )
        }
    }

    @Test
    fun onDeviceProfileChanged_whenPreviouslyPaused_recreatesViews() {
        launcherActivity.initializeActivity()
        launcherActivity.goToState(LauncherState.ALL_APPS)
        launcherActivity.executeOnLauncher { launcher ->
            val predictionRowView: PredictionRowView<*>? =
                findViewByPredicate(launcher.dragLayer, { it is PredictionRowView<*> })
            Assert.assertNotNull(
                "Prediction row is not present in the hierarchy",
                predictionRowView,
            )

            // Simulate the pausing of UI updates (e.g. during an app launch transition)
            predictionRowView!!.setPredictionUiUpdatePaused(true)

            // Simulate a device profile change (e.g., folding/unfolding, rotation,
            // or split-screen)
            predictionRowView.onDeviceProfileChanged(launcher.deviceProfile)

            // Verify that the view tree was NOT permanently wiped and instead
            // successfully recreated
            Assert.assertEquals(
                "Prediction row view tree should be recreated on device profile " +
                    "changes even if UI updates were paused",
                launcher.deviceProfile.allAppsProfile.numShownAllAppsColumns,
                predictionRowView.childCount,
            )
        }
    }

    @Test
    fun setPredictionUiUpdatePaused_false_unpausesAndRecreatesViews() {
        launcherActivity.initializeActivity()
        launcherActivity.goToState(LauncherState.ALL_APPS)
        launcherActivity.executeOnLauncher { launcher ->
            val predictionRowView: PredictionRowView<*>? =
                findViewByPredicate(launcher.dragLayer, { it is PredictionRowView<*> })
            Assert.assertNotNull(
                "Prediction row is not present in the hierarchy",
                predictionRowView,
            )

            // Pause UI updates and wipe child views to simulate an interrupted state
            predictionRowView!!.setPredictionUiUpdatePaused(true)
            predictionRowView.removeAllViews()
            Assert.assertEquals(
                "Child views should be empty after calling removeAllViews()",
                0,
                predictionRowView.childCount,
            )

            // Unpause UI updates and verify the views were successfully recreated
            predictionRowView.setPredictionUiUpdatePaused(false)
            Assert.assertEquals(
                "Prediction row view tree should be recreated successfully when " +
                    "unpausing UI updates",
                launcher.deviceProfile.allAppsProfile.numShownAllAppsColumns,
                predictionRowView.childCount,
            )
        }
    }
}
