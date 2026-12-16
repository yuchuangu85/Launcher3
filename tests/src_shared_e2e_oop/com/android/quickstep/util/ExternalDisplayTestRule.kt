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

package com.android.quickstep.util

import android.platform.test.rule.TestWatcher
import android.view.Display.DEFAULT_DISPLAY
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.desktop.DesktopStateProvider.getDesktopState
import kotlin.annotation.AnnotationRetention.RUNTIME
import kotlin.annotation.AnnotationTarget.FUNCTION
import org.junit.Assume.assumeTrue
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import platform.test.desktop.SimulatedConnectedDisplayTestRule

/**
 * A [TestRule] that enables running a test case on both a simulated external display.
 *
 * If a test method is annotated with [ExternalDisplayTest], this rule will execute switch the test
 * display notifying the test via [OnTestDisplayChangeListener] and then run the test.
 *
 * This rule also resets the test display to default display after each external display test.
 */
class ExternalDisplayTestRule(
    private val onTestDisplayChangeListener: OnTestDisplayChangeListener
) : TestRule {
    private val simulatedConnectedDisplayTestRule = SimulatedConnectedDisplayTestRule()
    private val ruleChain: RuleChain =
        RuleChain.outerRule(simulatedConnectedDisplayTestRule)
            .around(ExternalDisplayTestExecutionRule(::switchTestDisplay, ::setupExternalDisplay))

    override fun apply(base: Statement, description: Description): Statement =
        ruleChain.apply(base, description)

    private fun switchTestDisplay(displayId: Int) {
        if (displayId != DEFAULT_DISPLAY) {
            assumeTrue(
                "Cannot enter desktop mode for external display test. Skipping test.",
                getInstrumentation().targetContext.getDesktopState().canEnterDesktopMode,
            )
        }
        onTestDisplayChangeListener.onTestDisplayChanged(displayId)
    }

    private fun setupExternalDisplay() = simulatedConnectedDisplayTestRule.setupTestDisplay()
}

fun interface OnTestDisplayChangeListener {
    fun onTestDisplayChanged(displayId: Int)
}

/** Annotation for Launcher TAPL Tests that should also run on an external display */
@Retention(RUNTIME) @Target(FUNCTION) annotation class ExternalDisplayTest

private class ExternalDisplayTestExecutionRule(
    private val switchTestDisplay: (Int) -> Unit,
    private val setupExternalDisplay: () -> Int,
) : TestWatcher() {
    override fun starting(description: Description?) {
        super.starting(description)
        val isExternalDisplayTest =
            description?.getAnnotation(ExternalDisplayTest::class.java) != null
        if (isExternalDisplayTest) {
            val externalDisplayId = setupExternalDisplay()
            switchTestDisplay(externalDisplayId)
        }
    }

    override fun finished(description: Description?) {
        super.finished(description)
        switchTestDisplay(DEFAULT_DISPLAY)
    }
}
