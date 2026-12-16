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

package com.android.launcher3.util

import android.content.Context
import android.view.ContextThemeWrapper
import android.view.View
import android.view.View.OnAttachStateChangeListener
import android.view.ViewTreeObserver.OnWindowFocusChangeListener
import android.view.ViewTreeObserver.OnWindowVisibilityChangeListener
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.Lifecycle.State.CREATED
import androidx.lifecycle.Lifecycle.State.DESTROYED
import androidx.lifecycle.Lifecycle.State.RESUMED
import androidx.lifecycle.Lifecycle.State.STARTED
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.launcher3.DeviceProfile.OnDeviceProfileChangeListener
import com.android.launcher3.Utilities
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.testing.TestInformationHandler
import com.android.launcher3.views.ActivityContext

/**
 * A context wrapper with lifecycle tracking based on the window events on the rootView of the
 * [ActivityContext]
 */
abstract class BaseContext
@JvmOverloads
constructor(
    base: Context,
    themeResId: Int,
    private val destroyOnDetach: Boolean = true,
    lifecycleRegistryProvider: (LifecycleOwner, LooperExecutor) -> LifecycleRegistryWrapper =
        { owner, uiExecutor ->
            LifecycleRegistryWrapper(owner, uiExecutor)
        },
) : ContextThemeWrapper(base, themeResId), ActivityContext {

    override val lifecycle: Lifecycle
        get() = lifecycleRegistryWrapper

    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateRegistryController.savedStateRegistry

    private val lifecycleRegistryWrapper = lifecycleRegistryProvider(this, uiExecutor)
    private val listeners = mutableListOf<OnDeviceProfileChangeListener>()
    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    private val cleanupSet = WeakCleanupSet(this, uiExecutor)

    private val viewCache = ViewCache()

    private val activityComponentLazy: ActivityContextComponent by lazy {
        appComponent.activityContextComponentBuilder
            .activityContext(this)
            .setAllAppsPreloaded(false)
            .build() as ActivityContextComponent
    }

    override fun asContext(): Context = this

    override fun getActivityComponent(): ActivityContextComponent = activityComponentLazy

    init {
        uiExecutor.execute {
            savedStateRegistryController.performAttach()
            savedStateRegistryController.performRestore(null)
            TestInformationHandler.trackUiSurface(this)
        }
    }

    override fun getOnDeviceProfileChangeListeners() = listeners

    private val viewDetachActions = RunnableList()

    /** Called when the root view is created for this context */
    fun onViewCreated() {
        onViewDetached()

        val view = rootView
        view.setViewTreeLifecycleOwner(this@BaseContext)
        view.setViewTreeSavedStateRegistryOwner(this@BaseContext)
        viewDetachActions.add {
            view.setViewTreeLifecycleOwner(null)
            view.setViewTreeSavedStateRegistryOwner(null)
        }

        val attachListener =
            object : OnAttachStateChangeListener {

                override fun onViewAttachedToWindow(view: View) {
                    val root = view.rootView
                    root.setViewTreeLifecycleOwner(this@BaseContext)
                    root.setViewTreeSavedStateRegistryOwner(this@BaseContext)
                    viewDetachActions.add {
                        root.setViewTreeLifecycleOwner(null)
                        root.setViewTreeSavedStateRegistryOwner(null)
                    }
                    lifecycleRegistryWrapper.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                    updateState()

                    val treeObserver = view.viewTreeObserver

                    val focusListener = OnWindowFocusChangeListener { updateState() }
                    treeObserver.addOnWindowFocusChangeListener(focusListener)
                    viewDetachActions.add {
                        treeObserver.removeOnWindowFocusChangeListener(focusListener)
                    }

                    if (Utilities.ATLEAST_V) {
                        val visibilityListener = OnWindowVisibilityChangeListener { updateState() }
                        treeObserver.addOnWindowVisibilityChangeListener(visibilityListener)
                        viewDetachActions.add {
                            treeObserver.removeOnWindowVisibilityChangeListener(visibilityListener)
                        }
                    }
                }

                override fun onViewDetachedFromWindow(view: View) {
                    onViewDetached()
                    if (destroyOnDetach) onViewDestroyed()
                }
            }
        view.addOnAttachStateChangeListener(attachListener)

        if (view.isAttachedToWindow) attachListener.onViewAttachedToWindow(view)
        updateState()
    }

    override fun getViewCache() = viewCache

    override fun getOwnerCleanupSet() = cleanupSet

    private fun updateState() {
        if (lifecycleRegistryWrapper.currentState.isAtLeast(CREATED)) {
            lifecycleRegistryWrapper.currentState =
                if (rootView.windowVisibility != View.VISIBLE) CREATED
                else (if (!rootView.hasWindowFocus()) STARTED else RESUMED)
        }
    }

    /**
     * Called when the root view is detached or destroyed. Cleans up listeners and tags registered
     * specifically for the view instance.
     */
    private fun onViewDetached() {
        viewDetachActions.executeAllAndClear()
    }

    /**
     * Called when the context is destroyed.
     * - For `destroyOnDetach = true` contexts (like `TaskbarActivityContext`), destroying the view
     *   is equivalent to destroying the context.
     * - For `destroyOnDetach = false` contexts (like `RecentsSurfaceContext`), the view is
     *   transient, but the context is persistent. In this case, calling this method is terminal for
     *   the context, so calling it prematurely during intermediate view recreation will permanently
     *   destroy the context's lifecycle.
     */
    fun onViewDestroyed() {
        onViewDetached()
        if (
            !lifecycleRegistryWrapper.currentState.isAtLeast(CREATED) &&
                lifecycleRegistryWrapper.currentState != DESTROYED
        ) {
            lifecycleRegistryWrapper.currentState = CREATED
        }
        lifecycleRegistryWrapper.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
    }
}
