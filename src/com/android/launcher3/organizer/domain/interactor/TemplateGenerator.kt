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

import androidx.annotation.WorkerThread
import com.android.launcher3.organizer.domain.model.Template
import com.android.launcher3.organizer.domain.model.TemplateGenerationParams

/** Generates templates for screens */
interface TemplateGenerator {
    /**
     * Defines a layout specification for a single container (like a home screen page).
     *
     * It specifies the overall grid dimensions and a collection of [TemplateItem]s that act as
     * prioritized slots to be filled by a [Placer].
     *
     * @param params The generation parameters container.
     * @return A list of templates.
     */
    @WorkerThread
    suspend fun generateTemplates(
        params: TemplateGenerationParams
    ): List<Template>
}
