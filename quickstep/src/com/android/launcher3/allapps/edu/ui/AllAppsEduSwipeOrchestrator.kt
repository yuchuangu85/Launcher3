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

import android.app.Activity
import android.util.Log
import android.view.MotionEvent
import android.view.ViewTreeObserver
import com.android.launcher3.Launcher
import com.android.launcher3.LauncherPrefs
import com.android.launcher3.LauncherState
import com.android.launcher3.statemanager.StateManager.StateListener
import com.android.launcher3.util.ActivityLifecycleCallbacksAdapter
import com.android.launcher3.util.EdgeEffectCompat
import com.android.launcher3.util.OnboardingPrefs
import kotlin.time.Duration.Companion.days

/**
 * Listens for page switch attempts and orchestrates the all apps education tip.
 *
 * The tip is shown after a certain number of consecutive swipes.
 */
class AllAppsEduSwipeOrchestrator(private val launcher: Launcher) :
    EdgeEffectCompat(launcher), StateListener<LauncherState>, ActivityLifecycleCallbacksAdapter {

    private val prefs = LauncherPrefs.get(launcher)

    private val windowFocusChangeListener =
        ViewTreeObserver.OnWindowFocusChangeListener { hasFocus ->
            if (!hasFocus) {
                reset()
            }
        }

    init {
        launcher.stateManager.addStateListener(this)
        launcher.registerActivityLifecycleCallbacks(this)
        launcher.dragLayer.viewTreeObserver.addOnWindowFocusChangeListener(windowFocusChangeListener)
    }

    override fun onStateTransitionStart(toState: LauncherState) {
        if (toState != LauncherState.NORMAL) {
            reset()
        }
    }

    override fun onActivityPaused(activity: Activity) {
        if (activity === launcher) {
            reset()
        }
    }

    override fun onActivityStopped(activity: Activity) {
        if (activity === launcher) {
            reset()
        }
    }

    override fun onActivityDestroyed(activity: Activity) {
        if (activity === launcher) {
            unregister()
        }
    }

    private val tipsShownTimestampsHistory: List<Long>
        get() =
            prefs.get(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS).split(",").mapNotNull {
                it.toLongOrNull()
            }

    /**
     * Stores the timestamps of the first and last consecutive over-swipes on the last workspace
     * page.
     */
    private var firstSwipeTimestamp: Long = 0
    private var lastSwipeTimestamp: Long = 0
    private var swipeCount: Int = 0
    private var hasTriggeredForCurrentGesture = false

    override fun onPull(deltaDistance: Float, displacement: Float) {
        super.onPull(deltaDistance, displacement)
        handleOverscroll()
    }

    override fun onPullDistance(
        deltaDistance: Float,
        displacement: Float,
        ev: MotionEvent?,
    ): Float {
        handleOverscroll()
        return super.onPullDistance(deltaDistance, displacement, ev)
    }

    override fun onAbsorb(velocity: Int) {
        super.onAbsorb(velocity)
        handleOverscroll()
    }

    override fun onRelease() {
        super.onRelease()
        hasTriggeredForCurrentGesture = false
    }

    private fun handleOverscroll() {
        if (!hasTriggeredForCurrentGesture) {
            hasTriggeredForCurrentGesture = true
            onOverscrollAttempt()
        }
    }

    private fun onOverscrollAttempt() {
        val now = System.currentTimeMillis()

        if (swipeCount > 0) {
            val totalIntervalExceeded = now - firstSwipeTimestamp >= MAX_TOTAL_SWIPE_INTERVAL_MS
            val lastIntervalExceeded = now - lastSwipeTimestamp >= MAX_SWIPE_INTERVAL_MS

            if (totalIntervalExceeded || lastIntervalExceeded) {
                resetTimestamps()
            }
        }

        if (swipeCount == 0) {
            firstSwipeTimestamp = now
        }
        lastSwipeTimestamp = now
        swipeCount++

        if (swipeCount >= SWIPE_TRIGGER_COUNT) {
            resetTimestamps()
            showAllAppsEduTip(now)
        }
    }

    private fun showAllAppsEduTip(now: Long) {
        if (!shouldShowAllAppsEduTip(now)) {
            return
        }
        Log.d(TAG, "Should show all apps edu")
        AllAppsEduFloatingView.show(launcher)
        val existingTimestamps = prefs.get(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS)
        val updatedTimestamps =
            if (existingTimestamps.isEmpty()) "$now" else "$now,$existingTimestamps"
        prefs.put(LauncherPrefs.ALL_APPS_TIP_SHOWN_TIMESTAMPS, updatedTimestamps)
    }

    /**
     * Checks if the user is eligible for the tip.
     *
     * @return `true` if all persistent conditions are met, `false` otherwise.
     */
    fun isEligible(): Boolean {
        val now = System.currentTimeMillis()

        // Negative feedback check: the user has given negative feedback
        if (AllAppsEduPrefs(launcher).hasNegativeFeedback) {
            return false
        }

        // Device age check: the user has activated the device for more than X days
        if (
            now - prefs.get(LauncherPrefs.NON_RESTORED_INITIAL_TIMESTAMP) >=
                ALL_APPS_TIPS_MAX_ACTIVATION_AGE_DAYS.days.inWholeMilliseconds
        ) {
            return false
        }

        // All Apps history check: the user has opened All Apps more than X times
        if (
            OnboardingPrefs.ALL_APPS_VISITED_COUNT.get(launcher) >=
                ALL_APPS_TIPS_MAX_ALL_APPS_HISTORY_COUNT
        ) {
            return false
        }

        // The history string is prepended with the newest timestamp, so the list is sorted
        // descendingly (latest to earliest).
        // Lifetime limit check: the user has seen the tip more than X times
        if (tipsShownTimestampsHistory.size >= ALL_APPS_TIPS_MAX_PER_LIFETIME) {
            return false
        }

        return true
    }

    /**
     * Performs preliminary checks to determine if the All Apps education tip should be shown.
     *
     * @param now The current time in milliseconds.
     * @return `true` if all conditions are met, `false` otherwise.
     */
    private fun shouldShowAllAppsEduTip(now: Long): Boolean {
        if (!isEligible()) {
            Log.d(TAG, "Eligibility check not passed")
            unregister()
            return false
        }

        fun fail(reason: String, shouldUnregister: Boolean = true): Boolean {
            Log.d(TAG, "$reason check not satisfied")
            if (shouldUnregister) unregister()
            return false
        }

        // Day limit check: the user has seen the tip more than X times in one day
        if (
            tipsShownTimestampsHistory.getOrNull(ALL_APPS_TIPS_MAX_PER_DAY - 1)?.let {
                now - it < 1.days.inWholeMilliseconds
            } ?: false
        ) {
            return fail("Day limit", shouldUnregister = false)
        }
        // Week limit check: the user has seen the tip more than X times in one week
        if (
            tipsShownTimestampsHistory.getOrNull(ALL_APPS_TIPS_MAX_PER_WEEK - 1)?.let {
                now - it < 7.days.inWholeMilliseconds
            } ?: false
        ) {
            return fail("Week limit", shouldUnregister = false)
        }
        return true
    }

    private fun unregister() {
        launcher.workspace.setEndEdgeEffect(null)
        launcher.stateManager.removeStateListener(this)
        launcher.unregisterActivityLifecycleCallbacks(this)
        if (launcher.dragLayer.viewTreeObserver.isAlive) {
            launcher.dragLayer.viewTreeObserver.removeOnWindowFocusChangeListener(
                windowFocusChangeListener
            )
        }
    }

    fun resetTimestamps() {
        firstSwipeTimestamp = 0
        lastSwipeTimestamp = 0
        swipeCount = 0
    }

    /** Resets the consecutive swipe counter. */
    private fun reset() {
        resetTimestamps()
    }

    companion object {
        private const val TAG = "AllAppsEduSwipeOrchestrator"
        // How many consecutive swipes should trigger the all apps edu.
        private const val SWIPE_TRIGGER_COUNT = 2
        // The maximum time allowed between two adjacent swipes.
        private const val MAX_SWIPE_INTERVAL_MS = 3000
        // The maximum time allowed between the first and last consecutive swipes.
        private const val MAX_TOTAL_SWIPE_INTERVAL_MS = 3000
        // The maximum number of All Apps history before suppressing the edu.
        const val ALL_APPS_TIPS_MAX_ALL_APPS_HISTORY_COUNT = 5
        // The maximum days since phone activation before suppressing the edu.
        private const val ALL_APPS_TIPS_MAX_ACTIVATION_AGE_DAYS = 14
        // The maximum number of tips shown in one day.
        private const val ALL_APPS_TIPS_MAX_PER_DAY = 1
        // The maximum number of tips shown in one week.
        private const val ALL_APPS_TIPS_MAX_PER_WEEK = 2
        // The maximum number of tips shown for lifetime.
        private const val ALL_APPS_TIPS_MAX_PER_LIFETIME = 3
    }
}
