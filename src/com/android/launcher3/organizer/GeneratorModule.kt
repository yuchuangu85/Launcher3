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

package com.android.launcher3.organizer

import com.android.launcher3.organizer.data.repository.DefaultTopicProvider
import com.android.launcher3.organizer.domain.interactor.HeuristicScreenPlacer
import com.android.launcher3.organizer.domain.interactor.ItemInfoClassifier
import com.android.launcher3.organizer.data.PackageManagerItemInfoClassifier
import com.android.launcher3.organizer.domain.interactor.Placer
import com.android.launcher3.organizer.domain.interactor.PresetTemplateGenerator
import com.android.launcher3.organizer.domain.interactor.TemplateGenerator
import com.android.launcher3.organizer.domain.interactor.TopicProvider
import com.android.launcher3.organizer.domain.interactor.CreationSession
import com.android.launcher3.organizer.domain.interactor.ScreenCreationSession
import com.android.launcher3.organizer.domain.interactor.FolderCreationSession
import com.android.launcher3.organizer.domain.interactor.ScreenSession
import com.android.launcher3.organizer.domain.interactor.FolderSession
import com.android.launcher3.organizer.domain.interactor.UserSignalProvider
import com.android.launcher3.organizer.data.WorkspaceSignalProvider
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds

@Module
abstract class GeneratorModule {

    @Binds
    @LauncherGenerator
    @OrganizerScope
    abstract fun bindLauncherTopicProvider(impl: DefaultTopicProvider): TopicProvider

    @Binds
    @LauncherGenerator
    @OrganizerScope
    abstract fun bindLauncherTemplateGenerator(
        impl: PresetTemplateGenerator
    ): TemplateGenerator

    @Binds
    @LauncherGenerator
    @OrganizerScope
    abstract fun bindLauncherPlacer(impl: HeuristicScreenPlacer): Placer

    @Binds
    @ScreenSession
    @OrganizerScope
    abstract fun bindScreenCreationSession(impl: ScreenCreationSession): CreationSession

    @Binds
    @FolderSession
    @OrganizerScope
    abstract fun bindFolderCreationSession(impl: FolderCreationSession): CreationSession

    @Binds
    @IntoSet
    @OrganizerScope
    abstract fun bindWorkspaceSignalProvider(impl: WorkspaceSignalProvider): UserSignalProvider

    @Multibinds
    abstract fun multibindUserSignalProviders(): Set<@JvmSuppressWildcards UserSignalProvider>
    companion object {
        @Provides
        @LauncherGenerator
        @OrganizerScope
        fun provideLauncherClassifier(
            packageManagerItemInfoClassifier: PackageManagerItemInfoClassifier,
        ): ItemInfoClassifier {
            return packageManagerItemInfoClassifier
        }

    }
}
