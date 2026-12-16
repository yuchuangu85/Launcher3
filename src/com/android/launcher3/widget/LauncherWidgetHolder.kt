/**
 * Copyright (C) 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License"); you may not use this file except
 * in compliance with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software distributed under the License
 * is distributed on an "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express
 * or implied. See the License for the specific language governing permissions and limitations under
 * the License.
 */
package com.android.launcher3.widget

import android.app.Activity
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Looper
import android.util.SparseArray
import android.widget.RemoteViews
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import androidx.core.util.forEach
import androidx.core.util.getOrPut
import com.android.launcher3.BaseActivity
import com.android.launcher3.R.string
import com.android.launcher3.Utilities
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.model.data.ItemInfo
import com.android.launcher3.testing.TestLogging
import com.android.launcher3.testing.shared.TestProtocol
import com.android.launcher3.util.Executors
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.views.ActivityContext
import com.android.launcher3.widget.ListenableAppWidgetHost.Companion.widgetHolderExecutor
import com.android.launcher3.widget.ListenableAppWidgetHost.ProviderChangedListener
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateHandler
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.CollectWidgetEvent
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.ProviderUpdate
import com.android.launcher3.widget.ListenableAppWidgetHost.UpdateKey.ViewsUpdate
import com.android.launcher3.widget.custom.CustomWidgetManager
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Consumer
import java.util.function.IntConsumer

/**
 * A wrapper for LauncherAppWidgetHost. This class is created so the AppWidgetHost could run in
 * background.
 */
