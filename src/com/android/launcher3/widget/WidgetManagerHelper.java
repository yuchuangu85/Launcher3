/*
 * Copyright (C) 2014 The Android Open Source Project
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

package com.android.launcher3.widget;

import static com.android.app.animation.Interpolators.STANDARD_ACCELERATE;
import static com.android.app.animation.Interpolators.STANDARD_DECELERATE;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.PropertyValuesHolder;
import android.annotation.TargetApi;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.os.UserHandle;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RemoteViews;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.RequiresApi;
import androidx.annotation.VisibleForTesting;

import com.android.launcher3.R;
import com.android.launcher3.logging.FileLog;
import com.android.launcher3.model.data.LauncherAppWidgetInfo;
import com.android.launcher3.pm.UserCache;
import com.android.launcher3.util.PackageUserKey;
import com.android.launcher3.mx.compat.WidgetFlagsCompat;
import com.android.launcher3.widget.custom.CustomWidgetManager;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Utility class to working with {@link AppWidgetManager}
 */
public class WidgetManagerHelper {

    private static final String TAG = "WidgetManagerHelper";
    //TODO: replace this with OPTION_APPWIDGET_RESTORE_COMPLETED b/63667276
    public static final String WIDGET_OPTION_RESTORE_COMPLETED = "appWidgetRestoreCompleted";

    final AppWidgetManager mAppWidgetManager;
    final Context mContext;
    private final boolean mWidgetsEnabled;

    public WidgetManagerHelper(Context context) {
        this(context, AppWidgetManager.getInstance(context));
    }

    @VisibleForTesting
    public WidgetManagerHelper(Context context, AppWidgetManager appWidgetManager) {
        mContext = context;
        mAppWidgetManager = appWidgetManager;
        mWidgetsEnabled = mContext.getResources().getBoolean(R.bool.config_widgets_enabled);
    }

