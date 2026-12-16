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

package com.android.launcher3.views

import android.app.PendingIntent
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.util.Executors
import com.android.launcher3.util.TestActivityContext
import com.android.launcher3.util.TestUtil
import com.google.common.truth.Truth.assertThat
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@SmallTest
@RunWith(AndroidJUnit4::class)
class ActivityContextTest {
    @get:Rule val ctx = TestActivityContext()

    @Test
    fun closeOnDestroy_closes_closable() {
        var closed = false
        ctx.closeOnDestroy { closed = true }

        assertFalse(closed)
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) { ctx.onViewDestroyed() }

        assertTrue(closed)
    }

    /**
     * Verifies that lookupContextNoThrow returns the ActivityContext directly when passed an
     * instance.
     */
    @Test
    fun lookupContextNoThrow_withActivityContext_returnsInstance() {
        val result = ActivityContext.lookupContextNoThrow<TestActivityContext>(ctx)
        assertSame(ctx, result)
    }

    /** Verifies that lookupContextNoThrow recursively unwraps ContextWrapper instances. */
    @Test
    fun lookupContextNoThrow_withContextWrapper_unwrapsAndReturnsActivityContext() {
        val wrappedContext = ContextWrapper(ctx)
        val doubleWrappedContext = ContextWrapper(wrappedContext)

        val result = ActivityContext.lookupContextNoThrow<TestActivityContext>(doubleWrappedContext)
        assertSame(ctx, result)
    }

    /**
     * Verifies that lookupContextNoThrow returns null when passed a context not wrapping an
     * ActivityContext.
     */
    @Test
    fun lookupContextNoThrow_withUnrelatedContext_returnsNull() {
        val unrelatedContext = ctx.applicationContext

        val result = ActivityContext.lookupContextNoThrow<TestActivityContext>(unrelatedContext)
        assertNull(result)
    }

    /** Verifies that lookupContext throws IllegalArgumentException for an unrelated context. */
    @Test
    fun lookupContext_withUnrelatedContext_throwsIllegalArgumentException() {
        val unrelatedContext = ctx.applicationContext

        assertThrows(IllegalArgumentException::class.java) {
            ActivityContext.lookupContext<TestActivityContext>(unrelatedContext)
        }
    }

    /**
     * Verifies that closeOnDestroy closes the resource immediately if the context is already
     * destroyed.
     */
    @Test
    fun closeOnDestroy_whenAlreadyDestroyed_closesImmediately() {
        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) { ctx.onViewDestroyed() }

        var closed = false
        ctx.closeOnDestroy { closed = true }

        TestUtil.runOnExecutorSync(Executors.MAIN_EXECUTOR) {}
        assertTrue(closed)
    }

    /** Verifies that sendPendingIntentWithAnimation executes successfully when view is null. */
    @Test
    fun sendPendingIntentWithAnimation_withNullView_executesSuccessfully() {
        val intent = Intent(Intent.ACTION_VIEW)
        val pendingIntent =
            PendingIntent.getActivity(
                ctx,
                0,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        val callback = ctx.sendPendingIntentWithAnimation(null, pendingIntent, null)
        assertThat(callback).isNotNull()
    }
}
