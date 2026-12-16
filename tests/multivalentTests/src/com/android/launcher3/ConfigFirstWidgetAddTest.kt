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

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.SkipOnDeviceless
import android.platform.test.rule.LimitDevicesRule
import com.android.launcher3.util.RoboApiWrapper
import org.junit.rules.TestRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.Flags.FLAG_WIDGET_CONFIG_THEN_ADD
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherConstants.ActivityCodes
import com.android.launcher3.LauncherState.NORMAL
import com.android.launcher3.LauncherState.SPRING_LOADED
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.util.PendingRequestArgs
import com.android.launcher3.util.WidgetUtils
import com.android.launcher3.testutil.Wait
import com.android.launcher3.widget.LauncherAppWidgetProviderInfo
import com.android.launcher3.widget.PendingAddWidgetInfo
import com.android.launcher3.widget.PendingAppWidgetHostView
import com.android.launcher3.widget.LauncherAppWidgetHostView
import com.android.launcher3.widget.WidgetAddFlowHandler
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@LargeTest
@RunWith(AndroidJUnit4::class)
class ConfigFirstWidgetAddTest {

    @get:Rule val limitDevicesRule = LimitDevicesRule()
    @get:Rule val setFlagsRule = SetFlagsRule()
    @get:Rule val launcherActivity = LauncherActivityScenarioRule<Launcher>()
    @get:Rule var grantWidgetRule: TestRule = RoboApiWrapper.grantWidgetBindPermissionRule()

    private lateinit var context: Context
    private lateinit var providerInfo: LauncherAppWidgetProviderInfo

    @Before
    fun setUp() {
        context = InstrumentationRegistry.getInstrumentation().targetContext
        providerInfo = LauncherAppWidgetProviderInfo.fromProviderInfo(
            context,
            WidgetUtils.findWidgetProvider(true)
        )
    }

    @Test
    @EnableFlags(FLAG_WIDGET_CONFIG_THEN_ADD)
    @SkipOnDeviceless
    fun testConfigFirstFlow_addsLiveWidgetDirectly() {
        var appWidgetId = -1
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val widgetHolder = checkNotNull(launcher.appWidgetHolder)
            appWidgetId = widgetHolder.allocateAppWidgetId()
            // Bind the widget ID to the provider first!
            val bound = AppWidgetManager.getInstance(launcher)
                .bindAppWidgetIdIfAllowed(appWidgetId, providerInfo.provider)
            assertThat(bound).isTrue()
            val pendingAddWidgetInfo =
                PendingAddWidgetInfo(providerInfo, Favorites.CONTAINER_WIDGETS_TRAY).apply {
                    spanX = 2
                    spanY = 2
                }
            val requestArgs = PendingRequestArgs.forWidgetInfo(
                appWidgetId,
                WidgetAddFlowHandler(providerInfo),
                pendingAddWidgetInfo
            )

            // Simulate that we are waiting for the result of the config activity
            launcher.setWaitingForResult(requestArgs)

            val dataIntent = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }

