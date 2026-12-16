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

import static com.android.app.animation.Interpolators.FAST_OUT_SLOW_IN;
import static com.android.launcher3.AbstractFloatingView.TYPE_TASKBAR_ALL_APPS;
import static com.android.launcher3.AbstractFloatingView.TYPE_TASKBAR_OVERFLOW;
import static com.android.launcher3.Flags.allAppsSurface;
import static com.android.launcher3.Flags.enableSystemDrag;
import static com.android.launcher3.Flags.enableTaskbarDragAndDrop;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_ALL_APPS_PREDICTION;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT;
import static com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_DEEP_SHORTCUT;
import static com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_SEARCH_ACTION;
import static com.android.launcher3.logger.LauncherAtom.ContainerInfo.ContainerCase.EXTENDED_CONTAINERS;
import static com.android.launcher3.logger.LauncherAtomExtensions.ExtendedContainers.ContainerCase.DEVICE_SEARCH_RESULT_CONTAINER;
import static com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_APP_LAUNCH_DRAGDROP;
import static com.android.launcher3.model.data.ItemInfoWithIcon.FLAG_NOT_PINNABLE;
import static com.android.window.flags.Flags.disableTaskbarIconMenuInSplitSelect;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.NonNull;
import android.app.PendingIntent;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Point;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.IBinder;
import android.os.Trace;
import android.os.UserHandle;
import android.util.Log;
import android.util.Pair;
import android.view.DragEvent;
import android.view.MotionEvent;
import android.view.SurfaceControl;
import android.view.View;
import android.view.ViewRootImpl;
import android.window.SurfaceSyncGroup;

import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.app.animation.Interpolators;
import com.android.internal.logging.InstanceId;
import com.android.launcher3.AbstractFloatingView;
import com.android.launcher3.BubbleTextView;
import com.android.launcher3.DropTarget;
import com.android.launcher3.R;
import com.android.launcher3.dragndrop.BaseItemDragListener;
import com.android.launcher3.dragndrop.DragController;
import com.android.launcher3.dragndrop.DragDriver;
import com.android.launcher3.dragndrop.DragOnLongClickListener;
import com.android.launcher3.dragndrop.DragOptions;
import com.android.launcher3.dragndrop.DragView;
import com.android.launcher3.dragndrop.DraggableView;
import com.android.launcher3.dragndrop.ResizeParams;
import com.android.launcher3.dragndrop.SystemDragItemInfo;
import com.android.launcher3.folder.Folder;
import com.android.launcher3.graphics.DragPreviewProvider;
import com.android.launcher3.icons.FastBitmapDrawable;
import com.android.launcher3.logger.LauncherAtom.ContainerInfo;
import com.android.launcher3.logging.StatsLogManager;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.ItemInfoWithIcon;
import com.android.launcher3.model.data.WorkspaceItemInfo;
import com.android.launcher3.popup.PopupContainerWithArrow;
import com.android.launcher3.taskbar.bubbles.DragToBubbleController;
import com.android.launcher3.testing.TestLogging;
import com.android.launcher3.testing.shared.TestProtocol;
import com.android.launcher3.util.IntSet;
import com.android.launcher3.util.ItemInfoMatcher;
import com.android.launcher3.util.ObjectWrapper;
import com.android.launcher3.util.PackageManagerHelper;
import com.android.launcher3.views.BubbleTextHolder;
import com.android.quickstep.util.LogUtils;
import com.android.quickstep.util.MultiValueUpdateListener;
import com.android.quickstep.util.SingleTask;
import com.android.systemui.shared.recents.model.Task;
import com.android.wm.shell.shared.draganddrop.DragAndDropConstants;

import java.io.PrintWriter;
import java.util.Arrays;
import java.util.Collections;
import java.util.function.Predicate;

/**
 * Handles long click on Taskbar items to start a system drag and drop operation.
 */
