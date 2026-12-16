/*
 * Copyright (C) 2022 The Android Open Source Project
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

import static com.android.launcher3.desktop.DesktopStateProvider.getDesktopState;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ShortcutInfo;
import android.graphics.Point;
import android.os.Handler;
import android.os.Looper;
import android.os.UserHandle;
import android.view.LayoutInflater;
import android.view.View;

import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.LifecycleRegistry;

import com.android.launcher3.LifecycleTracker;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.popup.PopupContainer;
import com.android.launcher3.popup.PopupContainerWithArrow;
import com.android.launcher3.popup.SystemShortcut;
import com.android.launcher3.popup.TaskbarPopupItemDragHandler;
import com.android.launcher3.taskbar.bubbles.BubbleActivityStarter;
import com.android.launcher3.util.BaseContext;
import com.android.launcher3.util.LifecycleRegistryWrapper;
import com.android.launcher3.util.LooperExecutor;
import com.android.launcher3.util.NavigationMode;
import com.android.launcher3.util.Themes;
import com.android.wm.shell.shared.bubbles.logging.EntryPoint;

import java.util.concurrent.Executor;

// TODO(b/218912746): Share more behavior to avoid all apps context depending directly on taskbar.
/** Base for common behavior between taskbar window contexts. */
public abstract class BaseTaskbarContext extends BaseContext
        implements SystemShortcut.TaskbarBubbleActivityStarter {

    private final int mDisplayId;
    private final boolean mIsPrimaryDisplay;
    protected final LayoutInflater mLayoutInflater;

    /**
     * {@link LifecycleRegistry#createUnsafe(LifecycleOwner)} allows created
     * {@link LifecycleRegistry} obj be executed off main thread.
     */
    @SuppressLint("VisibleForTests")
    public BaseTaskbarContext(Context windowContext, int displayId, boolean isPrimaryDisplay) {
        super(
                windowContext,
                Themes.getActivityThemeRes(windowContext),
                /* destroyOnDetach= */ true,
                /* lifecycleRegistryProvider= */ LifecycleRegistryWrapper::new
        );
        mDisplayId = displayId;
        mIsPrimaryDisplay = isPrimaryDisplay;
        mLayoutInflater = LayoutInflater.from(this).cloneInContext(this);
    }

    /**
     * For taskbar the "main" thread should be taskbar's ui thread obtained from
     * [ActivityContext.getUiExecutor]
     */
    @Override
    public Handler getMainThreadHandler()  {
        return getUiExecutor().getHandler();
    }

    @Override
    public Looper getMainLooper() {
        return getUiExecutor().getLooper();
    }

    @Override
    public Executor getMainExecutor() {
        return getUiExecutor();
    }

    @Override
    public int getDisplayId() {
        return mDisplayId;
    }

    @Override
    public LooperExecutor getUiExecutor() {
        return getTaskbarUiThread();
    }

    /**
     * Returns whether the taskbar is displayed on primary or external display.
     */
    public final boolean isPrimaryDisplay() {
        return mIsPrimaryDisplay;
    }

    /**
     * Returns whether taskbar is transient or persistent. External displays will be persistent.
     *
     * @return {@code true} if transient, {@code false} if persistent.
     */
    public abstract boolean isTransientTaskbar();

    /**
     * Returns whether the taskbar is pinned in gesture navigation mode.
     */
    public abstract boolean isPinnedTaskbar();

    /**
     * Returns the current navigation mode. External displays will be in THREE_BUTTONS mode.
     */
    public abstract NavigationMode getNavigationMode();

    /**
     * Returns whether the taskbar is in desktop mode. Implies that some desktop tasks are currently
     * visible.
     */
    public abstract boolean isInDesktopMode();

    /**
     * Returns whether the taskbar is showing desktop tasks, which may happen even outside desktop
     * mode on freeform displays.
     */
    public abstract boolean isTaskbarShowingDesktopTasks();

    /**
     * Returns whether desktop taskbar (pinned taskbar that shows desktop tasks) is to be used on
     * the display because the display is a freeform display.
     */
    public abstract  boolean showDesktopTaskbarForFreeformDisplay();

    @Override
    public boolean shouldShowHomeBehindDesktop() {
        return getDesktopState(this).shouldShowHomeBehindDesktop(getDisplayId());
    }

    /**
     * Returns screen size.
     */
    public abstract Point getScreenSize();

    /**
     * Returns display height.
     */
    public abstract int getDisplayHeight();

    @Override
    public final LayoutInflater getLayoutInflater() {
        return mLayoutInflater;
    }

    public void onDestroy() {
        // Force synchronous lifecycle destruction. When the taskbar UI thread is enabled,
        // the view detach event (which normally triggers onViewDestroyed()) is posted to
        // that thread and can be delayed, causing leak detectors in tests to run before
        // the lifecycle is destroyed and closeOnDestroy listeners are unregistered.
        if (getLifecycle().getCurrentState() != Lifecycle.State.DESTROYED) {
            onViewDestroyed();
        }
        // Since TaskbarDragLayer is removed from view hierarchy AFTER onDestroy() and it holds ref
        // to TaskbarActivityContext, we add 1s delay to check leaks in order to avoid false
        // positive leak alarms.
        for (LifecycleTracker tracker: LauncherComponentProvider.get(this).getLifecycleTrackers()) {
            tracker.trackLifecycleOnDestroy(this, 1000L);
        }
    }

    @Override
    public void showShortcutBubble(ShortcutInfo info, EntryPoint entryPoint) {
        if (info == null) return;
        BubbleActivityStarter.INSTANCE.get(this).showShortcutBubble(info, entryPoint);
    }

    @Override
    public void showAppBubble(Intent intent, UserHandle user, EntryPoint entryPoint) {
        if (intent == null || intent.getPackage() == null) return;
        BubbleActivityStarter.INSTANCE.get(this).showAppBubble(intent, user, entryPoint);
    }

    /** Callback invoked when a drag is initiated within this context. */
    public abstract void onDragStart();

    /** Callback invoked when a drag is finished within this context. */
    public abstract void onDragEnd();

    /** Callback invoked when a popup is shown or closed within this context. */
    public abstract void onPopupVisibilityChanged(boolean isVisible);

    /** Displays the shortcut popup menu for the specified icon. */
    public abstract void showPopupMenuForIcon(View icon);

    /**
     * Callback invoked when user attempts to split the screen through a long-press menu in Taskbar
     * or AllApps.
     */
    public abstract void onSplitScreenMenuButtonClicked();

    @Override
    public abstract TaskbarDragController getDragController();

    /**
     * Returns the interaction policy controller for the taskbar.
     */
    public abstract TaskbarInteractionPolicyController getInteractionPolicyController();

    @Override
    public void configurePopupContainer(PopupContainer<?> popup, ItemInfo itemInfo) {
        if (popup instanceof PopupContainerWithArrow<?> arrowPopup) {
            arrowPopup.setItemDragHandler(new TaskbarPopupItemDragHandler(this));
        }
        popup.setDeepShortcutDragHandler(new TaskbarDeepShortcutDragHandler(this));
        popup.setUpdateIconUi(false);
        // Make focusable to receive back events
        onPopupVisibilityChanged(true);
        popup.addOnCloseCallback(() -> getDragLayer().post(() -> onPopupVisibilityChanged(false)));
    }
}
