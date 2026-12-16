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

import android.content.Context
import android.view.GestureDetector
import android.view.MotionEvent

/** Interface to receive a callback when an All Apps gesture is detected. */
interface AllAppsEduGestureListener {
    fun onGestureDetected()
}

class AllAppsEduGestureDetector(context: Context, private val listener: AllAppsEduGestureListener) :
    GestureDetector.SimpleOnGestureListener() {

    private val gestureDetector = GestureDetector(context, this)
    var gestureHandled = false
        private set

    /**
     * Returns `true` if a swipe up gesture has been detected and handled. When this returns `true`,
     * the caller should intercept and consume the touches.
     */
    fun shouldInterceptTouch(): Boolean {
        return gestureHandled
    }

    /**
     * Processes the given motion event to detect swipe gestures.
     *
     * @param event The motion event to process.
     */
    fun onTouchEvent(event: MotionEvent) {
        gestureDetector.onTouchEvent(event)
    }

    override fun onDown(e: MotionEvent): Boolean {
        return true
    }

    override fun onScroll(
        e1: MotionEvent?,
        e2: MotionEvent,
        distanceX: Float,
        distanceY: Float,
    ): Boolean {
        return maybeHandleGesture(e1, e2)
    }

    override fun onFling(
        e1: MotionEvent?,
        e2: MotionEvent,
        velocityX: Float,
        velocityY: Float,
    ): Boolean {
        return maybeHandleGesture(e1, e2)
    }

    private fun maybeHandleGesture(e1: MotionEvent?, e2: MotionEvent): Boolean {
        if (gestureHandled) return false

        if (e1 != null && (e1.y - e2.y) > ALL_APPS_SWIPE_UP_DISTANCE_THRESHOLD_PX) {
            gestureHandled = true
            listener.onGestureDetected()
            return true
        }
        return false
    }

    companion object {
        private const val ALL_APPS_SWIPE_UP_DISTANCE_THRESHOLD_PX = 150
    }
}
