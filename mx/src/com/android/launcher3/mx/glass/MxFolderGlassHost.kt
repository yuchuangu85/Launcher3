package com.android.launcher3.mx.glass

/**
 * Implemented by the folder blur helper when it can draw MX glass panels (Quickstep flavors).
 * [com.android.launcher3.folder.Folder] asks it for the panel color so the open animation, which
 * animates towards that color, ends on the translucent glass body instead of the opaque default.
 */
interface MxFolderGlassHost {

    /** Whether the selected glass style replaces the folder panel color. */
    fun overridesFolderBackground(): Boolean

    /** Translucent glass body color; only valid when [overridesFolderBackground] is true. */
    fun folderBackgroundColor(): Int
}
