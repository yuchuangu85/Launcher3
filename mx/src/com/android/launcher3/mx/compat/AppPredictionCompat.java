package com.android.launcher3.mx.compat;

import android.app.prediction.AppPredictionContext;
import android.app.prediction.AppPredictionManager;
import android.app.prediction.AppPredictor;
import android.util.Log;

/** Permission fallback for optional platform predictions in an installed Launcher. */
public final class AppPredictionCompat {

    private AppPredictionCompat() { }

    /** Leaves the predictor disabled when the system denies prediction access. */
    public static AppPredictor createSessionOrNull(
            AppPredictionManager manager, AppPredictionContext predictionContext) {
        try {
            return manager.createAppPredictionSession(predictionContext);
        } catch (SecurityException e) {
            Log.w("AppPredictionCompat", "Prediction session denied for "
                    + predictionContext.getUiSurface() + "; predictions disabled", e);
            return null;
        }
    }
}
