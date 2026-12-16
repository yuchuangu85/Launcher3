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

package com.android.launcher3.overlay

import android.view.View
import android.view.ViewGroup
import com.android.launcher3.views.ActivityContext
import com.android.systemui.plugins.shared.LauncherOverlayManager.LauncherOverlayTouchProxy

/**
 * Defines the contract for a host application (e.g., a Launcher) that
 * integrates with the overlay library. The host must provide implementations
 * for these methods to supply the library with necessary views, configurations,
 * and system-level interactions.
 */
interface OverlayHost : ActivityContext {
    /**
     * Provides the root view group of the host's view hierarchy.
     *
     * This view group is used by the library as a parent for adding and
     * removing transient views, such as the `StartingWindowView` (it is visible
     * while main discoverfeed is loading), and for applying surface
     * transactions. It is typically the top-level `DragLayer` in the Launcher.
     *
     * **Called from:** `OverlayManager` during initialization and for managing
     * the starting window.
     *
     * @return The root `ViewGroup` of the host application.
     */
    fun getLauncherRootViewGroup(): ViewGroup

    /**
     * Provides the primary view from the host used for transitions.
     *
     * This view is used to synchronize the translation of overlay components
     * with the host's main content area during gestures, ensuring a seamless
     * visual transition.
     *
     * **Called from:** Overlay components during initialization.
     *
     * @return The transition view from the host.
     */
    fun getOverlayTransitionView(): View

    /**
     * Called by the library to update the host's `Workspace` scroll progress.
     *
     * This allows the host to apply its own visual effects (like parallax or
     * fading) that are synchronized with the overlay swipe gesture.
     *
     * **Called from:** `OverlayManager` inside `onOverlayScrollChanged`.
     *
     * @param progress The scroll progress, from 0.0 (fully closed) to 1.0
     * (fully open).
     */
    fun onOverlayScrollChanged(progress: Float)

    /**
     * Called by the library to set the `LauncherOverlayTouchProxy`.
     *
     * This allows the host to handle touch events that are passed through the
     * overlay.
     *
     * **Called from:** `OverlayManager` during initialization.
     *
     * @param launcherOverlayTouchProxy The `LauncherOverlayTouchProxy` to set.
     */
    fun setLauncherOverlay(
        launcherOverlayTouchProxy: LauncherOverlayTouchProxy?
      )

    /**
     * Called by the library to recreate the overlay.
     *
     * This allows the host to recreate the overlay view hierarchy, including
     * any views that are managed by the overlay library. This is necessary to
     * ensure that the overlay is updated correctly when the host's activity is
     * recreated (e.g., due to configuration changes).
     *
     * **Called from:** `OverlayManager` during initialization and when the
     * overlay needs to be updated.
     */
    fun recreateOverlay()

    /**
     * Returns true if the overlay page is allowed to be shown.
     *
     * @return True if the overlay page is allowed, false otherwise.
     */
    fun isOverlayAllowed(): Boolean

    /**
     * Called when the host activity is destroyed.
     */
    fun onActivityDestroyed() {}
}
