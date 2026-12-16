/*
 * Copyright (C) 2026 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.android.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.launcher3.model.data

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS_PREDICTION
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_DESKTOP
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_SETTINGS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_SHORTCUTS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_TASKSWITCHER
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_WALLPAPERS
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_WIDGETS_TRAY
import com.android.launcher3.LauncherSettings.Favorites.EXTENDED_CONTAINERS
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.logger.LauncherAtomExtensions.ExtendedContainers
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.SettingsCache
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit

@SmallTest
@RunWith(AndroidJUnit4::class)
@MutatedComponent(target = LauncherAppComponent::class)
class ItemInfoTest {

    @get:Rule val app = SandboxApplication()
    @get:Rule val mock = MockitoJUnit.rule()

    @BindValue @Mock lateinit var settingsCache: SettingsCache

    @Before
    fun setup() {
        app.initDaggerComponent(this.mutatedComponentBuilder())
    }

    @Test
    fun buildProto_withPredictedContainerInfo_hotseat_setsPredictedHotseatContainer() {
        val itemInfo = ItemInfo()
        itemInfo.screenId = 5
        val predictedContainerInfo = PredictedContainerInfo(CONTAINER_HOTSEAT_PREDICTION, listOf())

        val proto = itemInfo.buildProto(predictedContainerInfo, app)

        assertThat(proto.containerInfo.hasPredictedHotseatContainer()).isTrue()
        assertThat(proto.containerInfo.predictedHotseatContainer.index).isEqualTo(5)
    }

    @Test
    fun buildProto_withPredictedContainerInfo_allApps_setsPredictionContainer() {
        val itemInfo = ItemInfo()
        val predictedContainerInfo = PredictedContainerInfo(CONTAINER_ALL_APPS_PREDICTION, listOf())

        val proto = itemInfo.buildProto(predictedContainerInfo, app)

        assertThat(proto.containerInfo.hasPredictionContainer()).isTrue()
    }

    @Test
    fun buildProto_withFolderInfo_hotseat_setsFolderContainerWithHotseat() {
        val itemInfo = WorkspaceItemInfo()
        itemInfo.cellX = 1
        itemInfo.cellY = 2
        itemInfo.screenId = 3
        val folderInfo = FolderInfo()
        folderInfo.container = CONTAINER_HOTSEAT
        folderInfo.screenId = 4

        val proto = itemInfo.buildProto(folderInfo, app)

        assertThat(proto.containerInfo.hasFolder()).isTrue()
        assertThat(proto.containerInfo.folder.gridX).isEqualTo(1)
        assertThat(proto.containerInfo.folder.gridY).isEqualTo(2)
        assertThat(proto.containerInfo.folder.pageIndex).isEqualTo(3)
        assertThat(proto.containerInfo.folder.hasHotseat()).isTrue()
        assertThat(proto.containerInfo.folder.hotseat.index).isEqualTo(4)
    }

    @Test
    fun buildProto_withFolderInfo_desktop_setsFolderContainerWithWorkspace() {
        val itemInfo = WorkspaceItemInfo()
        itemInfo.cellX = 1
        itemInfo.cellY = 2
        itemInfo.screenId = 3
        val folderInfo = FolderInfo()
        folderInfo.container = CONTAINER_DESKTOP
        folderInfo.screenId = 4
        folderInfo.cellX = 5
        folderInfo.cellY = 6

        val proto = itemInfo.buildProto(folderInfo, app)

        assertThat(proto.containerInfo.hasFolder()).isTrue()
        assertThat(proto.containerInfo.folder.gridX).isEqualTo(1)
        assertThat(proto.containerInfo.folder.gridY).isEqualTo(2)
        assertThat(proto.containerInfo.folder.pageIndex).isEqualTo(3)
        assertThat(proto.containerInfo.folder.hasWorkspace()).isTrue()
        assertThat(proto.containerInfo.folder.workspace.pageIndex).isEqualTo(4)
        assertThat(proto.containerInfo.folder.workspace.gridX).isEqualTo(5)
        assertThat(proto.containerInfo.folder.workspace.gridY).isEqualTo(6)
    }

    @Test
    fun buildProto_withNullCollectionInfo_hotseat_setsHotseatContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_HOTSEAT
        itemInfo.screenId = 5

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasHotseat()).isTrue()
        assertThat(proto.containerInfo.hotseat.index).isEqualTo(5)
    }

    @Test
    fun buildProto_withNullCollectionInfo_desktop_setsWorkspaceContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_DESKTOP
        itemInfo.screenId = 6
        itemInfo.cellX = 7
        itemInfo.cellY = 8

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasWorkspace()).isTrue()
        assertThat(proto.containerInfo.workspace.pageIndex).isEqualTo(6)
        assertThat(proto.containerInfo.workspace.gridX).isEqualTo(7)
        assertThat(proto.containerInfo.workspace.gridY).isEqualTo(8)
    }

    @Test
    fun buildProto_withNullCollectionInfo_allApps_setsAllAppsContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_ALL_APPS

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasAllAppsContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_widgetsTray_setsWidgetsContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_WIDGETS_TRAY

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasWidgetsContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_shortcuts_setsShortcutsContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_SHORTCUTS

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasShortcutsContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_settings_setsSettingsContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_SETTINGS

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasSettingsContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_taskSwitcher_setsTaskSwitcherContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_TASKSWITCHER

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasTaskSwitcherContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_wallpapers_setsWallpapersContainer() {
        val itemInfo = ItemInfo()
        itemInfo.container = CONTAINER_WALLPAPERS

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasWallpapersContainer()).isTrue()
    }

    @Test
    fun buildProto_withNullCollectionInfo_extendedContainer_setsExtendedContainers() {
        val itemInfo = ItemInfo()
        itemInfo.container = EXTENDED_CONTAINERS
        val extendedContainers = ExtendedContainers.getDefaultInstance()
        itemInfo.setExtendedContainers(extendedContainers)

        val proto = itemInfo.buildProto(null, app)

        assertThat(proto.containerInfo.hasExtendedContainers()).isTrue()
        assertThat(proto.containerInfo.extendedContainers).isEqualTo(extendedContainers)
    }
}
