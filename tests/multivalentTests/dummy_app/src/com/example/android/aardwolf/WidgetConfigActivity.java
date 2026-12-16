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

import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Button;
import android.widget.RadioGroup;
import android.widget.RemoteViews;

/**
 * Simple activity for widget configuration in Aardwolf test app.
 */
public class WidgetConfigActivity extends Activity {
    public static final String EXTRA_THEME_NAME = "theme_name";
    public static final String EXTRA_BG_COLOR = "bg_color";
    public static final String DEFAULT_THEME_NAME = "Indigo";
    public static final String DEFAULT_BG_COLOR = "#FF6366F1";

    private int mAppWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // Set the result to CANCELED in case the user backs out before completing
        setResult(RESULT_CANCELED);

        // Retrieve appWidgetId from the intent
        Intent intent = getIntent();
        Bundle extras = intent.getExtras();
        if (extras != null) {
            mAppWidgetId = extras.getInt(
                    AppWidgetManager.EXTRA_APPWIDGET_ID,
                    AppWidgetManager.INVALID_APPWIDGET_ID);
        }

        // If this activity was started with an invalid widget ID, finish immediately
        if (mAppWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish();
            return;
        }

        if (intent.getBooleanExtra("auto_confirm", false)) {
            String themeName = intent.getStringExtra(EXTRA_THEME_NAME);
            if (themeName == null) {
                themeName = DEFAULT_THEME_NAME;
            }
            String bgColor = intent.getStringExtra(EXTRA_BG_COLOR);
            if (bgColor == null) {
                bgColor = DEFAULT_BG_COLOR;
            }
            saveConfigAndFinish(themeName, bgColor);
            return;
        }

        setContentView(R.layout.aardwolf_config_layout);

        final RadioGroup themeSelector = findViewById(R.id.theme_selector);
        final Button confirmButton = findViewById(R.id.btn_confirm);

        confirmButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                int checkedId = themeSelector.getCheckedRadioButtonId();
                String themeName = "Indigo";
                String bgColor = "#FF6366F1";
                
                if (checkedId == R.id.theme_teal) {
                    themeName = "Teal";
                    bgColor = "#FF10B981";
                } else if (checkedId == R.id.theme_obsidian) {
                    themeName = "Obsidian";
                    bgColor = "#FF374151";
                }

                saveConfigAndFinish(themeName, bgColor);
            }
        });
    }

    private void saveConfigAndFinish(String themeName, String bgColor) {
        // Save the preference
        SharedPreferences prefs = getSharedPreferences(
                AardwolfBackupAgent.PREFS_NAME, MODE_PRIVATE);
        prefs.edit()
                .putString("theme_" + mAppWidgetId, themeName)
                .putString("color_" + mAppWidgetId, bgColor)
                .apply();

        // Update the widget with the configured style
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(WidgetConfigActivity.this);
        RemoteViews views = new RemoteViews(getPackageName(), R.layout.aardwolf_configurable_widget_layout);
        
        views.setInt(R.id.aardwolf_container, "setBackgroundColor", android.graphics.Color.parseColor(bgColor));
        views.setTextViewText(R.id.aardwolf_text, "Aardwolf\nTheme: " + themeName);
        
        appWidgetManager.updateAppWidget(mAppWidgetId, views);

        // Set result OK and return
        Intent resultValue = new Intent();
        resultValue.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, mAppWidgetId);
        setResult(RESULT_OK, resultValue);
        finish();
    }
}
