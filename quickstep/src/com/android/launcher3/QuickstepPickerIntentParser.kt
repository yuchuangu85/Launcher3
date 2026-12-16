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

package com.android.launcher3

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.UserHandle
import android.util.Log
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.widgetpicker.AppWidgetToBind
import com.android.launcher3.widgetpicker.WidgetPickerConfig
import java.util.regex.Pattern

/**
 * Utility helper class to parse [Intent] extra options sent by widget host when launching widget
 * picker and building [WidgetPickerConfig].
 */
class QuickstepPickerIntentParser {

    // Unlike the AppWidgetManager.EXTRA_CATEGORY_FILTER, this filter removes certain
    // categories.
    // Filter is ignore if it is not a negative value.
    // Example usage: WIDGET_CATEGORY_HOME_SCREEN.inv() and WIDGET_CATEGORY_NOT_KEYGUARD.inv()
    private val EXTRA_CATEGORY_EXCLUSION_FILTER = "category_exclusion_filter"

    /** Intent extra for the string representing the title displayed within the picker header. */
    private val EXTRA_PICKER_TITLE = "picker_title"

    /**
     * Intent extra for the string representing the description displayed within the picker header.
     */
    private val EXTRA_PICKER_DESCRIPTION = "picker_description"

    /**
     * A unique identifier of the surface hosting the widgets;
     *
     * "widgets" is reserved for home screen surface.
     *
     * "widgets_hub" is reserved for lockscreen hub surface.
     */
    private val EXTRA_UI_SURFACE = "ui_surface"
    private val UI_SURFACE_PATTERN: Pattern = Pattern.compile("^(widgets|widgets_hub)$")

    /** User ids that should be filtered out of the widget lists created by this activity. */
    private val EXTRA_USER_ID_FILTER = "filtered_user_ids"

    /**
     * Parses the intent extras and builds a [WidgetPickerConfig] using
     * [WidgetPickerConfig.Builder].
     */
    fun parseIntentExtras(intent: Intent, context: Context): WidgetPickerConfig {
        val title = intent.getStringExtra(EXTRA_PICKER_TITLE)
        val description = intent.getStringExtra(EXTRA_PICKER_DESCRIPTION)

        // Defaults to '0' to indicate that there isn't a category filter.
        // Negative value indicates it's an exclusion filter (e.g. NOT_KEYGUARD_CATEGORY.inv())
        // Positive value indicates it's inclusion filter (e.g. HOME_SCREEN or KEYGUARD)
        // Note: A filter can either be inclusion or exclusion filter; not both.
        val inclusionFilter = intent.getIntExtra(AppWidgetManager.EXTRA_CATEGORY_FILTER, 0)
        if (inclusionFilter < 0) {
            Log.w(TAG, "Invalid EXTRA_CATEGORY_FILTER: $inclusionFilter")
        }
        val exclusionFilter = intent.getIntExtra(EXTRA_CATEGORY_EXCLUSION_FILTER, 0)
        if (exclusionFilter > 0) {
            Log.w(TAG, "Invalid EXTRA_CATEGORY_EXCLUSION_FILTER: $exclusionFilter")
        }

        val uiSurfaceParam = intent.getStringExtra(EXTRA_UI_SURFACE)
        var uiSurface = WidgetPickerConfig.HOMESCREEN_WIDGETS_UI_SURFACE
        if (uiSurfaceParam != null && UI_SURFACE_PATTERN.matcher(uiSurfaceParam).matches()) {
            uiSurface = uiSurfaceParam
        } else if (AppWidgetManager.ACTION_APPWIDGET_PICK == intent.action) {
            uiSurface = WidgetPickerConfig.EXTERNAL_WIDGETS_UI_SURFACE
        }

        var filteredUsers = listOf<UserHandle>()
        val filteredUserIds = intent.getIntegerArrayListExtra(EXTRA_USER_ID_FILTER)
        if (filteredUserIds != null) {
            filteredUsers = filteredUserIds.stream().map { UserHandle.of(it) }.toList()
        }

        val appWidgetId =
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID,
            )
        val appWidgetOptions = intent.getBundleExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS)
        val appWidgetToBind = if (appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
            AppWidgetToBind(appWidgetId, appWidgetOptions)
        } else {
            null
        }

        val deviceProfile = LauncherComponentProvider.get(context).idp.getDeviceProfile(context)
        val supportsDragAndDrop = appWidgetToBind == null

        return WidgetPickerConfig(
            uiSurface = uiSurface,
            title = title,
            description = description,
            categoryInclusionFilter = inclusionFilter,
            categoryExclusionFilter = exclusionFilter,
            filteredUsers = filteredUsers,
            enableSwipeUpToDismiss =
                deviceProfile.deviceProperties.deviceConfiguration.isGestureMode,
            isDesktopFormFactor =
                Utilities.shouldEnableMouseInteractionChanges(context.applicationContext),
            enableCursorDrivenWorkflows =
                Utilities.shouldEnableCursorDrivenWorkflows(context.applicationContext),
            appWidgetToBind = appWidgetToBind,
            supportsDragAndDrop = supportsDragAndDrop,
        )
    }

    companion object {
        private const val TAG = "QuickstepPickerIntentParser"
    }
}
