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

package com.android.launcher3.organizer.ui.view

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherApplication
import com.android.launcher3.R
import com.android.launcher3.Utilities
import com.android.launcher3.logging.StatsLogManager
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_SPACE_CREATOR_MARKET_REDIRECT_FAILED
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_WORKSPACE_ORGANIZER_ENTER
import com.android.launcher3.organizer.OrganizerComponent
import com.android.launcher3.organizer.ui.composable.ChooseLayout
import com.android.launcher3.organizer.ui.composable.CreateScreen
import com.android.launcher3.organizer.ui.composable.GenerationLoader
import com.android.launcher3.organizer.ui.composable.OrganizerTheme
import com.android.launcher3.organizer.ui.composable.WorkspaceOrganizer
import com.android.launcher3.organizer.ui.composable.rememberSharedAxisXTransitions
import com.android.launcher3.organizer.ui.viewmodel.SpaceCreatorViewModel
import com.android.launcher3.organizer.ui.viewmodel.WorkspaceOrganizerViewModel

/** Activity that handles workspace organizer and space creation flows. */
class OrganizerActivity : ComponentActivity() {

    private lateinit var organizerComponent: OrganizerComponent
    private lateinit var statsLogManager: StatsLogManager

    override fun onCreate(savedInstanceState: Bundle?) {
        val startMode = intent.getStringExtra(EXTRA_MODE) ?: MODE_WORKSPACE

        val appComponent = (application as LauncherApplication).appComponent

        organizerComponent = appComponent.getOrganizerComponentBuilder().build()
        organizerComponent.getDeviceProfileRepository().update(this)

        val sessionInstanceId = organizerComponent.getSessionInstanceId()
        statsLogManager = StatsLogManager.newInstance(this).withDefaultInstanceId(sessionInstanceId)
        if (startMode == MODE_WORKSPACE) {
            statsLogManager.logger().log(LAUNCHER_WORKSPACE_ORGANIZER_ENTER)
        }

        // Disable platform window transition animations to let custom Compose transitions handle
        // entry.
        if (Utilities.ATLEAST_U) {
            overrideActivityTransition(
                Activity.OVERRIDE_TRANSITION_OPEN,
                0,
                0,
                android.graphics.Color.TRANSPARENT,
            )
        } else {
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }

        super.onCreate(savedInstanceState)

        setContent {
            val blurController = remember(this) { BlurController(this) }
            val navController = rememberNavController()
            val activity = this@OrganizerActivity
            val sharedAxisTransitions = rememberSharedAxisXTransitions()

            OrganizerTheme {
                Surface(color = Color.Transparent, modifier = Modifier.fillMaxSize()) {
                    NavHost(
                        navController = navController,
                        startDestination = startMode,
                        modifier = Modifier.fillMaxSize(),
                        enterTransition = { sharedAxisTransitions.enter },
                        exitTransition = { sharedAxisTransitions.exit },
                        predictivePopEnterTransition = { sharedAxisTransitions.popEnter },
                        predictivePopExitTransition = { sharedAxisTransitions.popExit },
                    ) {
                        composable(route = MODE_WORKSPACE) {
                            val workspaceViewModel: WorkspaceOrganizerViewModel =
                                viewModel(activity) {
                                    organizerComponent.getWorkspaceOrganizerViewModel().apply {
                                        selectPage(intent.getIntExtra(EXTRA_CURRENT_SCREEN_ID, -1))
                                    }
                                }
                            WorkspaceOrganizer(
                                uiState = workspaceViewModel.uiState,
                                onTransitionProgress = blurController::updateBlurAndDim,
                                onArrowBack = {
                                    workspaceViewModel.commitPendingAction()
                                    activity.finish()
                                },
                                onNavigateToSpaceCreator = {
                                    workspaceViewModel.commitPendingAction()
                                    navController.navigate(MODE_LOADING_CLASSIFICATION)
                                },
                                onLoadPagePreview = workspaceViewModel::loadPagePreview,
                                onSelectPage = workspaceViewModel::selectPage,
                                onMoveWorkspacePage = workspaceViewModel::moveWorkspacePage,
                                onMoveSelectedWorkspacePage =
                                    workspaceViewModel::moveSelectedWorkspacePage,
                                onRemoveSelectedWorkspacePage =
                                    workspaceViewModel::removeSelectedWorkspacePage,
                                onUndo = workspaceViewModel::undo,
                            )
                        }

                        composable(route = MODE_LOADING_CLASSIFICATION) {
                            val spaceViewModel: SpaceCreatorViewModel =
                                viewModel(activity) {
                                    organizerComponent.getSpaceCreatorViewModel()
                                }
                            GenerationLoader(
                                isLoading = spaceViewModel.loadingClassification,
                                titleRes = R.string.organizer_create_screen_loading_title,
                                onArrowBack = { navController.navigate(MODE_WORKSPACE) },
                                onLoadingFinished = {
                                    navController.navigate(MODE_SPACE) {
                                        popUpTo(MODE_LOADING_CLASSIFICATION) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(route = MODE_SPACE) {
                            val spaceViewModel: SpaceCreatorViewModel =
                                viewModel(activity) {
                                    organizerComponent.getSpaceCreatorViewModel()
                                }
                            CreateScreen(
                                onArrowBack = {
                                    if (!navController.popBackStack()) activity.finish()
                                },
                                viewModel = spaceViewModel,
                                onNavigateToChooser = { topic ->
                                    spaceViewModel.prepareLayoutsForTopic(topic)
                                    navController.navigate(MODE_LOADING_GENERATION)
                                },
                                onGoToAppStore = {
                                    try {
                                        val marketIntent =
                                            Intent(Intent.ACTION_MAIN).apply {
                                                addCategory(Intent.CATEGORY_APP_MARKET)
                                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                            }
                                        startActivity(marketIntent)
                                    } catch (e: ActivityNotFoundException) {
                                        Log.e(TAG, "Failed to open app market.", e)
                                        statsLogManager
                                            .logger()
                                            .log(LAUNCHER_SPACE_CREATOR_MARKET_REDIRECT_FAILED)
                                    }
                                },
                            )
                        }

                        composable(route = MODE_LOADING_GENERATION) {
                            val spaceViewModel: SpaceCreatorViewModel =
                                viewModel(activity) {
                                    organizerComponent.getSpaceCreatorViewModel()
                                }
                            GenerationLoader(
                                isLoading = spaceViewModel.loadingGeneration,
                                titleRes = R.string.organizer_choose_layout_loading_title,
                                onArrowBack = { navController.popBackStack() },
                                onLoadingFinished = {
                                    navController.navigate(MODE_SPACE_CHOOSER) {
                                        popUpTo(MODE_LOADING_GENERATION) { inclusive = true }
                                    }
                                },
                            )
                        }

                        composable(route = MODE_SPACE_CHOOSER) {
                            val spaceViewModel: SpaceCreatorViewModel =
                                viewModel(activity) {
                                    organizerComponent.getSpaceCreatorViewModel()
                                }
                            ChooseLayout(
                                state = spaceViewModel.chooseLayoutState,
                                onLayoutSelected = spaceViewModel::setSelectedLayout,
                                getWidgetPreviewInfo = spaceViewModel::getWidgetPreviewInfo,
                                onAdd = {
                                    spaceViewModel.addSelectedLayoutToWorkspace()
                                    activity.finish()
                                },
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        organizerComponent.getDeviceProfileRepository().update(this)
    }

    override fun onDestroy() {
        super.onDestroy()

        // We hide these elements while the home organizer is visible / animating. This fallback is
        // here so the user doesn't end up with an invisible home screen if the organizer dies
        Launcher.ACTIVITY_TRACKER.getCreatedContext<Launcher>()?.apply {
            workspace?.alpha = 1f
            dragLayer?.alpha = 1f
        }
    }

    override fun finish() {
        // Disable default OS window transitions so they don't overlap with our Compose exit
        // transition.
        if (Utilities.ATLEAST_U) {
            overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        } else {
            @Suppress("DEPRECATION") overridePendingTransition(0, 0)
        }
        super.finish()
    }

    companion object {
        private const val TAG = "OrganizerActivity"
        const val EXTRA_MODE = "organizer_mode"
        const val EXTRA_CURRENT_SCREEN_ID = "current_screen_id"
        const val MODE_WORKSPACE = "workspace"
        const val MODE_SPACE = "space"
        const val MODE_LOADING_CLASSIFICATION = "loading_classification"
        const val MODE_LOADING_GENERATION = "loading_generation"
        private const val MODE_SPACE_CHOOSER = "space_chooser"
    }
}
