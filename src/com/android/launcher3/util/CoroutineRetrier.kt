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

import android.util.Log
import kotlinx.coroutines.delay

private const val TAG = "CoroutineRetrier"

/**
 * Result of [CoroutineRetrier.execute] run, containing success/failure and attempt count.
 */
sealed class RetryResult<out T> {
    abstract val attempts: Int

    data class Success<out T>(override val attempts: Int, val value: T) : RetryResult<T>()
    data class Failure(override val attempts: Int, val exception: Throwable) : RetryResult<Nothing>()

    fun getOrThrow(): T = when (this) {
        is Success -> value
        is Failure -> throw exception
    }
}

/**
 * Utility class to retry suspend blocks with exponential backoff.
 *
 * Use this class instead of [RetryingExecutor] when the task to be retried is a
 * suspend function or needs to run in a coroutine scope. [RetryingExecutor] is
 * designed for callback-based execution on a thread with an Android [android.os.Handler]
 * (typically the UI thread) and is not coroutine-friendly.
 */
class CoroutineRetrier(
    private val maxAttempts: Int,
    private val initialDelayMs: Long,
    private val factor: Double = 2.0,
    private val shouldRetry: (Throwable) -> Boolean = { true }
) {

    /**
     * Executes the [block] and retries on failure.
     *
     * @param actionName Name of the action being retried, used in log messages.
     * @param block The suspend block to execute.
     */
    suspend fun <T> execute(actionName: String, block: suspend () -> T): RetryResult<T> {
        var currentDelay = initialDelayMs
        var attempts = 0
        repeat(maxAttempts - 1) {
            attempts++
            try {
                return RetryResult.Success(attempts, block())
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                if (!shouldRetry(e)) {
                    return RetryResult.Failure(attempts, e)
                }
                Log.e(
                    TAG,
                    "Failed to $actionName. Attempt $attempts/$maxAttempts failed. " +
                        "Retrying in ${currentDelay}ms...",
                    e
                )
            }
            delay(currentDelay)
            currentDelay = (currentDelay * factor).toLong()
        }
        attempts++
        return try {
            RetryResult.Success(attempts, block())
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            RetryResult.Failure(attempts, e)
        }
    }
}
