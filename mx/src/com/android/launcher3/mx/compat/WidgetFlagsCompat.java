package com.android.launcher3.mx.compat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;

/** Compatibility boundary for optional widget flags unavailable to standalone Launcher installs. */
public final class WidgetFlagsCompat {

    private static final String WIDGET_FLAGS_CLASS = "android.appwidget.flags.Flags";

    private WidgetFlagsCompat() { }

    /** Returns whether the platform exposes and enables widget engagement metrics. */
    public static boolean isEngagementMetricsEnabled() {
        return invokeFlag("engagementMetrics");
    }

    /** Returns whether the platform exposes and enables generated widget previews. */
    public static boolean areGeneratedPreviewsEnabled() {
        return invokeFlag("generatedPreviews");
    }

    private static boolean invokeFlag(String methodName) {
        try {
            Class<?> flagsClass = Class.forName(WIDGET_FLAGS_CLASS);
            Method method = flagsClass.getMethod(methodName);
            Object result = method.invoke(null);
            return result instanceof Boolean && (Boolean) result;
        } catch (ClassNotFoundException | NoSuchMethodException | IllegalAccessException
                | InvocationTargetException | SecurityException | LinkageError e) {
            return false;
        }
    }
}
