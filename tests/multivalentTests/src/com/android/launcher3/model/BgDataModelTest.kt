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
package com.android.launcher3.model

import android.content.Context
import android.content.pm.Flags
import android.os.UserHandle
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherSettings
import com.android.launcher3.logging.DumpManager
import com.android.launcher3.model.data.WorkspaceItemInfo
import com.android.launcher3.model.repository.HomeScreenRepository
import com.android.launcher3.util.DaggerSingletonTracker
import javax.inject.Provider
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.doNothing
import org.mockito.Mockito.mock
import org.mockito.Mockito.spy
import org.mockito.Mockito.times
import org.mockito.Mockito.verify

@SmallTest
@RunWith(AndroidJUnit4::class)
class BgDataModelTest {

    @get:Rule val setFlagsRule = SetFlagsRule()

    private lateinit var context: Context
    private lateinit var bgDataModel: BgDataModel
    private lateinit var repoProvider: Provider<HomeScreenRepository>
    private lateinit var repo: HomeScreenRepository
    private lateinit var dumpManager: DumpManager
    private lateinit var lifeCycle: DaggerSingletonTracker
    private lateinit var widgetsModel: WidgetsModel

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        repo = mock(HomeScreenRepository::class.java)
        repoProvider = Provider { repo }
        dumpManager = mock(DumpManager::class.java)
        lifeCycle = mock(DaggerSingletonTracker::class.java)
        widgetsModel = mock(WidgetsModel::class.java)

        bgDataModel = spy(BgDataModel(widgetsModel, repoProvider, dumpManager, lifeCycle))
        doNothing().`when`(bgDataModel).updateShortcutPinnedState(context, UserHandle.of(0))
        doNothing().`when`(bgDataModel).updateShortcutPinnedState(context, UserHandle.of(1))
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_PENDING_RESTORE_SHORTCUT_SYNC_SUPPRESSION)
    fun removeItems_flagEnabled_updatesShortcuts() {

        val item1 =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                user = UserHandle.of(0)
            }
        val item2 =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                user = UserHandle.of(1)
            }

        bgDataModel.removeItems(
            context,
            listOf(item1, item2),
            BgDataModel.ModificationSource.ModelTask,
        )

        // It should update shortcut pinned state only for the user whose shortcut was removed
        verify(bgDataModel, times(1)).updateShortcutPinnedState(context, UserHandle.of(0))
        verify(bgDataModel, times(0)).updateShortcutPinnedState(context, UserHandle.of(1))
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_PENDING_RESTORE_SHORTCUT_SYNC_SUPPRESSION)
    fun removeItems_flagDisabled_hasShortcuts_uiSurface_updatesShortcuts() {

        val item1 =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                user = UserHandle.of(0)
            }

        bgDataModel.removeItems(
            context,
            listOf(item1),
            BgDataModel.ModificationSource.UISurface(
                mock(com.android.launcher3.views.ActivityContext::class.java)
            ),
        )

        verify(bgDataModel, times(1)).updateShortcutPinnedState(context, UserHandle.of(0))
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_PENDING_RESTORE_SHORTCUT_SYNC_SUPPRESSION)
    fun removeItems_flagDisabled_noShortcuts_uiSurface_doesNotUpdateShortcuts() {

        val item1 =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
                user = UserHandle.of(0)
            }

        bgDataModel.removeItems(
            context,
            listOf(item1),
            BgDataModel.ModificationSource.UISurface(
                mock(com.android.launcher3.views.ActivityContext::class.java)
            ),
        )

        verify(bgDataModel, times(0)).updateShortcutPinnedState(context, UserHandle.of(0))
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_PENDING_RESTORE_SHORTCUT_SYNC_SUPPRESSION)
    fun removeItems_flagDisabled_hasShortcuts_system_doesNotUpdateShortcuts() {

        val item1 =
            WorkspaceItemInfo().apply {
                itemType = LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT
                user = UserHandle.of(0)
            }

        bgDataModel.removeItems(context, listOf(item1), BgDataModel.ModificationSource.ModelTask)

        verify(bgDataModel, times(0)).updateShortcutPinnedState(context, UserHandle.of(0))
    }
}
