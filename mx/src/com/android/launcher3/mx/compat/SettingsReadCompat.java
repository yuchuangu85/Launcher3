package com.android.launcher3.mx.compat;

import android.net.Uri;
import android.util.Log;

import java.util.function.BooleanSupplier;

/** Permission fallback for settings read by an ordinary installed Launcher. */
public final class SettingsReadCompat {

    private SettingsReadCompat() { }

    /** Keeps unavailable settings disabled without changing readable settings' defaults. */
    public static boolean readOrFalse(Uri keyUri, BooleanSupplier read) {
        try {
            return read.getAsBoolean();
        } catch (SecurityException e) {
            Log.w("SettingsCache", "Key not readable, assume false for " + keyUri, e);
            return false;
        }
    }
}
