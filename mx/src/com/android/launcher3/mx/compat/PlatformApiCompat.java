package com.android.launcher3.mx.compat;

import android.animation.ValueAnimator;
import android.app.ActivityOptions;
import android.app.SearchManager;
import android.content.ClipDescription;
import android.os.IBinder;
import android.os.UserHandle;
import android.service.personalcontext.insight.InsightActionDetails;
import android.service.personalcontext.insight.RemoteAppFunctionAction;
import android.util.Log;
import android.view.DragEvent;
import android.view.RemoteAnimationTarget;

import androidx.annotation.Nullable;

import com.android.internal.policy.DesktopModeCompatPolicy;
import com.android.internal.policy.WindowingExemptionsInfo;
import com.android.internal.widget.remotecompose.player.RemoteComposePlayer;

import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Fallbacks for framework APIs that Android 17 QPR2 (API 37.2) added and API 37.0 devices lack.
 *
 * <p>Each call tries the QPR2 API first. The first {@link LinkageError} marks the API missing so
 * later calls go straight to the fallback instead of throwing again.
 */
public final class PlatformApiCompat {

    private static final String TAG = "PlatformApiCompat";

    private static volatile boolean sHasTargetCornerRadius = true;
    private static volatile boolean sHasSourceInfoNanos = true;
    private static volatile boolean sHasLaunchCookieObject = true;
    private static volatile boolean sHasSearchEngineRoleApi = true;
    private static volatile boolean sHasClipContentUri = true;
    private static volatile boolean sHasDragEventInputSource = true;
    private static volatile boolean sHasDragEventMetaState = true;
    private static volatile boolean sHasRemoteComposeScrollable = true;
    private static volatile boolean sHasDesktopEntryPointsPolicy = true;
    private static volatile boolean sHasRemoteAppFunctionAction = true;

    private static final boolean HAS_ANIMATOR_TRACE_NAME = hasAnimatorTraceName();

    private PlatformApiCompat() { }

    /** Returns {@code target.cornerRadius}, or {@code fallback} when the field is missing. */
    public static float getCornerRadius(RemoteAnimationTarget target, float fallback) {
        if (sHasTargetCornerRadius) {
            try {
                return target.cornerRadius;
            } catch (LinkageError e) {
                sHasTargetCornerRadius = false;
                logMissing("RemoteAnimationTarget.cornerRadius", e);
            }
        }
        return fallback;
    }

    /** Sets the launch source time, using the millisecond API when the nanosecond one is missing. */
    public static void setSourceInfoNanos(ActivityOptions options, int type, long uptimeNanos) {
        if (sHasSourceInfoNanos) {
            try {
                options.setSourceInfoNanos(type, uptimeNanos);
                return;
            } catch (LinkageError e) {
                sHasSourceInfoNanos = false;
                logMissing("ActivityOptions.setSourceInfoNanos", e);
            }
        }
        options.setSourceInfo(type, TimeUnit.NANOSECONDS.toMillis(uptimeNanos));
    }

