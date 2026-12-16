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
@file:JvmName("ViewUtils")
package com.android.quickstep.util

import android.view.View
import android.view.ViewTreeObserver

/**
 * Executes the given [action] when the view gains window focus.
 *
 * The action is only executed once, and the listener is removed after the action is executed.
 */
public fun View.doOnWindowFocusOnce(action: Runnable) {
    if (hasWindowFocus()) {
        action.run()
    } else {
        var attachListener: View.OnAttachStateChangeListener? = null
        val focusListener = object : ViewTreeObserver.OnWindowFocusChangeListener {
            override fun onWindowFocusChanged(hasFocus: Boolean) {
                if (hasFocus) {
                    viewTreeObserver.removeOnWindowFocusChangeListener(this)
                    attachListener?.let { removeOnAttachStateChangeListener(it) }
                    action.run()
                }
            }
        }
        viewTreeObserver.addOnWindowFocusChangeListener(focusListener)

        // To prevent the focus listener from being leaked, also remove it when the view is
        // detached from the window in case it never gained focus.
        attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}

            override fun onViewDetachedFromWindow(v: View) {
                v.viewTreeObserver.removeOnWindowFocusChangeListener(focusListener)
                v.removeOnAttachStateChangeListener(this)
            }
        }
        addOnAttachStateChangeListener(attachListener)
    }
}
