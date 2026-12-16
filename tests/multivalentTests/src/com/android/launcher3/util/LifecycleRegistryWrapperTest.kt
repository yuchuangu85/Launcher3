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

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.google.common.truth.Truth.assertThat
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class LifecycleRegistryWrapperTest {

    private lateinit var backgroundExecutor: LooperExecutor

    @Before
    fun setUp() {
        backgroundExecutor = LooperExecutor("TEST_BACKGROUND_THREAD")
    }

    @After
    fun tearDown() {
        backgroundExecutor.looper.quitSafely()
    }

    @Test
    fun testLifecycleRegistryWrapper_withTargetExecutor_allowsRemoveObserverOnBackgroundThread() {
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle
                get() = error("Should not be called directly")
        }
        val wrapper = LifecycleRegistryWrapper(owner, backgroundExecutor)
        val observer = LifecycleEventObserver { _, _ -> }

        val latch = CountDownLatch(1)
        var thrownException: Throwable? = null

        backgroundExecutor.execute {
            try {
                wrapper.addObserver(observer)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_START)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
                wrapper.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
                wrapper.removeObserver(observer)
            } catch (t: Throwable) {
                thrownException = t
            } finally {
                latch.countDown()
            }
        }

        assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(thrownException).isNull()
    }

    @Test
    fun testLifecycleRegistryWrapper_defaultConstructor_enforcesMainThread() {
        val owner = object : LifecycleOwner {
            override val lifecycle: Lifecycle
                get() = error("Should not be called directly")
        }
        val wrapper = LifecycleRegistryWrapper(owner)
        val observer = LifecycleEventObserver { _, _ -> }

        val initLatch = CountDownLatch(1)
        MAIN_EXECUTOR.execute {
            wrapper.addObserver(observer)
            initLatch.countDown()
        }
        assertThat(initLatch.await(5, TimeUnit.SECONDS)).isTrue()

        val removeLatch = CountDownLatch(1)
        var thrownException: Throwable? = null

        backgroundExecutor.execute {
            try {
                wrapper.removeObserver(observer)
            } catch (t: Throwable) {
                thrownException = t
            } finally {
                removeLatch.countDown()
            }
        }

        assertThat(removeLatch.await(5, TimeUnit.SECONDS)).isTrue()
        assertThat(thrownException).isInstanceOf(IllegalStateException::class.java)
        assertThat(thrownException).hasMessageThat().contains("Method removeObserver must be called on the main thread")
    }
}
