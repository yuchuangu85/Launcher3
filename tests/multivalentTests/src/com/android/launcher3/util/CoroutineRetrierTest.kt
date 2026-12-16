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

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class CoroutineRetrierTest {

    private val testDispatcher = StandardTestDispatcher()

    @Test
    fun execute_succeedsFirstTry() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(maxAttempts = 3, initialDelayMs = 100L)
            var callCount = 0
            val result = retrier.execute("Test") {
                callCount++
                "success"
            }
            assertThat(result).isInstanceOf(RetryResult.Success::class.java)
            val successResult = result as RetryResult.Success
            assertThat(successResult.value).isEqualTo("success")
            assertThat(successResult.attempts).isEqualTo(1)
            assertThat(callCount).isEqualTo(1)
        }

    @Test
    fun execute_retriesOnFailure_andSucceeds() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(maxAttempts = 3, initialDelayMs = 100L, factor = 2.0)
            var callCount = 0
            val result = retrier.execute("Test") {
                callCount++
                if (callCount < 3) {
                    throw IOException("Temporary failure")
                }
                "success"
            }
            assertThat(result).isInstanceOf(RetryResult.Success::class.java)
            val successResult = result as RetryResult.Success
            assertThat(successResult.value).isEqualTo("success")
            assertThat(successResult.attempts).isEqualTo(3)
            assertThat(callCount).isEqualTo(3)
        }

    @Test
    fun execute_failsCompletelyAfterMaxAttempts() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(maxAttempts = 3, initialDelayMs = 100L, factor = 2.0)
            var callCount = 0
            val result = retrier.execute("Test") {
                callCount++
                throw IOException("Permanent failure")
            }
            assertThat(result).isInstanceOf(RetryResult.Failure::class.java)
            val failureResult = result as RetryResult.Failure
            assertThat(failureResult.exception).isInstanceOf(IOException::class.java)
            assertThat(failureResult.attempts).isEqualTo(3)
            assertThat(callCount).isEqualTo(3)
        }

    @Test
    fun execute_doesNotRetry_whenShouldRetryReturnsFalse() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(
                maxAttempts = 3,
                initialDelayMs = 100L,
                shouldRetry = { it !is IllegalArgumentException }
            )
            var callCount = 0
            val result = retrier.execute("Test") {
                callCount++
                throw IllegalArgumentException("Fatal failure")
            }
            assertThat(result).isInstanceOf(RetryResult.Failure::class.java)
            val failureResult = result as RetryResult.Failure
            assertThat(failureResult.exception).isInstanceOf(IllegalArgumentException::class.java)
            assertThat(failureResult.attempts).isEqualTo(1)
            assertThat(callCount).isEqualTo(1) // Should not retry
        }

    @Test
    fun execute_doesNotRetry_onCancellationException() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(maxAttempts = 3, initialDelayMs = 100L)
            var callCount = 0
            var exceptionThrown: Throwable? = null
            try {
                retrier.execute("Test") {
                    callCount++
                    throw CancellationException("Cancelled")
                }
            } catch (e: Throwable) {
                exceptionThrown = e
            }
            assertThat(exceptionThrown).isInstanceOf(CancellationException::class.java)
            assertThat(callCount).isEqualTo(1) // Should not retry
        }

    @Test
    fun execute_appliesBackoffDelay() =
        runTest(testDispatcher) {
            val retrier = CoroutineRetrier(maxAttempts = 3, initialDelayMs = 100L, factor = 2.0)
            var callCount = 0
            var result: RetryResult<String>? = null

            // Start execution in a child coroutine so we can control time in parent
            val job = launch {
                result = retrier.execute("Test") {
                    callCount++
                    throw IOException("Failure")
                }
            }

            // First attempt runs immediately
            testScheduler.advanceTimeBy(10) // Small progress
            runCurrent()
            assertThat(callCount).isEqualTo(1)

            // Next attempt should run after 100ms
            testScheduler.advanceTimeBy(90) // Total 100ms
            runCurrent()
            assertThat(callCount).isEqualTo(2)

            // Next attempt should run after 200ms (100 * 2.0)
            testScheduler.advanceTimeBy(190) // Total 290ms
            runCurrent()
            assertThat(callCount).isEqualTo(2) // Not yet
            testScheduler.advanceTimeBy(10) // Total 300ms
            runCurrent()
            assertThat(callCount).isEqualTo(3)

            job.join()
            assertThat(result).isInstanceOf(RetryResult.Failure::class.java)
            val failureResult = result as RetryResult.Failure
            assertThat(failureResult.attempts).isEqualTo(3)
        }
}
