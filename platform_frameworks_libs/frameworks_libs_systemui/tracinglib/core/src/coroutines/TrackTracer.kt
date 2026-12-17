/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.app.tracing.coroutines

import android.os.Trace
import com.android.app.tracing.TraceUtils
import com.android.app.tracing.TraceUtils.DEFAULT_CATEGORY
import com.android.app.tracing.TrackGroupUtils
import com.android.internal.dev.perfetto.sdk.PerfettoTrace
import com.android.internal.dev.perfetto.sdk.PerfettoTrack
import com.google.errorprone.annotations.CompileTimeConstant
import java.io.Closeable
import java.util.concurrent.ThreadLocalRandom
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract

/**
 * Wrapper to trace to a single perfetto track elegantly, without duplicating trace tag and track
 * name all the times.
 *
 * The intended use is the following:
 * ```kotlin
 * class SomeClass {
 *    private val t = TrackTracer(PerfettoTrack.process("SomeTrackName"))
 *
 *    ...
 *    t.instant { "some instant" }
 *    t.traceAsync("Some slice name") { ... }
 * }
 * ```
 *
 * When a [trackGroup] is specified and the category is enabled, traces are emitted using the
 * Perfetto Java SDK with native track grouping via `parent_uuid`. This avoids the `##` convention
 * used in the past that required the perfetto plugin to group tracks. When the category is not
 * enabled, it falls back to the legacy `android.os.Trace` API with the `##` track name format.
 */
@OptIn(ExperimentalContracts::class)
public class TrackTracer
@JvmOverloads
/**
 * Primary constructor for TrackTracer.
 *
 * @param track The [PerfettoTrack] to emit events on when category tracing is enabled.
 * @param traceTag The trace tag to use for legacy tracing fallback.
 * @param category The [PerfettoTrace.Category] to gate Perfetto SDK tracing.
 * @param explicitTrackName The pre-formatted legacy track name (e.g., "group##track"). If provided,
 *   it is used for legacy atrace fallback when the category is disabled. If null, legacy fallback
 *   is disabled.
 */
