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
package com.android.launcher3.provider

import androidx.test.core.app.ApplicationProvider.getApplicationContext
import androidx.test.platform.app.InstrumentationRegistry.getInstrumentation
import com.android.launcher3.FakeLauncherPrefs
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify

@RunWith(LauncherMultivalentJUnit::class)
class RestoreStateManagerTest {

    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @Mock lateinit var lifeCycle: DaggerSingletonTracker

    private lateinit var launcherPrefs: FakeLauncherPrefs
    private lateinit var restoreStateManager: RestoreStateManager

    @Before
    fun setup() {
        launcherPrefs = FakeLauncherPrefs(getApplicationContext(), lifeCycle)
        restoreStateManager = RestoreStateManager(launcherPrefs)
    }

    @Test
    fun isPending_returnsFalse_whenFlagNotSet() {
        assertThat(restoreStateManager.isPending()).isFalse()
    }

    @Test
    fun isPending_returnsTrue_whenFlagSet() {
        launcherPrefs.put(LauncherPrefs.RESTORE_DEVICE, InvariantDeviceProfile.TYPE_PHONE)
        assertThat(restoreStateManager.isPending()).isTrue()
    }

    @Test
    fun isRestoredDeviceMultiDisplay_returnsTrue_whenMultiDisplay() {
        launcherPrefs.put(LauncherPrefs.RESTORE_DEVICE, InvariantDeviceProfile.TYPE_MULTI_DISPLAY)
        assertThat(restoreStateManager.isRestoredDeviceMultiDisplay()).isTrue()
    }

    @Test
    fun isRestoredDeviceMultiDisplay_returnsFalse_whenNotMultiDisplay() {
        launcherPrefs.put(LauncherPrefs.RESTORE_DEVICE, InvariantDeviceProfile.TYPE_PHONE)
        assertThat(restoreStateManager.isRestoredDeviceMultiDisplay()).isFalse()
    }

    @Test
    fun removeRestoreFlag_removesFlag() {
        launcherPrefs.put(LauncherPrefs.RESTORE_DEVICE, InvariantDeviceProfile.TYPE_PHONE)
        restoreStateManager.removeRestoreFlag()
        assertThat(restoreStateManager.isPending()).isFalse()
    }

    @Test
    fun removeRestoreFlagSync_removesFlag() {
        launcherPrefs.put(LauncherPrefs.RESTORE_DEVICE, InvariantDeviceProfile.TYPE_PHONE)
        restoreStateManager.removeRestoreFlagSync()
        assertThat(restoreStateManager.isPending()).isFalse()
    }

    @Test
    fun hasPendingAppWidgetIdMapping_returnsTrue_whenBothFlagsSet() {
        launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
        launcherPrefs.put(LauncherPrefs.OLD_APP_WIDGET_IDS, "3,4")
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isTrue()
    }

    @Test
    fun hasPendingAppWidgetIdMapping_returnsFalse_whenOneFlagSet() {
        launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
        assertThat(restoreStateManager.hasPendingAppWidgetIdMapping()).isFalse()
    }

    @Test
    fun getAppWidgetIds_returnsCorrectArray() {
        launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
        assertThat(restoreStateManager.getAppWidgetIds()).isEqualTo(intArrayOf(1, 2))
    }

    @Test
    fun getOldAppWidgetIds_returnsCorrectArray() {
        launcherPrefs.put(LauncherPrefs.OLD_APP_WIDGET_IDS, "3,4")
        assertThat(restoreStateManager.getOldAppWidgetIds()).isEqualTo(intArrayOf(3, 4))
    }

    @Test
    fun removeAppWidgetIdMapping_removesBothFlags() {
        launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
        launcherPrefs.put(LauncherPrefs.OLD_APP_WIDGET_IDS, "3,4")
        restoreStateManager.removeAppWidgetIdMapping()
        assertThat(launcherPrefs.has(LauncherPrefs.APP_WIDGET_IDS)).isFalse()
        assertThat(launcherPrefs.has(LauncherPrefs.OLD_APP_WIDGET_IDS)).isFalse()
    }

    @Test
    fun addOnAppWidgetIdMappingCallback_notifiesCallbackWhenAppWidgetIdsChange() {
        val callback: Runnable = mock()
        val closeable = restoreStateManager.addOnAppWidgetIdMappingCallback(callback)

        getInstrumentation().runOnMainSync {
            launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
        }

        verify(callback).run()
        closeable.close()
    }

    @Test
    fun addOnAppWidgetIdMappingCallback_notifiesCallbackWhenOldAppWidgetIdsChange() {
        val callback: Runnable = mock()
        val closeable = restoreStateManager.addOnAppWidgetIdMappingCallback(callback)

        getInstrumentation().runOnMainSync {
            launcherPrefs.put(LauncherPrefs.OLD_APP_WIDGET_IDS, "3,4")
        }

        verify(callback).run()
        closeable.close()
    }

    @Test
    fun addOnAppWidgetIdMappingCallback_closeableUnregistersListener() {
        val callback: Runnable = mock()
        val closeable = restoreStateManager.addOnAppWidgetIdMappingCallback(callback)
        closeable.close()

        getInstrumentation().runOnMainSync {
            launcherPrefs.put(LauncherPrefs.APP_WIDGET_IDS, "1,2")
            launcherPrefs.put(LauncherPrefs.OLD_APP_WIDGET_IDS, "3,4")
        }

        verify(callback, never()).run()
    }
}
