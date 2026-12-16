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

package com.example.android.aardwolf;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.RemoteViews;

/**
 * A simple app widget with configuration screen in Aardwolf test app.
 */
public class AppWidgetWithConfig extends AppWidgetProvider {
    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int appWidgetId : appWidgetIds) {
            SharedPreferences prefs = context.getSharedPreferences(
                    AardwolfBackupAgent.PREFS_NAME, Context.MODE_PRIVATE);
            String themeName = prefs.getString("theme_" + appWidgetId,
                    WidgetConfigActivity.DEFAULT_THEME_NAME);
            String bgColor = prefs.getString("color_" + appWidgetId,
                    WidgetConfigActivity.DEFAULT_BG_COLOR);

            RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.aardwolf_configurable_widget_layout);
            
            // Update layout backgrounds and text
            views.setInt(R.id.aardwolf_container, "setBackgroundColor", android.graphics.Color.parseColor(bgColor));
            views.setTextViewText(R.id.aardwolf_text, "Aardwolf\nTheme: " + themeName);

            appWidgetManager.updateAppWidget(appWidgetId, views);
        }
    }

    @Override
    public void onRestored(Context context, int[] oldWidgetIds, int[] newWidgetIds) {
        SharedPreferences prefs = context.getSharedPreferences(
                AardwolfBackupAgent.PREFS_NAME, Context.MODE_PRIVATE);
        SharedPreferences.Editor editor = prefs.edit();
        for (int i = 0; i < oldWidgetIds.length && i < newWidgetIds.length; i++) {
            int oldId = oldWidgetIds[i];
            int newId = newWidgetIds[i];
            String theme = prefs.getString("theme_" + oldId, null);
            String color = prefs.getString("color_" + oldId, null);
            if (theme != null && color != null) {
                editor.putString("theme_" + newId, theme);
                editor.putString("color_" + newId, color);
            }
        }
        editor.apply();
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        android.os.Bundle options = new android.os.Bundle();
        options.putBoolean("appWidgetRestoreCompleted", true);
        for (int newId : newWidgetIds) {
            appWidgetManager.updateAppWidgetOptions(newId, options);
        }
        onUpdate(context, appWidgetManager, newWidgetIds);
        super.onRestored(context, oldWidgetIds, newWidgetIds);
    }
}
