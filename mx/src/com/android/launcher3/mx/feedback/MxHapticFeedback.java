package com.android.launcher3.mx.feedback;

import android.content.Context;
import android.os.SystemClock;
import android.os.VibrationEffect;

import com.android.launcher3.ConstantItem;
import com.android.launcher3.EncryptionType;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.util.VibratorWrapper;

/** Small, system-aware haptic vocabulary for MX launcher interactions. */
public final class MxHapticFeedback {
    public static final ConstantItem<Boolean> ENABLED =
            new ConstantItem<>("mx_haptic_feedback", true, true, EncryptionType.ENCRYPTED,
                    Boolean.class);
    private static final long PAGE_MIN_INTERVAL_MS = 45;
    private static long sLastPageHaptic;

    private MxHapticFeedback() { }

    public static boolean isEnabled(Context context) {
        return LauncherPrefs.get(context).get(ENABLED);
    }

    public static void page(Context context) {
        if (!isEnabled(context)) return;
        long now = SystemClock.uptimeMillis();
        if (now - sLastPageHaptic < PAGE_MIN_INTERVAL_MS) return;
        sLastPageHaptic = now;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                0.65f,
                VibratorWrapper.EFFECT_CLICK);
    }

    public static void dragStart(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK));
    }

    public static void iconPlaced(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                0.9f,
                VibratorWrapper.EFFECT_CLICK);
    }

    public static void dropFailed(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK));
    }

    public static void folderOpened(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(VibratorWrapper.EFFECT_CLICK);
    }

    public static void folderClosed(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                0.8f,
                VibratorWrapper.EFFECT_CLICK);
    }

    public static void fireworkLaunch(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                0.55f,
                VibratorWrapper.EFFECT_CLICK);
    }

    public static void fireworkBurst(Context context) {
        if (!isEnabled(context)) return;
        VibratorWrapper.INSTANCE.get(context).vibrate(
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK));
    }
}
