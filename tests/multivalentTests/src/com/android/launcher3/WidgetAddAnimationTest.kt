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
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.util.RoboApiWrapper
import com.android.launcher3.util.WidgetUtils
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.WidgetAddFlowHandler
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import android.animation.AnimatorSet
import android.util.Pair
import java.util.Collections
import org.junit.rules.TestRule
import android.platform.test.rule.SkipOnDeviceless
import android.platform.test.rule.LimitDevicesRule
import com.android.launcher3.Flags.FLAG_WIDGET_CONFIG_THEN_ADD
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule

@LargeTest
@RunWith(AndroidJUnit4::class)
class AppIconAndWidgetAddAnimationTest {

    @get:Rule val limitDevicesRule = LimitDevicesRule()
    @get:Rule val setFlagsRule = SetFlagsRule()

    @get:Rule
    val launcherActivity = LauncherActivityScenarioRule<Launcher>()

    @get:Rule var grantWidgetRule: TestRule = RoboApiWrapper.grantWidgetBindPermissionRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
    }

    @Test
    @SkipOnDeviceless
    @EnableFlags(FLAG_WIDGET_CONFIG_THEN_ADD)
    fun completeAddAppWidget_staticWidgetDirectAdd_appliesLauncherViewAnimation() {
        launcherActivity.executeOnLauncher { launcher: Launcher ->
            val providerInfo = LauncherAppWidgetProviderInfo.fromProviderInfo(
                context,
                WidgetUtils.findWidgetProvider(false) // Static widget
            )

            val appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID

            // Ensure our widget configuration is setup
            val pendingAddWidgetInfo =
                PendingAddWidgetInfo(providerInfo, Favorites.CONTAINER_WIDGETS_TRAY).apply {
                    spanX = 2
                    spanY = 2
                    cellX = 0
                    cellY = 0
                }
            pendingAddWidgetInfo.screenId = launcher.workspace.screenOrder.get(0)

            // Simulate the tap-to-add action resolving and adding the view directly
            launcher.completeAddAppWidget(
                /* appWidgetId= */ appWidgetId,
                /* itemInfo= */ pendingAddWidgetInfo,
                /* hostView= */ null,
                /* appWidgetInfo= */ providerInfo,
                /* showPendingWidget= */ false,
                /* updateWidgetSize= */ false,
                /* widgetPreviewDrawable= */ null
            )

            val widgetView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(widgetView).isNotNull()
            // LauncherViewAnimation sets scale and alpha to 0f before the spring anim starts
            assertThat(widgetView.scaleX).isEqualTo(0f)
            assertThat(widgetView.scaleY).isEqualTo(0f)
            assertThat(widgetView.alpha).isEqualTo(0f)
        }
    }
}
