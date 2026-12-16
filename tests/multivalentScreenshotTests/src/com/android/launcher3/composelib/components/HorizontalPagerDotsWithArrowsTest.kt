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

package com.android.launcher3.composelib.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertDoesNotExist
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onChildAt
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.composelib.R
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HorizontalPagerDotsWithArrowsTest {

    @get:Rule val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun pagerDotsWithArrows_firstPage_semanticsCorrect() {
        val numPages = 3
        val pagerState = PagerState(previousPosition = 0, finalPosition = 0, currentPosition = 0f)
        val paginateRightString = composeTestRule.activity.getString(R.string.paginate_right)

        composeTestRule.setContent {
            HorizontalPagerDotsWithArrows(
                numPages = numPages,
                pagerState = pagerState,
                onPrevClick = {},
                onNextClick = {},
                showArrows = true,
                animateArrows = false,
            )
        }

        // 1. Verify Root Row has isTraversalGroup = true
        composeTestRule
            .onRoot()
            .onChildAt(0)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.IsTraversalGroup, true))

        // 2. Start (Prev) arrow should be disabled on page 0.
        val leftArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f)
            )
        leftArrowNode.onChildAt(0).assertIsNotEnabled()

        // 3. End (Next) arrow should be enabled on page 0.
        val rightArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 3f)
            )
        rightArrowNode.onChildAt(0).assertIsEnabled()
        rightArrowNode.onChildAt(0).assertContentDescriptionEquals(paginateRightString)

        // 4. Verify dots section has semantics cleared.
        val dotsNode = composeTestRule.onRoot().onChildAt(0).onChildAt(1)
        dotsNode.assert(SemanticsMatcher("has no semantics") { node -> node.config.isEmpty() })
    }

    @Test
    fun pagerDotsWithArrows_middlePage_bothArrowsEnabled() {
        val numPages = 3
        // Page 2 is active (index 1)
        val pagerState = PagerState(previousPosition = 0, finalPosition = 1, currentPosition = 1f)
        val paginateLeftString = composeTestRule.activity.getString(R.string.paginate_left)
        val paginateRightString = composeTestRule.activity.getString(R.string.paginate_right)

        composeTestRule.setContent {
            HorizontalPagerDotsWithArrows(
                numPages = numPages,
                pagerState = pagerState,
                onPrevClick = {},
                onNextClick = {},
                showArrows = true,
                animateArrows = false,
            )
        }

        // Left arrow should be enabled
        val leftArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f)
            )
        leftArrowNode.onChildAt(0).assertIsEnabled()
        leftArrowNode.onChildAt(0).assertContentDescriptionEquals(paginateLeftString)

        // Right arrow should be enabled
        val rightArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 3f)
            )
        rightArrowNode.onChildAt(0).assertIsEnabled()
        rightArrowNode.onChildAt(0).assertContentDescriptionEquals(paginateRightString)
    }

    @Test
    fun pagerDotsWithArrows_lastPage_rightArrowDisabled() {
        val numPages = 3
        // Page 3 is active (index 2)
        val pagerState = PagerState(previousPosition = 1, finalPosition = 2, currentPosition = 2f)
        val paginateLeftString = composeTestRule.activity.getString(R.string.paginate_left)

        composeTestRule.setContent {
            HorizontalPagerDotsWithArrows(
                numPages = numPages,
                pagerState = pagerState,
                onPrevClick = {},
                onNextClick = {},
                showArrows = true,
                animateArrows = false,
            )
        }

        // Left arrow should be enabled
        val leftArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f)
            )
        leftArrowNode.onChildAt(0).assertIsEnabled()
        leftArrowNode.onChildAt(0).assertContentDescriptionEquals(paginateLeftString)

        // Right arrow should be disabled
        val rightArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 3f)
            )
        rightArrowNode.onChildAt(0).assertIsNotEnabled()
    }

    @Test
    fun pagerDotsWithArrows_showArrowsFalse_arrowsDoNotExist() {
        val numPages = 3
        val pagerState = PagerState(previousPosition = 0, finalPosition = 0, currentPosition = 0f)

        composeTestRule.setContent {
            HorizontalPagerDotsWithArrows(
                numPages = numPages,
                pagerState = pagerState,
                onPrevClick = {},
                onNextClick = {},
                showArrows = false,
                animateArrows = false,
            )
        }

        // Verify neither arrow is in the composition hierarchy
        composeTestRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f))
            .assertDoesNotExist()

        composeTestRule
            .onNode(SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 3f))
            .assertDoesNotExist()
    }

    @Test
    fun pagerDotsWithArrows_clickArrows_triggersCallbacks() {
        val numPages = 3
        // Page 2 active (index 1) so both arrows are enabled and clickable
        val pagerState = PagerState(previousPosition = 0, finalPosition = 1, currentPosition = 1f)

        var prevClicked = false
        var nextClicked = false

        composeTestRule.setContent {
            HorizontalPagerDotsWithArrows(
                numPages = numPages,
                pagerState = pagerState,
                onPrevClick = { prevClicked = true },
                onNextClick = { nextClicked = true },
                showArrows = true,
                animateArrows = false,
            )
        }

        // Click left arrow and verify callback
        val leftArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 1f)
            )
        leftArrowNode.onChildAt(0).performClick()
        assertTrue(prevClicked)

        // Click right arrow and verify callback
        val rightArrowNode =
            composeTestRule.onNode(
                SemanticsMatcher.expectValue(SemanticsProperties.TraversalIndex, 3f)
            )
        rightArrowNode.onChildAt(0).performClick()
        assertTrue(nextClicked)
    }
}
