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

package com.android.launcher3.organizer.domain.interactor

import com.android.launcher3.concurrent.annotations.BackgroundContext
import com.android.launcher3.organizer.OrganizerScope
import javax.inject.Inject
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext

@OrganizerScope
class UserSignalAggregator @Inject constructor(
    private val providers: Set<@JvmSuppressWildcards UserSignalProvider>,
    @BackgroundContext private val bgContext: CoroutineContext
) {
    suspend fun getAggregatedSignals(): String = withContext(bgContext) {
        val deferredSignals = providers.map { provider ->
            async {
                provider.getSignals()
            }
        }
        val allSignals = deferredSignals.awaitAll().flatten()
        allSignals.joinToString("\n") { "${it.source}: ${it.content}" }
    }
}
