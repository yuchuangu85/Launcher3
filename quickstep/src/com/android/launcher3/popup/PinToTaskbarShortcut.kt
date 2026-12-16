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

package com.android.launcher3.popup

import android.view.View
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherSettings.Favorites
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION
import com.android.launcher3.R
import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.dagger.ActivityContextSingleton
import com.android.launcher3.dagger.DisplayId
import com.android.launcher3.display.DisplayController
import com.android.launcher3.model.BgDataModel.ModificationSource.ModelTask
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.model.data.ItemInfoWithIcon
import com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE
import com.android.launcher3.model.data.WorkspaceItemFactory
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.popup.SystemShortcut.Factory
import com.android.launcher3.statehandlers.DesktopVisibilityController
import com.android.launcher3.views.ActivityContext
import com.android.window.flags.Flags.enableOverflowButtonForTaskbarPinnedItems
import javax.inject.Inject
import kotlin.math.min

/**
 * A single menu item shortcut to allow users to pin an item to the taskbar and unpin an item from
 * the taskbar.
 */
@ActivityContextSingleton
class PinToTaskbarShortcut
@Inject
constructor(
    private val activity: ActivityContext,
    private val displayController: DisplayController,
    private val desktopVisibilityController: DesktopVisibilityController,
    @DisplayId private val displayId: Int,
    private val homeRepo: HomeScreenRepository,
    private val idp: InvariantDeviceProfile,
    private val modelWriterFactory: ModelWriterFactory,
) : Factory<ActivityContext>, PopupDataMapper {

    @VisibleForTesting
    fun evaluatePopupType(itemInfo: ItemInfo, allowRemoveInHotseat: Boolean = true): PopupType {
        if (
            displayController.getInfoForDisplay(displayId)?.showDesktopTaskbarForFreeformDisplay !=
                true && !desktopVisibilityController.isInDesktopMode(displayId)
        )
            return PopupType.NONE

        if (!canContainerHavePinContextMenu(itemInfo.container)) return PopupType.NONE
        if (allowRemoveInHotseat && itemInfo.container == CONTAINER_HOTSEAT) return PopupType.UNPIN
        val myKey = itemInfo.componentKey ?: return PopupType.NONE

        val hotseatItems =
            homeRepo.workspaceState.value.filter { it.container == CONTAINER_HOTSEAT }
        if (hotseatItems.any { it.componentKey == myKey }) return PopupType.UNPIN

        if (
            !enableOverflowButtonForTaskbarPinnedItems() &&
                hotseatItems.size >= activity.deviceProfile.hotseatProfile.numShownIcons
        )
            return PopupType.NONE

        if (itemInfo is ItemInfoWithIcon && itemInfo.runtimeStatusFlags.and(FLAG_NOT_PINNABLE) != 0)
            return PopupType.NONE

        return PopupType.PIN
    }

    private fun canContainerHavePinContextMenu(container: Int): Boolean {
        var mainContainer = container
        if (mainContainer > 0) {
            // If it is inside a folder, find where the folder is
            mainContainer = homeRepo.workspaceState.value[mainContainer]?.container ?: return false
        }
        if (mainContainer == CONTAINER_HOTSEAT_PREDICTION) return false

        return activity !is Launcher ||
            mainContainer == Favorites.CONTAINER_ALL_APPS ||
            mainContainer == Favorites.CONTAINER_ALL_APPS_PREDICTION ||
            mainContainer == Favorites.CONTAINER_DESKTOP
    }

    private fun handleItemUnpinned(itemInfo: ItemInfo) {
        var infoToUnpin = itemInfo
        // If the shortcut is not triggered from the taskbar, find the info in the taskbar to
        // unpin. Otherwise, directly unpin the info on the taskbar.
        if (itemInfo.container != CONTAINER_HOTSEAT) {
            val targetKey = itemInfo.componentKey ?: return
            infoToUnpin =
                homeRepo.workspaceState.value.find {
                    it.container == CONTAINER_HOTSEAT && it.componentKey == targetKey
                } ?: return
        }

        val modelWriter =
            modelWriterFactory.create(
                verifyChanges = false,
                cellPosMapper = CellPosMapper.DEFAULT,
                modificationSource = ModelTask,
                owner = null,
            )
        modelWriter.deleteItemFromDatabase(infoToUnpin, "item unpinned through long-press menu")
        activity.dragLayer?.announceForAccessibility(
            activity.asContext().getString(R.string.app_removed_from_taskbar)
        )
    }

    private fun handleItemPinned(itemInfo: ItemInfo) {
        val hotseatItems =
            homeRepo.workspaceState.value.filter { it.container == CONTAINER_HOTSEAT }

        val maxItems = idp.numDatabaseHotseatIcons
        if (hotseatItems.size >= maxItems) {
            Toast.makeText(activity.asContext(), R.string.no_room_in_taskbar, Toast.LENGTH_SHORT)
                .show()
            return
        }

        val newInfo =
            when (itemInfo) {
                is WorkspaceItemFactory -> itemInfo.makeWorkspaceItem(activity.asContext())
                is WorkspaceItemInfo -> itemInfo.clone().apply { id = ItemInfo.NO_ID }
                else -> return
            }

        val modelWriter =
            modelWriterFactory.create(
                verifyChanges = false,
                cellPosMapper = CellPosMapper.DEFAULT,
                modificationSource = ModelTask,
                owner = null,
            )

        fun getTargetScreenId(): Int {
            val maxHotseatScreenIndex = hotseatItems.maxOfOrNull { it.screenId } ?: -1
            return min(maxHotseatScreenIndex + 1, maxItems - 1)
        }

        var targetScreenId = getTargetScreenId()
        if (
            hotseatItems.find { it.screenId == targetScreenId || it.cellX == targetScreenId } !=
                null
        ) {
            // Last space is filled, reorder items to make space
            hotseatItems
                .sortedBy { it.screenId }
                .forEachIndexed { index, item ->
                    if (item.screenId != index) {
                        modelWriter.moveItemInDatabase(
                            item,
                            container = CONTAINER_HOTSEAT,
                            screenId = index,
                            cellX = index,
                            cellY = 0,
                        )
                    }
                }
            targetScreenId = getTargetScreenId()
        }
        modelWriter.addOrMoveItemInDatabase(
            newInfo,
            container = CONTAINER_HOTSEAT,
            screenId = targetScreenId,
            cellX = targetScreenId,
            cellY = 0,
        )
        activity.dragLayer?.announceForAccessibility(
            activity.asContext().getString(R.string.app_added_to_taskbar)
        )
    }

    override fun getPopupDataByItemInfo(itemInfo: ItemInfo): List<PopupData>? =
        when (evaluatePopupType(itemInfo, allowRemoveInHotseat = false)) {
            PopupType.PIN ->
                listOf(
                    PopupData(
                        iconResId = R.drawable.ic_pin,
                        labelResId = R.string.add_to_taskbar,
                        category = PopupCategory.SYSTEM_SHORTCUT,
                        type = "pin_to_taskbar",
                    ) { _, _, _ ->
                        handleItemPinned(itemInfo)
                    }
                )
            PopupType.UNPIN ->
                listOf(
                    PopupData(
                        iconResId = R.drawable.ic_unpin,
                        labelResId = R.string.remove_from_taskbar,
                        category = PopupCategory.SYSTEM_SHORTCUT,
                        type = "pin_to_taskbar",
                    ) { _, _, _ ->
                        handleItemUnpinned(itemInfo)
                    }
                )
            else -> null
        }

    override fun getShortcut(
        context: ActivityContext,
        itemInfo: ItemInfo,
        originalView: View,
    ): SystemShortcut<ActivityContext>? =
        when (evaluatePopupType(itemInfo)) {
            PopupType.PIN ->
                object :
                    SystemShortcut<ActivityContext>(
                        R.drawable.ic_pin,
                        R.string.add_to_taskbar,
                        context,
                        itemInfo,
                        originalView,
                    ) {
                    override fun onClick(v: View?) {
                        handleItemPinned(itemInfo)
                        dismissTaskMenuView()
                    }
                }

            PopupType.UNPIN ->
                object :
                    SystemShortcut<ActivityContext>(
                        R.drawable.ic_unpin,
                        R.string.remove_from_taskbar,
                        context,
                        itemInfo,
                        originalView,
                    ) {
                    override fun onClick(v: View?) {
                        handleItemUnpinned(itemInfo)
                        dismissTaskMenuView()
                    }
                }
            PopupType.NONE -> null
        }

    enum class PopupType {
        NONE,
        PIN,
        UNPIN,
    }
}
