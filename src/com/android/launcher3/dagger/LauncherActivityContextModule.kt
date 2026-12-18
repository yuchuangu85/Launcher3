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
package com.android.launcher3.dagger

import com.android.launcher3.Flags
import com.android.launcher3.mx.dagger.MxActivityContextModule
import com.android.launcher3.popup.AppWidgetSystemShortcuts
import com.android.launcher3.popup.FileSystemShortcuts
import com.android.launcher3.popup.IconPopupDataSource
import com.android.launcher3.popup.PopupController
import com.android.launcher3.popup.PopupControllerImpl
import com.android.launcher3.popup.PopupDataMapper
import com.android.launcher3.popup.PopupDataRepository.Companion.ICON_POPUP_DATA_MAPPER
import com.android.launcher3.popup.PopupDataRepository.Companion.POPUP_DATA_MAPPER
import com.android.launcher3.popup.PopupDataSource
import com.android.launcher3.selection.WorkspaceSelectionManager
import com.android.launcher3.selection.WorkspaceSelectionManagerImpl
import com.android.launcher3.selection.WorkspaceSelectionManagerStub
import com.android.launcher3.views.ActivityContext
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import dagger.multibindings.Multibinds
import javax.inject.Named

/** A Module that contains [ActivityContext] related bindings */
@Module(
    includes =
        [
            ActivityContextModule::class,
            AppActivityContextModule::class,
            // MX: popup entries and other MX activity bindings.
            MxActivityContextModule::class,
        ]
)
abstract class LauncherActivityContextModule {

    @Multibinds @Named(POPUP_DATA_MAPPER) abstract fun popupDataMappers(): Set<PopupDataMapper>

    @Multibinds
    @Named(ICON_POPUP_DATA_MAPPER)
    abstract fun iconPopupDataMappers(): Set<PopupDataMapper>

    @Binds abstract fun bindPopupController(impl: PopupControllerImpl): PopupController

    companion object {

        @Provides
        @JvmStatic
        @ActivityContextSingleton
        fun provideWorkspaceSelectionManager(
            activityContext: ActivityContext
        ): WorkspaceSelectionManager {
            return if (Flags.enableWorkspaceSelection()) {
                WorkspaceSelectionManagerImpl(activityContext)
            } else {
                WorkspaceSelectionManagerStub()
            }
        }

        @Provides
        @JvmStatic
        @IntoSet
        @Named(POPUP_DATA_MAPPER)
        fun defaultPopupDataSource(): PopupDataMapper = PopupDataSource

        @Provides
        @JvmStatic
        @IntoSet
        @Named(POPUP_DATA_MAPPER)
        fun provideFilePopupDataMapper(fileShortcuts: FileSystemShortcuts): PopupDataMapper =
            fileShortcuts

        @Provides
        @JvmStatic
        @IntoSet
        @Named(POPUP_DATA_MAPPER)
        fun appWidgetPopupDataMapper(widgets: AppWidgetSystemShortcuts): PopupDataMapper = widgets

        @Provides
        @JvmStatic
        @IntoSet
        @Named(ICON_POPUP_DATA_MAPPER)
        fun iconPopupDataSource(iconSrc: IconPopupDataSource): PopupDataMapper = iconSrc
    }
}
