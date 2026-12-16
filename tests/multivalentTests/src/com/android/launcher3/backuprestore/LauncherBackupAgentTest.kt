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

package com.android.launcher3.backuprestore

import android.content.Context
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.LauncherBackupAgent
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.util.SandboxApplication
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Unit tests for [LauncherBackupAgent]. */
@SmallTest
@RunWith(AndroidJUnit4::class)
class LauncherBackupAgentTest {

    @get:Rule val context = SandboxApplication()

    private lateinit var backupAgent: TestLauncherBackupAgent

    @Before
    fun setup() {
        backupAgent = TestLauncherBackupAgent(context)
    }

    @After
    fun tearDown() {
        val launcherPrefs = LauncherPrefs.get(context)
        launcherPrefs.backedUpPrefs.let { prefs ->
            val editor = prefs.edit()
            prefs.all.keys.forEach { key -> editor.remove(key) }
            editor.commit()
        }
        launcherPrefs.devicePrefs.let { prefs ->
            val editor = prefs.edit()
            prefs.all.keys.forEach { key -> editor.remove(key) }
            editor.commit()
        }
    }

    @Test
    fun onRestore_capturesDeferredAsFalse_whenUserSetupCompleteIsZero() {
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 0)

        // Trigger restore initiation when setup is incomplete (normal restore during SUW)
        backupAgent.onRestore(null, 0, null)

        // Simulate setup completing before onRestoreFinished is called
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 1)

        backupAgent.onRestoreFinished()

        val restoreStateManager = RestoreStateManager(LauncherPrefs.get(context))
        assertThat(restoreStateManager.isPending()).isTrue()
        assertThat(restoreStateManager.isDeferred()).isFalse()
    }

    @Test
    fun onRestoreFinished_capturesDeferredAsTrue_whenUserSetupCompleteIsOne() {
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 1)

        backupAgent.onRestoreFinished()

        val restoreStateManager = RestoreStateManager(LauncherPrefs.get(context))
        assertThat(restoreStateManager.isPending()).isTrue()
        assertThat(restoreStateManager.isDeferred()).isTrue()
    }

    @Test
    fun clearRestoreTiming_resetsCapturedStateAfterOnRestoreFinished() {
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 0)
        backupAgent.onRestore(null, 0, null)
        backupAgent.onRestoreFinished()

        assertThat(RestoreStateManager(LauncherPrefs.get(context)).isDeferred()).isFalse()

        // Now simulate a second restore session occurring later when setup is complete (1)
        Settings.Secure.putInt(context.contentResolver, Settings.Secure.USER_SETUP_COMPLETE, 1)
        backupAgent.onRestoreFinished()

        assertThat(RestoreStateManager(LauncherPrefs.get(context)).isDeferred()).isTrue()
    }

    private class TestLauncherBackupAgent(context: Context) : LauncherBackupAgent() {
        init {
            attachBaseContext(context)
        }
    }
}
