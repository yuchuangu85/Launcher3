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

package com.android.launcher3.organizer.domain.model

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.R
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class TopicTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun getLabel_withValidLabelRes_returnsResourceString() {
        val topic =
            Topic(
                id = "GAMES",
                labelRes = R.string.topic_category_games,
                labelText = "Fallback Label",
            )

        val label = Topic.getLabel(context, topic)

        assertThat(label).isEqualTo(context.getString(R.string.topic_category_games))
    }

    @Test
    fun getLabel_withZeroLabelRes_returnsLabelText() {
        val topic =
            Topic(
                id = "DYNAMIC_TOPIC",
                labelRes = 0,
                labelText = "Dynamic Category",
                isDynamic = true,
            )

        val label = Topic.getLabel(context, topic)

        assertThat(label).isEqualTo("Dynamic Category")
    }

    @Test
    fun getLabel_withZeroLabelResAndNullLabelText_returnsEmptyString() {
        val topic =
            Topic(
                id = "DYNAMIC_TOPIC",
                labelRes = 0,
                labelText = null,
                isDynamic = true,
            )

        val label = Topic.getLabel(context, topic)

        assertThat(label).isEmpty()
    }

    @Test
    fun getDescription_withValidDescriptionRes_returnsResourceString() {
        val topic =
            Topic(
                id = "GAMES",
                labelRes = R.string.topic_category_games,
                descriptionRes = R.string.topic_category_games,
                descriptionText = "Fallback Description",
            )

        val description = Topic.getDescription(context, topic)

        assertThat(description).isEqualTo(context.getString(R.string.topic_category_games))
    }

    @Test
    fun getDescription_withZeroDescriptionRes_returnsDescriptionText() {
        val topic =
            Topic(
                id = "DYNAMIC_TOPIC",
                labelRes = 0,
                descriptionRes = 0,
                descriptionText = "Dynamic Description",
                isDynamic = true,
            )

        val description = Topic.getDescription(context, topic)

        assertThat(description).isEqualTo("Dynamic Description")
    }

    @Test
    fun getDescription_withZeroDescriptionResAndNullDescriptionText_returnsEmptyString() {
        val topic =
            Topic(
                id = "DYNAMIC_TOPIC",
                labelRes = 0,
                descriptionRes = 0,
                descriptionText = null,
                isDynamic = true,
            )

        val description = Topic.getDescription(context, topic)

        assertThat(description).isEmpty()
    }
}