    /**
     * Returns the launch cookie binder. API 37.0 only has {@code IBinder getLaunchCookie()}, which
     * shares its name with the QPR2 method, so it can only be reached through reflection.
     */
    @Nullable
    public static IBinder getLaunchCookieBinder(ActivityOptions options) {
        if (sHasLaunchCookieObject) {
            try {
                ActivityOptions.LaunchCookie cookie = options.getLaunchCookie();
                return cookie != null ? cookie.binder : null;
            } catch (LinkageError e) {
                sHasLaunchCookieObject = false;
                logMissing("ActivityOptions.getLaunchCookie():LaunchCookie", e);
            }
        }
        try {
            Object cookie = ActivityOptions.class.getMethod("getLaunchCookie").invoke(options);
            return cookie instanceof IBinder ? (IBinder) cookie : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /** Returns {@link SearchManager#isSearchEngineRoleAvailable()}, or false when missing. */
    public static boolean isSearchEngineRoleAvailable(SearchManager searchManager) {
        if (sHasSearchEngineRoleApi) {
            try {
                return searchManager.isSearchEngineRoleAvailable();
            } catch (LinkageError e) {
                markSearchEngineRoleApiMissing(e);
            }
        }
        return false;
    }

    /** Registers the search-engine role availability listener; does nothing when missing. */
    public static void addSearchEngineRoleAvailabilityListener(SearchManager searchManager,
            UserHandle user, Executor executor, Consumer<UserHandle> listener) {
        if (!sHasSearchEngineRoleApi) return;
        try {
            searchManager.addOnSearchEngineRoleAvailabilityChangedListenerAsUser(
                    user, executor, listener);
        } catch (LinkageError e) {
            markSearchEngineRoleApiMissing(e);
        }
    }

    /** Unregisters the search-engine role availability listener; does nothing when missing. */
    public static void removeSearchEngineRoleAvailabilityListener(SearchManager searchManager,
            UserHandle user, Consumer<UserHandle> listener) {
        if (!sHasSearchEngineRoleApi) return;
        try {
            searchManager.removeOnSearchEngineRoleAvailabilityChangedListenerAsUser(
                    user, listener);
        } catch (LinkageError e) {
            markSearchEngineRoleApiMissing(e);
        }
    }

    /** Returns {@link ClipDescription#hasContentUri()}, or null when the method is missing. */
    @Nullable
    public static Boolean hasContentUri(@Nullable ClipDescription description) {
        if (description == null || !sHasClipContentUri) return null;
        try {
            return description.hasContentUri();
        } catch (LinkageError e) {
            sHasClipContentUri = false;
            logMissing("ClipDescription.hasContentUri", e);
            return null;
        }
    }

    /** Returns {@link DragEvent#getInputSource()}, or null when the method is missing. */
    @Nullable
    public static Integer getInputSource(DragEvent event) {
        if (!sHasDragEventInputSource) return null;
        try {
            return event.getInputSource();
        } catch (LinkageError e) {
            sHasDragEventInputSource = false;
            logMissing("DragEvent.getInputSource", e);
            return null;
        }
    }

    /** Returns {@link DragEvent#getMetaState()}, or null when the method is missing. */
    @Nullable
    public static Integer getMetaState(DragEvent event) {
        if (!sHasDragEventMetaState) return null;
        try {
            return event.getMetaState();
        } catch (LinkageError e) {
            sHasDragEventMetaState = false;
            logMissing("DragEvent.getMetaState", e);
            return null;
        }
    }

    /** Returns whether the player scrolls vertically, or false when the method is missing. */
    public static boolean isVerticallyScrollable(RemoteComposePlayer player) {
        if (!sHasRemoteComposeScrollable) return false;
        try {
            return player.isVerticallyScrollable();
        } catch (LinkageError e) {
            sHasRemoteComposeScrollable = false;
            logMissing("RemoteComposePlayer.isVerticallyScrollable", e);
            return false;
        }
    }

    /**
     * Returns whether desktop entry points should be disabled for a task. Returns true (hide the
     * entry point) when the platform lacks {@link WindowingExemptionsInfo}.
     */
    public static boolean shouldDisableDesktopEntryPoints(DesktopModeCompatPolicy policy,
            Supplier<WindowingExemptionsInfo> exemptionsInfo) {
        if (!sHasDesktopEntryPointsPolicy) return true;
        try {
            return policy.shouldDisableDesktopEntryPoints(exemptionsInfo.get());
        } catch (LinkageError e) {
            sHasDesktopEntryPointsPolicy = false;
            logMissing("DesktopModeCompatPolicy.shouldDisableDesktopEntryPoints", e);
            return true;
        }
    }

    /** Returns the insight's app-function action, or null when the platform lacks it. */
    @Nullable
    public static RemoteAppFunctionAction getRemoteAppFunctionAction(
            InsightActionDetails action) {
        if (!sHasRemoteAppFunctionAction) return null;
        try {
            return action.getRemoteAppFunctionAction();
        } catch (LinkageError e) {
            sHasRemoteAppFunctionAction = false;
            logMissing("InsightActionDetails.getRemoteAppFunctionAction", e);
            return null;
        }
    }

    /**
     * Whether WM Shell's splash-screen exit animation can run. Its QPR2 implementation calls
     * {@code ValueAnimator.setTraceName}, which API 37.0 lacks.
     */
    public static boolean supportsSplashScreenExitAnimation() {
        return HAS_ANIMATOR_TRACE_NAME;
    }

    private static boolean hasAnimatorTraceName() {
        try {
            ValueAnimator.class.getMethod("setTraceName", String.class);
            return true;
        } catch (NoSuchMethodException | RuntimeException e) {
            Log.w(TAG, "ValueAnimator.setTraceName unavailable; skipping splash exit animation");
            return false;
        }
    }

    private static void markSearchEngineRoleApiMissing(LinkageError e) {
        sHasSearchEngineRoleApi = false;
        logMissing("SearchManager search-engine role API", e);
    }

    private static void logMissing(String api, LinkageError e) {
        Log.w(TAG, api + " unavailable on this platform; using fallback", e);
    }
}
