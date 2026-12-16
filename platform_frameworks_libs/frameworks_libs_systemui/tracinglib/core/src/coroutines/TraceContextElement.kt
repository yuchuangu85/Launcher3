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

package com.android.app.tracing.coroutines

import android.annotation.IntDef
import android.annotation.SuppressLint
import android.os.PerfettoCategories.CC_CATEGORY
import android.os.Trace
import android.util.Log
import com.android.internal.dev.perfetto.sdk.PerfettoTrace
import com.android.internal.dev.perfetto.sdk.PerfettoTrackEventBuilder
import java.lang.StackWalker.StackFrame
import java.util.concurrent.ThreadLocalRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.stream.Stream
import kotlin.contracts.ExperimentalContracts
import kotlin.contracts.InvocationKind
import kotlin.contracts.contract
import kotlin.coroutines.AbstractCoroutineContextKey
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.getPolymorphicElement
import kotlin.coroutines.minusPolymorphicKey
import kotlinx.coroutines.CopyableThreadContextElement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.ExperimentalCoroutinesApi

internal const val CALLSTACK_DUMP_OFF = 0
internal const val CALLSTACK_DUMP_INIT = 1
internal const val CALLSTACK_DUMP_RESUME = 2
internal const val CALLSTACK_TRACE_NAME = "coroutine_callstack"
private const val PARENT_NONE = 0L
private const val CONTINUATION_COUNT_DISABLED = -1L
private const val DEPTH_COUNT_DISABLED = -1L

/** @hide */
@IntDef(
    prefix = ["CALLSTACK_DUMP_"],
    value = [CALLSTACK_DUMP_OFF, CALLSTACK_DUMP_INIT, CALLSTACK_DUMP_RESUME],
)
internal annotation class CoroutineCallStackConfig

/**
 * Thread-local storage for tracking open trace sections in the current coroutine context; it should
 * only be used when paired with a [TraceContextElement].
 *
 * [traceThreadLocal] will be `null` if the code being executed is either 1) not part of coroutine,
 * or 2) part of a coroutine that does not have a [TraceContextElement] in its context. In both
 * cases, writing to this thread-local will result in undefined behavior. However, it is safe to
 * check if [traceThreadLocal] is `null` to determine if coroutine tracing is enabled.
 *
 * @see traceCoroutine
 */
@PublishedApi internal val traceThreadLocal: TraceDataThreadLocal = TraceDataThreadLocal()

/**
 * Returns a new [TraceContextElement] (or [EmptyCoroutineContext], depending on the state of the
 * `persist.debug.coroutine_tracing` system property. This context should only be installed in root
 * [CoroutineScopes][CoroutineScope].
 *
 * See [TraceContextElement] for explanation of proper usage.
 *
 * @param name the name of the coroutine scope. Since this should only be installed on top-level
 *   coroutines, this should be the name of the root [CoroutineScope].
 * @see TraceContextElement
 */
public fun createCoroutineTracingContext(name: String = "UnnamedScope"): CoroutineContext {
    return if (TracingProperties.coroutineTracingEnabled) {
        TraceContextElement(name)
    } else {
        EmptyCoroutineContext
    }
}

/**
 * Context element for naming _new_ coroutines. When a [CoroutineTraceName] is merged with a
 * [TraceContextElement], the new child's copy of the `TraceContextElement` will be assigned a name
 * equal to this context element's [name].
 *
 * `CoroutineTraceName` should not be confused with
 * [CoroutineName][kotlinx.coroutines.CoroutineName]; they are separate context elements with
 * different purposes.
 */
@PublishedApi
internal open class CoroutineTraceName(internal val name: String?) : CoroutineContext.Element {
    companion object Key : CoroutineContext.Key<CoroutineTraceName>

    override val key: CoroutineContext.Key<*>
        get() = Key

    @OptIn(ExperimentalStdlibApi::class)
    override fun <E : CoroutineContext.Element> get(key: CoroutineContext.Key<E>): E? =
        getPolymorphicElement(key)

