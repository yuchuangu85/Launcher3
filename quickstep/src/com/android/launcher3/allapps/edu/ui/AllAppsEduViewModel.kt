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

package com.android.launcher3.allapps.edu.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * An ephemeral view model for [AllAppsEduFloatingView] that holds the state necessary to show the
 * UI and handles shared preferences for user feedback.
 */
class AllAppsEduViewModel(private val eduPrefs: AllAppsEduPrefs) {

    var positiveFeedbackSelected by mutableStateOf(false)
    var negativeFeedbackSelected by mutableStateOf(false)

    val isDismissingState = mutableStateOf(false)
    val isDraggingOrSettlingState = mutableStateOf(false)

    fun onThumbsUpClick(selected: Boolean, handleClose: () -> Unit) {
        positiveFeedbackSelected = selected
        if (selected) {
            negativeFeedbackSelected = false
            handleClose()
        }
    }

    fun onThumbsDownClick(selected: Boolean) {
        negativeFeedbackSelected = selected
        if (selected) {
            positiveFeedbackSelected = false
        }
    }

    /** Persists negative feedback and disable this edu for the user. */
    fun persistFeedback() {
        eduPrefs.hasNegativeFeedback = negativeFeedbackSelected
    }
}