    /**
     * @see AppWidgetManager#getAppWidgetInfo(int)
     */
    @Nullable
    public LauncherAppWidgetProviderInfo getLauncherAppWidgetInfo(
            int appWidgetId, ComponentName componentName) {

        // For custom widgets.
        if (appWidgetId <= LauncherAppWidgetInfo.CUSTOM_WIDGET_ID) {
            return CustomWidgetManager.INSTANCE.get(mContext).getWidgetProvider(componentName);
        }

        AppWidgetProviderInfo info = mAppWidgetManager.getAppWidgetInfo(appWidgetId);
        if (info == null) {
            FileLog.w(TAG,
                    "getLauncherAppWidgetInfo: AppWidgetManager returned null AppWidgetInfo for"
                            + " appWidgetId=" + appWidgetId
                            + ", componentName=" + componentName);
            return null;
        }
        return LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, info);
    }

    /**
     * @see AppWidgetManager#getInstalledProvidersForPackage(String, UserHandle)
     */
    @TargetApi(Build.VERSION_CODES.O)
    public List<AppWidgetProviderInfo> getAllProviders(@Nullable PackageUserKey packageUser) {
        if (!mWidgetsEnabled) {
            return Collections.emptyList();
        }

        if (packageUser == null) {
            return allWidgetsSteam(mContext).collect(Collectors.toList());
        }

        try {
            return mAppWidgetManager.getInstalledProvidersForPackage(
                    packageUser.mPackageName, packageUser.mUser);
        } catch (IllegalStateException e) {
            // b/277189566: Launcher will load the widget when it gets the user-unlock event.
            // If exception is thrown because of device is locked, it means a race condition occurs
            // that the user got locked again while launcher is processing the event. In this case
            // we should return empty list.
            Log.e(TAG, "getAllProviders: Error getting installed providers for"
                    + " package=" + packageUser.mPackageName, e);
            return Collections.emptyList();
        }
    }

    /**
     * @see AppWidgetManager#bindAppWidgetIdIfAllowed(int, UserHandle, ComponentName, Bundle)
     */
    public boolean bindAppWidgetIdIfAllowed(int appWidgetId, AppWidgetProviderInfo info,
            Bundle options) {
        if (!mWidgetsEnabled) {
            return false;
        }
        if (appWidgetId <= LauncherAppWidgetInfo.CUSTOM_WIDGET_ID) {
            return true;
        }
        return mAppWidgetManager.bindAppWidgetIdIfAllowed(
                appWidgetId, info.getProfile(), info.provider, options);
    }

    public LauncherAppWidgetProviderInfo findProvider(ComponentName provider, UserHandle user) {
        if (!mWidgetsEnabled) {
            return null;
        }
        for (AppWidgetProviderInfo info :
                getAllProviders(new PackageUserKey(provider.getPackageName(), user))) {
            if (info.provider.equals(provider)) {
                return LauncherAppWidgetProviderInfo.fromProviderInfo(mContext, info);
            }
        }
        Log.w(TAG, "findProvider: No App Widget Provider found for component=" + provider
                + " user=" + user);
        return null;
    }

    /**
     * Returns if a AppWidgetProvider has marked a widget restored
     */
    public boolean isAppWidgetRestored(int appWidgetId) {
        return mWidgetsEnabled && mAppWidgetManager.getAppWidgetOptions(appWidgetId)
                .getBoolean(WIDGET_OPTION_RESTORE_COMPLETED);
    }


    /**
     * Load RemoteViews preview for this provider if available.
     *
     * @param info           The provider info for the widget you want to preview.
     * @param widgetCategory The widget category for which you want to display previews.
     * @return Returns the widget preview that matches selected category, if available.
     */
    @Nullable
    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    public RemoteViews loadGeneratedPreview(@NonNull AppWidgetProviderInfo info,
            int widgetCategory) {
        if (!WidgetFlagsCompat.areGeneratedPreviewsEnabled()) return null;
        return mAppWidgetManager.getWidgetPreview(info.provider, info.getProfile(), widgetCategory);
    }

    private static Stream<AppWidgetProviderInfo> allWidgetsSteam(Context context) {
        AppWidgetManager awm = context.getSystemService(AppWidgetManager.class);
        return Stream.concat(
                UserCache.INSTANCE.get(context)
                        .getUserProfiles()
                        .stream()
                        .flatMap(u -> awm.getInstalledProvidersForProfile(u).stream()),
                CustomWidgetManager.INSTANCE.get(context).stream());
    }

    /**
     * Animates the transition from the old widget state (captured as a snapshot)
     * to the new widget layout.
     *
     * @param hostView the host container view (e.g. LauncherAppWidgetHostView)
     * @param newView the new view being bound
     * @param snapshot a snapshot of the previous layout/state
     * @param onComplete callback executed when the animation finishes
     * @return the Animator set representing the transition animation
     */
    public static Animator animateCrossFadeToNewWidget(
            @NonNull ViewGroup hostView,
            @NonNull View newView,
            @NonNull Drawable snapshot,
            @Nullable Runnable onComplete) {
        if (snapshot.getBounds().isEmpty()) {
            snapshot.setBounds(0, 0, hostView.getWidth(), hostView.getHeight());
        }
        snapshot.setAlpha(255);
        hostView.getOverlay().add(snapshot);

        float initialScaleDuringRevealAnim = 0.8f;
        newView.setAlpha(0f);
        newView.setScaleX(initialScaleDuringRevealAnim);
        newView.setScaleY(initialScaleDuringRevealAnim);

        // 1. Fade out the snapshot of the old layout
        ObjectAnimator fadeOut = ObjectAnimator.ofInt(snapshot, "alpha", 255, 0);
        fadeOut.setDuration(200);
        fadeOut.setInterpolator(STANDARD_ACCELERATE);
        fadeOut.addUpdateListener(animation -> hostView.invalidate());
        fadeOut.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                hostView.getOverlay().remove(snapshot);
            }
        });

        // 2. Fade in and scale up the new view
        ObjectAnimator alphaIn = ObjectAnimator.ofFloat(newView, View.ALPHA, 0f, 1f);
        alphaIn.setDuration(200);
        PropertyValuesHolder scaleX = PropertyValuesHolder
                .ofFloat(View.SCALE_X, initialScaleDuringRevealAnim, 1f);
        PropertyValuesHolder scaleY = PropertyValuesHolder
                .ofFloat(View.SCALE_Y, initialScaleDuringRevealAnim, 1f);
        ObjectAnimator scaleIn = ObjectAnimator.ofPropertyValuesHolder(newView, scaleX, scaleY);
        scaleIn.setDuration(300);

        AnimatorSet widgetInSet = new AnimatorSet();
        widgetInSet.playTogether(alphaIn, scaleIn);
        widgetInSet.setInterpolator(STANDARD_DECELERATE);
        widgetInSet.setStartDelay(200);

        AnimatorSet animSet = new AnimatorSet();
        animSet.playTogether(fadeOut, widgetInSet);
        animSet.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                if (onComplete != null) {
                    onComplete.run();
                }
            }
        });
        animSet.start();
        return animSet;
    }
}
