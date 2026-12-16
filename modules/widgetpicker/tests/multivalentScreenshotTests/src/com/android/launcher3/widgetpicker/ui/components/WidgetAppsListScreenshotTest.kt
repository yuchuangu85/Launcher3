/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.widgetpicker.ui.components

import android.platform.test.rule.DisableAnimationsRule
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.android.launcher3.widgetpicker.goldenpathmanager.WidgetPickerGoldenPathManager
import com.android.launcher3.widgetpicker.shared.model.AppIcon
import com.android.launcher3.widgetpicker.shared.model.AppIconBadge
import com.android.launcher3.widgetpicker.shared.model.WidgetAppIcon
import com.android.launcher3.widgetpicker.shared.model.WidgetAppId
import com.android.launcher3.widgetpicker.ui.WidgetInteractionSource
import com.android.launcher3.widgetpicker.ui.model.DisplayableWidgetApp
import com.android.launcher3.widgetpicker.ui.theme.WidgetPickerTheme
import com.android.systemui.dynamiccolors.DynamicColorsVersion
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays
import platform.test.screenshot.getEmulatedDevicePathConfig
import platform.test.screenshot.utils.compose.createComposeScreenshotTestRule

@RunWith(ParameterizedAndroidJunit4::class)
class WidgetAppsListScreenshotTest(emulationSpec: DeviceEmulationSpec) {
    @get:Rule(order = 0) val disableAnimationsRule = DisableAnimationsRule()

    @get:Rule(order = 1)
    val screenshotRule =
        createComposeScreenshotTestRule(
            emulationSpec,
            WidgetPickerGoldenPathManager(getEmulatedDevicePathConfig(emulationSpec)),
            dynamicColorsVersion = DynamicColorsVersion.V1,
        )

    @Test
    fun widgetAppsList_singleApp_expandable() {
        screenshotRule.screenshotTest("widgetAppsList_singleApp_expandable") {
            SingleAppListPreview()
        }
    }

    companion object {
        @Parameters(name = "{0}")
        @JvmStatic
        fun getTestSpecs(): List<DeviceEmulationSpec> {
            return DeviceEmulationSpec.forDisplays(Displays.Phone)
        }
    }
}

@Preview(widthDp = 420)
@Composable
private fun SingleAppListPreview() {
    val testWidth = 420.dp
    val testWidthPx = with(LocalDensity.current) { testWidth.roundToPx() }
    val sample = WidgetsGridTestSamples.varyingSizedWidgets(testWidthPx)

    val widgetAppId =
        WidgetAppId("com.android.widgetpicker.tests", android.os.Process.myUserHandle(), null)

    val displayableApp =
        DisplayableWidgetApp(
            id = widgetAppId,
            title = "Single App",
            widgetsCount = sample.widgetSizeGroups.sumOf { it.widgets.size },
            shortcutsCount = 0,
            widgetSizeGroups = sample.widgetSizeGroups,
            accessibilityPrefix = "Single App",
        )

    WidgetPickerTheme {
        Box(
            contentAlignment = Alignment.Center,
            modifier =
                Modifier.width(testWidth)
                    .wrapContentHeight()
                    .background(MaterialTheme.colorScheme.surfaceDim)
                    .padding(16.dp),
        ) {
            WidgetAppsList(
                widgetApps = listOf(displayableApp),
                selectedWidgetAppId = null,
                widgetAppHeaderStyle = WidgetAppHeaderStyle.EXPANDABLE,
                modifier = Modifier.fillMaxWidth().wrapContentHeight(),
                onWidgetAppClick = {},
                appIcons =
                    mapOf(
                        widgetAppId to
                            WidgetAppIcon(AppIcon.PlaceHolderAppIcon, AppIconBadge.NoBadge)
                    ),
                widgetPreviews = sample.previews,
                widgetInteractionSource = WidgetInteractionSource.BROWSE,
                onWidgetInteraction = {},
                showDragShadow = false,
            )
        }
    }
}
