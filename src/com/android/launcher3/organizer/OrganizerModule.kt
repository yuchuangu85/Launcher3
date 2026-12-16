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

import com.android.launcher3.celllayout.CellPosMapper
import com.android.launcher3.logging.InstanceId
import com.android.launcher3.logging.InstanceIdSequence
import com.android.launcher3.model.BgDataModel
import com.android.launcher3.model.IModelWriter
import com.android.launcher3.model.ModelWriterFactory
import com.android.launcher3.organizer.data.repository.WallpaperRepository
import com.android.launcher3.organizer.data.repository.WallpaperRepositoryImpl
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepository
import com.android.launcher3.organizer.data.repository.WidgetPreviewRepositoryImp
import com.android.launcher3.util.SimpleBlurHelper
import com.android.launcher3.util.SimpleBlurHelperImpl
import dagger.Binds
import dagger.Module
import dagger.Provides

/** Module providing UI-specific dependencies for the Organizer subgraph. */
@Module
abstract class OrganizerModule {

    @Binds abstract fun bindSimpleBlurHelper(impl: SimpleBlurHelperImpl): SimpleBlurHelper

    @Binds abstract fun bindWallpaperRepository(impl: WallpaperRepositoryImpl): WallpaperRepository

    @Binds
    abstract fun bindWidgetsPreviewRepository(
        impl: WidgetPreviewRepositoryImp
    ): WidgetPreviewRepository

    companion object {
        /** Provides an [IModelWriter] instance for the organizer flows. */
        @Provides
        @OrganizerScope
        fun provideModelWriter(factory: ModelWriterFactory): IModelWriter {
            return factory.create(
                verifyChanges = true,
                cellPosMapper = CellPosMapper.DEFAULT,
                modificationSource = BgDataModel.ModificationSource.ModelTask,
                owner = null,
            )
        }

        @Provides
        @OrganizerScope
        fun provideSessionInstanceId(): InstanceId {
            return InstanceIdSequence().newInstanceId()
        }
    }
}
