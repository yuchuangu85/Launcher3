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

package com.android.launcher3.dagger

import com.android.launcher3.organizer.LauncherGenerator
import com.android.launcher3.organizer.OrganizerScope
import com.android.launcher3.organizer.domain.interactor.ItemInfoClassifier
import com.android.launcher3.organizer.domain.interactor.Placer
import com.android.launcher3.organizer.domain.interactor.TemplateGenerator
import com.android.launcher3.organizer.domain.interactor.TopicProvider
import dagger.Binds
import dagger.Module

/** Launcher-specific bridge module that selects the Launcher generator implementation. */
@Module
interface BuildGeneratorModule {
    @Binds
    @OrganizerScope
    fun bindClassifier(@LauncherGenerator impl: ItemInfoClassifier): ItemInfoClassifier

    @Binds
    @OrganizerScope
    fun bindTopicProvider(@LauncherGenerator impl: TopicProvider): TopicProvider

    @Binds
    @OrganizerScope
    fun bindTemplateGenerator(@LauncherGenerator impl: TemplateGenerator): TemplateGenerator

    @Binds
    @OrganizerScope
    fun bindPlacer(@LauncherGenerator impl: Placer): Placer
}