public class TaskbarDragController extends DragController implements
        TaskbarControllers.LoggableTaskbarController {
    private static final String TAG = "TaskbarDragController";

    private static final int INTERNAL_DRAG_COOKIE = 447444838;
    private static final int EXTERNAL_DRAG_COOKIE = 444050202;

    private static final boolean DEBUG_DRAG_SHADOW_SURFACE = false;
    private static final int ANIM_DURATION_RETURN_ICON_TO_TASKBAR = 300;

    private final BaseTaskbarContext mActivity;
    private final int mDragIconSize;
    private final int[] mTempXY = new int[2];
    private final DragOnLongClickListener mDragOnLongClickListener =
            (v, o) -> startDragOnLongClick(v, null, o);

    // Initialized in init.
    TaskbarControllers mControllers;

    // Where the initial touch was relative to the dragged icon.
    private int mRegistrationX;
    private int mRegistrationY;

    private boolean mIsSystemDragInProgress;
    private boolean mIsDragExternal = false;
    private boolean mTaskbarIsViableTargetForSystemDrag;
    private boolean mIsDropHandledByDropTarget;

    // Animation for the drag shadow back into position after an unsuccessful drag
    private ValueAnimator mReturnAnimator;
    private boolean mDisallowGlobalDrag;
    private boolean mDisallowLongClick;

    private @Nullable TaskbarUiState mTaskbarUiState;

    private volatile boolean mIsTaskbarDragging;
    private @Nullable Runnable mPendingStartInternalDrag;
    private @Nullable DragToBubbleController mDragToBubbleController;

    private @Nullable DragController.SystemDragHandler mSystemDragHandler;
    private @Nullable View.OnDragListener mSystemDragListener;

    private final SystemDragHandler mExternalSystemDragHandler = enableTaskbarDragAndDrop()
            ? new ExternalSystemDragHandler() : null;

    public TaskbarDragController(BaseTaskbarContext activity) {
        super(activity);
        mActivity = activity;
        Resources resources = mActivity.getResources();
        mDragIconSize = resources.getDimensionPixelSize(R.dimen.taskbar_icon_drag_icon_size);
    }

    public void init(TaskbarControllers controllers, @Nullable TaskbarUiState taskbarUiState) {
        mControllers = controllers;
        mControllers.runAfterInit(() ->
                mControllers.bubbleControllers
                        .map(bubbleControllers -> bubbleControllers.dragToBubbleController)
                        .ifPresent(dragToBubbleController -> {
                            mDragToBubbleController = dragToBubbleController;
                            mDragToBubbleController.addBubbleBarDropTargets(this);
                        }));
        if (enableTaskbarDragAndDrop()) {
            mControllers.taskbarViewDragDropController.addDropTargets(this);
            addSystemDragHandler(mExternalSystemDragHandler);
        }
        mTaskbarUiState = taskbarUiState;
    }

    /** Called when the controller is destroyed. */
    public void onDestroy() {
        cancelPendingDrag();
        mControllers.bubbleControllers.ifPresent(
                c -> c.dragToBubbleController.removeBubbleBarDropTargets(this));
        if (enableTaskbarDragAndDrop()) {
            mControllers.taskbarViewDragDropController.removeDropTargets(this);
            removeSystemDragHandler(mExternalSystemDragHandler);
        }
    }

    public void setDisallowGlobalDrag(boolean disallowGlobalDrag) {
        mDisallowGlobalDrag = disallowGlobalDrag;
    }

    @VisibleForTesting
    public boolean isDisallowGlobalDrag() {
        if (!disableTaskbarIconMenuInSplitSelect()) {
            return mDisallowGlobalDrag;
        }
        return mControllers.taskbarInteractionPolicyController.getDisallowGlobalDrag();
    }

    public void setDisallowLongClick(boolean disallowLongClick) {
        mDisallowLongClick = disallowLongClick;
    }

    @VisibleForTesting
    public boolean isDisallowLongClick() {
        if (!disableTaskbarIconMenuInSplitSelect()) {
            return mDisallowLongClick;
        }
        return mControllers.taskbarInteractionPolicyController.getDisallowLongClick();
    }
    /**
     * Returns a listener which attempts to start a system drag and drop operation for the given
     * View, using its tag to generate the ClipDescription and Intent.
     */
    public DragOnLongClickListener getDragOnLongClickListener() {
        return mDragOnLongClickListener;
    }

    private void updateIsDragging() {
        mIsTaskbarDragging = TaskbarDragController.super.isDragging()
                || mIsSystemDragInProgress;
        if (mTaskbarUiState != null) {
            mTaskbarUiState.setIsTaskbarDragging(mIsTaskbarDragging);
        }

        if (enableTaskbarDragAndDrop()
                && (!mIsSystemDragInProgress || mTaskbarIsViableTargetForSystemDrag)) {
            mControllers.taskbarViewController.setImportantForAccessibilityForDrag(
                        mIsTaskbarDragging);
        }
    }

    /**
     * Attempts to start a drag and drop operation for the given view.
     *
     * @param view The view on which the drag operation is being initiated.
     * @param dragOptions The options that configure how the drag should behave.
     * @return {@code true} if the drag operation was successfully started, {@code false} if it was
     *         disallowed or the view was invalid.
     */
    public boolean startDragOnLongClick(
            View view,
            @Nullable DragPreviewProvider dragPreviewProvider,
            DragOptions dragOptions) {
        if (view instanceof BubbleTextHolder) {
            view = ((BubbleTextHolder) view).getBubbleText();
        }
        if (!(view instanceof BubbleTextView) || isDisallowLongClick()) {
            return false;
        }
        if (!view.isInTouchMode()) {
            mActivity.showPopupMenuForIcon(view);
            return true;
        }
        TestLogging.recordEvent(TestProtocol.SEQUENCE_MAIN, "onTaskbarItemLongClick");
        return startDragWithOptions((BubbleTextView) view, dragPreviewProvider, dragOptions);
    }

    /**
     * Initiates a drag operation for the given View, specifically for a mouse-driven drag.
     * This method sets up the drag options to indicate a mouse drag and then proceeds with
     * the internal drag start process.
     *
     * @param view The View to be dragged, expected to be a BubbleTextView.
     */
    public boolean startDragWithMouse(BubbleTextView view) {
        DragOptions dragOptions = new DragOptions();
        dragOptions.isMouseDrag = true;
        return startDragWithOptions(view, null, dragOptions);
    }

    private boolean startDragWithOptions(BubbleTextView btv,
            @Nullable DragPreviewProvider dragPreviewProvider,
            DragOptions dragOptions) {
        Trace.beginAsyncSection("TaskbarDragController.dragStartToDragEnd", INTERNAL_DRAG_COOKIE);
        mIsTaskbarDragging = true;
        mActivity.onDragStart();
        Runnable startInternalDragRunnable = new Runnable() {
            @Override
            public void run() {
                if (mPendingStartInternalDrag != this) {
                    return;
                }
                mPendingStartInternalDrag = null;
                startInternalDrag(btv, dragPreviewProvider, dragOptions);
                btv.setIconDisabled(true);
                mControllers.taskbarAutohideSuspendController.updateFlag(
                        TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING, true);
                updateTaskbarStashState(false);
            }
        };
        mPendingStartInternalDrag = startInternalDragRunnable;
        mActivity.getUiExecutor().post(startInternalDragRunnable);
        return true;
    }

    private DragView startInternalDrag(
            BubbleTextView btv, @Nullable DragPreviewProvider dragPreviewProvider,
            DragOptions dragOptions) {
        // TODO(b/344038728): null check is only necessary because Recents doesn't use
        //  FastBitmapDrawable
        float iconScale = btv.getIcon() == null ? 1f : btv.getIcon().getAnimatedScale();

        // Clear the pressed state if necessary
        btv.clearFocus();
        btv.setPressed(false);
        btv.clearPressedBackground();

        final DragPreviewProvider previewProvider = dragPreviewProvider == null
                ? new DragPreviewProvider(btv) : dragPreviewProvider;
        final Drawable drawable = previewProvider.createDrawable();
        final float scale = previewProvider.getScaleAndPosition(drawable, mTempXY);
        int dragLayerX = mTempXY[0];
        int dragLayerY = mTempXY[1];

        Rect dragRect = new Rect();
        btv.getSourceVisualDragBounds(dragRect);
        dragLayerY += dragRect.top;

        // First, see if view is a search result that needs custom pre-drag conditions.
        if (dragOptions.preDragCondition == null && !dragOptions.isMouseDrag) {
            // See if view supports a popup container.
            PopupContainerWithArrow<BaseTaskbarContext> popupContainer =
                    (PopupContainerWithArrow<BaseTaskbarContext>)
                            mControllers.taskbarPopupController.show(btv);
            if (popupContainer != null) {
                dragOptions.preDragCondition = popupContainer.createPreDragCondition();
            }
        }

        PointF dragOffset = dragOptions.startDragOffset;
        return startDrag(
                drawable,
                /* view = */ null,
                /* originalView = */ btv,
                dragLayerX + (int) dragOffset.x,
                dragLayerY + (int) dragOffset.y,
                (View target, DropTarget.DragObject d, boolean success) ->
                        mIsDropHandledByDropTarget = success /* DragSource */,
                getItemInfoFromBubbleTextView(btv),
                dragRect,
                scale * iconScale,
                scale,
                dragOptions);
    }

    @Override
    protected DragView createDragView(@Nullable Drawable drawable, @Nullable View view,
            DraggableView originalView, ItemInfo dragInfo, int dragLayerX, int dragLayerY,
            Rect dragRegion, float initialDragViewScale, float dragViewScaleOnDrop,
            boolean allowSpringDrawable) {
        mRegistrationX = mMotionDown.x - dragLayerX;
        mRegistrationY = mMotionDown.y - dragLayerY;

        float scalePx = mDragIconSize - dragRegion.width();
        DragView dragView = new DragView(
                mActivity,
                drawable,
                mRegistrationX,
                mRegistrationY,
                initialDragViewScale,
                dragViewScaleOnDrop,
                scalePx,
                allowSpringDrawable);
        // Set the elevation so that it is drawn above other views, including bubbles and
        // overflow container.
        dragView.setElevation(dragView.getResources().getDimension(
                R.dimen.taskbar_dragged_icon_elevation));
        return dragView;
    }

    @Override
    protected void onDragViewInitialized() {
        mDragObject.deferDragViewCleanupPostAnimation = false;

        // Announce the item's current position in the taskbar when drag starts.
        if (enableTaskbarDragAndDrop()
                && (!mIsSystemDragInProgress || mTaskbarIsViableTargetForSystemDrag)
                && mDragObject.dragInfo != null
                && mDragObject.dragInfo.container == CONTAINER_HOTSEAT
                && mDragObject.stateAnnouncer != null) {
            mDragObject.stateAnnouncer.announce(mActivity.getString(
                    R.string.move_to_hotseat_position, mDragObject.dragInfo.screenId + 1));
        }

        updateIsDragging();
    }

    /** Returns `true` when taskbar is shown and the home is visible. */
    private boolean isTaskbarShownOnHome() {
        return mControllers.taskbarActivityContext.showDesktopTaskbarForFreeformDisplay()
                && mControllers.taskbarStashController.isOnHome();
    }

    private @Nullable ItemInfo getItemInfoFromBubbleTextView(BubbleTextView btv) {
        Object tag = btv.getTag();
        if (tag instanceof ItemInfo itemInfo) {
            return itemInfo;
        } else if (enableTaskbarDragAndDrop() && tag instanceof SingleTask singleTask) {
            return singleTask.makeWorkspaceItem(mActivity);
        } else {
            return null;
        }
    }

    @Override
    protected void callOnDragStart() {
        super.callOnDragStart();
        updateIsDragging();

        if (enableTaskbarDragAndDrop()
                && mDragObject.originalView instanceof BubbleTextView originalView) {
            mControllers.taskbarViewDragDropController.onTaskbarItemViewDragStart(originalView);
        }

        // Don't start new system drag when already handling a system drag from another window.
        // Don't update visibility state of abstract floating views when external system drag enters
        // taskbar (if needed, these views should be closed when the drag starts).
        if (mDragObject.dragInfo instanceof SystemDragItemInfo) {
            return;
        }

        // Pre-drag has ended, start the global system drag.
        mDragObject.dragView.awaitStartAnimationComplete(() -> {
            boolean startedSystemDrag = mDragObject.originalView instanceof BubbleTextView btv
                    && startSystemDragIfNeeded(btv);
            if (!startedSystemDrag) {
                AbstractFloatingView.closeAllOpenViewsExcept(
                        mActivity, TYPE_TASKBAR_ALL_APPS | TYPE_TASKBAR_OVERFLOW);
            }
        });
    }

    @Nullable
    private static ClipDescription createItemSystemDragClipDescription(
            CharSequence title, @Nullable String firstMimeType, @Nullable String secondMimeType) {
        if (firstMimeType != null && secondMimeType != null) {
            return new ClipDescription(title, new String[]{firstMimeType, secondMimeType});
        }

        if (firstMimeType != null) {
            return new ClipDescription(title, new String[]{firstMimeType});
        }

        if (secondMimeType != null) {
            return new ClipDescription(title, new String[]{secondMimeType});
        }

        return null;
    }

    private View.DragShadowBuilder createSystemDragShadowBuilder(BubbleTextView btv) {
        return  new View.DragShadowBuilder(btv) {
            @Override
            public void onProvideShadowMetrics(Point shadowSize, Point shadowTouchPoint) {
                int iconSize = Math.max(mDragIconSize, btv.getWidth());
                if (iconSize > 0) {
                    shadowSize.set(iconSize, iconSize);
                } else {
                    Log.d(TAG, "Invalid icon size, dragSize=" + mDragIconSize
                            + " viewWidth=" + btv.getWidth());
                }

                // The registration point was taken before the icon scaled to mDragIconSize, so
                // offset the registration to where the touch is on the new size.
                int offsetX = (mDragIconSize - mDragObject.dragView.getDragRegionWidth()) / 2;
                int offsetY = (mDragIconSize - mDragObject.dragView.getDragRegionHeight()) / 2;
                int touchX = mRegistrationX + offsetX;
                int touchY = mRegistrationY + offsetY;
                if (touchX >= 0 && touchY >= 0) {
                    shadowTouchPoint.set(touchX, touchY);
                } else {
                    Log.d(TAG, "Invalid touch point, "
                            + "registrationXY=(" + mRegistrationX + ", " + mRegistrationY + ") "
                            + "offsetXY=(" + offsetX + ", " + offsetY + ")");
                }
            }

            @Override
            public void onDrawShadow(Canvas canvas) {
                canvas.save();
                if (DEBUG_DRAG_SHADOW_SURFACE) {
                    canvas.drawColor(0xffff0000);
                }
                float scale = mDragObject.dragView.getEndScale();
                canvas.scale(scale, scale);
                mDragObject.dragView.draw(canvas);
                canvas.restore();
            }
        };
    }

    private boolean shouldStartSystemDragWithinLauncher(
            BubbleTextView originalView, boolean isStartingDragToWMShell) {
        if (originalView.getTag() instanceof ItemInfo item) {
            if (item instanceof ItemInfoWithIcon infoWithIcon
                    && (infoWithIcon.runtimeStatusFlags & FLAG_NOT_PINNABLE) != 0) {
                return false;
            }
            return (isItemFromAllApps(item) || isStartingDragToWMShell)
                    && enableTaskbarDragAndDrop();
        }

        if (originalView.getTag() instanceof SingleTask) {
            return isStartingDragToWMShell && enableTaskbarDragAndDrop();
        }

        return false;
    }

    private boolean shouldStartDragToWMShell() {
        return !isDisallowGlobalDrag()
                // TODO(297921594) clean it up when taskbar to desktop drag is implemented.
                && !mControllers.taskbarDesktopModeController.isInDesktopModeAndNotInOverview(
                        mActivity.getDisplayId())
                && !isTaskbarShownOnHome()
                && !(allAppsSurface() && mControllers.taskbarStashController.isOnHome());
    }

    private boolean startSystemDragIfNeeded(BubbleTextView btv) {
        boolean startSystemDragToWMShell = shouldStartDragToWMShell();
        boolean startSystemDragForLauncher =
                shouldStartSystemDragWithinLauncher(btv, startSystemDragToWMShell);

        Object tag = btv.getTag();
        ClipDescription clipDescription = null;
        Intent intent = null;
        if (tag instanceof ItemInfo) {
            ItemInfo item = (ItemInfo) tag;
            String internalMimeType =
                    startSystemDragForLauncher ? BaseItemDragListener.getInternalMimeTypeForItem(
                            item) : null;
            String pendingIntentMimeType =
                    startSystemDragToWMShell ? (item.itemType == ITEM_TYPE_DEEP_SHORTCUT
                            ? ClipDescription.MIMETYPE_APPLICATION_SHORTCUT
                            : ClipDescription.MIMETYPE_APPLICATION_ACTIVITY) : null;
            clipDescription = createItemSystemDragClipDescription(item.title, internalMimeType,
                    pendingIntentMimeType);
            if (clipDescription == null) {
                return false;
            }

            intent = new Intent();
            if (pendingIntentMimeType != null) {
                LauncherApps launcherApps = mActivity.getSystemService(LauncherApps.class);
                if (item.itemType == ITEM_TYPE_DEEP_SHORTCUT) {
                    String deepShortcutId = ((WorkspaceItemInfo) item).getDeepShortcutId();
                    intent.putExtra(ClipDescription.EXTRA_PENDING_INTENT,
                            launcherApps.getShortcutIntent(
                                    item.getIntent().getPackage(),
                                    deepShortcutId,
                                    null,
                                    item.user));
                    intent.putExtra(Intent.EXTRA_PACKAGE_NAME, item.getIntent().getPackage());
                    intent.putExtra(Intent.EXTRA_SHORTCUT_ID, deepShortcutId);
                    ShortcutInfo shortcutInfo = ((WorkspaceItemInfo) item).getDeepShortcutInfo();
                    if (mControllers.taskbarActivityContext.areAppBubblesSupported()
                            && shortcutInfo != null) {
                        intent.putExtra(DragAndDropConstants.EXTRA_SHORTCUT_INFO, shortcutInfo);
                    }
                } else if (item.itemType == ITEM_TYPE_SEARCH_ACTION) {
                    // TODO(b/289261756): Buggy behavior when split opposite to an existing search
                    // pane.
                    intent.putExtra(
                            ClipDescription.EXTRA_PENDING_INTENT,
                            PendingIntent.getActivityAsUser(
                                    mActivity,
                                    /* requestCode= */ 0,
                                    item.getIntent(),
                                    PendingIntent.FLAG_MUTABLE | PendingIntent.FLAG_UPDATE_CURRENT,
                                    /* options= */ null,
                                    item.user));
                } else {
                    PendingIntent pi = getMainActivityLaunchIntent(
                            item.getIntent().getComponent(), item.user);
                    if (pi != null) intent.putExtra(ClipDescription.EXTRA_PENDING_INTENT, pi);
                }
                intent.putExtra(Intent.EXTRA_USER, item.user);
            }

            if (internalMimeType != null) {
                Bundle wrappedItem = new Bundle();
                wrappedItem.putBinder(BaseItemDragListener.EXTRA_WRAPPED_ITEM_INFO,
                        ObjectWrapper.wrap(item));
                intent.putExtra(BaseItemDragListener.EXTRA_WRAPPED_ITEM_INFO, wrappedItem);
            }
        } else if (tag instanceof SingleTask singleTask) {
            ItemInfo item = getItemInfoFromBubbleTextView(btv);

            Task task = singleTask.getTask();
            String internalMimeType =
                    startSystemDragForLauncher && item != null
                            ? BaseItemDragListener.getInternalMimeTypeForItem(item) : null;
            String pendingIntentMimeType =
                    startSystemDragToWMShell ? ClipDescription.MIMETYPE_APPLICATION_TASK : null;
            clipDescription = createItemSystemDragClipDescription(task.titleDescription,
                    internalMimeType, pendingIntentMimeType);
            if (clipDescription == null) {
                return false;
            }

            if (startSystemDragToWMShell) {
                UserHandle userHandle = UserHandle.of(task.key.userId);
                Intent systemDragIntent = new Intent()
                        .putExtra(Intent.EXTRA_TASK_ID, task.key.id)
                        .putExtra(Intent.EXTRA_USER, userHandle);
                PendingIntent pi = getMainActivityLaunchIntent(
                        getComponentForSingleTask(singleTask, userHandle), userHandle);
                if (pi != null) systemDragIntent.putExtra(ClipDescription.EXTRA_PENDING_INTENT, pi);
                intent = systemDragIntent;
            }
        } else {
            return false;
        }

        Pair<InstanceId, com.android.launcher3.logging.InstanceId> instanceIds =
                LogUtils.getShellShareableInstanceId();

        if (startSystemDragToWMShell) {
            // Need to share the same InstanceId between launcher3 and WM Shell (internal).
            InstanceId internalInstanceId = instanceIds.first;
            intent.putExtra(ClipDescription.EXTRA_LOGGING_INSTANCE_ID, internalInstanceId);
            if (mActivity.isTransientTaskbar()) {
                // Tell WM Shell to ignore drag events in the provided transient taskbar region.
                TaskbarDragLayer dragLayer = mControllers.taskbarActivityContext.getDragLayer();
                int[] locationOnScreen = dragLayer.getLocationOnScreen();
                RectF disallowExternalDropRegion = new RectF(mControllers.taskbarViewController
                        .getTransientTaskbarIconLayoutBoundsInParent());
                disallowExternalDropRegion.offset(locationOnScreen[0], locationOnScreen[1]);
                intent.putExtra(DragAndDropConstants.EXTRA_DISALLOW_HIT_REGION,
                        disallowExternalDropRegion);
            }
        }

        ClipData clipData = new ClipData(clipDescription, new ClipData.Item(intent));
        int globalDragFlag = View.DRAG_FLAG_GLOBAL_SAME_APPLICATION;
        if (btv.startDragAndDrop(clipData, createSystemDragShadowBuilder(btv),
                null /* localState */, globalDragFlag | View.DRAG_FLAG_OPAQUE
                        | View.DRAG_FLAG_REQUEST_SURFACE_FOR_RETURN_ANIMATION)) {
            notifyDragToBubbleController(/* dragInProgress = */ true);
            onSystemDragStarted(startSystemDragForLauncher);

            if (startSystemDragToWMShell) {
                com.android.launcher3.logging.InstanceId launcherInstanceId = instanceIds.second;
                mActivity.getStatsLogManager().logger().withItemInfo(mDragObject.dragInfo)
                        .withInstanceId(launcherInstanceId)
                        .log(StatsLogManager.LauncherEvent.LAUNCHER_ITEM_DRAG_STARTED);
            }
        }

        // Wait to close until after system drag has started, if applicable.
        AbstractFloatingView.closeAllOpenViewsExcept(mActivity, TYPE_TASKBAR_OVERFLOW);
        return true;
    }

    @VisibleForTesting
    @Nullable
    ComponentName getComponentForSingleTask(
            @NonNull SingleTask singleTask, @NonNull UserHandle userHandle) {
        String pkg = singleTask.getTask().key.getPackageName();
        if (pkg == null) return null;
        LauncherActivityInfo info = PackageManagerHelper.INSTANCE.get(mActivity)
                .getAppLaunchInfo(pkg, userHandle);
        return info != null ? info.getComponentName() : null;
    }

    @VisibleForTesting
    @Nullable
    PendingIntent getMainActivityLaunchIntent(
            @Nullable ComponentName component, @NonNull UserHandle user) {
        if (component == null) return null;
        try {
            return mActivity.getSystemService(LauncherApps.class)
                    .getMainActivityLaunchIntent(component, null, user);
        } catch (Exception e) {
            Log.w(TAG, "Failed to get main activity launch intent for "
                    + component.toShortString() + ": " + e.getMessage());
            return null;
        }
    }

    private void onSystemDragStarted(boolean taskbarIsViableTarget) {
        mIsSystemDragInProgress = true;
        mTaskbarIsViableTargetForSystemDrag = taskbarIsViableTarget;
        updateIsDragging();

        // Update from InternalDragDriver to SystemDragDriver here after startDragAndDrop is called
        // because the "pre-drag" phase requires raw MotionEvents (which SystemDragDriver ignores).
        // Once the system drag starts, update to SystemDragDriver to track OS DragEvents.
        if (enableSystemDrag() && enableTaskbarDragAndDrop()
                && mOptions != null && shouldStartDragToWMShell()) {
            mOptions.simulatedDndStartPoint = new Point(mLastTouch);
            mDragDriver = DragDriver.create(
                    this, mOptions, false, this.getSecondaryEventConsumer());
            // Disconnect the DragView from the view tree so it does not render locally
            // and cause overlapping with system drag view.
            if (mDragObject != null && mDragObject.dragView != null) {
                mDragObject.dragView.remove();
            }
        }

        if (enableSystemDrag()) {
            if (mSystemDragHandler == null) {
                mSystemDragHandler = this::onSystemDrag;
            }
            mActivity.getDragController().addSystemDragHandler(mSystemDragHandler);
        } else {
            if (mSystemDragListener == null) {
                mSystemDragListener = (view, dragEvent) -> onSystemDrag(dragEvent);
            }
            mActivity.getDragLayer().setOnDragListener(mSystemDragListener);
        }
    }

    private boolean onSystemDrag(DragEvent dragEvent) {
        final boolean enableSystemDrag = enableSystemDrag();
        return switch (dragEvent.getAction()) {
            case DragEvent.ACTION_DRAG_STARTED -> {
                // Return true to tell system we are interested in events, so we get DRAG_ENDED.
                yield true;
            }
            case DragEvent.ACTION_DRAG_ENDED -> {
                mIsSystemDragInProgress = false;
                mTaskbarIsViableTargetForSystemDrag = false;
                updateIsDragging();
                if (dragEvent.getResult()) {
                    maybeOnDragEnd();
                } else {
                    // This will take care of calling maybeOnDragEnd() after the animation
                    BubbleTextView btv = (BubbleTextView) mDragObject.originalView;
                    animateGlobalDragViewToOriginalPosition(btv, dragEvent);
                }
                notifyDragToBubbleController(/* dragInProgress = */ false);

                if (enableSystemDrag) {
                    mActivity.getDragController().removeSystemDragHandler(mSystemDragHandler);
                } else {
                    mActivity.getDragLayer().setOnDragListener(null);
                }

                yield true;
            }
            default -> enableSystemDrag;
        };
    }

    /**
     * {@link TaskbarDragController} will rely on {@link DragListener}'s callback to update
     * {@link #mIsTaskbarDragging} field. This ensures correctness during long press and
     * drag settle animation.
     */
    @Override
    public boolean isDragging() {
        return mIsTaskbarDragging;
    }

    @Override
    public void cancelDrag() {
        if (cancelPendingDrag()) {
            return;
        }
        super.cancelDrag();
    }

    /**
     * Cancels an internal drag operation that was initiated via {@link #startDragWithOptions}
     * but has not yet executed {@link #startInternalDrag} on the UI executor.
     *
     * @return {@code true} if a pending drag was cancelled, {@code false} otherwise.
     */
    public boolean cancelPendingDrag() {
        if (mPendingStartInternalDrag == null) {
            return false;
        }
        mActivity.getUiExecutor().getHandler().removeCallbacks(mPendingStartInternalDrag);
        mPendingStartInternalDrag = null;
        updateIsDragging();
        mActivity.onDragEnd();
        Trace.endAsyncSection("TaskbarDragController.dragStartToDragEnd", INTERNAL_DRAG_COOKIE);
        return true;
    }

    /**
     * Handles touch events dispatched to TaskbarDragLayer.
     */
    public void onDragLayerDispatchTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        if (action == MotionEvent.ACTION_CANCEL || action == MotionEvent.ACTION_UP) {
            cancelPendingDrag();
        }
    }

    /** {@code true} if the system is currently handling the drag. */
    public boolean isSystemDragInProgress() {
        return mIsSystemDragInProgress;
    }

    public boolean getTaskbarIsViableTargetForSystemDrag() {
        return mTaskbarIsViableTargetForSystemDrag;
    }

    @VisibleForTesting
    private void maybeOnDragEnd() {

        // maybeOnDragEnd() is called after callOnDragEnd() and endDrag() where isDragging() can
        // change, we should update mIsTaskbarDragging before checking the value.
        updateIsDragging();
        if (!isDragging()) {
            if (mDragObject.originalView instanceof BubbleTextView originalView) {
                originalView.setIconDisabled(false);
                if (enableTaskbarDragAndDrop()) {
                    mControllers.taskbarViewDragDropController.onTaskbarItemViewDragEnd(
                            originalView);
                }
            }

            mControllers.taskbarAutohideSuspendController.updateFlag(
                    TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING, false);
            mActivity.onDragEnd();
            // If an item is dropped on the bubble bar, the bubble bar handles the drop,
            // so it should not collapse along with the taskbar.
            boolean droppedOnBubbleBar = isBubbleBarShowingDropTarget();
            if (mReturnAnimator == null) {

                // Upon successful drag, immediately stash taskbar.
                // Note, this must be done last to ensure no AutohideSuspendFlags are active, as
                // that will prevent us from stashing until the timeout.
                mControllers.taskbarStashController.updateAndAnimateTransientTaskbar(
                        /* stash = */ true,
                        /* shouldBubblesFollow = */ !droppedOnBubbleBar
                );
                mActivity.getStatsLogManager().logger().withItemInfo(mDragObject.dragInfo)
                        .log(LAUNCHER_APP_LAUNCH_DRAGDROP);

            }
        }
    }

    /**
     * Checks whether bubble bar is showing drop target.
     *
     * @return {@code true} if drop target mode was active.
     */
    private boolean isBubbleBarShowingDropTarget() {
        return mControllers.bubbleControllers.map(
                bc -> bc.bubbleBarViewController.isShowingDropTarget()).orElse(false);
    }

    @Override
    protected void endDrag() {
        if (isDisallowGlobalDrag() && !mIsDropHandledByDropTarget
                && mDragObject.originalView instanceof View originalView) {
            // We need to explicitly set deferDragViewCleanupPostAnimation to true here so the
            // super call doesn't remove it from the drag layer before the animation completes.
            // This variable gets set in to false in super.dispatchDropComplete() because it
            // (rightfully so, perhaps) thinks this drag operation has failed, and does its own
            // internal cleanup.
            // Another way to approach this would be to make all of overview a drop target and
            // accept the drop as successful and then run the setupReturnDragAnimator to simulate
            // drop failure to the user
            mDragObject.deferDragViewCleanupPostAnimation = true;

            float fromX = mDragObject.x - mDragObject.xOffset;
            float fromY = mDragObject.y - mDragObject.yOffset;
            DragView dragView = mDragObject.dragView;
            setupReturnDragAnimator(fromX, fromY, originalView,
                    (x, y, scale, alpha) -> {
                        dragView.setTranslationX(x);
                        dragView.setTranslationY(y);
                        dragView.setScaleX(scale);
                        dragView.setScaleY(scale);
                        dragView.setAlpha(alpha);
                    });
            mReturnAnimator.addListener(new AnimatorListenerAdapter() {
                @Override
                public void onAnimationEnd(Animator animation) {
                    callOnDragEnd();
                    dragView.remove();
                    dragView.clearAnimation();
                    // Do this after callOnDragEnd(), because we use mReturnAnimator != null to
                    // imply the drag was canceled rather than successful.
                    mReturnAnimator = null;
                }
            });
            mReturnAnimator.start();
        }
        super.endDrag();
        updateIsDragging();
        Trace.endAsyncSection("TaskbarDragController.dragStartToDragEnd",
                mIsDragExternal ? EXTERNAL_DRAG_COOKIE : INTERNAL_DRAG_COOKIE);
        mIsDragExternal = false;
        mIsDropHandledByDropTarget = false;
    }

    @Override
    protected void callOnDragEnd() {
        super.callOnDragEnd();
        maybeOnDragEnd();
    }

    private void notifyDragToBubbleController(boolean dragInProgress) {
        if (mDragToBubbleController != null) {
            mDragToBubbleController.onShellDragStateChanged(dragInProgress);
        }
    }

    private void animateGlobalDragViewToOriginalPosition(BubbleTextView btv,
            DragEvent dragEvent) {
        SurfaceControl dragSurface = dragEvent.getDragSurface();

        // For top level icons, the target is the icon itself
        View target = findTaskbarTargetForIconView(btv);

        float fromX = dragEvent.getX() - dragEvent.getOffsetX();
        float fromY = dragEvent.getY() - dragEvent.getOffsetY();
        final ViewRootImpl viewRoot = target != null
                ? target.getViewRootImpl() : btv.getViewRootImpl();
        SurfaceControl.Transaction tx = new SurfaceControl.Transaction();
        setupReturnDragAnimator(fromX, fromY, btv,
                (x, y, scale, alpha) -> {
                    tx.setPosition(dragSurface, x, y);
                    tx.setScale(dragSurface, scale, scale);
                    tx.setAlpha(dragSurface, alpha);
                    tx.apply();
                });

        mReturnAnimator.addListener(new AnimatorListenerAdapter() {
            private boolean mCanceled = false;

            @Override
            public void onAnimationCancel(Animator animation) {
                cleanUpSurface();
                mCanceled = true;
            }

            @Override
            public void onAnimationEnd(Animator animation) {
                if (mCanceled) {
                    return;
                }
                cleanUpSurface();
            }

            private void cleanUpSurface() {
                tx.close();
                maybeOnDragEnd();
                // Synchronize removing the drag surface with the next draw after calling
                // maybeOnDragEnd()
                SurfaceControl.Transaction transaction = new SurfaceControl.Transaction();
                transaction.remove(dragSurface);
                SurfaceSyncGroup syncGroup = new SurfaceSyncGroup("TaskBarController");
                syncGroup.addSyncCompleteCallback(mActivity.getMainExecutor(), transaction::close);
                syncGroup.add(viewRoot, null /* runnable */);
                syncGroup.addTransaction(transaction);
                syncGroup.markSyncReady();
                // Do this after maybeOnDragEnd(), because we use mReturnAnimator != null to imply
                // the drag was canceled rather than successful.
                mReturnAnimator = null;
            }
        });
        mReturnAnimator.start();
    }

    private View findTaskbarTargetForIconView(@NonNull View iconView) {
        Object tag = iconView.getTag();
        TaskbarViewController taskbarViewController = mControllers.taskbarViewController;

        if (tag instanceof ItemInfo) {
            ItemInfo item = (ItemInfo) tag;
            if (isItemFromAllApps(item)) {
                if (isDisallowGlobalDrag()) {
                    // We're dragging in taskbarAllApps, we don't have folders or shortcuts
                    return iconView;
                }
                // Since all apps closes when the drag starts, target the all apps button instead.
                return taskbarViewController.getAllAppsButtonView();
            } else if (item.container >= 0) {
                // Since folders close when the drag starts, target the folder icon instead.
                Predicate<ItemInfo> matcher = ItemInfoMatcher.forFolderMatch(
                        ItemInfoMatcher.ofItemIds(IntSet.wrap(item.id)));
                return taskbarViewController.getFirstIconMatch(matcher, /*defaultToAllApps=*/true);
            } else if (item.itemType == ITEM_TYPE_DEEP_SHORTCUT) {
                // Find first icon with same package/user as the deep shortcut.
                Predicate<ItemInfo> packageUserMatcher = ItemInfoMatcher.ofPackages(
                        Collections.singleton(item.getTargetPackage()), item.user);
                return taskbarViewController.getFirstIconMatch(
                        packageUserMatcher, /*defaultToAllApps=*/false);
            }
        }
        return iconView;
    }

    private static boolean isInSearchResultContainer(ItemInfo item) {
        ContainerInfo containerInfo = item.getContainerInfo();
        return containerInfo.getContainerCase() == EXTENDED_CONTAINERS
                && containerInfo.getExtendedContainers().getContainerCase()
                == DEVICE_SEARCH_RESULT_CONTAINER;
    }

    private static boolean isItemFromAllApps(ItemInfo item) {
        return item.container == CONTAINER_ALL_APPS
                || item.container == CONTAINER_ALL_APPS_PREDICTION
                || isInSearchResultContainer(item);
    }

    private void setupReturnDragAnimator(float fromX, float fromY, View originalView,
            TaskbarReturnPropertiesListener animListener) {
        // Finish any pending return animation before starting a new return
        if (mReturnAnimator != null) {
            mReturnAnimator.end();
        }

        // For top level icons, the target is the icon itself
        View target = findTaskbarTargetForIconView(originalView);

        int[] toPosition = target != null
                ? target.getLocationOnScreen()
                : new int[] {(int) fromX, (int) fromY};
        float iconSize = target != null ? target.getWidth() : mDragIconSize;
        if (target instanceof BubbleTextView) {
            Rect bounds = new Rect();
            ((BubbleTextView) target).getSourceVisualDragBounds(bounds);
            toPosition[0] += bounds.left;
            toPosition[1] += bounds.top;
            iconSize = bounds.width();
        }
        float toScale = iconSize / mDragIconSize;
        float toAlpha = (target == originalView) ? 1f : 0f;
        MultiValueUpdateListener listener = new MultiValueUpdateListener(FAST_OUT_SLOW_IN) {
            final FloatProp mDx = new FloatProp(fromX, toPosition[0]);
            final FloatProp mDy = new FloatProp(fromY, toPosition[1]);
            final FloatProp mScale = new FloatProp(1f, toScale);
            final FloatProp mAlpha = new FloatProp(1f, toAlpha, Interpolators.ACCELERATE_2);

            @Override
            public void onUpdate(float percent, boolean initOnly) {
                animListener.updateDragShadow(mDx.value, mDy.value, mScale.value, mAlpha.value);
            }
        };
        mReturnAnimator = ValueAnimator.ofFloat(0f, 1f);
        mReturnAnimator.setDuration(ANIM_DURATION_RETURN_ICON_TO_TASKBAR);
        mReturnAnimator.setInterpolator(Interpolators.FAST_OUT_SLOW_IN);
        mReturnAnimator.addUpdateListener(listener);
    }

    @Override
    protected float getX(MotionEvent ev) {
        // We will resize to fill the screen while dragging, so use screen coordinates. This ensures
        // we start at the correct position even though touch down is on the smaller DragLayer size.
        return ev.getRawX();
    }

    @Override
    protected float getY(MotionEvent ev) {
        // We will resize to fill the screen while dragging, so use screen coordinates. This ensures
        // we start at the correct position even though touch down is on the smaller DragLayer size.
        return ev.getRawY();
    }

    @Override
    protected Point getClampedDragLayerPos(float x, float y) {
        // No need to clamp, as we will take up the entire screen.
        mTmpPoint.set(Math.round(x), Math.round(y));
        return mTmpPoint;
    }

    @Override
    @VisibleForTesting(otherwise = VisibleForTesting.PROTECTED)
    public void exitDrag() {
        if (mDragObject != null && !isDisallowGlobalDrag()) {
            mActivity.getDragLayer().removeView(mDragObject.dragView);
        }
    }

    @Override
    public void addDropTarget(DropTarget target) {
        if (target instanceof Folder) {
            // we need to ignore Folder.
            return;
        }
        super.addDropTarget(target);
    }

    interface TaskbarReturnPropertiesListener {
        void updateDragShadow(float x, float y, float scale, float alpha);
    }

    private void updateTaskbarStashState(boolean stash) {
        if (mControllers.taskbarActivityContext.isTransientTaskbar()) {
            mControllers.taskbarStashController.updateAndAnimateTransientTaskbar(
                    stash);
        } else if (mControllers.taskbarActivityContext
                .isTaskbarShowingDesktopTasks()
                && mControllers.taskbarActivityContext
                .shouldAllowTaskbarToAutoStash()) {
            mControllers.taskbarStashController.updateAndAnimatePinnedTaskbar(stash);
        }
    }

    /**
     * System drag handler that handles drag events from other Launcher windows on a taskbar drag
     * layer. The handler initiates internal drag and drop sequence when drag enters the drag enter,
     * and extracts dragged item info from the event ClipData during drop.
     */
    private class ExternalSystemDragHandler implements SystemDragHandler {
        @Override
        public boolean onDrag(DragEvent event) {
            switch (event.getAction()) {
                case DragEvent.ACTION_DRAG_STARTED -> {
                    boolean supported = supportsDragEvent(event.getClipDescription());
                    if (supported) {
                        mControllers.taskbarAutohideSuspendController.updateFlag(
                                TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING,
                                true);
                        updateTaskbarStashState(/*stash*/ false);
                    }
                    return supported;
                }
                case DragEvent.ACTION_DRAG_ENTERED -> {
                    if (isDragging()) {
                        return true;
                    }
                    mIsDragExternal = true;
                    Trace.beginAsyncSection("TaskbarDragController.dragStartToDragEnd",
                            EXTERNAL_DRAG_COOKIE);
                    Point downPos = new Point((int) event.getX(), (int) event.getY());
                    DragOptions options = new DragOptions();
                    options.simulatedDndStartPoint = downPos;

                    // Initiate internal drag sequence to mimic handled system drag events.
                    startDrag(
                            new FastBitmapDrawable(
                                    Bitmap.createBitmap(mDragIconSize, mDragIconSize,
                                            Bitmap.Config.ARGB_8888)),
                            null,
                            DraggableView.ofType(DraggableView.DRAGGABLE_ICON),
                            downPos.x,
                            downPos.y,
                            (target, d, success) -> {},
                            new SystemDragItemInfo(),
                            new Rect(),
                            1f,
                            1f,
                            options);
                    mControllers.taskbarAutohideSuspendController.updateFlag(
                            TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING, true);
                    updateTaskbarStashState(false);
                    return true;
                }
                case DragEvent.ACTION_DROP -> {
                    // Extract dragged item info from clip data, and use it as drag object drag info
                    // for drop. Actual drop logic will be handled by drag driver set in
                    // `startDrag()` called when handling `ACTION_DRAG_ENTER`.
                    mDragObject.dragInfo = extractItemInfoFromClipData(event.getClipData());
                    mDragObject.resizeParams = ResizeParams.forItemInfo(mDragObject.dragInfo);
                    return mDragObject.dragInfo != null;
                }
                case DragEvent.ACTION_DRAG_ENDED -> {
                    if (!isDragging()) {
                        mControllers.taskbarAutohideSuspendController.updateFlag(
                                TaskbarAutohideSuspendController.FLAG_AUTOHIDE_SUSPEND_DRAGGING,
                                false);
                        updateTaskbarStashState(/*stash*/ true);
                    }
                    return true;
                }
            }
            // NOTE: The rest of events get handled by forwardng them to the drag driver set in
            // `startDrag()` called when handling `ACTION_DRAG_ENTER`.
            return true;
        }

        @Nullable
        private ItemInfo extractItemInfoFromClipData(@Nullable ClipData clipData) {
            if (clipData == null) {
                return null;
            }

            Intent intent = null;
            for (int i = 0; i < clipData.getItemCount(); ++i) {
                ClipData.Item item = clipData.getItemAt(i);
                if (item == null) {
                    continue;
                }
                intent = item.getIntent();
                if (intent != null) {
                    break;
                }
            }
            if (intent == null) {
                return null;
            }
            Bundle wrappedItemBundle =
                    intent.getBundleExtra(BaseItemDragListener.EXTRA_WRAPPED_ITEM_INFO);
            if (wrappedItemBundle == null) {
                return null;
            }
            IBinder wrappedItem = wrappedItemBundle.getBinder(
                    BaseItemDragListener.EXTRA_WRAPPED_ITEM_INFO);
            return ObjectWrapper.unwrap(wrappedItem);
        }

        private boolean supportsDragEvent(ClipDescription description) {
            if (description == null) {
                return false;
            }
            return description.hasMimeType(BaseItemDragListener.MIME_TYPE_INTERNAL_APP_SHORTCUT)
                    || description.hasMimeType(
                    BaseItemDragListener.MIME_TYPE_INTERNAL_APP_ACTIVITY);
        }
    }

    @Override
    public void dumpLogs(String prefix, PrintWriter pw) {
        pw.println(prefix + "TaskbarDragController:");

        pw.println(prefix + "\tmDragIconSize=" + mDragIconSize);
        pw.println(prefix + "\tmTempXY=" + Arrays.toString(mTempXY));
        pw.println(prefix + "\tmRegistrationX=" + mRegistrationX);
        pw.println(prefix + "\tmRegistrationY=" + mRegistrationY);
        pw.println(prefix + "\tmIsSystemDragInProgress=" + mIsSystemDragInProgress);
        pw.println(prefix + "\tisInternalDragInProgess=" + super.isDragging());
        pw.println(prefix + "\tdisallowGlobalDrag=" + isDisallowGlobalDrag());
        pw.println(prefix + "\tdisallowLongClick=" + isDisallowLongClick());
    }
}