            // Call onActivityResult which triggers handleActivityResult
            launcher.onActivityResult(
                ActivityCodes.REQUEST_CREATE_APPWIDGET,
                Activity.RESULT_OK,
                dataIntent
            )
        }

        // Wait for the widget to be added to the workspace (happens after animation delay on main thread)
        Wait.atMost("Widget was not added to workspace") {
            var added = false
            launcherActivity.executeOnLauncher { launcher ->
                added = launcher.workspace.getWidgetForAppWidgetId(appWidgetId) != null
            }
            added
        }

        // Verify that the widget is placed on the workspace and is a live widget (not placeholder)
        launcherActivity.executeOnLauncher { launcher ->
            val widgetView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(widgetView).isInstanceOf(LauncherAppWidgetHostView::class.java)
        }
    }

    @Test
    @EnableFlags(FLAG_WIDGET_CONFIG_THEN_ADD)
    fun testConfigFirstFlow_flowCancelled_deletesAppWidgetId() {
        var appWidgetId = -1
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val widgetHolder = checkNotNull(launcher.appWidgetHolder)
            appWidgetId = widgetHolder.allocateAppWidgetId()
            val pendingAddWidgetInfo =
                PendingAddWidgetInfo(providerInfo, Favorites.CONTAINER_WIDGETS_TRAY).apply {
                    spanX = 2
                    spanY = 2
                }
            val requestArgs = PendingRequestArgs.forWidgetInfo(
                appWidgetId,
                WidgetAddFlowHandler(providerInfo),
                pendingAddWidgetInfo
            )

            // Simulate that we are waiting for the result of the config activity
            launcher.setWaitingForResult(requestArgs)

            // Transition to SPRING_LOADED state first
            launcher.stateManager.goToState(SPRING_LOADED, false)
            assertThat(launcher.stateManager.state).isEqualTo(SPRING_LOADED)

            val dataIntent = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }

            // Call onActivityResult with CANCEL
            launcher.onActivityResult(
                ActivityCodes.REQUEST_CREATE_APPWIDGET,
                Activity.RESULT_CANCELED,
                dataIntent
            )
        }

        // Wait for the state transition to complete (indicating looper has processed the cancel animation)
        Wait.atMost("Launcher did not return to NORMAL state") {
            var isNormal = false
            launcherActivity.executeOnLauncher { launcher ->
                isNormal = launcher.stateManager.state == NORMAL
            }
            isNormal
        }

        // Verify that the widget is NOT placed on the workspace and ID is deleted
        launcherActivity.executeOnLauncher { launcher ->
            val widgetView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(widgetView).isNull()
            val appWidgetManager = AppWidgetManager.getInstance(launcher)
            assertThat(appWidgetManager.getAppWidgetInfo(appWidgetId)).isNull()
        }
    }

    @Test
    @EnableFlags(FLAG_WIDGET_CONFIG_THEN_ADD)
    @SkipOnDeviceless
    fun testDragAndDropFlow_configAfterDrop_replacesPlaceholder() {
        var appWidgetId = -1
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val widgetHolder = checkNotNull(launcher.appWidgetHolder)
            appWidgetId = widgetHolder.allocateAppWidgetId()
            // Bind the widget ID to the provider first!
            val bound = AppWidgetManager.getInstance(launcher)
                .bindAppWidgetIdIfAllowed(appWidgetId, providerInfo.provider)
            assertThat(bound).isTrue()
            val pendingAddWidgetInfo =
                PendingAddWidgetInfo(providerInfo, Favorites.CONTAINER_DESKTOP).apply {
                    spanX = 2
                    spanY = 2
                    cellX = 0
                    cellY = 0
                    screenId = launcher.workspace.screenOrder.get(0)
                }
            val requestArgs = PendingRequestArgs.forWidgetInfo(
                appWidgetId,
                WidgetAddFlowHandler(providerInfo),
                pendingAddWidgetInfo
            )

            // Pre-add a placeholder to the workspace (simulating drag-and-drop drop completion)
            launcher.completeAddAppWidget(
                /* appWidgetId= */ appWidgetId,
                /* itemInfo= */ requestArgs,
                /* hostView= */ null,
                /* appWidgetProviderInfo= */ providerInfo,
                /* showPendingWidget= */ true,
                /* updateWidgetSize= */ false,
                /* widgetPreviewDrawable= */ null
            )

            // Verify placeholder view is present
            val placeholderView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(placeholderView).isNotNull()
            assertThat(placeholderView).isInstanceOf(PendingAppWidgetHostView::class.java)

            // Simulate that we are waiting for the result of the config activity
            launcher.setWaitingForResult(requestArgs)

            val dataIntent = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }

            // Execute the legacy completion path
            launcher.onActivityResult(
                ActivityCodes.REQUEST_CREATE_APPWIDGET,
                Activity.RESULT_OK,
                dataIntent
            )
        }

        // Wait for the placeholder to be replaced with a live widget (happens after animation delay)
        Wait.atMost("Widget placeholder was not replaced") {
            var replaced = false
            launcherActivity.executeOnLauncher { launcher ->
                val view = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
                replaced = view != null
            }
            replaced
        }

        // Verify that the placeholder is replaced with a live widget
        launcherActivity.executeOnLauncher { launcher ->
            val liveWidgetView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(liveWidgetView).isInstanceOf(LauncherAppWidgetHostView::class.java)
        }
    }

    @Test
    @EnableFlags(FLAG_WIDGET_CONFIG_THEN_ADD)
    @SkipOnDeviceless
    fun testConfigFirstFlow_withBindPermissionGranted_startsConfigWithoutCrash() {
        var appWidgetId = -1
        launcherActivity.executeOnLauncher { launcher ->
            launcher.modelCallbacks.workspaceLoading = false
            val widgetHolder = checkNotNull(launcher.appWidgetHolder)
            appWidgetId = widgetHolder.allocateAppWidgetId()

            val bound = AppWidgetManager.getInstance(launcher)
                .bindAppWidgetIdIfAllowed(appWidgetId, providerInfo.provider)
            assertThat(bound).isTrue()

            val pendingAddWidgetInfo =
                PendingAddWidgetInfo(providerInfo, Favorites.CONTAINER_WIDGETS_TRAY).apply {
                    spanX = 2
                    spanY = 2
                }
            val requestArgs = PendingRequestArgs.forWidgetInfo(
                appWidgetId,
                WidgetAddFlowHandler(providerInfo),
                pendingAddWidgetInfo
            )

            launcher.setWaitingForResult(requestArgs)

            val dataIntent = Intent().apply {
                putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            }

            // Simulating returning from the Bind permission dialog.
            launcher.onActivityResult(
                ActivityCodes.REQUEST_BIND_APPWIDGET,
                Activity.RESULT_OK,
                dataIntent
            )
        }

        // ensure no placeholder was accidentally added to the void
        launcherActivity.executeOnLauncher { launcher ->
            val widgetView = launcher.workspace.getWidgetForAppWidgetId(appWidgetId)
            assertThat(widgetView).isNull()
        }
    }
}
