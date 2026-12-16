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

package com.android.launcher3.tapl

import java.util.EnumSet

/**
 * Categories of implicit checks that can be enabled or disabled in TAPL.
 *
 * An **implicit check** is an assertion performed by TAPL that is NOT strictly required for the
 * test to assert what was intended. E.g. verifying that the Taskbar is visible after entering
 * Overview, or checking that the device has not locked when returning home.
 *
 * While implicit checks provide secondary test coverage across Launcher components without needing
 * explicit test cases, they can also cause a test to fail on low-priority or unrelated issues
 * outside the CUJ under test.
 *
 * Tests can configure which categories of implicit checks are enabled via
 * [LauncherInstrumentation.setEnabledImplicitChecks]. By default, all implicit checks are enabled
 * ([ImplicitCheck.ALL]) to preserve coverage unless a test explicitly sets enabled checks.
 *
 * @see LauncherInstrumentation.setEnabledImplicitChecks
 * @see LauncherInstrumentation.getEnabledImplicitChecks
 */
enum class ImplicitCheck {
    /** Checks related to All Apps (e.g. verifying Private Space container buttons) */
    ALL_APPS,

    /** Checks related to the Bubble Bar and expanded bubble views */
    BUBBLES,

    /**
     * Checks related to the Workspace / Home screen (e.g. verifying Workspace visibility or absence
     * during container transitions).
     */
    HOMESCREEN,

    /** Checks verifying that the Keyboard Quick Switch view is absent during transitions. */
    KEYBOARD_QUICK_SWITCH,

    /** Checks related to Overview/Recents (e.g. verifying actions view visibility). */
    OVERVIEW,

    /**
     * System-level checks for functionality outside Launcher (e.g. the device has not locked,
     * navigation mode and display rotation mismatches).
     */
    SYSTEM,

    /**
     * Checks related to the Taskbar (e.g. verifying Taskbar presence/absence in Overview or
     * Workspace, Taskbar width/bounds, and transient Taskbar state).
     */
    TASKBAR,

    /**
     * Checks related to the Widget Picker (e.g. verifying widget catalog presence or absence on
     * other screens).
     */
    WIDGET_PICKER;

    companion object {
        /** Set containing all checks enabled. */
        @JvmField val ALL: EnumSet<ImplicitCheck> = EnumSet.allOf(ImplicitCheck::class.java)

        /** Set containing all checks disabled */
        @JvmField val NONE: EnumSet<ImplicitCheck> = EnumSet.noneOf(ImplicitCheck::class.java)

        /**
         * Creates an [EnumSet] containing the specified [ImplicitCheck] categories.
         *
         * Using multiple can be useful for tests that span multiple subteam surfaces (e.g. dragging
         * an icon from Taskbar to Home screen):
         * ```
         * launcher.setEnabledImplicitChecks(
         *     ImplicitCheck.of(ImplicitCheck.HOMESCREEN, ImplicitCheck.TASKBAR)
         * );
         * ```
         *
         * @param checks the checks to include.
         * @return an [EnumSet] containing the given checks, or [NONE] if no checks are provided.
         */
        @JvmStatic
        fun of(vararg checks: ImplicitCheck): EnumSet<ImplicitCheck> =
            if (checks.isEmpty()) NONE else EnumSet.copyOf(checks.toList())
    }
}
