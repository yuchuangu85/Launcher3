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
package com.android.launcher3.taskbar.overlay;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import static com.android.launcher3.Utilities.shouldReduceWorkspaceBlurUsage;

import android.content.Context;
import android.graphics.Point;
import android.view.View;
import android.widget.FrameLayout;

import androidx.annotation.Nullable;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.InsettableFrameLayout.LayoutParams;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.R;
import com.android.launcher3.dragndrop.DragOnLongClickListener;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.popup.PopupDataProvider;
import com.android.launcher3.taskbar.BaseTaskbarContext;
import com.android.launcher3.taskbar.TaskbarActivityContext;
import com.android.launcher3.taskbar.TaskbarControllers;
import com.android.launcher3.taskbar.TaskbarCustomActionsListener;
import com.android.launcher3.taskbar.TaskbarDragController;
import com.android.launcher3.taskbar.TaskbarInteractionPolicyController;
import com.android.launcher3.taskbar.TaskbarPopupController;
import com.android.launcher3.taskbar.TaskbarUIController;
import com.android.launcher3.taskbar.allapps.TaskbarAllAppsContainerView;
import com.android.launcher3.taskbar.allapps.TaskbarSearchSessionController;
import com.android.launcher3.taskbar.bubbles.DragToBubbleController;
import com.android.launcher3.touch.CustomActionsListener;
import com.android.launcher3.util.NavigationMode;
import com.android.launcher3.util.SplitConfigurationOptions.SplitPositionOption;
import com.android.launcher3.util.SplitConfigurationOptions.SplitSelectSource;
import com.android.launcher3.util.WindowBlurState;
import com.android.systemui.shared.system.BlurUtils;

import java.util.Optional;
import java.util.function.Consumer;

/**
 * Window context for the taskbar overlays such as All Apps and EDU.
 * <p>
 * Overlays have their own window and need a window context. Some properties are delegated to the
 * {@link TaskbarActivityContext} such as {@link PopupDataProvider}.
 */
public class TaskbarOverlayContext extends BaseTaskbarContext {
    private final TaskbarActivityContext mTaskbarContext;

    private final TaskbarOverlayController mOverlayController;
    private final TaskbarDragController mDragController;
    private final TaskbarOverlayDragLayer mDragLayer;
    private FrameLayout mBubbleBarDropViewContainer;
    private final Optional<DragToBubbleController> mDragToBubbleController;
    private final TaskbarPopupController mPopupController;
    private final TaskbarInteractionPolicyController mInteractionPolicyController;

    private final int mStashedTaskbarHeight;

    private @Nullable TaskbarSearchSessionController mSearchSessionController;

    public TaskbarOverlayContext(
            Context windowContext,
            TaskbarActivityContext taskbarContext,
            TaskbarControllers controllers) {
        super(windowContext, taskbarContext.getDisplayId(), taskbarContext.isPrimaryDisplay());
        mTaskbarContext = taskbarContext;
        mOverlayController = controllers.taskbarOverlayController;
        mDragToBubbleController = controllers.bubbleControllers.map(c -> c.dragToBubbleController);
        mPopupController = controllers.taskbarPopupController;
        mInteractionPolicyController = controllers.taskbarInteractionPolicyController;
        mDragController = new TaskbarDragController(this);
        // We don't query isDragging from DragController attached to TaskbarOverlayContext. Instead
        // we only query it from DragController attached to TaskbarControllers. Thus we don't pass
        // TaskbarUiState to DragController here.
        mDragController.init(controllers, null);
        mDragLayer = new TaskbarOverlayDragLayer(this);
        mStashedTaskbarHeight = controllers.taskbarStashController.getStashedHeight();

        // Apply the blur or blur fallback style to the current theme.
        getTheme().applyStyle(R.style.AllAppsBlurStyle, true);

        onViewCreated();
    }

    private TaskbarUIController getUiController() {
        return mTaskbarContext.getControllers().uiController;
    }

    /** Called when the controller is destroyed. */
    @Override
    public void onDestroy() {
        super.onDestroy();
        mDragController.onDestroy();
    }

    public @Nullable TaskbarSearchSessionController getSearchSessionController() {
        return mSearchSessionController;
    }

    public void setSearchSessionController(
            @Nullable TaskbarSearchSessionController searchSessionController) {
        mSearchSessionController = searchSessionController;
    }

    /** Returns {@code true} if All Apps should use a floating sheet layout. */
    public boolean shouldAllAppsUseFloatingSheet() {
        return getDeviceProfile().inv.deviceType == InvariantDeviceProfile.TYPE_DESKTOP;
    }

    int getStashedTaskbarHeight() {
        return mStashedTaskbarHeight;
    }

    public TaskbarOverlayController getOverlayController() {
        return mOverlayController;
    }

