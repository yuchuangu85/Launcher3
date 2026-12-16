/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.launcher3.taskbar.rules

import android.hardware.display.DisplayManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.taskbar.rules.TaskbarWindowSandboxContext.PhoneMode
import com.android.launcher3.util.LauncherMultivalentJUnit.Companion.isRunningInRobolectric
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.TruthJUnit.assume
import org.junit.Assert.assertThrows
import org.junit.AssumptionViolatedException
import org.junit.Test
import org.junit.runner.Description
import org.junit.runner.RunWith
import org.junit.runners.model.Statement

@RunWith(AndroidJUnit4::class)
class TaskbarWindowSandboxContextTest {

    @Test
    fun testDefaultDisplay_isVirtualDisplay() {
        onSetup {
            val displayManager = checkNotNull(getSystemService(DisplayManager::class.java))
            assertThat(displayManager.displays.size).isEqualTo(1)
            assertThat(displayManager.displays[0].displayId).isEqualTo(displayId)
        }
    }

    @Test
    fun testIsTaskbarPresent_tabletEmulation_isTrue() {
        assume().that(isRunningInRobolectric).isTrue()
        val tabletRule = TaskbarWindowSandboxContext.create("pixelTablet2023")

        onSetup(tabletRule, TabletTest::class.java) {
            val isTaskbarPresent =
                base.appComponent.idp
                    .getDeviceProfile(base)
                    .deviceProperties
                    .taskbarConfiguration
                    .isTaskbarPresent
            assertThat(isTaskbarPresent).isTrue()
        }
    }

    @Test
    fun testIsTaskbarPresent_phoneEmulation_isFalse() {
        assume().that(isRunningInRobolectric).isTrue()
        val phoneRule = TaskbarWindowSandboxContext.create("p8")

        onSetup(phoneRule, PhoneTest::class.java) {
            val isTaskbarPresent =
                base.appComponent.idp
                    .getDeviceProfile(phoneRule.base)
                    .deviceProperties
                    .taskbarConfiguration
                    .isTaskbarPresent
            assertThat(isTaskbarPresent).isFalse()
        }
    }

    @Test
    fun testAssumptionViolation_phoneTest_tabletEmulation_testSkipped() {
        assume().that(isRunningInRobolectric).isTrue()
        val tabletRule = TaskbarWindowSandboxContext.create("pixelTablet2023")

        assertThrows(AssumptionViolatedException::class.java) {
            onSetup(tabletRule, PhoneTest::class.java)
        }
    }

    @Test
    fun testAssumptionViolation_tabletTest_phoneEmulation_testSkipped() {
        assume().that(isRunningInRobolectric).isTrue()
        val phoneRule = TaskbarWindowSandboxContext.create("p8")

        assertThrows(AssumptionViolatedException::class.java) {
            onSetup(phoneRule, TabletTest::class.java)
        }
    }

    /** Executes [test] after the [testRule] setup phase completes. */
    private inline fun onSetup(
        testRule: TaskbarWindowSandboxContext = TaskbarWindowSandboxContext.create(),
        clazz: Class<*> = TabletTest::class.java,
        crossinline test: TaskbarWindowSandboxContext.() -> Unit = {},
    ) {
        testRule
            .apply(
                object : Statement() {
                    override fun evaluate() = test(testRule)
                },
                Description.createSuiteDescription(clazz),
            )
            .evaluate()
    }

    private companion object {
        class TabletTest

        @PhoneMode class PhoneTest
    }
}