    @OptIn(ExperimentalStdlibApi::class)
    override fun minusKey(key: CoroutineContext.Key<*>): CoroutineContext = minusPolymorphicKey(key)

    @Deprecated(
        message =
            """
         Operator `+` on two BaseTraceElement objects is meaningless. If used, the context element
         to the right of `+` would simply replace the element to the left. To properly use
         `BaseTraceElement`, `TraceContextElement` should be used when creating a top-level
         `CoroutineScope` and `CoroutineTraceName` should be passed to the child context that is
         under construction.
        """,
        level = DeprecationLevel.ERROR,
    )
    operator fun plus(other: CoroutineTraceName): CoroutineTraceName {
        return other
    }

    @Deprecated(
        message =
            """
         Operator `+` on two BaseTraceElement objects is meaningless. If used, the context element
         to the right of `+` would simply replace the element to the left. To properly use
         `BaseTraceElement`, `TraceContextElement` should be used when creating a top-level
         `CoroutineScope` and `CoroutineTraceName` should be passed to the child context that is
         under construction.
        """,
        level = DeprecationLevel.ERROR,
    )
    operator fun plus(other: TraceContextElement): TraceContextElement {
        return other
    }
}

private fun nextRandomLong(): Long {
    return ThreadLocalRandom.current().nextLong(1, Long.MAX_VALUE)
}

internal class StackDump : Throwable()

/**
 * Coroutine context element for tracking parent-child relationships of coroutines and persisting
 * [TraceData] when coroutines are suspended and resumed.
 *
 * To use [TraceContextElement] call [createCoroutineTracingContext] and add the returned to your
 * root [CoroutineScope]. This will cause new coroutines in that scope (such as those created by
 * coroutine builder APIs such as [launch][kotlinx.coroutines.launch] and
 * [async][kotlinx.coroutines.async]) to _copy_ this trace context element into the newly created
 * child coroutine.
 *
 * Note: you should only ever need to call [createCoroutineTracingContext] _once_ per root
 * `CoroutineScope. To name the child coroutine, add [CoroutineTraceName] to the child's coroutine
 * context under construction. For example, the following would name the child coroutine
 * "name-for-child".
 *
 * ```
 * val scope = CoroutineScope(createCoroutineTracingContext("name-of-root"))
 * scope.launch(CoroutineTraceName("name-for-child")) {
 *   traceCoroutine("delay for 10ms") {
 *     delay(10)
 *   }
 * }
 * ```
 *
 * To make the process of naming children easier, this library provides APIs such as [launchTraced],
 * which takes a string and adds it to a [CoroutineTraceName] before launching. The `launch` call in
 * the above snippet is equivalent to:
 * ```
 * import com.android.app.tracing.coroutines.launchTraced
 * ...
 * scope.launchTraced("name-for-child") {
 *   ...
 * }
 * ```
 *
 * The behavior of `TraceContextElement` will vary depending on which system properties are set:
 * - `persist.debug.coroutine_tracing`: enable the coroutine tracing feature. Note: any application
 *   using this library will need to be restarted for this to take effect.
 * - `persist.debug.coroutine_tracing.inherit_slices`: If set, coroutine-local slices from the
 *   parent are passed to the child. NOTE: If parent later closes a slice, it won't be reflected in
 *   the child coroutine. Also, slices named ~ will be used as a separator between the inherited
 *   slices and the child's.
 * - `persist.debug.coroutine_tracing.count_continuations`: Include a count of the number of times
 *   the coroutine was resumed as an argument inside the coroutine trace slice.
 * - `persist.debug.coroutine_tracing.callstack`: Must be "init" or "resume". If "init", emits a
 *   structured callstack of where the coroutine trace context was created. If "resume", emits a
 *   structured callstack of where the coroutine was resumed.
 *
 * @property contextTraceData [TraceData] to be saved to thread-local storage.
 * @param name The name of the current coroutine. Since this should only be installed on top-level
 *   coroutines, this should be the name of the root [CoroutineScope].
 * @param parentId The ID of the parent coroutine
 * @param inheritedTracePrefix Prefix containing metadata for parent scopes. Each child is separated
 *   by a `:` and prefixed by a counter indicating the ordinal of this child relative to its
 *   siblings. Thus, the prefix such as `root-name:3^child-name` would indicate this is the 3rd
 *   child (of any name) to be started on `root-scope`. If the child has no name, an empty string
 *   would be used instead: `root-scope:3^`
 * @param coroutineDepth How deep the coroutine is relative to the top-level [CoroutineScope]
 *   containing the original [TraceContextElement] from which this [TraceContextElement] was copied.
 *   If -1, counting depth is disabled
 * @see createCoroutineTracingContext
 * @see CoroutineTraceName
 * @see traceCoroutine
 */
