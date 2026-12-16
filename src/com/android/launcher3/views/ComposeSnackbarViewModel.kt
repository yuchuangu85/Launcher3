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

package com.android.launcher3.views

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.annotation.MainThread
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.launcher3.R
import java.lang.ref.WeakReference
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * An ephemeral ViewModel pattern controller that manages a single [SnackbarRequest], handles
 * automated timeout timers (with hover-to-reset support), and fully owns the window overlay
 * lifecycle. Snackbars are dismissed on outside clicks, so users should only be able to activate
 * one Snackbar at a time.
 */
class ComposeSnackbarViewModel(
    activity: ActivityContext,
    private val themeRes: Int,
    private val viewModelScope: CoroutineScope = CoroutineScope(Dispatchers.Main + SupervisorJob()),
) {
    private val activityRef = WeakReference(activity)

    private var composeView: ComposeView? = null
    private var timeoutJob: Job? = null
    private var isHovered = false

    // States observed directly by Compose UI
    var currentRequest by mutableStateOf<SnackbarRequest?>(null)
        private set

    var visible by mutableStateOf(false)
        private set

    var wasActionClicked = false
        private set

    init {
        activity.lifecycle.addObserver(
            object : DefaultLifecycleObserver {
                override fun onDestroy(owner: LifecycleOwner) {
                    viewModelScope.cancel()
                    if (!wasActionClicked) {
                        currentRequest?.onDismissed?.run()
                    }
                    removeWindowImmediate()
                    owner.lifecycle.removeObserver(this)
                }
            }
        )
    }

    @MainThread
    fun show(request: SnackbarRequest) {
        timeoutJob?.cancel()

        // If there's an active request, flush its dismiss callback immediately before overwriting
        if (currentRequest != null && !wasActionClicked) {
            currentRequest?.onDismissed?.run()
        }

        currentRequest = request
        wasActionClicked = false
        isHovered = false

        if (composeView == null) {
            if (!setupWindowOverlay()) {
                Log.e(TAG, "Failed to setup window overlay. Aborting snackbar.")
                removeWindowImmediate()
                return
            }
        }

        visible = true
        startDismissTimer(request.dismissTimeout)
    }

    @MainThread
    fun dismiss() {
        if (currentRequest != null && !wasActionClicked) {
            visible = false
            timeoutJob?.cancel()
        }
    }

    @MainThread
    fun handleActionClick() {
        if (wasActionClicked || currentRequest == null) return
        wasActionClicked = true
        currentRequest?.onActionClicked?.run()
        visible = false
        timeoutJob?.cancel()
    }

    @MainThread
    fun setHovered(hovered: Boolean) {
        if (wasActionClicked || currentRequest == null) return
        if (isHovered == hovered) return
        isHovered = hovered

        if (hovered) {
            timeoutJob?.cancel()
        } else {
            currentRequest?.dismissTimeout?.let { startDismissTimer(it) }
        }
    }

    private fun startDismissTimer(timeout: Duration) {
        timeoutJob?.cancel()
        timeoutJob =
            viewModelScope.launch {
                delay(timeout)
                dismiss()
            }
    }

    @MainThread
    fun onDismissAnimationFinished() {
        if (visible) {
            Log.w(TAG, "onDismissAnimationFinished called while visible is true (unexpected state)")
            return
        }
        if (!wasActionClicked) {
            currentRequest?.onDismissed?.run()
        }
        removeWindowImmediate()
    }

    /**
     * Creates a dedicated window context and attaches the Compose overlay view to the window
     * manager.
     *
     * @return `true` if the window overlay was successfully established, or `false` if critical
     *   system dependencies (like the Activity reference, Display, or WindowManager) are
     *   unavailable, in which case the snackbar display should be aborted.
     */
    private fun setupWindowOverlay(): Boolean {
        val activity = activityRef.get() ?: return false
        val context = activity as Context
        val display = context.display ?: return false
        val windowContext =
            context.createWindowContext(
                display,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                null,
            )
        windowContext.setTheme(themeRes)
        val windowManager =
            windowContext.getSystemService(WindowManager::class.java) ?: return false

        val params =
            WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
                PixelFormat.TRANSLUCENT,
            )
        params.gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM

        val deviceProfile = activity.deviceProfile
        val resources = windowContext.resources
        val marginBottom = resources.getDimensionPixelSize(R.dimen.snackbar_margin_bottom)
        val isTaskbarPresent = deviceProfile.deviceProperties.taskbarConfiguration.isTaskbarPresent
        params.y = marginBottom + (if (isTaskbarPresent) deviceProfile.taskbarOffsetY else 0)

        composeView =
            ComposeView(windowContext).apply {
                setViewTreeLifecycleOwner(activity)
                setViewTreeSavedStateRegistryOwner(activity)
                setContent {
                    val request = currentRequest
                    if (request != null) {
                        SnackbarView(
                            request = request,
                            visible = visible,
                            onHoverChanged = { setHovered(it) },
                            onActionClicked = { handleActionClick() },
                            onDismissAnimationFinished = { onDismissAnimationFinished() },
                        )
                    }
                }
                setOnTouchListener(createOutsideTouchListener())
            }
        windowManager.addView(composeView, params)
        return true
    }

    /**
     * Creates a touch listener dedicated to catching outside tap interactions.
     *
     * Outside window bounds clicks are utilized exclusively to trigger immediate dismissals. Since
     * these touch inputs occur completely outside the actual layout canvas coordinates, calling
     * performClick() is semantically incorrect and would pollute accessibility streams with faulty
     * event clicks. The static lint analyzer rule is intentionally bypassed here.
     */
    @SuppressLint("ClickableViewAccessibility")
    private fun createOutsideTouchListener() =
        View.OnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                dismiss()
                true
            } else {
                false
            }
        }

    private fun removeWindowImmediate() {
        if (composeView != null) {
            try {
                composeView?.disposeComposition()
                val windowManager =
                    composeView?.context?.getSystemService(WindowManager::class.java)
                windowManager?.removeView(composeView)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "View not attached during immediate removal", e)
            }
            composeView = null
        }
        currentRequest = null
    }

    companion object {
        private const val TAG = "ComposeSnackbar"
    }
}
