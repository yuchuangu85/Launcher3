package com.android.launcher3.mx.compat;

import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.util.Log;

import java.util.Collections;
import java.util.Map;

/** Permission fallback for optional activity overrides before Launcher holds the HOME role. */
public final class LauncherAppsCompat {

    private LauncherAppsCompat() { }

    /** Keeps ordinary activities available when shortcut-host access is denied. */
    public static Map<String, LauncherActivityInfo> getActivityOverridesOrEmpty(
            LauncherApps launcherApps) {
        try {
            return launcherApps.getActivityOverrides();
        } catch (SecurityException e) {
            Log.w("LauncherAppsCompat", "Activity overrides denied; using no overrides", e);
            return Collections.emptyMap();
        }
    }
}
