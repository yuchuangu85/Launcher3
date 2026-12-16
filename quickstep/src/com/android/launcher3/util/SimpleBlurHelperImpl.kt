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

package com.android.launcher3.util

import android.content.Context
import android.graphics.drawable.Drawable
import android.view.View
import com.android.launcher3.Utilities
import javax.inject.Inject
import javax.inject.Named

/** Blur helper implementation using hidden platform APIs. */
class SimpleBlurHelperImpl
@Inject
constructor(
    @Named(WindowBlurStateConstants.WINDOW_BLUR_STATE) private val blurState: ListenableRef<Boolean>
) : SimpleBlurHelper {

    override fun createBlurDrawable(view: View, blurRadius: Int, cornerRadius: Float): Drawable? {
        return view.viewRootImpl.createBackgroundBlurDrawable().apply {
            setBlurRadius(blurRadius)
            setCornerRadius(cornerRadius)
        }
    }

    override fun isBlurEnabled(context: Context): Boolean {
        return !Utilities.shouldReduceWorkspaceBlurUsage(context) && blurState.value
    }
}
