package com.android.launcher3.mx.folder;

import android.content.Context;

import com.android.launcher3.ConstantItem;
import com.android.launcher3.EncryptionType;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;

public enum MxFolderOpenMode {
    POPUP("popup", R.string.mx_folder_open_mode_popup),
    IMMERSIVE("immersive", R.string.mx_folder_open_mode_immersive),
    FULLSCREEN("fullscreen", R.string.mx_folder_open_mode_fullscreen);

    public static final ConstantItem<String> PREF = LauncherPrefs.backedUpItem(
            "mx_folder_open_mode", POPUP.key, EncryptionType.ENCRYPTED);

    public final String key;
    public final int label;

    MxFolderOpenMode(String key, int label) {
        this.key = key;
        this.label = label;
    }

    public static MxFolderOpenMode fromKey(String key) {
        for (MxFolderOpenMode mode : values()) {
            if (mode.key.equals(key)) return mode;
        }
        return POPUP;
    }

    public static MxFolderOpenMode get(Context context) {
        return fromKey(LauncherPrefs.get(context).get(PREF));
    }

    public static boolean isImmersive(Context context) {
        return get(context) == IMMERSIVE;
    }
}
