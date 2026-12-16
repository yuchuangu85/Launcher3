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

package com.android.launcher3.organizer.ui.composable

import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.Flags.FLAG_CONDO_PLANNER
import com.android.launcher3.Flags.FLAG_CONDO_PLANNER_JUST_OVERVIEW
import com.android.launcher3.organizer.ui.viewmodel.WorkspaceOrganizerUiState
import com.android.launcher3.organizer.ui.viewmodel.WorkspacePage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WorkspaceOrganizerTest {

    @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()
    @get:Rule val setFlagsRule = SetFlagsRule()

    private val uiState =
        WorkspaceOrganizerUiState(
            pages = listOf(WorkspacePage(screenId = 1, pageId = 1)),
            selectedPageId = 1,
        )

    @Test
    @DisableFlags(FLAG_CONDO_PLANNER, FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAddOptions_bothFlagsDisabled_hidesAddOptions() {
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = uiState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = {},
                onRemoveSelectedWorkspacePage = {},
            )
        }

        val addScreenDescription =
            composeTestRule.activity.getString(
                com.android.launcher3.R.string.space_creator_action_bar_title
            )
        composeTestRule.onNodeWithContentDescription(addScreenDescription).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Create screen").assertDoesNotExist()
    }

    @Test
    @EnableFlags(FLAG_CONDO_PLANNER)
    @DisableFlags(FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAddOptions_condoPlannerEnabled_justOverviewDisabled_showsAddOptions() {
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = uiState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = {},
                onRemoveSelectedWorkspacePage = {},
            )
        }

        val addScreenDescription =
            composeTestRule.activity.getString(
                com.android.launcher3.R.string.space_creator_action_bar_title
            )
        composeTestRule.onNodeWithContentDescription(addScreenDescription).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Create screen").assertIsDisplayed()
    }

    @Test
    @DisableFlags(FLAG_CONDO_PLANNER)
    @EnableFlags(FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAddOptions_condoPlannerDisabled_justOverviewEnabled_hidesAddOptions() {
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = uiState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = {},
                onRemoveSelectedWorkspacePage = {},
            )
        }

        val addScreenDescription =
            composeTestRule.activity.getString(
                com.android.launcher3.R.string.space_creator_action_bar_title
            )
        composeTestRule.onNodeWithContentDescription(addScreenDescription).assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Create screen").assertDoesNotExist()
    }

    @Test
    @EnableFlags(FLAG_CONDO_PLANNER, FLAG_CONDO_PLANNER_JUST_OVERVIEW)
    fun testAddOptions_bothFlagsEnabled_showsAddOptions() {
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = uiState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = {},
                onRemoveSelectedWorkspacePage = {},
            )
        }

        val addScreenDescription =
            composeTestRule.activity.getString(
                com.android.launcher3.R.string.space_creator_action_bar_title
            )
        composeTestRule.onNodeWithContentDescription(addScreenDescription).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Create screen").assertIsDisplayed()
    }

    @Test
    @EnableFlags(FLAG_CONDO_PLANNER)
    fun testNavigationArrows_clickNext_invokesMoveCallback() {
        val multiPageState =
            WorkspaceOrganizerUiState(
                pages =
                    listOf(
                        WorkspacePage(screenId = 0, pageId = 0),
                        WorkspacePage(screenId = 1, pageId = 1),
                        WorkspacePage(screenId = 2, pageId = 2),
                        WorkspacePage(screenId = 3, pageId = 3),
                    ),
                selectedPageId = 1,
            )
        var movedDelta = 0
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = multiPageState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = { delta -> movedDelta = delta },
                onRemoveSelectedWorkspacePage = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Next workspace").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Next workspace").performClick()
        assertEquals(1, movedDelta)
    }

    @Test
    @EnableFlags(FLAG_CONDO_PLANNER)
    fun testNavigationArrows_clickPrev_invokesMoveCallback() {
        val multiPageState =
            WorkspaceOrganizerUiState(
                pages =
                    listOf(
                        WorkspacePage(screenId = 0, pageId = 0),
                        WorkspacePage(screenId = 1, pageId = 1),
                        WorkspacePage(screenId = 2, pageId = 2),
                        WorkspacePage(screenId = 3, pageId = 3),
                    ),
                selectedPageId = 3,
            )
        var movedDelta = 0
        composeTestRule.setContent {
            WorkspaceOrganizer(
                uiState = multiPageState,
                onArrowBack = {},
                onNavigateToSpaceCreator = {},
                onLoadPagePreview = {},
                onSelectPage = {},
                onMoveWorkspacePage = { _, _ -> },
                onMoveSelectedWorkspacePage = { delta -> movedDelta = delta },
                onRemoveSelectedWorkspacePage = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Previous workspace").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Previous workspace").performClick()
        assertEquals(-1, movedDelta)
    }
}
