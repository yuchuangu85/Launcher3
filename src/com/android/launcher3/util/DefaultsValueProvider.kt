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
import android.content.res.Resources
import com.android.launcher3.Flags
import com.android.launcher3.InvariantDeviceProfile.TYPE_DESKTOP
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.dagger.LauncherComponentProvider.appComponent
import com.android.launcher3.display.DisplayController
import javax.inject.Inject

/**
 * Interface for providing default values for preferences and other configuration settings. This
 * allows different launcher builds (e.g., AOSP vs. Nexus) to specify their own default values.
 */
@LauncherAppSingleton
interface DefaultsValueProvider {
    /** Returns the default value for the two-line toggle preference. */
    val enableTwoLineToggle: Boolean

    /** Returns the default value for adding icons to the home screen upon installation. */
    val addIconToHome: Boolean

    /**
     * Whether the first screen should be excluded when determining the position to auto add an item
     * to the homescreen.
     */
    val excludeFirstScreenFromAutoAdd: Boolean

    /** Returns whether the device is currently in desktop mode. */
    val isOnDesktop: Boolean

    /** Returns whether the desktop launcher should be forced into landscape mode. */
    val forceDesktopForLandscape: Boolean

    /** Returns whether we should animate the popup menu. */
    val animatePopupMenu: Boolean

    /** Returns whether workspace item labels should always be visible. */
    val workspaceItemsLabelAlwaysVisible: Boolean

    /** Returns whether all apps floating search bar is supported. */
    val supportsAllAppsFloatingSearchBar: Boolean

    companion object {
        @JvmStatic
        fun get(context: Context): DefaultsValueProvider =
            context.appComponent.defaultsValueProvider
    }
}

/** Default implementation of {@link DefaultsValueProvider}. */
@LauncherAppSingleton
open class BaseDefaultsValueProvider
@Inject
constructor(protected val displayController: DisplayController) : DefaultsValueProvider {
    override val enableTwoLineToggle: Boolean = false

    override val addIconToHome: Boolean = true

    override val excludeFirstScreenFromAutoAdd: Boolean = true

    override val isOnDesktop: Boolean
        get() = displayController.info.deviceType == TYPE_DESKTOP

    // TODO: Default to true for all small devices once clear criteria for large vs. small devices
    // are established.
    override val animatePopupMenu: Boolean
        get() = !Flags.largeScreenPopupMenuAnimation() || !isOnDesktop

    override val workspaceItemsLabelAlwaysVisible: Boolean
        get() = isOnDesktop

    override val forceDesktopForLandscape: Boolean
        get() {
            if (!isOnDesktop) return false
            val forceLandscapeResId =
                Resources.getSystem()
                    .getIdentifier("config_desktopForceLauncherLandscape", "bool", "android")
            return forceLandscapeResId != 0 && Resources.getSystem().getBoolean(forceLandscapeResId)
        }

    override val supportsAllAppsFloatingSearchBar: Boolean
        get() = !isOnDesktop
}