@SuppressLint("UnclosedTrace")
@OptIn(DelicateCoroutinesApi::class, ExperimentalCoroutinesApi::class)
internal class TraceContextElement
private constructor(
    internal val contextTraceData: TraceData?,
    name: String,
    inheritedTracePrefix: String?,
    private val parentId: Long,
    private var continuationCount: Long,
    private val coroutineDepth: Long,
    private val usePerfettoSdk: Boolean,
    private val walkStackForDefaultNames: Boolean,
    private val strictTraceDataChecksEnabled: Boolean,
) : CopyableThreadContextElement<TraceData?>, CoroutineTraceName(name), CoroutineContext.Element {
    @OptIn(ExperimentalStdlibApi::class)
    companion object Key :
        AbstractCoroutineContextKey<CoroutineTraceName, TraceContextElement>(
            CoroutineTraceName,
            { it as? TraceContextElement },
        ) {

        /**
         * Creates a `TraceContextElement` with parameters already configured to support testing.
         *
         * The context is supports additional strict-mode checks in the coroutine tracing machinery.
         * These checks are expensive and should only be used for testing.
         *
         * @param concatParentNames if `true`, parent names and sibling counts are concatenated with
         *   the name of the child. This can result in extremely long trace names, which is why it
         *   is only for testing
         */
        @JvmStatic
        internal fun createTestContext(
            name: String = "UnnamedScope",
            contextTraceData: TraceData? = null,
            concatParentNames: Boolean = true,
        ): TraceContextElement {
            return TraceContextElement(
                contextTraceData = contextTraceData,
                name = name,
                inheritedTracePrefix = if (concatParentNames) "" else null,
                parentId = if (contextTraceData == null) PARENT_NONE else nextRandomLong(),
                continuationCount = CONTINUATION_COUNT_DISABLED,
                coroutineDepth = DEPTH_COUNT_DISABLED,
                usePerfettoSdk = false,
                walkStackForDefaultNames = false,
                // Only the `android.os.Trace` APIs currently have test shadows, so do not allow
                // Perfetto SDK usage when creating a TraceContextElement for testing.
                strictTraceDataChecksEnabled = true,
            )
        }
    }

    private val currentId: Long = nextRandomLong()

    private var continuationId: Long = if (usePerfettoSdk) nextRandomLong() else 0

    private var initStack: Array<StackTraceElement>? = null

    init {
        val traceSection = "TCE#init;$name"
        debug { traceSection }
        // BEGIN: TCE#init;
        traceBegin(traceSection)?.let { slice ->
            slice.addArg("current_coroutine_id", currentId)
            slice.addArg("parent_coroutine_id", parentId)
            slice.emit()
        }
        if (usePerfettoSdk && TracingProperties.callstackConfig == CALLSTACK_DUMP_INIT) {
            initStack = StackDump().stackTrace
        }
    }

    /**
     * **NOTE:** The `persist.debug.coroutine_tracing.count_continuations` sysprop can be used to
     * override the parameter `countContinuations`, forcing it to always be `true`. If the sysprop
     * is `false` (or does not exist), the value of the parameter passed here is used. If `true`,
     * all calls to [createCoroutineTracingContext] will be overwritten with that parameter set to
     * `true`. Importantly, this means that the sysprop can be used to globally turn ON
     * `countContinuations`, but it cannot be used to globally turn OFF the parameter.
     *
     * @param name the name of the coroutine scope. Since this should only be installed on top-level
     *   coroutines, this should be the name of the root [CoroutineScope].
     * @param walkStackForDefaultNames whether to walk the stack and use the class name of the
     *   current suspending function if child does not have a name that was manually specified.
     *   Walking the stack is very expensive so this should not be used in production.
     * @param countContinuations whether to include extra info in the trace section indicating the
     *   total number of times a coroutine has suspended and resumed (emitted as a
     *   `continuation_count` argument)
     * @param countDepth whether to include extra info in the trace section indicating how far from
     *   the root trace context this coroutine is (emitted as a `depth` argument)
     * @see TraceContextElement
     */
    constructor(
        name: String = "UnnamedScope",
        countContinuations: Boolean = false,
        countDepth: Boolean = false,
        usePerfettoSdk: Boolean = true,
        walkStackForDefaultNames: Boolean = true,
    ) : this(
        // Minor perf optimization: no need to create TraceData() for root scopes since all
        // launches require creation of child via [copyForChild] or [mergeForChild].
        // Also, we will use `contextTraceData = null` to indicate this is a root TCE.
        contextTraceData = null,
        name = name,
        continuationCount =
            when {
                countContinuations || TracingProperties.continuationCountingAlwaysEnabled -> 0L
                else -> CONTINUATION_COUNT_DISABLED
            },
        walkStackForDefaultNames = walkStackForDefaultNames,
        parentId = PARENT_NONE,
        // Only the `android.os.Trace` APIs currently have test shadows, so do not allow
        // Perfetto SDK usage when testMode=true
        usePerfettoSdk = usePerfettoSdk,
        inheritedTracePrefix = null,
        coroutineDepth = if (countDepth) 0L else DEPTH_COUNT_DISABLED,
        strictTraceDataChecksEnabled = false,
    )

    private val coroutineTraceName: String =
        when {
            inheritedTracePrefix != null -> "$inheritedTracePrefix$name"
            usePerfettoSdk -> name
            else -> "$COROUTINE_EXECUTION$name"
        }

    private val childCoroutineCount = if (inheritedTracePrefix != null) AtomicInteger(0) else null

    private val copyForChildTraceMessage = "TCE#copy;$name"
    private val mergeForChildTraceMessage = "TCE#merge;$name"

    init {
        // END: TCE#init;
        traceEnd()?.let { slice ->
            slice.setFlow(continuationId)
            slice.emit()
        }
    }

    fun traceBegin(eventName: String): PerfettoTrackEventBuilder? {
        if (usePerfettoSdk) {
            if (CC_CATEGORY.isEnabled) {
                return PerfettoTrace.begin(CC_CATEGORY, eventName)
            }
        } else {
            if (Trace.isTagEnabled(Trace.TRACE_TAG_APP)) {
                Trace.traceBegin(Trace.TRACE_TAG_APP, eventName)
            }
        }
        return null
    }

    fun traceEnd(): PerfettoTrackEventBuilder? {
        if (usePerfettoSdk) {
            if (CC_CATEGORY.isEnabled) {
                return PerfettoTrace.end(CC_CATEGORY)
            }
        } else {
            Trace.traceEnd(Trace.TRACE_TAG_APP)
        }
        return null
    }

    /**
     * This function is invoked before the coroutine is resumed on the current thread. When a
     * multithreaded dispatcher is used, calls to `updateThreadContext` may happen in parallel to
     * the prior `restoreThreadContext` in the same context. However, calls to `updateThreadContext`
     * will not run in parallel on the same context.
     *
     * ```
     * Thread #1 | [updateThreadContext]....^              [restoreThreadContext]
     * --------------------------------------------------------------------------------------------
     * Thread #2 |                           [updateThreadContext]...........^[restoreThreadContext]
     * ```
     *
     * (`...` indicate coroutine body is running; whitespace indicates the thread is not scheduled;
     * `^` is a suspension point)
     */
    override fun updateThreadContext(context: CoroutineContext): TraceData? {
        debug { "TCE#update;$name" }
        // Calls to `updateThreadContext` will not happen in parallel on the same context,
        // and they cannot happen before the prior suspension point. Additionally,
        // `restoreThreadContext` does not modify `traceData`, so it is safe to iterate over
        // the collection here:
        val storage = traceThreadLocal.get() ?: return null
        val oldState = storage.data
        if (oldState === contextTraceData) return oldState
        traceBegin(coroutineTraceName)?.let { slice ->
            if (coroutineDepth != DEPTH_COUNT_DISABLED) {
                slice.addArg("coroutine_depth", coroutineDepth)
            }
            if (continuationCount != CONTINUATION_COUNT_DISABLED) {
                slice.addArg("coroutine_continuation_count", continuationCount)
            }
            slice.setTerminatingFlow(continuationId)
            slice.emit()
        }
        when (TracingProperties.callstackConfig) {
            CALLSTACK_DUMP_INIT ->
                initStack?.let {
                    PerfettoTrace.expensiveDebugCallStack(CC_CATEGORY, CALLSTACK_TRACE_NAME, it)
                        .emit()
                }
            CALLSTACK_DUMP_RESUME ->
                PerfettoTrace.expensiveDebugCallStack(
                        CC_CATEGORY,
                        CALLSTACK_TRACE_NAME,
                        StackDump().stackTrace,
                    )
                    .emit()
            else -> {}
        }
        continuationId = nextRandomLong()
        if (continuationCount >= 0) continuationCount++
        storage.updateDataForContinuation(contextTraceData, continuationId)
        return oldState
    }

    /**
     * This function is invoked after the coroutine has suspended on the current thread. When a
     * multithreaded dispatcher is used, calls to `restoreThreadContext` may happen in parallel to
     * the subsequent `updateThreadContext` and `restoreThreadContext` operations. The coroutine
     * body itself will not run in parallel, but `TraceData` could be modified by a coroutine body
     * after the suspension point in parallel to `restoreThreadContext` associated with the
     * coroutine body _prior_ to the suspension point.
     *
     * ```
     * Thread #1 | [updateThreadContext].x..^              [restoreThreadContext]
     * --------------------------------------------------------------------------------------------
     * Thread #2 |                           [updateThreadContext]..x..x.....^[restoreThreadContext]
     * ```
     *
     * OR
     *
     * ```
     * Thread #1 |  [update].x..^  [   ...    restore    ...   ]              [update].x..^[restore]
     * --------------------------------------------------------------------------------------------
     * Thread #2 |                 [update]...x....x..^[restore]
     * --------------------------------------------------------------------------------------------
     * Thread #3 |                                     [ ... update ... ] ...^  [restore]
     * ```
     *
     * (`...` indicate coroutine body is running; whitespace indicates the thread is not scheduled;
     * `^` is a suspension point; `x` are calls to modify the thread-local trace data)
     *
     * ```
     */
    override fun restoreThreadContext(context: CoroutineContext, oldState: TraceData?) {
        debug { "TCE#restore;$name restoring=${System.identityHashCode(oldState)}" }
        /**
         * We not use the [TraceData] object here because it may have been modified on another
         * thread after the last suspension point. This is why we use a [TraceStorage] object
         * instead: so we can end the correct number of trace sections, restoring the thread to its
         * state prior to the last call to [updateThreadContext].
         */
        val storage = traceThreadLocal.get() ?: return
        if (storage.data === oldState) return
        val contId = storage.restoreDataForSuspension(oldState)
        // END: coroutineTraceName
        traceEnd()?.let { slice ->
            slice.setFlow(contId)
            slice.emit()
        }
    }

    override fun copyForChild(): CopyableThreadContextElement<TraceData?> {
        debug { copyForChildTraceMessage }
        try {
            // BEGIN: TCE#copy
            traceBegin(copyForChildTraceMessage)?.emit()
            // Root is a special case in which the name is copied to the child by default.
            // Otherwise, everything launched on a coroutine would have an empty name by default
            return createChildContext(null)
        } finally {
            // END: TCE#copy
            traceEnd()?.emit()
        }
    }

    override fun mergeForChild(overwritingElement: CoroutineContext.Element): CoroutineContext {
        debug { mergeForChildTraceMessage }
        try {
            // BEGIN: TCE#merge
            traceBegin(mergeForChildTraceMessage)?.emit()
            // Only names from `CoroutineTraceName` should be used for the child coroutine.
            // The name of a merged `TraceContextElement` should be ignored, as should its
            // parameters.
            val other = overwritingElement
            return createChildContext(
                if (other is CoroutineTraceName && other !is TraceContextElement) {
                    other.name
                } else {
                    null
                }
            )
        } finally {
            // END: TCE#merge
            traceEnd()?.emit()
        }
    }

    private fun createChildContext(name: String?): TraceContextElement {
        return TraceContextElement(
            contextTraceData =
                TraceData(
                    initialSlices =
                        if (TracingProperties.inheritParentSlices)
                            traceThreadLocal.get()?.data?.slices?.clone().also {
                                // Add a slice to separate the current coroutine elements from the
                                // parent elements that existed at the time this coroutine was
                                // started.
                                it?.push("~")
                            }
                        else null,
                    strictMode = strictTraceDataChecksEnabled,
                ),
            name = name ?: if (walkStackForDefaultNames) walkStackForClassName() else "",
            inheritedTracePrefix =
                childCoroutineCount?.let {
                    val currentTceIsRoot = contextTraceData == null
                    val childCount = it.incrementAndGet()
                    "${if (currentTceIsRoot) "" else "$coroutineTraceName:"}$childCount^"
                },
            parentId = currentId,
            continuationCount =
                if (continuationCount == CONTINUATION_COUNT_DISABLED) CONTINUATION_COUNT_DISABLED
                else 0L,
            coroutineDepth =
                when (coroutineDepth) {
                    DEPTH_COUNT_DISABLED -> DEPTH_COUNT_DISABLED
                    else -> coroutineDepth + 1
                },
            usePerfettoSdk = usePerfettoSdk,
            walkStackForDefaultNames = walkStackForDefaultNames,
            strictTraceDataChecksEnabled = strictTraceDataChecksEnabled,
        )
    }

    /**
     * Walks the stack to create a name for a coroutine based on the suspend functions in the call
     * stack. This is used to automatically generate a descriptive name when one isn't provided
     * explicitly.
     */
    private fun walkStackForClassName(): String {
        traceBegin("walkStackForClassName")?.emit()
        try {
            return StackWalker.getInstance().walk { stackStream -> parseStackForName(stackStream) }
        } catch (e: Exception) {
            if (DEBUG) Log.e(TAG, "Error walking stack to infer a trace name", e)
            return ""
        } finally {
            traceEnd()?.emit()
        }
    }
}

internal fun parseStackForName(stackStream: Stream<StackFrame>): String {
    val sb = StringBuilder()
    stackStream.forEach { f: StackFrame ->
        if (f.methodName.startsWith("invokeSuspend")) {
            if (!sb.isEmpty()) {
                sb.append("<~")
            }
            sb.append(f.className.substringAfterLast('.'))
        }
    }
    return sb.toString()
}

@PublishedApi internal const val COROUTINE_EXECUTION: String = "coroutine execution;"

@PublishedApi internal const val TAG: String = "CoroutineTracing"

@PublishedApi internal const val DEBUG: Boolean = false

@OptIn(ExperimentalContracts::class)
private inline fun debug(message: () -> String) {
    contract { callsInPlace(message, InvocationKind.AT_MOST_ONCE) }
    if (DEBUG) {
        val msg = message()
        Trace.instant(Trace.TRACE_TAG_APP, msg)
        Log.d(TAG, msg)
    }
}
