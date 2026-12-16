/*
 * Copyright (C) 2021 The Android Open Source Project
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
package com.android.launcher3.taskbar;

import static com.android.launcher3.util.FlagDebugUtils.appendFlag;
import static com.android.window.flags.Flags.enableDesktopTaskbarInFullscreenMode;



import androidx.annotation.IntDef;


import com.android.quickstep.SystemUiProxy;

import java.io.PrintWriter;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.StringJoiner;

/**
 * Normally Taskbar will auto-hide when entering immersive (fullscreen) apps. This controller allows
 * us to suspend that behavior in certain cases (e.g. opening a Folder or dragging an icon).
 */
public class TaskbarAutohideSuspendController implements
        TaskbarControllers.LoggableTaskbarController {

    // Taskbar window is fullscreen.
    public static final int FLAG_AUTOHIDE_SUSPEND_FULLSCREEN = 1 << 0;
    // User is dragging item.
    public static final int FLAG_AUTOHIDE_SUSPEND_DRAGGING = 1 << 1;
    // User has touched down but has not lifted finger.
    public static final int FLAG_AUTOHIDE_SUSPEND_TOUCHING = 1 << 2;
    // Taskbar EDU overlay is open above the Taskbar. */
    public static final int FLAG_AUTOHIDE_SUSPEND_EDU_OPEN = 1 << 3;
    // Taskbar is in immersive mode in overview
    public static final int FLAG_AUTOHIDE_SUSPEND_IN_LAUNCHER = 1 << 4;
    // Transient Taskbar is temporarily unstashed (pending a timeout).
    public static final int FLAG_AUTOHIDE_SUSPEND_TRANSIENT_TASKBAR = 1 << 5;
    // User has hovered the Taskbar.
    public static final int FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS = 1 << 6;
    // User has multi instance window open.
    public static final int FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN = 1 << 7;
    // User has Taskbar overflow open.
    public static final int FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW = 1 << 8;
    // Growth Framework nudge overlay is open above the Taskbar.
    public static final int FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN = 1 << 9;
    // Taskbar hiding is suspended due to expanded bubbles or animating bubbles.
    public static final int FLAG_AUTOHIDE_SUSPEND_BUBBLES = 1 << 10;
    // User is hovering the pinned Taskbar.
    public static final int FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR = 1 << 11;
    // User is hovering in the display area (bottom edge) where hover events are expected to unstash
    // autohidden desktop taskbar - generally happens before taskbar itself receives hover events.
    public static final int FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR = 1 << 12;


    @IntDef(flag = true, value = {
            FLAG_AUTOHIDE_SUSPEND_FULLSCREEN,
            FLAG_AUTOHIDE_SUSPEND_DRAGGING,
            FLAG_AUTOHIDE_SUSPEND_TOUCHING,
            FLAG_AUTOHIDE_SUSPEND_EDU_OPEN,
            FLAG_AUTOHIDE_SUSPEND_IN_LAUNCHER,
            FLAG_AUTOHIDE_SUSPEND_TRANSIENT_TASKBAR,
            FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS,
            FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN,
            FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW,
            FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN,
            FLAG_AUTOHIDE_SUSPEND_BUBBLES,
            FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR,
            FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR
    })
    @Retention(RetentionPolicy.SOURCE)
    public @interface AutohideSuspendFlag {}

    public interface StashSuspensionListener {
        void onStashSuspensionChanged(boolean isSuspended);
    }

    /** Flags that require the taskbar window to be visible. */
    private static final int FLAGS_FORCE_VISIBLE =
            FLAG_AUTOHIDE_SUSPEND_TRANSIENT_TASKBAR | FLAG_AUTOHIDE_SUSPEND_BUBBLES;

    private final TaskbarActivityContext mActivity;
    private final SystemUiProxy mSystemUiProxy;

    private @AutohideSuspendFlag int mAutohideSuspendFlags = 0;
    private StashSuspensionListener mStashSuspensionListener;

    // Counter to correctly track the enabled state of FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS,
    // as hover exit events may fire after hover enter events when moving between icons.
    private int mHoverIconCount = 0;

    public TaskbarAutohideSuspendController(TaskbarActivityContext activity) {
        mActivity = activity;
        mSystemUiProxy = SystemUiProxy.INSTANCE.get(activity);
    }

    public void onDestroy() {
        mSystemUiProxy.notifyTaskbarAutohideSuspend(false);
        mStashSuspensionListener = null;
    }

    public void setStashSuspensionListener(StashSuspensionListener listener) {
        mStashSuspensionListener = listener;
    }

    /**
     * Adds or removes the given flag, then notifies system UI proxy whether to suspend auto-hide.
     */
    public void updateFlag(@AutohideSuspendFlag int flag, boolean enabled) {
        boolean wasStashingSuspended = isTransientTaskbarStashingSuspended();
        int flagsBefore = mAutohideSuspendFlags;

        if (flag == FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS) {
            // When moving the mouse from one icon to another, the hover exit event on the old
            // icon may fire after the hover enter event on the new icon. We use a counter to
            // ensure the flag remains enabled during this transition, preventing it from being
            // incorrectly disabled by the delayed exit event.
            if (enabled) {
                mHoverIconCount++;
            } else {
                mHoverIconCount--;
            }
            enabled = mHoverIconCount > 0;
        }

        if (enabled) {
            mAutohideSuspendFlags |= flag;
        } else {
            mAutohideSuspendFlags &= ~flag;
        }

        if (flagsBefore == mAutohideSuspendFlags) {
            // Nothing has changed, no need to notify.
            return;
        }

        boolean isStashingSuspended = isTransientTaskbarStashingSuspended();

        boolean isSuspended = isSuspended();
        mSystemUiProxy.notifyTaskbarAutohideSuspend(isSuspended);
        mActivity.onTransientAutohideSuspendFlagChanged(isStashingSuspended,
                shouldImmediateHideOnFlagChange(flag));

        if (wasStashingSuspended != isStashingSuspended && mStashSuspensionListener != null) {
            mStashSuspensionListener.onStashSuspensionChanged(isStashingSuspended);
        }
    }

    private boolean shouldImmediateHideOnFlagChange(int changedFlag) {
        boolean immediate = (changedFlag & (FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR
                | FLAG_AUTOHIDE_SUSPEND_FULLSCREEN | FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS
                | FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR)) != 0;

        return enableDesktopTaskbarInFullscreenMode() && immediate;
    }

    /**
     * Returns true iff taskbar autohide is currently suspended.
     */
    public boolean isSuspended() {
        return mAutohideSuspendFlags != 0;
    }

    /**
     * Returns whether Transient Taskbar should avoid auto-stashing in Launcher(Overview).
     */
    public boolean isSuspendedForTransientTaskbarInLauncher() {
        return (mAutohideSuspendFlags & FLAG_AUTOHIDE_SUSPEND_IN_LAUNCHER) != 0;
    }

    /** Whether we're in a state that requires the taskbar window to be visible. */
    public boolean shouldForceVisible() {
        return (mAutohideSuspendFlags & FLAGS_FORCE_VISIBLE) != 0;
    }

    /**
     * Returns whether Transient Taskbar should avoid auto-stashing.
     */
    public boolean isTransientTaskbarStashingSuspended() {
        return (mAutohideSuspendFlags & ~FLAGS_FORCE_VISIBLE) != 0;
    }

    /**
     * Returns whether the user is currently hovering over the pinned taskbar while desktop
     * taskbar mode is enabled.
     */
    public boolean isHoveredOnPinnedTaskbar() {
        int hoveredPinnedTaskbarMask = FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR
                | FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR;
        return enableDesktopTaskbarInFullscreenMode()
                && (mAutohideSuspendFlags & hoveredPinnedTaskbarMask) != 0;
    }

    @Override
    public void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(prefix + "TaskbarAutohideSuspendController:");

        pw.println(prefix + "\tmAutohideSuspendFlags=" + getStateString(mAutohideSuspendFlags));
    }

    /**
     * Returns a string representation of the current flags.
     */
    public String getFlagsString() {
        return getStateString(mAutohideSuspendFlags);
    }

    /**
     * Returns a string representation of the given flags.
     */
    public static String getStateString(int flags) {
        StringJoiner str = new StringJoiner("|");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_FULLSCREEN,
                "FLAG_AUTOHIDE_SUSPEND_FULLSCREEN");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_DRAGGING, "FLAG_AUTOHIDE_SUSPEND_DRAGGING");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_TOUCHING, "FLAG_AUTOHIDE_SUSPEND_TOUCHING");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_EDU_OPEN, "FLAG_AUTOHIDE_SUSPEND_EDU_OPEN");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_IN_LAUNCHER,
                "FLAG_AUTOHIDE_SUSPEND_IN_LAUNCHER");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_TRANSIENT_TASKBAR,
                "FLAG_AUTOHIDE_SUSPEND_TRANSIENT_TASKBAR");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS,
                "FLAG_AUTOHIDE_SUSPEND_HOVERING_ICONS");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN,
                "FLAG_AUTOHIDE_SUSPEND_MULTI_INSTANCE_MENU_OPEN");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW,
                "FLAG_AUTOHIDE_SUSPEND_TASKBAR_OVERFLOW");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN,
                "FLAG_AUTOHIDE_SUSPEND_GROWTH_NUDGE_OPEN");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_BUBBLES,
                "FLAG_AUTOHIDE_SUSPEND_BUBBLES");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR,
                "FLAG_AUTOHIDE_SUSPEND_HOVERING_PINNED_TASKBAR");
        appendFlag(str, flags, FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR,
                "FLAG_AUTOHIDE_SUSPEND_PRE_HOVER_PINNED_TASKBAR");
        return str.toString();
    }
}