class LauncherWidgetHolder
@AssistedInject
constructor(
    @Assisted("UI_CONTEXT") private val context: Context,
    hostProvider: WidgetHostProvider,
    private val viewFactory: LauncherAppWidgetHostView.Factory,
) {

    private val widgetHost: ListenableAppWidgetHost = hostProvider.host

    /** Get the widget views, mapped by widget ID. This should only be called on the main thread. */
    val views = SparseArray<LauncherAppWidgetHostView>()

    /** package visibility */
    val providerChangedListeners = ArrayList<ProviderChangedListener>()

    @VisibleForTesting val flags = AtomicInteger(FLAG_STATE_IS_NORMAL)

    /** Returns a previously set view creation callback */
    /** Sets a callbacks for whenever a widget view is created */
    var onViewCreationCallback: Consumer<LauncherAppWidgetHostView>? = null

    var appWidgetRemovedCallback: IntConsumer? = null

    /** All allocated app widget ids */
    val appWidgetIds: IntArray
        get() = widgetHost.getAppWidgetIds()

    private val updateHandler: UpdateHandler =
        object : UpdateHandler {
            override fun <T> onWidgetUpdate(widgetId: Int, key: UpdateKey<T>, data: T) {
                this@LauncherWidgetHolder.onWidgetUpdate(widgetId, key, data)
            }
        }

    // Map to all pending updated keyed with appWidgetId;
    private val pendingUpdateMap = SparseArray<PendingUpdate>()

    init {
        Executors.MAIN_EXECUTOR.execute { widgetHost.holders.add(this) }
    }

    /** Starts listening to the widget updates from the server side */
    fun startListening() {
        widgetHolderExecutor.execute {
            try {
                widgetHost.startListening()
            } catch (e: Exception) {
                if (!Utilities.isBinderSizeError(e)) {
                    throw RuntimeException(e)
                }
                // We're willing to let this slide. The exception is being caused by the list of
                // RemoteViews which is being passed back. The startListening relationship will
                // have been established by this point, and we will end up populating the
                // widgets upon bind anyway. See issue 14255011 for more context.
            }
            // TODO: Investigate why widgetHost.startListening() always return non-empty updates
            setListeningFlag(true)
            Executors.MAIN_EXECUTOR.execute { this.updateDeferredView() }
        }
    }

    /**
     * Tries to start listening for widget updates from a non-primary surface. Widget host only
     * support listener and adding another listener removes previous listener. Some implementations
     * like QuickstepWidgetHolder support multiple listener by adding another layer of delegation
     */
    fun startListeningForSharedUpdate() {}

    /** Update any views which have been deferred because the host was not listening */
    protected fun updateDeferredView() {
        pendingUpdateMap.forEach { widgetId, pendingUpdate ->
            val view = views.get(widgetId) ?: return@forEach
            pendingUpdate.providerInfo?.let { ProviderUpdate.action.invoke(view, it) }
            pendingUpdate.remoteViews?.let { ViewsUpdate.action.invoke(view, it) }
        }
        pendingUpdateMap.clear()
    }

    private fun <T> onWidgetUpdate(widgetId: Int, key: UpdateKey<T>, data: T) {
        if (isListening()) {
            val view = views.get(widgetId) ?: return
            key.action.invoke(view, data)
            return
        }
        val pendingUpdate = pendingUpdateMap.getOrPut(widgetId) { PendingUpdate() }
        when (key) {
            is ProviderUpdate -> {
                // For provider change, remove all updates
                pendingUpdate.providerInfo = data as AppWidgetProviderInfo?
                pendingUpdate.remoteViews = null
            }
            is ViewsUpdate -> {
                // For views update, remove all previous updates, except the provider
                pendingUpdate.remoteViews = data as RemoteViews?
            }
            is CollectWidgetEvent -> {
                // Nothing to do
            }
            else -> throw IllegalStateException("Unexpected value: " + key)
        }
    }

    /** Registers an "activity started/stopped" event. */
    fun setActivityStarted(isStarted: Boolean) =
        setShouldListenFlag(FLAG_ACTIVITY_STARTED, isStarted)

    /**
     * Set the NORMAL state of the widget host
     *
     * @param isNormal True if setting the host to be in normal state, false otherwise
     */
    fun setStateIsNormal(isNormal: Boolean) = setShouldListenFlag(FLAG_STATE_IS_NORMAL, isNormal)

    /**
     * Delete the specified app widget from the host
     *
     * @param appWidgetId The ID of the app widget to be deleted
     */
    fun deleteAppWidgetId(appWidgetId: Int) {
        widgetHost.deleteAppWidgetId(appWidgetId)
        views.remove(appWidgetId)
    }

    /** Called when the launcher is destroyed */
    fun destroy() {
        stopListening()
        Executors.MAIN_EXECUTOR.execute {
            clearViews()
            widgetHost.holders.remove(this)
        }
    }

    /** @return The allocated app widget id if allocation is successful, returns -1 otherwise */
    fun allocateAppWidgetId(): Int = widgetHost.allocateAppWidgetId()

    /**
     * Add a listener that is triggered when the providers of the widgets are changed
     *
     * @param listener The listener that notifies when the providers changed
     */
    fun addProviderChangeListener(listener: ProviderChangedListener) {
        Executors.MAIN_EXECUTOR.execute { providerChangedListeners.add(listener) }
    }

    /**
     * Remove the specified listener from the host
     *
     * @param listener The listener that is to be removed from the host
     */
    fun removeProviderChangeListener(listener: ProviderChangedListener?) {
        Executors.MAIN_EXECUTOR.execute { providerChangedListeners.remove(listener) }
    }

    /**
     * Starts the configuration activity for the widget
     *
     * @param activity The activity in which to start the configuration page
     * @param widgetId The ID of the widget
     * @param requestCode The request code
     */
    open fun startConfigActivity(activity: BaseActivity, widgetId: Int, requestCode: Int) {
        try {
            TestLogging.recordEvent(TestProtocol.SEQUENCE_MAIN, "start: startConfigActivity")
            widgetHost.startAppWidgetConfigureActivityForResult(
                activity,
                widgetId,
                0,
                requestCode,
                getConfigurationActivityOptions(activity, widgetId),
            )
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(activity, string.activity_not_found, Toast.LENGTH_SHORT).show()
            sendActionCancelled(activity, requestCode)
        } catch (e: SecurityException) {
            Toast.makeText(activity, string.activity_not_found, Toast.LENGTH_SHORT).show()
            sendActionCancelled(activity, requestCode)
        }
    }

    protected fun sendActionCancelled(activity: BaseActivity, requestCode: Int) {
        Executors.MAIN_EXECUTOR.execute {
            activity.onActivityResult(requestCode, Activity.RESULT_CANCELED, null)
        }
    }

    /**
     * Returns an [android.app.ActivityOptions] bundle from the {code activity} for launching the
     * configuration of the `widgetId` app widget, or null of options cannot be produced.
     */
    protected fun getConfigurationActivityOptions(
        activity: ActivityContext,
        widgetId: Int,
    ): Bundle? {
        val view = views.get(widgetId)
        if (view == null) {
            return activity
                .makeDefaultActivityOptions(-1 /* SPLASH_SCREEN_STYLE_UNDEFINED */)
                .toBundle()
        }
        val tag = view.getTag()
        if (tag !is ItemInfo) {
            return activity
                .makeDefaultActivityOptions(-1 /* SPLASH_SCREEN_STYLE_UNDEFINED */)
                .toBundle()
        }
        val bundle = activity.getActivityLaunchOptions(view, tag).toBundle()
        bundle.putInt(KEY_SPLASH_SCREEN_STYLE, SPLASH_SCREEN_STYLE_EMPTY)
        return bundle
    }

    /**
     * Starts the binding flow for the widget
     *
     * @param activity The activity for which to bind the widget
     * @param appWidgetId The ID of the widget
     * @param info The [AppWidgetProviderInfo] of the widget
     * @param requestCode The request code
     */
    open fun startBindFlow(
        activity: BaseActivity,
        appWidgetId: Int,
        info: AppWidgetProviderInfo,
        requestCode: Int,
    ) {
        val intent =
            Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, info.getProfile())
        // TODO: we need to make sure that this accounts for the options bundle.
        // intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_OPTIONS, options);
        activity.startActivityForResult(intent, requestCode)
    }

    /** Stop the host from listening to the widget updates */
    private fun stopListening() {
        widgetHolderExecutor.execute {
            if (isListening()) widgetHost.setAppWidgetHidden()
            setListeningFlag(false)
        }
    }

    /** Update [.FLAG_LISTENING] on [.mFlags] after making binder calls from [.mWidgetHost]. */
    @WorkerThread
    private fun setListeningFlag(isListening: Boolean) = flags.setMask(FLAG_LISTENING, isListening)

    /**
     * Adds a callback to be run every time the provided app widget updates.
     *
     * @return a closable to remove this callback
     */
    open fun addOnUpdateListener(
        appWidgetId: Int,
        appWidget: LauncherAppWidgetProviderInfo,
        callback: Runnable,
    ): SafeCloseable {
        val handler: UpdateHandler =
            object : UpdateHandler {
                override fun <T> onWidgetUpdate(widgetId: Int, key: UpdateKey<T>, data: T) {
                    if (ViewsUpdate === key) {
                        callback.run()
                    }
                }
            }
        val holderListener = widgetHost.getListenerDelegate(appWidgetId)
        holderListener.addUpdateHandler(handler)
        return SafeCloseable { holderListener.removeUpdateHandler(handler) }
    }

    /**
     * Create a view for the specified app widget. When calling this method from a background
     * thread, the returned view will not receive ongoing updates. The caller needs to reattach the
     * view using [.attachViewToHostAndGetAttachedView] on UIThread
     *
     * @param appWidgetId The ID of the widget
     * @param appWidget The [LauncherAppWidgetProviderInfo] of the widget
     * @return A view for the widget
     */
    fun createView(appWidgetId: Int, appWidget: LauncherAppWidgetProviderInfo): AppWidgetHostView {
        if (appWidget.isCustomWidget()) {
            return CustomWidgetManager.INSTANCE.get(context).createView(context, appWidget)
        }

        val view = createViewInternal(appWidgetId, appWidget)
        onViewCreationCallback?.accept(view)
        // Do not update mViews on a background thread call, as the holder is not thread safe.
        if (Looper.myLooper() == Looper.getMainLooper()) {
            views.put(appWidgetId, view)
        }
        return view
    }

    /**
     * Attaches an already inflated view to the host. If the view can't be attached, creates and
     * attaches a new view.
     *
     * @return the final attached view
     */
    fun attachViewToHostAndGetAttachedView(view: LauncherAppWidgetHostView): AppWidgetHostView {
        // Binder can also inflate placeholder widgets in case of backup-restore. Skip
        // attaching such widgets
        val isRealWidget =
            (view !is PendingAppWidgetHostView || view.isDeferredWidget()) &&
                view.getAppWidgetInfo() != null
        if (isRealWidget && views.get(view.getAppWidgetId()) !== view) {
            return recycleExistingView(view).also { views.put(it.getAppWidgetId(), it) }
        }
        return view
    }

    /**
     * Recycling logic: The holder doesn't maintain any states associated with the view, so if the
     * view was initially initialized by this holder, all its state are already set in the view. We
     * just update the RemoteViews for this view again, in case the widget sent an update during the
     * time between inflation and recycle.
     */
    protected open fun recycleExistingView(
        view: LauncherAppWidgetHostView
    ): LauncherAppWidgetHostView {
        val views =
            widgetHost.getListenerDelegate(view.getAppWidgetId()).addUpdateHandler(updateHandler)
        view.updateAppWidget(views)
        return view
    }

    protected open fun createViewInternal(
        appWidgetId: Int,
        appWidget: LauncherAppWidgetProviderInfo,
    ): LauncherAppWidgetHostView {
        val widgetView = viewFactory.createView(context)
        widgetView.setAppWidget(appWidgetId, appWidget)
        widgetView.updateAppWidget(
            widgetHost.getListenerDelegate(appWidgetId).addUpdateHandler(updateHandler)
        )
        return widgetView
    }

    /** Clears all the views from the host */
    open fun clearViews() {
        views.clear()
        widgetHost.clearUpdateHandler(updateHandler)
    }

    /** Clears all the internal widget views */
    open fun clearWidgetViews() {
        views.clear()
    }

    /** @return True if the host is listening to the updates, false otherwise */
    fun isListening(): Boolean = (flags.get() and FLAG_LISTENING) != 0

    /**
     * Sets or unsets a flag the can change whether the widget host should be in the listening
     * state.
     */
    @VisibleForTesting
    fun setShouldListenFlag(flag: Int, on: Boolean) {
        flags.setMask(flag, on)
        val listening = isListening()
        val currentFlag = flags.get()
        if (!listening && shouldListen(currentFlag)) {
            // Postpone starting listening until all flags are on.
            startListening()
        } else if (listening && (currentFlag and FLAG_ACTIVITY_STARTED) == 0) {
            // Postpone stopping listening until the activity is stopped.
            stopListening()
        }
    }

    /** A factory that generates new instances of `LauncherWidgetHolder` */
    @AssistedFactory
    interface WidgetHolderFactory {
        fun newInstance(@Assisted("UI_CONTEXT") context: Context): LauncherWidgetHolder
    }

    private class PendingUpdate(
        var providerInfo: AppWidgetProviderInfo? = null,
        var remoteViews: RemoteViews? = null,
    )

    companion object {
        const val APPWIDGET_HOST_ID: Int = 1024

        const val FLAG_LISTENING: Int = 1
        const val FLAG_STATE_IS_NORMAL: Int = 1 shl 1
        const val FLAG_ACTIVITY_STARTED: Int = 1 shl 2

        private val FLAGS_SHOULD_LISTEN: Int = FLAG_STATE_IS_NORMAL or FLAG_ACTIVITY_STARTED

        // TODO(b/191735836): Replace with ActivityOptions.KEY_SPLASH_SCREEN_STYLE when un-hidden
        private const val KEY_SPLASH_SCREEN_STYLE = "android.activity.splashScreenStyle"

        // TODO(b/191735836): Replace with SplashScreen.SPLASH_SCREEN_STYLE_EMPTY when un-hidden
        private const val SPLASH_SCREEN_STYLE_EMPTY = 0

        /** Returns the new LauncherWidgetHolder instance */
        @JvmStatic
        fun newInstance(context: Context): LauncherWidgetHolder =
            context.appComponent.widgetHolderFactory.newInstance(context)

        /**
         * Returns true if the holder should be listening for widget updates based on the provided
         * state flags.
         */
        @VisibleForTesting
        fun shouldListen(flags: Int): Boolean =
            (flags and FLAGS_SHOULD_LISTEN) == FLAGS_SHOULD_LISTEN

        private fun AtomicInteger.setMask(mask: Int, on: Boolean) = updateAndGet {
            if (on) it.or(mask) else it.and(mask.inv())
        }
    }
}
