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

package com.android.quickstep

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import com.android.launcher3.QuickstepPickerIntentParser
import com.android.launcher3.widgetpicker.AppWidgetToBind
import com.android.launcher3.widgetpicker.WidgetPickerConfig
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class QuickstepPickerIntentParserTest {

    private fun parseIntentExtras(intent: Intent, context: Context): WidgetPickerConfig {
        return QuickstepPickerIntentParser().parseIntentExtras(intent, context)
    }

    @Test
    fun defaultIntent_setsHomescreenUiSurface() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent()

        val config = parseIntentExtras(intent, context)

        assertThat(config.uiSurface)
            .isEqualTo(WidgetPickerConfig.HOMESCREEN_WIDGETS_UI_SURFACE)
    }

    @Test
    fun explicitUiSurfaceIntent_setsExplicitUiSurface() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra("ui_surface", "widgets_hub")
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.uiSurface).isEqualTo("widgets_hub")
    }

    @Test
    fun intentWithTitleAndDescription_setsTitleAndDescription() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra("picker_title", "Custom Title")
            putExtra("picker_description", "Custom Description")
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.title).isEqualTo("Custom Title")
        assertThat(config.description).isEqualTo("Custom Description")
    }

    @Test
    fun intentWithCategoryFilters_setsCategoryFilters() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_CATEGORY_FILTER, 1) // HOME_SCREEN
            putExtra("category_exclusion_filter", 2) // KEYGUARD
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.categoryInclusionFilter).isEqualTo(1)
        assertThat(config.categoryExclusionFilter).isEqualTo(2)
    }

    @Test
    fun intentWithFilteredUserIds_setsFilteredUsers() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val userIds = arrayListOf(10, 11)
        val intent = Intent().apply {
            putIntegerArrayListExtra("filtered_user_ids", userIds)
        }

        val config = parseIntentExtras(intent, context)
        val expectedUsers = listOf(UserHandle.of(10), UserHandle.of(11))

        assertThat(config.filteredUsers).isEqualTo(expectedUsers)
    }

    @Test
    fun intentWithInvalidUiSurface_fallsBackToDefaultUiSurface() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra("ui_surface", "completely_unknown_surface")
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.uiSurface)
            .isEqualTo(WidgetPickerConfig.HOMESCREEN_WIDGETS_UI_SURFACE)
    }

    @Test
    fun intentWithInvalidCategoryInclusionFilter_keepsValue() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_CATEGORY_FILTER, -1)
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.categoryInclusionFilter).isEqualTo(-1)
    }

    @Test
    fun intentWithInvalidCategoryExclusionFilter_keepsValue() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra("category_exclusion_filter", 1)
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.categoryExclusionFilter).isEqualTo(1)
    }

    @Test
    fun intentWithNullExtras_defaultsToEmptyOrNullValues() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent()

        val config = parseIntentExtras(intent, context)

        assertThat(config.title).isNull()
        assertThat(config.description).isNull()
        assertThat(config.filteredUsers).isEmpty()
    }

    @Test
    fun intentWithAppWidgetIdAndOptions_setsAppWidgetToBind() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val options = android.os.Bundle().apply { putString("test_key", "test_value") }
        val intent =
            Intent("test_action").apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 42)
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options)
            }

        val config = parseIntentExtras(intent, context)
        val appWidgetToBind = config.appWidgetToBind
        assertThat(appWidgetToBind).isNotNull()
        assertThat(appWidgetToBind?.appWidgetId).isEqualTo(42)
        assertThat(appWidgetToBind?.appWidgetOptions?.getString("test_key")).isEqualTo("test_value")
    }

    @Test
    fun intentWithAppWidgetToBind_disablesDragAndDrop() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent().apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 42)
        }

        val config = parseIntentExtras(intent, context)

        assertThat(config.supportsDragAndDrop).isFalse()
    }

    @Test
    fun intentWithoutAppWidgetToBind_enablesDragAndDrop() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val intent = Intent()

        val config = parseIntentExtras(intent, context)

        assertThat(config.supportsDragAndDrop).isTrue()
    }
}
