package com.android.launcher3.mx.folder;

import com.android.launcher3.ConstantItem;
import com.android.launcher3.EncryptionType;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.R;

public enum MxFolderStyle {
    CLASSIC("classic", R.string.mx_folder_style_classic, 4),
    GRID_2X2("grid_2x2", R.string.mx_folder_style_grid_2x2, 4),
    GRID_3X3("grid_3x3", R.string.mx_folder_style_grid_3x3, 9),
    CIRCLE("circle", R.string.mx_folder_style_circle, 7);

    public static final ConstantItem<String> PREF = LauncherPrefs.backedUpItem(
            "mx_folder_style", CLASSIC.key, EncryptionType.ENCRYPTED);

    public final String key;
    public final int label;
    public final int capacity;

    MxFolderStyle(String key, int label, int capacity) {
        this.key = key;
        this.label = label;
        this.capacity = capacity;
    }

    public static MxFolderStyle fromKey(String key) {
        for (MxFolderStyle style : values()) {
            if (style.key.equals(key)) return style;
        }
        return CLASSIC;
    }
}
