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

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.android.launcher3.R
import com.android.launcher3.organizer.domain.model.Topic
import com.android.launcher3.organizer.ui.viewmodel.CreateScreenState
import com.android.launcher3.organizer.ui.viewmodel.SpaceCreatorViewModel
import com.android.launcher3.organizer.ui.viewmodel.TopicData

@Composable
fun CreateScreen(
    onArrowBack: () -> Unit,
    viewModel: SpaceCreatorViewModel,
    onNavigateToChooser: (topic: Topic) -> Unit,
    onGoToAppStore: () -> Unit = {},
) {
    val state by viewModel.createScreenState.collectAsStateWithLifecycle()
    CreateScreenUi(
        state = state,
        onArrowBack = onArrowBack,
        onNavigateToChooser = onNavigateToChooser,
        onGoToAppStore = onGoToAppStore,
    )
}

@Composable
fun CreateScreenUi(
    state: CreateScreenState,
    onArrowBack: () -> Unit,
    onNavigateToChooser: (topic: Topic) -> Unit,
    onGoToAppStore: () -> Unit = {},
) {
    Scaffold(
        containerColor = Color.Transparent,
        content = { padding ->
            CreateScreenContent(
                padding = padding,
                topics = state.topics,
                onTopicClick = { topic -> onNavigateToChooser.invoke(topic) },
                onArrowBack = onArrowBack,
                onGoToAppStore = onGoToAppStore,
            )
        },
    )
}

