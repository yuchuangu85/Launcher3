package com.android.launcher3.mx.dagger

import com.android.launcher3.mx.folder.MxLargeFolderShortcuts
import com.android.launcher3.popup.PopupDataMapper
import com.android.launcher3.popup.PopupDataRepository.Companion.POPUP_DATA_MAPPER
import dagger.Module
import dagger.Provides
import dagger.multibindings.IntoSet
import javax.inject.Named

/** MX bindings for the launcher activity component. */
@Module
object MxActivityContextModule {

    @Provides
    @IntoSet
    @Named(POPUP_DATA_MAPPER)
    fun largeFolderShortcuts(): PopupDataMapper = MxLargeFolderShortcuts
}