public constructor(
    @JvmField @PublishedApi internal val track: PerfettoTrack?,
    public val traceTag: Long = Trace.TRACE_TAG_APP,
    category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
    private val explicitTrackName: String? = null,
) {

    /** Null when the platform lacks Perfetto track support, which selects the atrace fallback. */
    public val category: PerfettoTrace.Category? =
        if (TraceUtils.PERFETTO_TRACKS_SUPPORTED && track != null) category else null

    /** Deprecated constructor. Use the constructor that accepts [PerfettoTrack] instead. */
    @Deprecated(
        "Use the constructor that accepts PerfettoTrack instead.",
        ReplaceWith(
            "TrackTracer(TraceUtils.createPerfettoTrack(trackName, trackGroup), traceTag, category)"
        ),
    )
    @JvmOverloads
    public constructor(
        @CompileTimeConstant trackName: String,
        traceTag: Long = Trace.TRACE_TAG_APP,
        @CompileTimeConstant trackGroup: String? = null,
        category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
    ) : this(
        track = TraceUtils.createPerfettoTrack(trackName, trackGroup),
        traceTag = traceTag,
        category = category,
        explicitTrackName = TrackGroupUtils.getLegacyTrackName(trackName, trackGroup),
    )

    public val trackName: String? = explicitTrackName

    @PublishedApi internal val legacyTrackName: String? = explicitTrackName

    /** See [Trace.instantForTrack]. */
    public inline fun instant(s: () -> String) {
        val cat = category
        if (cat != null && cat.isEnabled) {
            PerfettoTrace.instant(cat, s()).usingTrack(track!!).emit()
        } else if (cat == null && Trace.isEnabled()) {
            val name = legacyTrackName ?: return
            Trace.instantForTrack(traceTag, name, s())
        }
    }

    /** See [Trace.asyncTraceForTrackBegin]. */
    public inline fun <T> traceAsync(crossinline sliceName: () -> String, block: () -> T): T {
        contract {
            callsInPlace(sliceName, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        val cat = category
        if (cat != null && cat.isEnabled) {
            val name = sliceName()
            PerfettoTrace.begin(cat, name).usingTrack(track!!).emit()
            try {
                return block()
            } finally {
                PerfettoTrace.end(cat).usingTrack(track!!).emit()
            }
        }
        val name = legacyTrackName ?: return block()
        return TraceUtils.traceAsync(traceTag, name, sliceName, block)
    }

    /** See [Trace.asyncTraceForTrackBegin]. */
    public inline fun <T> traceAsync(sliceName: String, block: () -> T): T {
        contract { callsInPlace(block, InvocationKind.EXACTLY_ONCE) }
        val cat = category
        if (cat != null && cat.isEnabled) {
            PerfettoTrace.begin(cat, sliceName).usingTrack(track!!).emit()
            try {
                return block()
            } finally {
                PerfettoTrace.end(cat).usingTrack(track!!).emit()
            }
        }
        val name = legacyTrackName ?: return block()
        return TraceUtils.traceAsync(traceTag, name, sliceName, block)
    }

    /** See [Trace.asyncTraceForTrackBegin]. */
    public fun traceAsyncBegin(sliceName: String): Closeable {
        val cat = category
        if (cat != null && cat.isEnabled) {
            PerfettoTrace.begin(cat, sliceName).usingTrack(track!!).emit()
            return Closeable { PerfettoTrace.end(cat).usingTrack(track!!).emit() }
        }
        val name = legacyTrackName ?: return Closeable {}
        val cookie = ThreadLocalRandom.current().nextInt()
        Trace.asyncTraceForTrackBegin(traceTag, name, sliceName, cookie)
        return Closeable { Trace.asyncTraceForTrackEnd(traceTag, name, cookie) }
    }

    /** Traces [block] both sync and async. */
    public fun <T> traceSyncAndAsync(sliceName: () -> String, block: () -> T): T {
        contract {
            callsInPlace(sliceName, InvocationKind.AT_MOST_ONCE)
            callsInPlace(block, InvocationKind.EXACTLY_ONCE)
        }
        return if (Trace.isEnabled()) {
            val name = sliceName()
            TraceUtils.trace(name) { traceAsync(name, block) }
        } else {
            block()
        }
    }

    public companion object {
        private val trackCache =
            java.util.concurrent.ConcurrentHashMap<Pair<String, String>, PerfettoTrack>()

        /**
         * Creates an instant event for a track called [trackName] inside [groupName]. See
         * [trackGroup] for details on how the rendering in groups works.
         */
        @JvmStatic
        @JvmOverloads
        @Suppress("DEPRECATION")
        public fun instantForGroup(
            @CompileTimeConstant groupName: String,
            @CompileTimeConstant trackName: String,
            i: Int,
            category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
        ) {
            // TODO(b/433012486): Native Perfetto SDK currently drops counter events emitted on
            // grouped/nested tracks. Fall back to legacy ATrace counter until supported.
            if (Trace.isEnabled()) {
                Trace.traceCounter(
                    Trace.TRACE_TAG_APP,
                    TrackGroupUtils.getLegacyTrackName(trackName, groupName),
                    i,
                )
            }
        }

        /**
         * Creates an instant event for a track called [trackName] inside [groupName]. See
         * [trackGroup] for details on how the rendering in groups works.
         */
        @JvmStatic
        @JvmOverloads
        @Suppress("DEPRECATION")
        public fun instantForGroup(
            @CompileTimeConstant groupName: String,
            @CompileTimeConstant trackName: String,
            event: () -> String,
            category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
        ) {
            if (TraceUtils.PERFETTO_TRACKS_SUPPORTED && category != null && category.isEnabled) {
                val track =
                    trackCache.getOrPut(groupName to trackName) {
                        PerfettoTrack.process(groupName).child(trackName)
                    }
                PerfettoTrace.instant(category, event()).usingTrack(track).emit()
                return
            }
            if (Trace.isEnabled()) {
                Trace.instantForTrack(
                    Trace.TRACE_TAG_APP,
                    TrackGroupUtils.getLegacyTrackName(trackName, groupName),
                    event(),
                )
            }
        }

        /** Creates an instant event for [groupName] group, see [instantForGroup]. */
        @JvmStatic
        @JvmOverloads
        public inline fun instantForGroup(
            @CompileTimeConstant groupName: String,
            trackName: () -> String,
            i: Int,
            category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
        ) {
            instantForGroup(groupName, trackName(), i, category)
        }

        /**
         * Creates an instant event, see [instantForGroup], converting [i] to an int by multiplying
         * it by 100.
         */
        @JvmStatic
        @JvmOverloads
        public fun instantForGroup(
            @CompileTimeConstant groupName: String,
            @CompileTimeConstant trackName: String,
            i: Float,
            category: PerfettoTrace.Category? = DEFAULT_CATEGORY,
        ) {
            instantForGroup(groupName, trackName, (i * 100).toInt(), category)
        }

        /**
         * Legacy fallback for [instantForGroup] that accepts dynamic (non-compile-time-constant)
         * track names. Uses ATrace only — no Perfetto SDK grouping.
         *
         * Prefer the [instantForGroup] overloads with [@CompileTimeConstant] track names for proper
         * Perfetto track grouping support.
         */
        @JvmStatic
        @Deprecated("Use instantForGroup with compile-time constant track names instead")
        @Suppress("DEPRECATION")
        public fun legacyInstantForGroup(groupName: String, trackName: String, i: Int) {
            if (Trace.isEnabled()) {
                Trace.traceCounter(
                    Trace.TRACE_TAG_APP,
                    TrackGroupUtils.getLegacyTrackName(trackName, groupName),
                    i,
                )
            }
        }
    }
}
