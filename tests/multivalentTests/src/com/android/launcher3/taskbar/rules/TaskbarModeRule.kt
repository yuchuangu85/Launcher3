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

import android.app.UiAutomation
import android.view.Display.DEFAULT_DISPLAY
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.display.DisplayController
import com.android.launcher3.taskbar.TaskbarControllerTestUtil.runOnTaskbarUiThreadSync
import com.android.launcher3.taskbar.customization.TaskbarFeatureEvaluator
import com.android.launcher3.util.LauncherMultivalentJUnit.Companion.isRunningInRobolectric
import com.android.launcher3.util.NavigationMode
import com.android.launcher3.util.RoboApiWrapper.convertToSpy
import com.android.launcher3.util.TaskbarModeUtil
import com.android.launcher3.util.launcheremulator.TestWindowManagerProxy
import org.junit.rules.TestRule
import org.junit.runner.Description
import org.junit.runners.model.Statement
import org.mockito.kotlin.any
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mockingDetails
import org.mockito.kotlin.stub
import org.mockito.kotlin.whenever

/**
 * Allows tests to specify which Taskbar [Mode] to run under.
 *
 * [context] should match the test's target context, so that Dagger singleton instances are properly
 * sandboxed.
 *
 * Annotate tests with [TaskbarMode] to set a mode. If the annotation is omitted for any tests, this
 * rule is a no-op.
 *
 * Make sure this rule precedes any rules that depend on [DisplayController], or else the instance
 * might be inconsistent across the test lifecycle.
 */
class TaskbarModeRule(private val context: TaskbarWindowSandboxContext) : TestRule {
    /** The selected Taskbar mode. */
    enum class Mode(
        val isPinned: Boolean,
        val supportsTransitionToTransientTaskbar: Boolean,
        val isTransient: Boolean = false,
        val imeDrawsImeNavBar: Boolean = true,
        val navMode: NavigationMode = NavigationMode.NO_BUTTON,
        val showDesktopTaskbarForFreeformDisplay: Boolean = false,
    ) {
        TRANSIENT(
            isPinned = false,
            supportsTransitionToTransientTaskbar = true,
            isTransient = true,
        ),
        PINNED(isPinned = true, supportsTransitionToTransientTaskbar = true),
        THREE_BUTTONS(
            isPinned = false,
            supportsTransitionToTransientTaskbar = false,
            imeDrawsImeNavBar = false,
            navMode = NavigationMode.THREE_BUTTONS,
        ),
        DESKTOP_TASKBAR(
            isPinned = true,
            supportsTransitionToTransientTaskbar = false,
            showDesktopTaskbarForFreeformDisplay = true,
        ),
    }

    /** Overrides Taskbar [mode] for a test. */
    @Retention(AnnotationRetention.RUNTIME)
    @Target(AnnotationTarget.FUNCTION)
    annotation class TaskbarMode(val mode: Mode)

    override fun apply(base: Statement, description: Description): Statement {
        val taskbarMode = description.getAnnotation(TaskbarMode::class.java) ?: return base

        return object : Statement() {
            override fun evaluate() {
                val mode = taskbarMode.mode

                runOnTaskbarUiThreadSync {
                    TaskbarModeUtil.INSTANCE[context]?.stub {
                        doReturn(mode.isPinned).whenever(it).isPinned(any())
                        doReturn(mode.isTransient).whenever(it).isTransient(any())
                    }

                    TaskbarFeatureEvaluator.INSTANCE[context][context.displayId]?.stub {
                        doReturn(mode.isPinned).whenever(it).isPinned
                        doReturn(mode.isTransient).whenever(it).isTransient
                        doReturn(!mode.isTransient).whenever(it).isPersistent
                        doReturn(mode.supportsTransitionToTransientTaskbar)
                            .whenever(it)
                            .supportsTransitionToTransientTaskbar
                        doReturn(mode.imeDrawsImeNavBar).whenever(it).imeDrawsImeNavBar
                    }
                }

                var originalNavMode = NavigationMode.NO_BUTTON
                runOnTaskbarUiThreadSync {
                    val navMode = mode.navMode

                    originalNavMode = DisplayController.getNavigationMode(context)
                    setNavigationModeOverlay(navMode)

                    val wmProxy = context.appComponent.wmProxy
                    if (wmProxy is TestWindowManagerProxy) {
                        wmProxy.setNavigationMode(navMode)
                        wmProxy.setShowDesktopTaskbarForFreeformDisplay(
                            mode.showDesktopTaskbarForFreeformDisplay
                        )
                    } else {
                        if (!mockingDetails(wmProxy).run { isMock || isSpy }) {
                            wmProxy.convertToSpy()
                        }
                        doReturn(navMode).whenever(wmProxy).getNavigationMode(any())
                        doReturn(mode.showDesktopTaskbarForFreeformDisplay)
                            .whenever(wmProxy)
                            .showDesktopTaskbarForFreeformDisplay(any())
                    }
                    context.appComponent.displayController.notifyConfigChange(DEFAULT_DISPLAY)
                    val displayId = context.displayId
                    if (displayId != DEFAULT_DISPLAY) {
                        context.appComponent.displayController.notifyConfigChange(displayId)
                    }
                }

                try {
                    base.evaluate()
                } finally {
                    runOnTaskbarUiThreadSync {
                        // Restore the original navigation mode to prevent polluting subsequent
                        // tests
                        setNavigationModeOverlay(originalNavMode)
                    }
                }
            }
        }
    }

    private fun setNavigationModeOverlay(navMode: NavigationMode) {
        if (!isRunningInRobolectric) {
            val gesturalOverlay = "com.android.internal.systemui.navbar.gestural"
            val threeButtonOverlay = "com.android.internal.systemui.navbar.threebutton"
            val uiAutomation = InstrumentationRegistry.getInstrumentation().uiAutomation

            if (navMode == NavigationMode.NO_BUTTON) {
                runCommand("cmd overlay disable $threeButtonOverlay", uiAutomation)
                runCommand("cmd overlay enable $gesturalOverlay", uiAutomation)
            } else {
                runCommand("cmd overlay disable $gesturalOverlay", uiAutomation)
                runCommand("cmd overlay enable $threeButtonOverlay", uiAutomation)
            }
            runCommand("am wait-for-broadcast-barrier", uiAutomation)
        }
    }

    private fun runCommand(command: String, automation: UiAutomation) {
        android.os.ParcelFileDescriptor.AutoCloseInputStream(
                automation.executeShellCommand("am wait-for-broadcast-barrier")
            )
            .readBytes()
    }
}
