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

package com.android.launcher3.integration.popup

import android.content.ComponentName
import android.content.Intent
import android.os.Process.myUserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.platform.test.rule.LimitDevicesRule
import android.platform.test.rule.SkipOnDeviceless
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.BubbleTextView
import com.android.launcher3.Flags
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherState
import com.android.launcher3.integration.util.LauncherActivityScenarioRule
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.popup.SystemShortcut
import com.android.launcher3.taskbar.TaskbarControllers
import com.android.launcher3.taskbar.overlay.TaskbarOverlayContext
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SkipOnDeviceless // Timing out
@SmallTest
@RunWith(AndroidJUnit4::class)
class PopupAddToHomeScreenTest {
    @get:Rule(order = 0) val limitDevicesRule = LimitDevicesRule()
    @get:Rule(order = 1) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 2) val launcherActivity = LauncherActivityScenarioRule<Launcher>()
    private val userHandle = myUserHandle()
    private val appPackage = "appPackage"
    private val componentName = ComponentName(appPackage, "class")
    private val appIntent =
        Intent().apply {
            component = componentName
            setPackage(appPackage)
        }

    private val appItemInfo =
        WorkspaceItemInfo().apply {
            itemType = Favorites.ITEM_TYPE_APPLICATION
            container = Favorites.CONTAINER_ALL_APPS
            user = userHandle
            screenId = 0
            intent = appIntent
        }

    @Before
    fun setUp() {
        launcherActivity.executeOnLauncher { l: Launcher ->
            val container = l.workspace.getScreenWithId(0)
            container.removeAllViews()
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testAddToHomeScreenShortcut_flagDisabled() {
        runAddToHomeScreenTest()
    }

    @Test
    @EnableFlags(Flags.FLAG_ALL_APPS_SURFACE)
    fun testAddToHomeScreenShortcut_flagEnabled() {
        runAddToHomeScreenTest()
    }

    private fun runAddToHomeScreenTest() {
        val coordinates = IntArray(2)

        // Transition to ALL_APPS first.
        launcherActivity.executeOnLauncher { l: Launcher ->
            l.stateManager.goToState(LauncherState.ALL_APPS, false /* animate */)
        }

        launcherActivity.executeOnLauncher { l: Launcher ->
            // Verify we are in ALL_APPS
            assert(l.stateManager.state == LauncherState.ALL_APPS)

            // Verify All Apps overlay is showing (if flag is enabled)
            if (Flags.allAppsSurface()) {
                assert(isAllAppsOverlayShowing(l))
            }

            // Find where we'll be adding the app.
            val container = l.workspace.getScreenWithId(0)
            container.findCellForSpan(coordinates, 1, 1)

            // Add to home screen.
            val appView = BubbleTextView(l)
            appView.tag = appItemInfo
            val systemShortcut: SystemShortcut<*>? =
                SystemShortcut.ADD_TO_HOME_SCREEN.getShortcut(l, appItemInfo, appView)
            systemShortcut?.onClick(appView)
        }

        val itemInfo =
            launcherActivity.waitAndGet("Item was never added to workspace") { launcher ->
                val container = launcher.workspace.getScreenWithId(0)
                container.getChildAt(coordinates[0], coordinates[1])?.tag as? ItemInfo
            }

        launcherActivity.executeOnLauncher { l: Launcher ->
            // Verify we added item to home screen.
            assert(itemInfo.targetComponent == appItemInfo.targetComponent)

            // Verify we transitioned back to NORMAL.
            assert(l.stateManager.state == LauncherState.NORMAL)

            // Verify All Apps overlay is NOT showing anymore.
            assert(!isAllAppsOverlayShowing(l))

            // Clean-up.
            val container = l.workspace.getScreenWithId(0)
            container.removeAllViews()
        }
    }

    private fun isAllAppsOverlayShowing(launcher: Launcher): Boolean {
        val interactor = launcher.taskbarInteractor ?: return false
        val uiController = getValue(interactor, "taskbarUIController") ?: return false
        val controllers =
            getValue(uiController, "mControllers") as? TaskbarControllers ?: return false
        val overlayController = controllers.taskbarOverlayController ?: return false
        val overlayContext =
            getValue(overlayController, "mOverlayContext") as? TaskbarOverlayContext
        return overlayContext != null &&
            AbstractFloatingView.hasAnyView(
                overlayContext,
                AbstractFloatingView.TYPE_TASKBAR_ALL_APPS,
            )
    }

    private fun getValue(obj: Any, fieldName: String): Any? {
        var clazz: Class<*>? = obj::class.java
        while (clazz != null) {
            try {
                val field = clazz.getDeclaredField(fieldName)
                field.isAccessible = true
                return field.get(obj)
            } catch (e: NoSuchFieldException) {
                clazz = clazz.superclass
            }
        }
        return null
    }
}
