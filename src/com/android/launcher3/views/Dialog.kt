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

import android.app.Dialog
import android.provider.Settings
import android.view.Window.FEATURE_NO_TITLE
import android.view.WindowManager.LayoutParams
import androidx.annotation.VisibleForTesting
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.platform.ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.android.launcher3.AbstractFloatingView
import com.android.launcher3.R
import com.android.launcher3.util.Themes
import com.android.launcher3.util.ViewEx.OutlineProvider

/** Type alias for a simple dialog. */
typealias SimpleDialog = com.android.launcher3.views.Dialog<SimpleDialogViewModel>

/**
 * Dialog which, if the [android.Manifest.permission.SYSTEM_ALERT_WINDOW] permission is held, is
 * rendered above all application windows.
 */
@Suppress("IllegalUseOfCustomDialog")
class Dialog<T : DialogViewModel<T>>(
    val activityContext: ActivityContext,
    @get:VisibleForTesting val viewModel: T,
) : DialogScope {
    @VisibleForTesting var dialog: Dialog? = null
    @VisibleForTesting var content: ComposeView? = null
    private var listener: ListenerView? = null

    /** Returns whether the dialog is currently showing. */
    fun isShowing() = dialog?.isShowing == true

    /** Dismisses the dialog. */
    override fun dismiss() {
        dialog?.dismiss()
    }

    /** Shows the dialog with an animation. */
    fun show() {
        if (dialog != null) {
            return
        }

        val context = activityContext.asContext()

        val dialog =
            object : Dialog(context) {
                    override fun onStart() {
                        super.onStart()
                        window?.setWindowAnimations(R.style.DialogAnimation)
                    }

                    override fun onWindowFocusChanged(hasFocus: Boolean) {
                        super.onWindowFocusChanged(hasFocus)
                        if (!hasFocus) {
                            dismiss()
                        }
                    }
                }
                .also(::dialog::set)

        with(dialog.window!!) {
            requestFeature(FEATURE_NO_TITLE)
            setBackgroundDrawableResource(android.R.color.transparent)
            setLayout(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

            with(decorView) {
                clipToOutline = true
                elevation = context.resources.getDimension(R.dimen.dialog_elevation)
                outlineProvider = OutlineProvider {
                    it.setRoundRect(0, 0, width, height, Themes.getDialogCornerRadius(context))
                }

                setViewTreeLifecycleOwner(activityContext)
                setViewTreeSavedStateRegistryOwner(activityContext)
            }

            with(attributes) {
                flags = flags and LayoutParams.FLAG_DIM_BEHIND.inv()
                if (Settings.canDrawOverlays(context)) {
                    type = LayoutParams.TYPE_APPLICATION_OVERLAY
                }
            }
        }

        content =
            ComposeView(context)
                .apply {
                    // NOTE: Using the default view composition strategy results in immediate
                    // disposal during window detachment, but that sometimes results in a crash when
                    // [dismiss()] is called from a composable's event loop. To handle that case,
                    // bind the view's composition to the [activityContext] lifecycle and then
                    // dispose of it explicitly from [onDismiss()] to prevent memory leaks.
                    setViewCompositionStrategy(DisposeOnViewTreeLifecycleDestroyed)
                    setContent { DialogView(viewModel) }
                }
                .also(dialog::setContentView)

        dialog.setOnDismissListener { onDismiss() }
        dialog.setOnShowListener { onShow() }
        dialog.setTitle(viewModel.title)
        dialog.show()
    }

    private fun onDismiss() {
        viewModel.onDismiss?.invoke()
        listener = listener?.run(activityContext.dragLayer::removeView).let { null }
        content = content?.setViewCompositionStrategy(DestroyNow).let { null }
        dialog = null
    }

    private fun onShow() {
        listener =
            ListenerView(activityContext.asContext(), AbstractFloatingView.TYPE_DIALOG_LISTENER)
                .apply { setListener(::dismiss) }
                .also(activityContext.dragLayer::addView)
    }
}

/**
 * [ViewCompositionStrategy] which immediately disposes of the view composition. Using this strategy
 * results in uninstallation of the previous strategy, thereby cleaning up any lingering memory
 * references that might otherwise leak.
 */
private object DestroyNow : ViewCompositionStrategy {
    override fun installFor(view: AbstractComposeView): () -> Unit {
        view.disposeComposition()
        return {}
    }
}
