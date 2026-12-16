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

package com.android.launcher3.display

import android.os.HandlerThread
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.testutil.rule.LazyInitRule.Companion.lazyRule
import com.android.launcher3.util.DaggerSingletonTracker
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.SafeCloseable
import com.android.launcher3.util.SandboxApplication
import com.android.launcher3.util.TestUtil
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.spy

@SmallTest
@RunWith(AndroidJUnit4::class)
class OverlayChangeHandlerTest {

    @get:Rule val mockitoRule = MockitoJUnit.rule()
    @get:Rule val contextSpy = lazyRule { spy(SandboxApplication()) }

    private val context: SandboxApplication by contextSpy
    @Mock private lateinit var lifecycle: DaggerSingletonTracker

    private lateinit var uiThread: HandlerThread
    private lateinit var uiExecutor: LooperExecutor
    private lateinit var underTest: OverlayChangeHandler

    @Before
    fun setup() {
        uiThread =
            HandlerThread("test-ui-executor", Process.THREAD_PRIORITY_DEFAULT).apply {
                start()
            }
        uiExecutor = LooperExecutor(uiThread.looper, Process.THREAD_PRIORITY_DEFAULT)
        underTest = OverlayChangeHandler(context, uiExecutor, lifecycle)
    }

    @After
    fun tearDown() {
        TestUtil.runOnExecutorSync(uiExecutor) {}
        uiThread.quit()
        uiThread.join()
    }

    @Test
    fun addCallback_returnsSafeCloseable_whichRemovesCallback() {
        var callCount = 0
        val closeable = underTest.addCallback { callCount++ }

        underTest.onOverlayChanged()
        assertThat(callCount).isEqualTo(1)

        closeable.close()
        underTest.onOverlayChanged()
        assertThat(callCount).isEqualTo(1)
    }

    @Test
    fun broadcast_reentrantModification_doesNotThrowConcurrentModificationException() {
        val executedCallbacks = mutableListOf<String>()
        var closeable2: SafeCloseable? = null

        val callback1 = Runnable {
            executedCallbacks.add("cb1")
            // Re-entrant remove during iteration
            closeable2?.close()
            // Re-entrant add during iteration
            underTest.addCallback { executedCallbacks.add("cb3") }
        }
        val callback2 = Runnable {
            executedCallbacks.add("cb2")
        }

        underTest.addCallback(callback1)
        closeable2 = underTest.addCallback(callback2)

        // Must not throw ConcurrentModificationException
        underTest.onOverlayChanged()

        // cb1 and cb2 run from snapshot; cb3 will run on the NEXT broadcast
        assertThat(executedCallbacks).containsExactly("cb1", "cb2").inOrder()

        executedCallbacks.clear()
        underTest.onOverlayChanged()
        // cb2 was removed, cb3 was added
        assertThat(executedCallbacks).containsExactly("cb1", "cb3").inOrder()
    }
}
