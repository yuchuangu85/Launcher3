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

package com.android.launcher3.allapps

import android.content.Context
import android.platform.test.annotations.EnableFlags
import android.view.LayoutInflater
import com.android.launcher3.Flags.FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.R
import com.android.launcher3.imagecomparison.ViewBasedImageTest
import com.android.launcher3.model.StringCache
import com.android.launcher3.util.TestActivityContext
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import platform.test.runner.parameterized.ParameterizedAndroidJunit4
import platform.test.runner.parameterized.Parameters
import platform.test.screenshot.DeviceEmulationSpec
import platform.test.screenshot.Displays

/** Screenshot tests for [WorkEduCard]. */
@RunWith(ParameterizedAndroidJunit4::class)
class WorkEduCardScreenshotTest(private val emulationSpec: DeviceEmulationSpec) :
    ViewBasedImageTest(emulationSpec) {

    companion object {
        @Parameters(name = "{0}")
        @JvmStatic
        fun getTestSpecs() =
            DeviceEmulationSpec.forDisplays(
                Displays.Desktop,
                isDarkTheme = true,
                isLandscape = true,
            ) +
                DeviceEmulationSpec.forDisplays(
                    Displays.Desktop,
                    isDarkTheme = false,
                    isLandscape = true,
                ) +
                DeviceEmulationSpec.forDisplays(
                    Displays.Phone,
                    isDarkTheme = true,
                    isLandscape = false,
                ) +
                DeviceEmulationSpec.forDisplays(
                    Displays.Phone,
                    isDarkTheme = false,
                    isLandscape = false,
                )
    }

    @Test
    @EnableFlags(FLAG_ENABLE_DESKTOP_WORK_PROFILE_EDUCATION_CARD)
    fun workEduCard_desktopLayout() {
        assumeTrue(
            "Desktop layout should only be tested on Desktop display spec",
            emulationSpec.display == Displays.Desktop,
        )
        screenshotRule.screenshotTest("desktop_layout") { context ->
            setupWorkEduCard(context, isDesktop = true)
        }
    }

    @Test
    fun workEduCard_defaultLayout() {
        assumeTrue(
            "Default layout should only be tested on Phone display spec",
            emulationSpec.display == Displays.Phone,
        )
        screenshotRule.screenshotTest("default_layout") { context ->
            setupWorkEduCard(context, isDesktop = false)
        }
    }

    private fun setupWorkEduCard(context: Context, isDesktop: Boolean): WorkEduCard {
        val launcherContext =
            object : TestActivityContext(context, themeResId = R.style.AppTheme) {
                override fun getStringCache(): StringCache = StringCache.fromContext(this)
            }
        val deviceType =
            if (isDesktop) InvariantDeviceProfile.TYPE_DESKTOP
            else InvariantDeviceProfile.TYPE_PHONE
        launcherContext.deviceProfile.inv.deviceType = deviceType
        InvariantDeviceProfile.INSTANCE.get(launcherContext).deviceType = deviceType

        val inflater = LayoutInflater.from(launcherContext)
        val layoutRes = if (isDesktop) R.layout.work_apps_edu_desktop else R.layout.work_apps_edu
        val card = inflater.inflate(layoutRes, null, false) as WorkEduCard
        card.updateStringFromCache()
        return card
    }
}
