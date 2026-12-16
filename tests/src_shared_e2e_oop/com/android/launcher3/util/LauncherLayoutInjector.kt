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

package com.android.launcher3.util

import android.Manifest
import android.app.blob.BlobHandle
import android.app.blob.BlobStoreManager
import android.content.Context
import android.os.AsyncTask
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.LauncherSettings
import java.lang.AutoCloseable
import java.security.MessageDigest
import java.util.concurrent.CountDownLatch

object LauncherLayoutInjector {

    /**
     * Sets the default layout for Launcher and returns an object which can be used to clear the
     * data
     */
    @JvmStatic
    fun setLauncherDefaultLayout(
        context: Context,
        layoutBuilder: LauncherLayoutBuilder,
    ): AutoCloseable {
        val data = layoutBuilder.build().toByteArray()
        val digest = MessageDigest.getInstance("SHA-256").digest(data)

        val handle =
            BlobHandle.createWithSha256(
                digest,
                LauncherSettings.Settings.LAYOUT_DIGEST_LABEL,
                0,
                LauncherSettings.Settings.LAYOUT_DIGEST_TAG,
            )
        val blobManager = context.getSystemService(BlobStoreManager::class.java)!!
        val sessionId = blobManager.createSession(handle)
        val wait = CountDownLatch(1)
        blobManager.openSession(sessionId).use { session ->
            ParcelFileDescriptor.AutoCloseOutputStream(session.openWrite(0, -1)).use { out ->
                out.write(data)
            }
            session.allowPublicAccess()
            session.commit(AsyncTask.THREAD_POOL_EXECUTOR) { wait.countDown() }
        }
        InstrumentationRegistry.getInstrumentation()
            .uiAutomation
            .adoptShellPermissionIdentity(Manifest.permission.WRITE_SECURE_SETTINGS)
        Settings.Secure.putString(
            context.contentResolver,
            LauncherSettings.Settings.LAYOUT_PROVIDER_KEY,
            LauncherSettings.Settings.createBlobProviderKey(digest),
        )
        wait.await()
        return AutoCloseable {
            Settings.Secure.putString(
                context.contentResolver,
                LauncherSettings.Settings.LAYOUT_PROVIDER_KEY,
                null,
            )
        }
    }
}
