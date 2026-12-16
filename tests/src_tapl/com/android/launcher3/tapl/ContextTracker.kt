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

package com.android.launcher3.tapl

import android.os.Trace
import android.util.Log
import com.android.launcher3.tapl.LauncherInstrumentation.Closable

internal class ContextTracker {
    private val diagnosticContext = ArrayDeque<String>()

    fun addContextLayer(context: String): Closable {
        diagnosticContext.addLast(context)
        Log.d(TAG, "Entering context: $context")
        Trace.beginSection("Context: $context")
        return Closable {
            Trace.endSection()
            Log.d(TAG, "Leaving context: $context")
            diagnosticContext.removeLast()
        }
    }

    fun getContextDescription(): String {
        return if (diagnosticContext.isEmpty()) "(no context)"
        else diagnosticContext.joinToString(",")
    }

    companion object {
        private const val TAG = "TaplContextTracker"
    }
}
