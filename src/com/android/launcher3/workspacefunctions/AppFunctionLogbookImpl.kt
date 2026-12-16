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

package com.android.launcher3.workspacefunctions

import android.util.Log
import com.android.launcher3.BuildConfig
import com.android.launcher3.appfunctions.debug.AppFunctionLogbook
import com.android.launcher3.appfunctions.debug.AppFunctionTraceId
import com.android.launcher3.logging.DumpManager
import java.io.PrintWriter
import java.util.Collections
import javax.inject.Inject
import kotlin.coroutines.coroutineContext

/** Implementation of [AppFunctionLogbook] that provides in-memory ring buffer for debugging. */
@WorkspaceFunctionsSingletonScope
class AppFunctionLogbookImpl @Inject constructor() :
    AppFunctionLogbook, DumpManager.LauncherDumpable {

    private val logEntries = Collections.synchronizedList(mutableListOf<LogEntry>())
    private val bufferSize = 100

    data class LogEntry(
        val timestamp: Long,
        val traceId: String,
        val component: String,
        val message: String,
    )

    override suspend fun log(component: String, message: String) {
        val traceId = coroutineContext[AppFunctionTraceId]?.id ?: "no-trace-id"
        val entry = LogEntry(System.currentTimeMillis(), traceId, component, message)

        synchronized(logEntries) {
            logEntries.add(entry)
            if (logEntries.size > bufferSize) {
                logEntries.removeAt(0)
            }
        }

        if (BuildConfig.IS_DEBUG_DEVICE) {
            Log.d("AppFunctionLog", "[$traceId] [$component] $message")
        }
    }

    override fun dump(prefix: String, writer: PrintWriter, args: Array<String>?) {
        writer.println("${prefix} | AppFunctionLogbook History:")
        val currentEntries = synchronized(logEntries) { logEntries.toList() }
        currentEntries.forEach { entry ->
            writer.println(
                "${prefix} [${entry.traceId}] [${entry.timestamp}] [${entry.component}] ${entry.message}"
            )
        }
    }
}
