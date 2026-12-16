/*
 * Copyright (C) 2024 The Android Open Source Project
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

package com.android.quickstep.util;

import static com.android.quickstep.util.QuickstepProtoLogGroup.RECENTS_SURFACE;
import static com.android.quickstep.util.QuickstepProtoLogGroup.isProtoLogInitialized;

import android.app.ActivityManager;
import android.util.Log;
import android.window.DesktopExperienceFlags;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.android.internal.protolog.ProtoLog;
import com.android.internal.protolog.common.IProtoLogGroup;
import com.android.launcher3.Flags;

/**
 * Proxy class used for Recents Surface ProtoLog support.
 * <p>
 * This file will have all of its static strings in the
 * {@link ProtoLog#d(IProtoLogGroup, String, Object...)} calls replaced by dynamic code/strings.
 * <p>
 * When a new Recents Surface log needs to be added to the codebase, add it here under a new unique
 * method. Or, if an existing entry needs to be modified, simply update it here.
 */
public class RecentsSurfaceProtoLogProxy {
    private static final boolean IS_RECENTS_WINDOW_PROTOLOG_ENABLED =
            new DesktopExperienceFlags.DesktopExperienceFlag(Flags::enableRecentsWindowProtoLog,
                    false, Flags.FLAG_ENABLE_RECENTS_WINDOW_PROTO_LOG).isTrue();

    private static boolean willProtoLog() {
        return IS_RECENTS_WINDOW_PROTOLOG_ENABLED && isProtoLogInitialized();
    }

    private static void logToLogcatIfNeeded(String message, Object... args) {
        if (!willProtoLog() || !RECENTS_SURFACE.isLogToLogcat()) {
            Log.d(RECENTS_SURFACE.getTag(), String.format(message, args));
        }
    }

    public static void logOnStateSetStart(int displayId, @NonNull String stateName) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onStateSetStart: displayId=%d, state=%s",
                    displayId,
                    stateName);
        }
        logToLogcatIfNeeded("onStateSetStart: displayId=%d, state=%s", displayId, stateName);
    }

    public static void logOnStateSetEnd(int displayId, @NonNull String stateName) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onStateSetEnd: displayId=%d, state=%s",
                    displayId,
                    stateName);
        }
        logToLogcatIfNeeded("onStateSetEnd: displayId=%d, state=%s", displayId, stateName);
    }

    public static void logOnRepeatStateSetAborted(int displayId, @NonNull String stateName) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onRepeatStateSetAborted: displayId=%d, state=%s",
                    displayId,
                    stateName);
        }
        logToLogcatIfNeeded("onRepeatStateSetAborted: displayId=%d, state=%s",
                displayId,
                stateName);
    }

    public static void logShowRecentsSurface(
            int displayId, boolean isShowing, boolean surfaceViewIsNull) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "Showing recents surface: displayId=%d, isShowing=%b, surfaceViewIsNull=%b",
                    displayId,
                    isShowing,
                    surfaceViewIsNull);
        }
        logToLogcatIfNeeded(
                "Showing recents surface: displayId=%d, isShowing=%b, surfaceViewIsNull=%b",
                displayId,
                isShowing,
                surfaceViewIsNull);
    }

    public static void logHideRecentsSurface(int displayId, boolean isShowing) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "Hiding recents surface: displayId=%d, isShowing=%b",
                    displayId,
                    isShowing);
        }
        logToLogcatIfNeeded(
                "Hiding recents surface: displayId=%d, isShowing=%b",
                displayId,
                isShowing);
    }

    public static void logOnOverviewOverlayLeashInvalidated(int displayId) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onOverviewOverlayLeashInvalidated: displayId=%d",
                    displayId);
        }
        logToLogcatIfNeeded("onOverviewOverlayLeashInvalidated: displayId=%d", displayId);
    }

    public static void logCleanUpSurfaceControlViewHostInternal(int displayId) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "cleanUpSurfaceControlViewHostInternal: displayId=%d",
                    displayId);
        }
        logToLogcatIfNeeded("cleanUpSurfaceControlViewHostInternal: displayId=%d", displayId);
    }

    public static void logOnActivityRestartAttempt(
            int displayId, @NonNull ActivityManager.RunningTaskInfo taskInfo) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onActivityRestartAttempt: displayId=%d, taskInfo=%s",
                    displayId,
                    taskInfo.toString());
        }
        logToLogcatIfNeeded("onActivityRestartAttempt: displayId=%d, taskInfo=%s",
                displayId,
                taskInfo.toString());
    }

    public static void logOnTaskMovedToFront(
            int displayId, @NonNull ActivityManager.RunningTaskInfo taskInfo) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "onTaskMovedToFront: displayId=%d, taskInfo=%s",
                    displayId,
                    taskInfo.toString());
        }
        logToLogcatIfNeeded("onTaskMovedToFront: displayId=%d, taskInfo=%s",
                displayId,
                taskInfo.toString());
    }

    public static void logCreateSurfaceControlViewHostInternal(
            int displayId,
            @Nullable Object surfaceControlViewHost,
            @Nullable Object currentHostToken,
            @Nullable Object newHostToken) {
        if (willProtoLog()) {
            ProtoLog.d(RECENTS_SURFACE,
                    "createSurfaceControlViewHostInternal: displayId=%d, "
                            + "surfaceControlViewHost=%s, currentHostToken=%s, newHostToken=%s",
                    displayId,
                    surfaceControlViewHost,
                    currentHostToken,
                    newHostToken);
        }
        logToLogcatIfNeeded("createSurfaceControlViewHostInternal: displayId=%d, "
                        + "surfaceControlViewHost=%s, currentHostToken=%s, newHostToken=%s",
                displayId,
                surfaceControlViewHost,
                currentHostToken,
                newHostToken);
    }
}