    /** Returns {@code true} if overlay or Taskbar windows are handling a system drag. */
    boolean isAnySystemDragInProgress() {
        return mOverlayController.isAnySystemDragInProgress();
    }

    @Override
    public DeviceProfile getDeviceProfile() {
        return mOverlayController.getLauncherDeviceProfile();
    }

    @Override
    public View.AccessibilityDelegate getAccessibilityDelegate() {
        return mTaskbarContext.getAccessibilityDelegate();
    }

    @Override
    public TaskbarDragController getDragController() {
        return mDragController;
    }

    @Override
    public TaskbarOverlayDragLayer getDragLayer() {
        return mDragLayer;
    }

    @Override
    public TaskbarInteractionPolicyController getInteractionPolicyController() {
        return mInteractionPolicyController;
    }

    @Override
    public TaskbarAllAppsContainerView getAppsView() {
        return mDragLayer.findViewById(R.id.apps_view);
    }

    @Override
    public boolean isAllAppsBackgroundBlurEnabled() {
        return !shouldReduceWorkspaceBlurUsage(this) && BlurUtils.supportsBlursOnWindows()
                && WindowBlurState.getInstance(this).getValue();
    }

    @Override
    public View.OnClickListener getItemOnClickListener() {
        return mTaskbarContext.getItemOnClickListener();
    }

    @Override
    public DragOnLongClickListener getAllAppsItemLongClickListener() {
        return mDragController.getDragOnLongClickListener();
    }

    @Override
    public CustomActionsListener getAllAppsItemCustomActionsListener() {
        return new TaskbarCustomActionsListener(this);
    }

    @Override
    public SplitPositionOption getSupportedSplitPosition() {
        return getUiController().getSupportedSplitPosition();
    }

    @Override
    public void startSplitSelection(SplitSelectSource splitSelectSource) {
        getUiController().startSplitSelection(splitSelectSource);
    }

    @Override
    public boolean isTransientTaskbar() {
        return mTaskbarContext.isTransientTaskbar();
    }

    @Override
    public boolean isPinnedTaskbar() {
        return mTaskbarContext.isPinnedTaskbar();
    }

    @Override
    public NavigationMode getNavigationMode() {
        return mTaskbarContext.getNavigationMode();
    }

    @Override
    public boolean isInDesktopMode() {
        return mTaskbarContext.isInDesktopMode();
    }

    @Override
    public boolean isTaskbarShowingDesktopTasks() {
        return mTaskbarContext.isTaskbarShowingDesktopTasks();
    }

    @Override
    public boolean showDesktopTaskbarForFreeformDisplay() {
        return mTaskbarContext.showDesktopTaskbarForFreeformDisplay();
    }

    @Override
    public Point getScreenSize() {
        return mTaskbarContext.getScreenSize();
    }

    @Override
    public int getDisplayHeight() {
        return mTaskbarContext.getDisplayHeight();
    }

    @Override
    public boolean canAddWorkspaceShortcut() {
        return getUiController().canAddWorkspaceShortcut();
    }

    @Override
    public void onDragStart() {
        mDragToBubbleController.ifPresent(c -> {
            setupBubbleBarDropViewContainer();
            c.setOverlayContainerView(mBubbleBarDropViewContainer);
        });
    }

    @Override
    public void onDragEnd() {
        mDragToBubbleController.ifPresent(c -> c.setOverlayContainerView(null));
        mOverlayController.maybeCloseWindow();
    }

    @Override
    public void onPopupVisibilityChanged(boolean isVisible) {}

    @Override
    public void showPopupMenuForIcon(View icon) {
        mPopupController.show(icon);
    }

    /**
     * Closes the multi-instance menu if it is currently open.
     * @return true if the menu was open and closed, false otherwise.
     */
    public boolean maybeCloseMultiInstanceMenu() {
        if (mPopupController.isManageWindowsViewOpen()) {
            mPopupController.maybeCloseMultiInstanceMenu();
            return true;
        }
        return false;
    }

    @Override
    public void onSplitScreenMenuButtonClicked() {
    }

    private void setupBubbleBarDropViewContainer() {
        if (mDragToBubbleController.isEmpty() || mBubbleBarDropViewContainer != null) {
            return;
        }
        mBubbleBarDropViewContainer = new FrameLayout(this);
        mDragLayer.addView(mBubbleBarDropViewContainer);
        LayoutParams lp = new LayoutParams(MATCH_PARENT, MATCH_PARENT);
        lp.ignoreInsets = true;
        mBubbleBarDropViewContainer.setLayoutParams(lp);
    }

    @Override
    public void addToWorkspace(
            ItemInfo item, boolean accessibility, @Nullable Consumer<Boolean> callback) {
        getUiController().addToWorkspace(item, accessibility, callback);
    }
}
