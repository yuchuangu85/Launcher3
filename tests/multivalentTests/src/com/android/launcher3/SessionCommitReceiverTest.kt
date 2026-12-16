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

package com.android.launcher3

import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Process.myUserHandle
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.LauncherPrefs.Companion.ADD_NEW_APPS_TO_HOME
import com.android.launcher3.LauncherPrefs.Companion.PROMISE_ICON_IDS
import com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APPLICATION
import com.android.launcher3.model.ItemInstallQueue
import com.android.launcher3.model.ItemInstallQueue.FLAG_ACTIVITY_PAUSED
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.IntArray
import com.android.launcher3.util.LauncherModelHelper.TEST_PACKAGE
import com.android.launcher3.util.ModelTestExtensions.setEmptyModelLayout
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import com.google.common.truth.Truth.assertThat
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SessionCommitReceiverTest {

    @get:Rule val app = SandboxApplication().withModelDependency()
    @get:Rule val uiContext = TestActivityContext(app)

    private val installQueue: ItemInstallQueue
        get() = app.appComponent.itemInstallQueue

    @Before
    fun setup() {
        LauncherPrefs.get(app).putSync(Pair(ADD_NEW_APPS_TO_HOME, true))
    }

    @Test
    fun sessionCommit_addsIconToWorkspace_whenPromiseIconNotAlreadyAdded() {
        app.setEmptyModelLayout()
        assertThat(findAllIcons(TEST_PACKAGE)).isEmpty()

        val sessionInfo = PackageInstaller.SessionInfo().apply {
            sessionId = 1
            appPackageName = TEST_PACKAGE
            installerPackageName = app.packageName
            userId = myUserHandle().identifier
            appIcon = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            appLabel = "Test"
            installReason = PackageManager.INSTALL_REASON_USER
        }

        val intent = Intent(PackageInstaller.ACTION_SESSION_COMMITTED).apply {
            putExtra(Intent.EXTRA_USER, myUserHandle())
            putExtra(PackageInstaller.EXTRA_SESSION, sessionInfo)
        }

        val receiver = SessionCommitReceiver()
        receiver.onReceive(app, intent)

        // Allow receiver's onReceive MODEL_EXECUTOR task to processIntent and queue item
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        awaitTaskCompletion()

        assertThat(findAllIcons(TEST_PACKAGE)).hasSize(1)
    }

    @Test
    fun sessionCommit_addsIconToWorkspace_whenAlreadyAddedPromiseIconIsTrue() {
        app.setEmptyModelLayout()
        assertThat(findAllIcons(TEST_PACKAGE)).isEmpty()

        // Simulate promise icon already registered for sessionId 1
        val expectedIdString = IntArray().apply { add(1) }.toConcatString()
        LauncherPrefs.get(app).putSync(Pair(PROMISE_ICON_IDS, expectedIdString))

        val sessionInfo = PackageInstaller.SessionInfo().apply {
            sessionId = 1
            appPackageName = TEST_PACKAGE
            installerPackageName = app.packageName
            userId = myUserHandle().identifier
            appIcon = Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888)
            appLabel = "Test"
            installReason = PackageManager.INSTALL_REASON_USER
        }

        val intent = Intent(PackageInstaller.ACTION_SESSION_COMMITTED).apply {
            putExtra(Intent.EXTRA_USER, myUserHandle())
            putExtra(PackageInstaller.EXTRA_SESSION, sessionInfo)
        }

        val receiver = SessionCommitReceiver()
        receiver.onReceive(app, intent)

        // Allow receiver's onReceive MODEL_EXECUTOR task to processIntent
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}

        awaitTaskCompletion()

        assertThat(findAllIcons(TEST_PACKAGE)).hasSize(1)
    }

    private fun awaitTaskCompletion() {
        installQueue.setIconUISurface(uiContext)
        installQueue.resumeModelPush(FLAG_ACTIVITY_PAUSED)

        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MODEL_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
    }

    private fun findAllIcons(pkg: String) =
        app.appComponent.testableModelState.homeRepo.workspaceState.value.filter {
            it.itemType == ITEM_TYPE_APPLICATION && it.targetPackage == pkg
        }
}
