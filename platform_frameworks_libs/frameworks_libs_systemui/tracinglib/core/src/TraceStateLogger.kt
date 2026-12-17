/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.app.tracing

import android.os.Trace
import com.android.internal.dev.perfetto.sdk.PerfettoTrace
import com.android.internal.dev.perfetto.sdk.PerfettoTrack

/**
 * Utility class used to log state changes easily in a track with a custom name.
 *
 * Example of usage:
 * ```kotlin
 * class MyClass {
 *    val screenStateLogger = TraceStateLogger(PerfettoTrack.process("Screen state"))
 *
 *    fun onTurnedOn() { screenStateLogger.log("on") }
 *    fun onTurnedOff() { screenStateLogger.log("off") }
 * }
 * ```
 *
 * This creates a new slice in a perfetto trace only if the state is different than the previous
 * one.
 */
public class TraceStateLogger
@JvmOverloads
/**
 * Primary constructor for TraceStateLogger.
 *
 * @param track The [PerfettoTrack] to emit state changes on when category tracing is enabled.
 * @param logOnlyIfDifferent Whether to ignore consecutive duplicate state logs.
 * @param instantEvent Whether to log state changes as instant events on the track.
 * @param logcat Whether to mirror the state changes to Android logcat.
 * @param category The [PerfettoTrace.Category] to gate Perfetto SDK tracing.
 * @param explicitTrackName The pre-formatted legacy track name (e.g., "group##track"). If provided,
 *   it is used for legacy atrace fallback when the category is disabled. If null, legacy fallback
 *   is disabled.
 */
public constructor(
    private val track: PerfettoTrack?,
    private val logOnlyIfDifferent: Boolean = true,
    private val instantEvent: Boolean = true,
    private val logcat: Boolean = false,
    public val category: PerfettoTrace.Category? = TraceUtils.DEFAULT_CATEGORY,
    private val explicitTrackName: String? = null,
) {

    /** Deprecated constructor. Use the constructor that accepts [PerfettoTrack] instead. */
    @Deprecated(
        "Use the constructor that accepts PerfettoTrack instead.",
        ReplaceWith(
            "TraceStateLogger(TraceUtils.createPerfettoTrack(trackName, trackGroup), logOnlyIfDifferent, instantEvent, logcat, category)"
        ),
    )
    @JvmOverloads
    public constructor(
        trackName: String,
        trackGroup: String? = null,
        logOnlyIfDifferent: Boolean = true,
        instantEvent: Boolean = true,
        logcat: Boolean = false,
        category: PerfettoTrace.Category? = TraceUtils.DEFAULT_CATEGORY,
    ) : this(
        track = TraceUtils.createPerfettoTrack(trackName, trackGroup),
        logOnlyIfDifferent = logOnlyIfDifferent,
        instantEvent = instantEvent,
        logcat = logcat,
        category = category,
        explicitTrackName = TrackGroupUtils.getLegacyTrackName(trackName, trackGroup),
    )

    private val resolvedName: String? = explicitTrackName
    private val backend: TraceStateBackend = selectBackend()

    private var previousValue: String? = null

    private fun selectBackend(): TraceStateBackend {
        val cat = category
        if (TraceUtils.PERFETTO_TRACKS_SUPPORTED && track != null && cat != null && cat.isEnabled) {
            return PerfettoTraceStateBackend(
                category,
                track,
                resolvedName ?: "",
                instantEvent,
                logcat,
            )
        }
        if (explicitTrackName != null) {
            return LegacyTraceStateBackend(
                explicitTrackName,
                resolvedName ?: "",
                instantEvent,
                logcat,
            )
        }
        return NoOpTraceStateBackend
    }

    /** If needed, logs the value to a track. */
    public fun log(stringValue: String) {
        log(stringValue as Any?)
    }

    public fun log(newValue: Any?) {
        val cat = category
        val categoryEnabled = cat != null && cat.isEnabled
        if (!Trace.isEnabled() && !categoryEnabled) return
        val stringValue = newValue?.toString() ?: "null"

        previousValue = backend.log(newValue, stringValue, previousValue, logOnlyIfDifferent)
    }
}

/**
 * Internal backend interface to write state changes to different tracing backends (Perfetto SDK or
 * legacy android.os.Trace).
 */
private interface TraceStateBackend {
    fun log(
        newValue: Any?,
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String?
}

private object NoOpTraceStateBackend : TraceStateBackend {
    override fun log(
        newValue: Any?,
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String? = previousValue
}

private class PerfettoTraceStateBackend(
    private val category: PerfettoTrace.Category,
    private val track: PerfettoTrack,
    private val resolvedName: String,
    private val instantEvent: Boolean,
    private val logcat: Boolean,
) : TraceStateBackend {

    override fun log(
        newValue: Any?,
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String? {
        return if (newValue is Number || newValue is Boolean) {
            logCounter(newValue, stringValue, previousValue, logOnlyIfDifferent)
        } else {
            logSlice(stringValue, previousValue, logOnlyIfDifferent)
        }
    }

    private fun logCounter(
        newValue: Any?,
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String? {
        if (logOnlyIfDifferent && previousValue == stringValue) return previousValue
        // TODO(b/433012486): Native Perfetto SDK currently drops counter events emitted on
        // grouped/nested tracks. Avoid emitting native counter events until supported.
        if (logcat) {
            android.util.Log.d(resolvedName, "newValue: $stringValue")
        }
        return stringValue
    }

    private fun logSlice(
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String? {
        if (instantEvent) {
            PerfettoTrace.instant(category, stringValue).usingTrack(track).emit()
        }
        if (logOnlyIfDifferent && previousValue == stringValue) return previousValue

        if (previousValue != null) {
            PerfettoTrace.end(category).usingTrack(track).emit()
        }
        PerfettoTrace.begin(category, stringValue).usingTrack(track).emit()

        if (logcat) {
            android.util.Log.d(resolvedName, "newValue: $stringValue")
        }
        return stringValue
    }
}

private class LegacyTraceStateBackend(
    private val legacyFormattedTrackName: String,
    private val resolvedName: String,
    private val instantEvent: Boolean,
    private val logcat: Boolean,
) : TraceStateBackend {

    override fun log(
        newValue: Any?,
        stringValue: String,
        previousValue: String?,
        logOnlyIfDifferent: Boolean,
    ): String? {
        if (instantEvent) {
            Trace.instantForTrack(Trace.TRACE_TAG_APP, legacyFormattedTrackName, stringValue)
        }
        if (logOnlyIfDifferent && previousValue == stringValue) return previousValue

        if (previousValue != null) {
            Trace.asyncTraceForTrackEnd(Trace.TRACE_TAG_APP, legacyFormattedTrackName, 0)
        }
        Trace.asyncTraceForTrackBegin(Trace.TRACE_TAG_APP, legacyFormattedTrackName, stringValue, 0)

        if (logcat) {
            android.util.Log.d(resolvedName, "newValue: $stringValue")
        }
        return stringValue
    }
}
