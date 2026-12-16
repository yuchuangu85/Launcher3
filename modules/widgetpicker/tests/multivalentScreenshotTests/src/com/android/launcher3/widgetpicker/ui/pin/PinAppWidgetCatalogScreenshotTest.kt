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

package com.android.launcher3.widgetpicker.ui.pin

import android.platform.test.rule.DisableAnimationsRule
import com.android.launcher3.widgetpicker.WidgetPickerComponent
import com.android.launcher3.widgetpicker.dagger.DaggerScreenshotTestComponent
import com.android.launcher3.widgetpicker.goldenpathmanager.WidgetPickerGoldenPathManager
import com.android.launcher3.widgetpicker.shared.model.CloseBehavior
import com.android.launcher3.widgetpicker.shared.model.WidgetHostInfo
import com.android.launcher3.widgetpicker.ui.CreateButtonProvider
import com.android.launcher3.widgetpicker.ui.NoOpWidgetPickerCuiReporter
import com.android.launcher3.widgetpicker.ui.WidgetInteractionInfo
import com.android.launcher3.widgetpicker.ui.WidgetPickerEventListeners
import com.android.launcher3.widgetpicker.ui.testdata.ScreenshotTestData
import com.android.launcher3.widgetpicker.ui.testdata.ScreenshotTestData.Companion.createBitmapPreview
import com.android.launcher3.widgetpicker.ui.testdata.ScreenshotTestWidgetAppIconsRepository
import com.android.launcher3.widgetpicker.ui.testdata.ScreenshotTestWidgetUsersRepository
import com.android.launcher3.widgetpicker.ui.testdata.ScreenshotTestWidgetsRepository
import com.android.launcher3.widgetpicker.ui.theme.WidgetPickerTheme
import com.android.systemui.dynamiccolors.DynamicColorsVersion
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DesktopMinimal
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays
import platform.test.screenshot.getEmulatedDevicePathConfig
import platform.test.screenshot.utils.compose.createComposeScreenshotTestRule

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(ParameterizedAndroidJunit4::class)
class PinAppWidgetCatalogScreenshotTest(emulationSpec: DeviceEmulationSpec) {
    @get:Rule(order = 0) val disableAnimationsRule = DisableAnimationsRule()

    @get:Rule(order = 1)
    val screenshotRule =
        createComposeScreenshotTestRule(
            emulationSpec,
            WidgetPickerGoldenPathManager(getEmulatedDevicePathConfig(emulationSpec)),
            dynamicColorsVersion = DynamicColorsVersion.V1,
        )

    private val testData =
        ScreenshotTestData(
            screenWidth = emulationSpec.display.naturalWidth,
            screenHeight = emulationSpec.display.naturalHeight,
        )
    private val usersRepository = ScreenshotTestWidgetUsersRepository()
    private val widgetsRepository = ScreenshotTestWidgetsRepository(testData)
    private val widgetAppIconsRepository = ScreenshotTestWidgetAppIconsRepository(testData)
    private val createButtonProvider = CreateButtonProvider()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private val testComponent by lazy { DaggerScreenshotTestComponent.create() }

    private val isDesktop = emulationSpec.display == Displays.Desktop

    private fun createWidgetPickerComponent(): WidgetPickerComponent {
        return testComponent
            .widgetPickerComponentFactory()
            .build(
                widgetUsersRepository = usersRepository,
                widgetAppIconsRepository = widgetAppIconsRepository,
                widgetsRepository = widgetsRepository,
                createButtonProvider = createButtonProvider,
                widgetHostInfo =
                    if (isDesktop) {
                        WidgetHostInfo().copy(closeBehavior = CloseBehavior.CLOSE_BUTTON)
                    } else {
                        WidgetHostInfo()
                    },
                backgroundContext = testDispatcher,
            )
    }

    @Test
    fun pinAppCatalog() = testScope.runTest {
        val testApp = testData.widgetApps().first { it.widgets.size == 1 }
        val testAppId = testApp.id
        val testWidget = testApp.widgets[0]
        val widgetPickerComponent = createWidgetPickerComponent()
        screenshotRule.screenshotTest(
            goldenIdentifier = "pinAppCatalog",
            beforeScreenshot = {
                advanceUntilIdle()
                runCurrent()
            },
        ) {
            WidgetPickerTheme {
                widgetPickerComponent
                    .getPinAppWidgetCatalog()
                    .Content(
                        widgetAppId = testAppId,
                        eventListeners = NoOpEventListener,
                        cuiReporter = NoOpWidgetPickerCuiReporter(),
                        previewOverridesProvider = {
                            mapOf(testWidget.id to createBitmapPreview(testWidget.sizeInfo))
                        },
                    )
            }
        }
    }

    companion object {
        private val NoOpEventListener =
            object : WidgetPickerEventListeners {
                override fun onClose() {}

                override fun onWidgetInteraction(widgetInteractionInfo: WidgetInteractionInfo) {}
            }

        @Parameters(name = "{0}")
        @JvmStatic
        fun getTestSpecs(): List<DeviceEmulationSpec> {
            return DeviceEmulationSpec.forDisplays(
                Displays.Phone,
                Displays.FoldableInner,
                Displays.Tablet,
                isDarkTheme = false,
            ) + DeviceEmulationSpec.DesktopMinimal
        }
    }
}
