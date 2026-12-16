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

package com.android.quickstep

import android.app.ActivityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.quickstep.AbsSwipeUpHandler.ActivityRestartAttemptListener
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.spy
import org.mockito.kotlin.verify

@SmallTest
@RunWith(AndroidJUnit4::class)
class ActivityRestartAttemptListenerTest {

    private val mockHandler: AbsSwipeUpHandler<*, *, *> = mock()
    private lateinit var listener: ActivityRestartAttemptListener

    @Before
    fun setUp() {
        listener = ActivityRestartAttemptListener(mockHandler)
    }

    @After
    fun tearDown() {
        listener.unregister()
    }

    @Test
    fun onActivityRestartAttempt_handlerAlive_delegatesToHandler() {
        val runningTaskInfo = ActivityManager.RunningTaskInfo().apply { taskId = 123 }

        listener.onActivityRestartAttempt(
            runningTaskInfo,
            /* homeTaskVisible= */ false,
            /* clearedTask= */ false,
            /* wasVisible= */ true,
        )

        verify(mockHandler).onActivityRestartAttempt(runningTaskInfo)
    }

    @Test
    fun onActivityRestartAttempt_nullTask_doesNotDelegateToHandler() {
        listener.onActivityRestartAttempt(
            null,
            /* homeTaskVisible= */ false,
            /* clearedTask= */ false,
            /* wasVisible= */ true,
        )

        verify(mockHandler, never()).onActivityRestartAttempt(any())
    }

    @Test
    fun onActivityRestartAttempt_handlerGarbageCollected_unregistersListener() {
        fun createListenerWithShortLivedHandler(): ActivityRestartAttemptListener {
            val localHandler: AbsSwipeUpHandler<*, *, *> = mock()
            val localListener = spy(ActivityRestartAttemptListener(localHandler))
            localListener.register()
            return localListener
        }

        val collectedListener = createListenerWithShortLivedHandler()

        // Force GC to clear the weak reference
        Runtime.getRuntime().gc()
        System.runFinalization()

        val runningTaskInfo = ActivityManager.RunningTaskInfo().apply { taskId = 456 }

        collectedListener.onActivityRestartAttempt(
            runningTaskInfo,
            /* homeTaskVisible= */ false,
            /* clearedTask= */ false,
            /* wasVisible= */ true,
        )

        verify(collectedListener).unregister()
    }
}
