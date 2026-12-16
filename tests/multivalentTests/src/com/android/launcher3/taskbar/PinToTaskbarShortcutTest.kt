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

package com.android.launcher3.taskbar

import android.content.ComponentName
import android.content.Intent
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import android.view.View
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.LauncherSettings
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.model.data.AppInfo
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.popup.PinToTaskbarShortcut
import com.android.launcher3.popup.PinToTaskbarShortcut.PopupType
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.ModelTestExtensions.preloadModelData
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import com.android.launcher3.util.launcheremulator.TestWindowManagerProxy
import com.android.launcher3.util.window.WindowManagerProxy
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.window.flags.Flags.FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Tests for [PinToTaskbarShortcut]. */
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class PinToTaskbarShortcutTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val app = SandboxApplication()
    @get:Rule(order = 2) val activity = TestActivityContext(app)

    private val pinnedInfoList: List<ItemInfo>
        get() =
            app.appComponent.testableModelState.homeRepo.workspaceState.value
                .filter { it.id >= 0 }
                .toList()

    private val view: View by lazy { View(activity) }

    @BindValue
    val wmProxy: WindowManagerProxy =
        TestWindowManagerProxy(InstrumentationRegistry.getInstrumentation().targetContext).apply {
            setShowDesktopTaskbarForFreeformDisplay(true)
        }

    @Before
    fun setup() {
        app.initDaggerComponent(mutatedComponentBuilder())
    }

    @Test
    fun testUnpin_removesItem() {
        populatePinnedInfoList(0)
        assertThat(pinnedInfoList.size).isEqualTo(1)
        val shortcut = createShortcut(pinnedInfoList[0])!!

        shortcut.onClick(null)
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        assertThat(pinnedInfoList.size).isEqualTo(0)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS)
    fun testPin_noOverflow_pinsToEnd() {
        populatePinnedInfoList(0, 1, 2)
        assertThat(pinnedInfoList.size).isEqualTo(3)
        val newItemInfo = createItemInfoToPin()
        val shortcut = createShortcut(newItemInfo)!!

        TestUtil.runOnExecutorSync(activity.uiExecutor) { shortcut.onClick(null) }
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        assertThat(pinnedInfoList.size).isEqualTo(4)
        assertThat(pinnedInfoList[3].targetComponent).isEqualTo(newItemInfo.componentName)
    }

    @Test
    @DisableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS)
    fun testPin_noOverflow_compactsAndPinsToEnd() {
        val idp = app.appComponent.idp
        idp.numDatabaseHotseatIcons = 5
        // Create a list of pinned info where the last space has a pinned item.
        populatePinnedInfoList(0, 3, 4)
        val newItemInfo = createItemInfoToPin()
        val shortcut = createShortcut(newItemInfo)!!

        TestUtil.runOnExecutorSync(activity.uiExecutor) { shortcut.onClick(null) }
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        assertThat(pinnedInfoList.size).isEqualTo(4)
        assertThat(pinnedInfoList[3].targetComponent).isEqualTo(newItemInfo.componentName)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS)
    fun testPin_noOverflow_emptyTaskbar_pinsToIndex0() {
        val newItemInfo = createItemInfoToPin()
        val shortcut = createShortcut(newItemInfo)!!

        shortcut.onClick(null)
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        assertThat(pinnedInfoList.size).isEqualTo(1)
        assertThat(pinnedInfoList[0].targetComponent).isEqualTo(newItemInfo.componentName)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS)
    fun testPin_withOverflow_pinsToNextAvailableIndex() {
        val idp = app.appComponent.idp
        idp.numDatabaseHotseatIcons = 5
        populatePinnedInfoList(2, 4)
        val newItemInfo = createItemInfoToPin()
        val shortcut = createShortcut(newItemInfo)!!

        shortcut.onClick(null)
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        // The new item should be pinned to index 2, as it's the first available slot.
        assertThat(pinnedInfoList.size).isEqualTo(3)
        assertThat(pinnedInfoList[2].targetComponent).isEqualTo(newItemInfo.componentName)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_OVERFLOW_BUTTON_FOR_TASKBAR_PINNED_ITEMS)
    fun testPin_overflowLimit_showsToast() {
        // Fill the pinned list to the maximum capacity
        val idp = app.appComponent.idp
        idp.numDatabaseHotseatIcons = 5
        val positions = IntArray(5) { it }
        populatePinnedInfoList(*positions)
        assertThat(pinnedInfoList.size).isEqualTo(5)

        // Attempt to pin one more item
        val newItemInfo = createItemInfoToPin()
        val shortcut = createShortcut(newItemInfo)!!

        TestUtil.runOnExecutorSync(activity.uiExecutor) { shortcut.onClick(null) }
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        assertThat(pinnedInfoList.size).isEqualTo(5)
        assertThat(pinnedInfoList.contains(newItemInfo.makeWorkspaceItem(app))).isFalse()
    }

    @Test
    fun createPinShortcut_appAlreadyPinned_returnsUnpinShortcut() {
        val idp = app.appComponent.idp
        idp.numDatabaseHotseatIcons = 5

        populatePinnedInfoList(0, 1, 2)
        assertThat(
                activity.activityComponent.pinToTaskbarShortcut.evaluatePopupType(
                    createPinnedAppInfo(0)
                )
            )
            .isEqualTo(PopupType.UNPIN)
        assertThat(
                activity.activityComponent.pinToTaskbarShortcut.evaluatePopupType(
                    createPinnedAppInfo(1)
                )
            )
            .isEqualTo(PopupType.UNPIN)
        assertThat(
                activity.activityComponent.pinToTaskbarShortcut.evaluatePopupType(
                    createPinnedAppInfo(2)
                )
            )
            .isEqualTo(PopupType.UNPIN)
        assertThat(
                activity.activityComponent.pinToTaskbarShortcut.evaluatePopupType(
                    createPinnedAppInfo(3)
                )
            )
            .isEqualTo(PopupType.PIN)
    }

    @Test
    fun createPinShortcut_forAllAppsPredictedApp_returnsShortcut() {
        populatePinnedInfoList(0, 1, 2)

        val newItemInfo = createItemInfoToPin()
        newItemInfo.container = LauncherSettings.Favorites.CONTAINER_ALL_APPS_PREDICTION
        // Pin shortcut should be available for predicted All Apps items
        assertThat(createShortcut(newItemInfo)).isNotNull()
    }

    private fun createItemInfoToPin(): AppInfo {
        return AppInfo().apply {
            user = UserHandle.CURRENT
            container = CONTAINER_ALL_APPS
            componentName = ComponentName(app, "new.test.class")
            intent = Intent().setComponent(componentName)
        }
    }

    private fun createShortcut(itemInfo: ItemInfo) =
        activity.activityComponent.pinToTaskbarShortcut.getShortcut(activity, itemInfo, view)

    private fun populatePinnedInfoList(vararg positions: Int) {
        app.preloadModelData(
            *(positions
                .map {
                    createPinnedAppInfo(it).makeWorkspaceItem(app).apply {
                        id = it
                        screenId = it
                        container = CONTAINER_HOTSEAT
                        cellX = it
                    }
                }
                .toTypedArray())
        )
    }

    private fun createPinnedAppInfo(id: Int) =
        AppInfo().apply {
            componentName = ComponentName(app, "test.class.$id")
            intent = Intent().setComponent(componentName)
            container = CONTAINER_ALL_APPS
        }
}