@Composable
private fun EmptyStateActionButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        contentAlignment = Alignment.Center,
        modifier =
            modifier
                .height(CreateScreenDimens.actionButtonHeight)
                .background(color = MaterialTheme.colorScheme.primary, shape = CircleShape)
                .clickable(onClick = onClick)
                .padding(horizontal = CreateScreenDimens.actionButtonPaddingHorizontal),
    ) {
        Text(
            text = stringResource(R.string.organizer_create_empty_button),
            color = MaterialTheme.colorScheme.onPrimary,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

@Composable
fun ColumnScope.CreateScreenEmptyState(onGoToAppStore: () -> Unit) {
    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
        Column(
            modifier =
                Modifier.fillMaxWidth(0.9f)
                    .wrapContentHeight()
                    .background(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(CreateScreenDimens.cardRadius),
                    )
                    .padding(
                        horizontal = CreateScreenDimens.cardPaddingHorizontal,
                        vertical = CreateScreenDimens.cardPaddingVertical,
                    ),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement =
                Arrangement.spacedBy(CreateScreenDimens.cardSpacing, Alignment.CenterVertically),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_error_icon),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(CreateScreenDimens.errorIconSize),
            )
            Text(
                text = stringResource(R.string.organizer_create_empty_title),
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
                text = stringResource(R.string.organizer_create_empty_description),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium),
            )
            EmptyStateActionButton(onGoToAppStore)
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CreateScreenContent(
    padding: PaddingValues,
    topics: List<TopicData>,
    onTopicClick: (topic: Topic) -> Unit,
    onArrowBack: () -> Unit,
    onGoToAppStore: () -> Unit = {},
) {
    Column(
        modifier = Modifier.padding(padding).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(horizontal = CreateScreenDimens.contentSidePadding)
                    .padding(top = CreateScreenDimens.titleBarTopPadding)
                    .height(CreateScreenDimens.titleBarHeight)
        ) {
            Box(modifier = Modifier.align(Alignment.CenterStart)) {
                OrganizerBackButton(onArrowBack)
            }
            Text(
                text = stringResource(R.string.organizer_create_screen_title),
                color = Color.White,
                style = MaterialTheme.typography.headlineLargeEmphasized,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        if (topics.isEmpty()) {
            CreateScreenEmptyState(onGoToAppStore)
        } else {
            CreateScreenTopicsGrid(topics, onTopicClick)
        }
    }
}

@Composable
fun ColumnScope.CreateScreenTopicsGrid(
    topics: List<TopicData>,
    onTopicClick: (topic: Topic) -> Unit,
) {
    Column(
        modifier = Modifier.weight(1f).fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            modifier =
                Modifier.padding(
                    horizontal = CreateScreenDimens.contentSidePadding,
                    vertical = CreateScreenDimens.gridVerticalSpacing,
                ),
            text = stringResource(R.string.organizer_create_screen_description),
            textAlign = TextAlign.Center,
            color = Color.White,
            style = MaterialTheme.typography.bodyMedium,
        )
        val screenWidth = LocalConfiguration.current.screenWidthDp.dp
        val columns =
            ((screenWidth + CreateScreenDimens.gap - CreateScreenDimens.minPadding * 2) /
                    (CreateScreenDimens.bubbleWidth + CreateScreenDimens.gap))
                .toInt()
                .coerceAtLeast(1)
        val gridWidth =
            CreateScreenDimens.bubbleWidth * columns + CreateScreenDimens.gap * (columns - 1)
        val horizontalPadding = ((screenWidth - gridWidth) / 2).coerceAtLeast(0.dp)

        LazyVerticalGrid(
            columns = GridCells.Fixed(columns),
            horizontalArrangement = Arrangement.spacedBy(CreateScreenDimens.gap),
            verticalArrangement = Arrangement.spacedBy(CreateScreenDimens.gridVerticalSpacing),
            modifier = Modifier.weight(1f).padding(horizontal = horizontalPadding),
        ) {
            items(topics.size) { i ->
                val topicData = topics[i]
                TopicPreview(
                    topic = topicData.topic,
                    icons = topicData.icons,
                    onTopicClick = onTopicClick,
                )
            }
        }
    }
}

@Composable
fun TopicPreview(
    topic: Topic,
    icons: List<Bitmap>,
    onTopicClick: (topic: Topic) -> Unit,
    modifier: Modifier = Modifier,
    numberOfIconsToShow: Int = 4,
) {
    val topicBackgroundColor = colorResource(R.color.materialColorPrimaryFixed).copy(alpha = 0.28f)
    Column(
        modifier = modifier.clickable(onClick = { onTopicClick(topic) }),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement =
            Arrangement.spacedBy(CreateScreenDimens.topicSpacing, Alignment.CenterVertically),
    ) {
        FlowRow(
            modifier =
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(CreateScreenDimens.topicRadius))
                    .background(
                        color = topicBackgroundColor,
                        shape = RoundedCornerShape(CreateScreenDimens.topicRadius),
                    )
                    .padding(
                        vertical = CreateScreenDimens.topicPadding,
                        horizontal = CreateScreenDimens.topicPaddingHorizontal,
                    ),
            maxItemsInEachRow = 2,
            horizontalArrangement =
                Arrangement.spacedBy(CreateScreenDimens.topicSpacing, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(CreateScreenDimens.topicSpacing),
        ) {
            repeat(numberOfIconsToShow) { i ->
                if (i < icons.size) {
                    Image(
                        bitmap = icons[i].asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.size(CreateScreenDimens.iconSize).clip(CircleShape),
                    )
                } else {
                    // This is to maintain the 4 item grid layout if less than 4 icons
                    Box(modifier = Modifier.size(CreateScreenDimens.iconSize))
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Text(
                text = Topic.getLabel(LocalContext.current, topic),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
            )
            if (topic.isDynamic) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    painter = painterResource(R.drawable.ic_sparkle),
                    contentDescription = "Suggested for you",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

// TODO(b/493996430): Remove hardcoded dimensions and move them to resources.
object CreateScreenDimens {
    val iconSize = 40.dp
    val topicPadding = 20.dp
    val topicRadius = 60.dp
    val topicSpacing = 8.dp
    val bubbleWidth = 168.dp
    val gap = 16.dp
    val minPadding = 16.dp
    val topicPaddingHorizontal = 36.dp
    val contentSidePadding = 24.dp
    val gridVerticalSpacing = 24.dp
    val titleBarHeight = 64.dp
    val titleBarTopPadding = 8.dp
    val cardRadius = 56.dp
    val cardPaddingHorizontal = 24.dp
    val cardPaddingVertical = 32.dp
    val cardSpacing = 16.dp
    val errorIconSize = 24.dp
    val actionButtonHeight = 40.dp
    val actionButtonPaddingHorizontal = 16.dp
}

@Preview(name = "CreateScreen UI", showBackground = true)
@Composable
private fun CreateScreenPreview() {
    val mockIcons =
        listOf(
                "#4285F4".toColorInt(),
                "#EA4335".toColorInt(),
                "#FBBC05".toColorInt(),
                "#34A853".toColorInt(),
            )
            .map { color -> createBitmap(100, 100).apply { eraseColor(color) } }

    val sampleTopics =
        listOf(
            TopicData(
                Topic("MOST_USED", R.string.topic_category_most_used),
                icons = mockIcons.subList(0, 3),
            ),
            TopicData(Topic("GAMES", R.string.topic_category_games), icons = mockIcons),
            TopicData(
                Topic("SOCIAL", R.string.topic_category_social),
                icons = mockIcons.subList(1, 3),
            ),
            TopicData(
                Topic("PRODUCTIVITY", R.string.topic_category_productivity),
                icons = mockIcons,
            ),
            TopicData(Topic("NEWS", R.string.topic_category_news), icons = mockIcons),
            TopicData(Topic("SOCIAL", R.string.topic_category_social), icons = mockIcons),
            TopicData(Topic("AUDIO", R.string.topic_category_audio), icons = mockIcons),
        )
    Box(
        modifier =
            Modifier.fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors =
                            listOf(
                                Color(0xFF003344),
                                Color(0xFF2B354D),
                                Color(0xFF882255),
                                Color(0xFF001122),
                            )
                    )
                )
    ) {
        CreateScreenUi(
            state = CreateScreenState(topics = sampleTopics),
            onArrowBack = {},
            onNavigateToChooser = {},
            onGoToAppStore = {},
        )
    }
}
