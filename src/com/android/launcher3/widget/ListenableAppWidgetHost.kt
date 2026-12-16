/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.launcher3.widget

import android.appwidget.AppWidgetEvent
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.util.SparseArray
import android.widget.RemoteViews
import androidx.annotation.AnyThread
import androidx.annotation.VisibleForTesting
import androidx.core.util.getOrPut
import androidx.core.util.valueIterator
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.R
import com.android.launcher3.util.Executors
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.MODEL_EXECUTOR
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.CollectWidgetEvent
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.ProviderUpdate
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.ViewsUpdate
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.CompletableFuture
import java.util.concurrent.Executor

class ListenableAppWidgetHost(private val ctx: Context, hostId: Int) : AppWidgetHost(ctx, hostId) {

    private val widgetsEnabled = ctx.resources.getBoolean(R.bool.config_widgets_enabled)
    private val listeners = SparseArray<HostListenerDelegate>()

    val holders = mutableListOf<LauncherWidgetHolder>()

    private val providersChangedRunnable = Runnable {
        holders.forEach { holder ->
            // Listeners might remove themselves from the list during the iteration.
            // Creating a copy of the list to avoid exceptions for concurrent modification.
            holder.providerChangedListeners.toList().forEach { it.notifyWidgetProvidersChanged() }
        }
    }

    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public override fun onProvidersChanged() {
        MAIN_EXECUTOR.execute {
            if (Flags.debounceWidgetProviderChanges()) {
                // In certain situations, e.g. work profile added, many provider changes can happen
                // in quick succession, which can saturate the threads uses by listeners. Debounce
                // to avoid this.
                MAIN_EXECUTOR.handler.removeCallbacks(providersChangedRunnable)
                MAIN_EXECUTOR.handler.postDelayed(
                    providersChangedRunnable,
                    PROVIDERS_CHANGED_DEBOUNCE_MILLIS,
                )
            } else {
                providersChangedRunnable.run()
            }
        }
    }

    override fun startListening() {
        if (widgetsEnabled) super.startListening()
    }

    override fun stopListening() {
        super.stopListening()
        MAIN_EXECUTOR.handler.removeCallbacks(providersChangedRunnable)
    }

    override fun allocateAppWidgetId(): Int =
        if (widgetsEnabled) super.allocateAppWidgetId() else AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onAppWidgetRemoved(appWidgetId: Int) {
        // Route the call via model thread, in case it comes while a loader-bind is in progress
        MODEL_EXECUTOR.execute {
            MAIN_EXECUTOR.execute {
                holders.forEach { it.appWidgetRemovedCallback?.accept(appWidgetId) }
            }
        }
    }

    override fun onProviderChanged(appWidgetId: Int, appWidget: AppWidgetProviderInfo) {
        val info = LauncherAppWidgetProviderInfo.fromProviderInfo(ctx, appWidget)
        super.onProviderChanged(appWidgetId, info)
        // The super method updates the dimensions of the providerInfo. Update the
        // launcher spans accordingly.
        info.initSpans(ctx, InvariantDeviceProfile.INSTANCE.get(ctx))
    }

    /** Listener for getting notifications on provider changes. */
    fun interface ProviderChangedListener {
        /** Notify the listener that the providers have changed */
        fun notifyWidgetProvidersChanged()
    }

    override fun deleteAppWidgetId(appWidgetId: Int) {
        super.deleteAppWidgetId(appWidgetId)
        synchronized(listeners) { listeners.remove(appWidgetId) }
    }

    /** Returns the listener delegate for [appWidgetId] or adds one if not already present */
    fun getListenerDelegate(appWidgetId: Int): HostListenerDelegate {
        synchronized(listeners) {
            return listeners.getOrPut(appWidgetId) {
                HostListenerDelegate(appWidgetId, MAIN_EXECUTOR).also {
                    setListener(appWidgetId, it)
                }
            }
        }
    }

    fun clearUpdateHandler(handler: UpdateHandler) {
        synchronized(listeners) {
            listeners.valueIterator().forEach { it.removeUpdateHandler(handler) }
        }
    }

    /** Class indicating widget update event corresponding to the data [T] */
    sealed class UpdateKey<T>(val action: AppWidgetHostListener.(T) -> Unit) {
        data object ProviderUpdate : UpdateKey<AppWidgetProviderInfo?>({ onUpdateProviderInfo(it) })

        data object ViewsUpdate : UpdateKey<RemoteViews?>({ updateAppWidget(it) })

        data object CollectWidgetEvent :
            UpdateKey<AppWidgetEvent.Builder>({ it.merge(collectWidgetEvent()) })
    }

    interface UpdateHandler {
        fun <T> onWidgetUpdate(widgetId: Int, key: UpdateKey<T>, data: T)
    }

    class HostListenerDelegate(val widgetId: Int, val executor: Executor) : AppWidgetHostListener {

        // Static listeners should use a set that is backed by WeakHashMap to avoid memory leak
        private val listeningHolders: MutableSet<UpdateHandler> =
            Collections.newSetFromMap(WeakHashMap())

        @Volatile private var remoteViews: RemoteViews? = null

        fun addUpdateHandler(holder: UpdateHandler): RemoteViews? {
            executor.execute { listeningHolders.add(holder) }
            return remoteViews
        }

        fun removeUpdateHandler(holder: UpdateHandler) = executor.execute {
            listeningHolders.remove(holder)
        }

        @AnyThread
        override fun onUpdateProviderInfo(info: AppWidgetProviderInfo?) {
            remoteViews = null
            executeOnExecutor(ProviderUpdate, info)
        }

        @AnyThread
        override fun updateAppWidget(views: RemoteViews?) {
            remoteViews = views
            executeOnExecutor(ViewsUpdate, views)
        }

        override fun collectWidgetEvent(): AppWidgetEvent? {
            if (!com.android.launcher3.mx.compat.WidgetFlagsCompat.isEngagementMetricsEnabled()) return null

            val future = CompletableFuture<AppWidgetEvent?>()
            executor.execute {
                val event = AppWidgetEvent.Builder()
                listeningHolders.forEach { it.onWidgetUpdate(widgetId, CollectWidgetEvent, event) }
                future.complete(if (event.isEmpty()) null else event.build())
            }
            return runCatching { future.get() }.getOrNull()
        }

        private inline fun <T> executeOnExecutor(key: UpdateKey<T>, data: T) {
            executor.execute { listeningHolders.forEach { it.onWidgetUpdate(widgetId, key, data) } }
        }
    }

    companion object {
        private const val PROVIDERS_CHANGED_DEBOUNCE_MILLIS = 1000L

        @JvmStatic val widgetHolderExecutor: LooperExecutor = Executors.UI_HELPER_EXECUTOR
    }
}
