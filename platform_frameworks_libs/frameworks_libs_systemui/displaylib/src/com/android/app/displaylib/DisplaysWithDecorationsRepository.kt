/*
 * Copyright (C) 2025 The Android Open Source Project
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

package com.android.app.displaylib

import android.content.res.Configuration
import android.graphics.Rect
import android.util.Log
import android.view.IDisplayWindowListener
import android.view.IWindowManager
import android.window.DesktopExperienceFlags.ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.scan
import kotlinx.coroutines.flow.stateIn

/** Provides the displays with decorations. */
interface DisplaysWithDecorationsRepository {
    /** A [StateFlow] that maintains a set of display IDs that should have system decorations. */
    val displayIdsWithSystemDecorations: StateFlow<Set<Int>>
}

@Singleton
class DisplaysWithDecorationsRepositoryImpl
@Inject
constructor(
    private val windowManager: IWindowManager,
    bgApplicationScope: CoroutineScope,
    displayRepository: DisplayRepository,
) : DisplaysWithDecorationsRepository {

    private val decorationEvents: Flow<Event> = callbackFlow {
        val callback =
            object : IDisplayWindowListener.Stub() {
                override fun onDisplayAddSystemDecorations(displayId: Int) {
                    if (ENABLE_DISPLAY_CONTENT_MODE_MANAGEMENT.isTrue()) {
                        Log.i(TAG, "onDisplayAddSystemDecorations: displayId=$displayId")
                        trySend(Event.Add(displayId))
                    } else {
                        if (shouldShowSystemDecors(displayId)) {
                            Log.i(TAG, "onDisplayAddSystemDecorations: displayId=$displayId")
                            trySend(Event.Add(displayId))
                        } else {
                            Log.i(
                                TAG,
                                "onDisplayAddSystemDecorations: displayId=$displayId. Not propagating event as decor should not be shown.",
                            )
                        }
                    }
                }

                override fun onDisplayRemoveSystemDecorations(displayId: Int) {
                    Log.i(TAG, "onDisplayRemoveSystemDecorations: displayId=$displayId")
                    trySend(Event.Remove(displayId))
                }

                override fun onDesktopModeEligibleChanged(displayId: Int) {}

                override fun onDisplayAnimationsDisabledChanged(displayId: Int, enabled: Boolean) {}

                override fun onDisplayAdded(p0: Int) {}

                override fun onDisplayConfigurationChanged(p0: Int, p1: Configuration?) {}

                override fun onDisplayRemoved(p0: Int) {}

                override fun onFixedRotationStarted(p0: Int, p1: Int) {}

                override fun onFixedRotationFinished(p0: Int) {}

                override fun onKeepClearAreasChanged(
                    p0: Int,
                    p1: MutableList<Rect>?,
                    p2: MutableList<Rect>?,
                ) {}
            }
        try {
            windowManager.registerDisplayWindowListener(callback)
        } catch (e: SecurityException) {
            close()
            return@callbackFlow
        }
        awaitClose { windowManager.unregisterDisplayWindowListener(callback) }
    }

    private fun shouldShowSystemDecors(displayId: Int): Boolean =
        try {
            windowManager.shouldShowSystemDecors(displayId)
        } catch (e: SecurityException) {
            // An ordinary HOME app cannot query this privileged window-manager API.
            displayId == android.view.Display.DEFAULT_DISPLAY
        }

    private val initialDisplayIdsWithDecorations: Set<Int> =
        displayRepository.displayIds.value
            .filter(::shouldShowSystemDecors)
            .toSet()

    private val _displayIdsWithSystemDecorations: Flow<Set<Int>> =
        decorationEvents.scan(initialDisplayIdsWithDecorations) { displayIds: Set<Int>, event: Event
            ->
            when (event) {
                is Event.Add -> displayIds + event.displayId
                is Event.Remove -> displayIds - event.displayId
            }
        }

    /**
     * A [StateFlow] that maintains a set of display IDs that should have system decorations.
     *
     * Only displays that are currently recognized as available by [DisplayRepository] are included
     * in this set. This prevents race conditions where decorations might be requested for a display
     * before it is fully registered in the system.
     *
     * The set is initialized with displays that qualify for system decorations based on
     * [WindowManager.shouldShowSystemDecors].
     */
    override val displayIdsWithSystemDecorations: StateFlow<Set<Int>> =
        combine(_displayIdsWithSystemDecorations, displayRepository.displayIds) { decors, available
                ->
                Log.i(
                    TAG,
                    "Displays with decorations or displays changed. Displays with decorations: $decors, All available displays: $available",
                )
                decors.intersect(available)
            }
            .distinctUntilChanged()
            .stateIn(
                scope = bgApplicationScope,
                started = SharingStarted.WhileSubscribed(),
                initialValue = initialDisplayIdsWithDecorations,
            )

    private sealed class Event(val displayId: Int) {
        class Add(displayId: Int) : Event(displayId)

        class Remove(displayId: Int) : Event(displayId)
    }

    private companion object {
        const val TAG = "DisplaysWithDecorRepo"
    }
}
