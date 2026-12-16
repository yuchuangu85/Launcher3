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

import static android.os.Trace.TRACE_TAG_APP;
import static android.os.Trace.traceBegin;
import static android.os.Trace.traceEnd;
import static android.view.MotionEvent.BUTTON_SECONDARY;
import static android.window.DesktopModeFlags.ENABLE_TASKBAR_OVERFLOW;

import static com.android.launcher3.BubbleTextView.DISPLAY_TASKBAR;
import static com.android.launcher3.Flags.enableCursorDrivenWorkflows;
import static com.android.launcher3.Flags.enableFocusRings;
import static com.android.launcher3.Flags.enableLauncherIconShapes;
import static com.android.launcher3.Flags.enableTaskbarIconContainer;
import static com.android.launcher3.Flags.enableTaskbarRemoteApps;
import static com.android.launcher3.LauncherAnimUtils.getScaleProperty;
import static com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_APP_GROUP;
import static com.android.launcher3.LauncherSettings.Favorites.ITEM_TYPE_FOLDER;
import static com.android.launcher3.Utilities.dpToPx;
import static com.android.launcher3.icons.BitmapInfo.FLAG_THEMED;
import static com.android.launcher3.icons.IconNormalizer.ICON_VISIBLE_AREA_FACTOR;
import static com.android.window.flags.Flags.enableDesktopTaskbarInFullscreenMode;

import android.animation.Animator;
import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Insets;
import android.graphics.PointF;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.os.Trace;
import android.util.ArraySet;
import android.util.AttributeSet;
import android.util.Size;
import android.view.DisplayCutout;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;

import androidx.annotation.LayoutRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;

import com.android.app.animation.Interpolators;
import com.android.launcher3.BubbleTextView;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.Insettable;
import com.android.launcher3.R;
import com.android.launcher3.Utilities;
import com.android.launcher3.anim.AnimatorListeners;
import com.android.launcher3.apppairs.AppPairIcon;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.folder.PreviewBackground;
import com.android.launcher3.graphics.ThemeManager;
import com.android.launcher3.icons.BitmapInfo;
import com.android.launcher3.icons.BitmapInfo.DrawableCreationFlags;
import com.android.launcher3.icons.FastBitmapDrawable;
import com.android.launcher3.icons.IconShape;
import com.android.launcher3.model.data.AppPairInfo;
import com.android.launcher3.model.data.CollectionInfo;
import com.android.launcher3.model.data.FolderInfo;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.ItemInfoWithIcon;
import com.android.launcher3.model.data.TaskItemInfo;
import com.android.launcher3.model.data.WorkspaceItemInfo;
import com.android.launcher3.taskbar.TaskbarOverflowView.OverflowType;
import com.android.launcher3.taskbar.customization.TaskbarAllAppsButtonContainer;
import com.android.launcher3.taskbar.customization.TaskbarContainer;
import com.android.launcher3.taskbar.customization.TaskbarDividerContainer;
import com.android.launcher3.taskbar.customization.TaskbarIconContainersCoordinator;
import com.android.launcher3.taskbar.customization.TaskbarSpecsEvaluator;
import com.android.launcher3.taskbar.customization.containers.TaskbarHandoffSuggestionContainer;
import com.android.launcher3.taskbar.customization.containers.TaskbarPinnedAppIconContainer;
import com.android.launcher3.taskbar.customization.containers.TaskbarRecentsAppsIconContainer;
import com.android.launcher3.taskbar.customization.viewfactory.TaskbarPinnedAppsIconsViewFactory;
import com.android.launcher3.taskbar.handoff.HandoffSuggestion;
import com.android.launcher3.taskbar.remoteapps.TaskbarRemoteAppsButtonContainer;
import com.android.launcher3.touch.CustomTouchDelegate;
import com.android.launcher3.util.LauncherBindableItemsContainer.ItemOperator;
import com.android.launcher3.util.Themes;
import com.android.launcher3.views.ActivityContext;
import com.android.launcher3.views.PredictedAppIcon;
import com.android.quickstep.util.DesktopTask;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.SingleTask;
import com.android.quickstep.util.SplitTask;
import com.android.quickstep.views.TaskViewType;
import com.android.systemui.shared.recents.model.Task;
import com.android.wm.shell.shared.bubbles.BubbleBarLocation;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Hosts the Taskbar content such as Hotseat and Recent Apps. Drawn on top of other apps.
 */
public class TaskbarView extends FrameLayout implements FolderIcon.FolderIconParent, Insettable,
        DeviceProfile.OnDeviceProfileChangeListener,
        TaskbarViewDragDropController.PinnedAppsContainerDelegate {
    // The number of icons always present in the taskbar, including the All Apps button and the
    // divider.
    private static final int NUM_ALWAYS_VISIBLE_TASKBAR_ICONS = 2;
    private static final Rect sTmpRect = new Rect();
    private final int mUnpinnedHitRectBuffer;
    private final int mPinnedHitRectBuffer;
    private final Rect mIconLayoutBounds;
    private final int mIconTouchSize;
    private final int mItemMarginLeftRight;
    private final Insets mItemPadding;
    private final int mFolderLeaveBehindColor;
    private final int[] mFirstIconViewLocation = new int[2];
    private final int[] mLastIconViewLocation = new int[2];
    private final boolean mIsRtl;

    private final TaskbarUiState mTaskbarUiState;

    private final TaskbarActivityContext mActivityContext;
    @Nullable private BubbleBarLocation mBubbleBarLocation = null;
    private boolean mShowRemoteAppsButton = false;

    // Initialized in init.
    private TaskbarViewCallbacks mControllerCallbacks;
    private View.OnClickListener mIconClickListener;
    private View.OnLongClickListener mIconLongClickListener;

    // Only non-null when the corresponding Folder is open.
    @Nullable private FolderIcon mLeaveBehindFolderIcon;

    // Only non-null when device supports having an All Apps button.
    private final TaskbarAllAppsButtonContainer mAllAppsButtonContainer;

    // Only non-null when device supports having a Remote Apps button.
    @Nullable private TaskbarRemoteAppsButtonContainer mRemoteAppsButtonContainer;

    // Divider line between all apps and other containers after it.
    private final TaskbarDividerContainer mTaskbarDividerContainer;

    // Divider line between pinned apps and other containers after it.
    private final TaskbarDividerContainer mTaskbarRecentsDividerContainer;

    // Only non-null when taskbar customization is enabled.
    @Nullable private TaskbarPinnedAppIconContainer mHotseatIconsContainer;

    // Only non-null when there is handoff suggestions.
    @Nullable private TaskbarHandoffSuggestionContainer mTaskbarHandoffSuggestionContainer;

    // Only non-null when taskbar container is enabled.
    @Nullable private TaskbarRecentsAppsIconContainer mRecentsAppIconContainer;

    // Only non-null when device supports having a Taskbar Overflow button for pinned items.
    @Nullable private TaskbarOverflowView mTaskbarPinnedOverflowView;

    // Only non-null when device supports having a Taskbar Overflow button for recent tasks.
    @Nullable private TaskbarOverflowView mTaskbarRecentsOverflowView;

    // Only non-null when there is an ongoing task icon in animation.
    @Nullable private Animator mOngoingRecentIconAnimation;

    private final TaskbarPinnedAppsIconsViewFactory mItemViewFactory;

    private int mMaxNumIconsLimitForTest = -1;

    // Iterates within child views of TaskbarView
    private int mNextViewIndex = 0;
    // Iterates within child views of mHotseatIconsContainer (if non-null)
    private int mNextHotseatIndex = 0;


    private int mNumbersOfTaskbarIconsOverflowing = 0;

    private PinnedAppsDragHelper mDragDelegate;

    public int getIgnoreTaskbarIconCount() {
        return mIgnoreTaskbarIconCount;
    }

    // TODO: clean it up in follow up cl with removal of taskbar icon alignment.
    // Only used for edge of 3 button navigation mode, where we need to hide icons which go
    // beyond the bounds.
    private int mIgnoreTaskbarIconCount = 0;
    /**
     * Whether the divider is between Hotseat icons and Recents,
     * instead of between All Apps button and Hotseat.
     */
    private boolean mAddedDividerForRecents;

    private final View mQsb;

    private final float mTransientTaskbarMinWidth;

    private boolean mShouldTryStartAlign;

    private int mMaxNumIcons = 0;
    private int mIdealNumIcons = 0;

    private final int mAllAppsButtonTranslationOffset;

    private int mNumStaticViews;

    private final TaskbarIconContainersCoordinator mTaskbarIconContainersCoordinator;

    private Set<GroupTask> mPrevRecentTasks = Collections.emptySet();
    private Set<GroupTask> mPrevOverflowTasks = Collections.emptySet();

    public TaskbarView(@NonNull Context context) {
        this(context, null);
    }

    public TaskbarView(@NonNull Context context, @Nullable AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public TaskbarView(@NonNull Context context, @Nullable AttributeSet attrs,
            int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public TaskbarView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr,
            int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        mActivityContext = ActivityContext.lookupContext(context);
        mTaskbarIconContainersCoordinator = new TaskbarIconContainersCoordinator(this);
        mIconLayoutBounds = mActivityContext.getTransientTaskbarBounds();
        Resources resources = getResources();
        mIsRtl = Utilities.isRtl(resources);
        mTaskbarUiState = TaskbarUiStateMonitor.INSTANCE.get(context)
                .getTaskbarUiState(context.getDisplayId());
        mUnpinnedHitRectBuffer = resources.getDimensionPixelSize(
                R.dimen.taskbar_unpinned_hit_rect_buffer);
        mPinnedHitRectBuffer = resources.getDimensionPixelSize(
                R.dimen.taskbar_pinned_hit_rect_buffer);

        mTaskbarUiState.setIsTaskbarViewShown(isShown());
        mTransientTaskbarMinWidth = resources.getDimension(R.dimen.transient_taskbar_min_width);

        // TODO: Disable touch events on QSB otherwise it can crash.
        mQsb = LauncherComponentProvider.get(context).getQsbWidgetFactory().createView(this);
        onDeviceProfileChanged(mActivityContext.getDeviceProfile());

        final TaskbarSpecsEvaluator specsEvaluator = mActivityContext.getTaskbarSpecsEvaluator();
        int actualMargin = resources.getDimensionPixelSize(R.dimen.taskbar_icon_spacing);
        int actualIconSize =
                dpToPx(specsEvaluator.getTaskbarIconSize().getSize(), mActivityContext);
        int visualIconSize = (int) (actualIconSize * ICON_VISIBLE_AREA_FACTOR);

        mIconTouchSize = dpToPx(specsEvaluator.getTaskbarIconTouchSize(), mActivityContext);

        // We layout the icons to be of mIconTouchSize in width and height
        mItemMarginLeftRight = actualMargin - (mIconTouchSize - visualIconSize) / 2;

        if (Flags.enableTaskbarIconContainer()) {
            mHotseatIconsContainer =
                    TaskbarPinnedAppIconContainer.create(context, mItemMarginLeftRight);
            mTaskbarHandoffSuggestionContainer =
                    TaskbarHandoffSuggestionContainer.create(context, mItemMarginLeftRight);
            mRecentsAppIconContainer =
                    TaskbarRecentsAppsIconContainer.create(context, mItemMarginLeftRight);
        }

        int padding = dpToPx(specsEvaluator.getTaskbarIconPadding(), mActivityContext);
        mItemPadding = Insets.of(padding, padding, padding, padding);

        mFolderLeaveBehindColor = Themes.getAttrColor(mActivityContext,
                android.R.attr.textColorTertiary);

        // Needed to draw folder leave-behind when opening one.
        setWillNotDraw(false);

        mAllAppsButtonContainer = (TaskbarAllAppsButtonContainer) inflate(
                R.layout.taskbar_all_apps_button_container);
        mAllAppsButtonTranslationOffset = (int) getResources().getDimension(
                mAllAppsButtonContainer.getAllAppsButtonTranslationXOffset(
                        canTransitionToTransientTaskbar()
                                || mActivityContext.isTransientTaskbar()));

        if (enableTaskbarRemoteApps()) {
            mRemoteAppsButtonContainer = (TaskbarRemoteAppsButtonContainer) inflate(
                    R.layout.taskbar_remote_apps_button_container);
        }

        mItemViewFactory = new TaskbarPinnedAppsIconsViewFactory(mActivityContext, this);

        mTaskbarDividerContainer = (TaskbarDividerContainer) inflate(
                R.layout.taskbar_divider_button_container);

        mTaskbarRecentsDividerContainer = (TaskbarDividerContainer) inflate(
                R.layout.taskbar_divider_button_container);

        if (ENABLE_TASKBAR_OVERFLOW.isTrue()) {
            mTaskbarRecentsOverflowView = TaskbarOverflowView.inflateIcon(OverflowType.RECENTS,
                    this, new Size(mIconTouchSize, mIconTouchSize), mItemPadding);
            mTaskbarRecentsOverflowView.setId(R.id.taskbar_overflow_view);
        }

        if (TaskbarPopupController.canPinAppsOverflow()) {
            mTaskbarPinnedOverflowView = TaskbarOverflowView.inflateIcon(OverflowType.PINNED, this,
                    new Size(mIconTouchSize, mIconTouchSize), mItemPadding);
        }
    }

    /**
     * @return the maximum number of 'icons' that can fit in the taskbar.
     */
    private int calculateMaxNumIcons() {
        DeviceProfile deviceProfile = mActivityContext.getDeviceProfile();
        int availableWidth = deviceProfile.getDeviceProperties().getWidthPx();
        int defaultEdgeMargin = getResources().getDimensionPixelSize(
                deviceProfile.inv.inlineNavButtonsEndSpacing);
        int spaceForBubbleBar =
                Math.round(mControllerCallbacks.getBubbleBarMaxCollapsedWidthIfVisible());

        // TODO: b/535692818 - Revisit taking max of margin and bubble bar space for desktops.
        int edgeMarginWithBubbleBar = mActivityContext.isTaskbarShowingDesktopTasks()
                ? defaultEdgeMargin + spaceForBubbleBar
                // For non-desktop bubble bar, allow it to be in the edge margins if it fits.
                // Otherwise, its width and margin will replace the default.
                : Math.max(
                        defaultEdgeMargin,
                        spaceForBubbleBar + mControllerCallbacks.getBubbleBarHorizontalMargin());

        // Reserve space required for edge margins, or for navbar or bubble bar if shown.
        // If Taskbar needs to be center aligned with nav bar shown, reserve space on both sides.
        availableWidth -= Math.max(
                edgeMarginWithBubbleBar,
                deviceProfile.getHotseatProfile().getBarEndOffset());
        availableWidth -= Math.max(
                mShouldTryStartAlign ? defaultEdgeMargin : edgeMarginWithBubbleBar,
                mShouldTryStartAlign ? 0 : deviceProfile.getHotseatProfile().getBarEndOffset());

        // The space taken by an item icon used during layout.
        int iconSize = 2 * mItemMarginLeftRight + mIconTouchSize;

        int additionalIcons = 0;

        // Space for divider icon is reduced during layout compared to normal icon size, reserve
        // space for the divider separately.
        availableWidth -= iconSize - 4 * mItemMarginLeftRight;
        ++additionalIcons;


        // All apps icon takes less space compared to normal icon size, reserve space for the icon
        // separately.
        boolean forceTransientTaskbarSize = canTransitionToTransientTaskbar();
        availableWidth -= iconSize - (int) getResources().getDimension(
                mAllAppsButtonContainer.getAllAppsButtonTranslationXOffset(
                        forceTransientTaskbarSize || mActivityContext.isTransientTaskbar()));
        ++additionalIcons;

        // Account for inward icon translation for pinned -> transient animation.
        int iconSpacingOffset =
                mActivityContext.isPinnedTaskbar() && canTransitionToTransientTaskbar()
                        ? mControllerCallbacks.getIconSpacingOffsetForPinnedNonDesktop()
                        : 0;
        int effectiveIconSize = iconSize - iconSpacingOffset;

        int maxIcons = Math.floorDiv(availableWidth, effectiveIconSize) + additionalIcons;
        return Math.min(maxIcons,
                mMaxNumIconsLimitForTest > 0 ? mMaxNumIconsLimitForTest : maxIcons);
    }

    /**
     * Whether the taskbar in the state context supports transition to a transient taskbar (e.g.
     * using a popup menu).
     */
    boolean canTransitionToTransientTaskbar() {
        return mActivityContext.getTaskbarFeatureEvaluator()
                .getSupportsTransitionToTransientTaskbar();
    }

    /**
     * Recalculates the max number of icons the taskbar view can show without entering overflow.
     * Returns whether the max number of icons changed and the change affects the number of icons
     * that should be shown in the taskbar.
     */
    boolean updateMaxNumIcons() {
        int oldMaxNumIcons = mMaxNumIcons;
        mMaxNumIcons = calculateMaxNumIcons();
        if (oldMaxNumIcons == mMaxNumIcons) return false;

        if (mIdealNumIcons > oldMaxNumIcons || mIdealNumIcons > mMaxNumIcons) {
            // Either the old or new layout had more ideal icons than could fit, meaning icons need
            // to transition to or from the overflow container.
            return true;
        }

        // Should update if there is now room for icons that were previously excluded.
        return mMaxNumIcons > oldMaxNumIcons && mIgnoreTaskbarIconCount > 0;
    }

    /**
     * Pre-adds views that are always children of this view for LayoutTransition support.
     * <p>
     * Normally these views are removed and re-added when updating hotseat and recents. This
     * approach does not behave well with LayoutTransition, so we instead need to add them
     * initially and avoid removing them during updates.
     */
    private int addStaticViews() {
        int numStaticViews = 1;
        addView(mAllAppsButtonContainer);

        if (enableTaskbarRemoteApps() && mShowRemoteAppsButton) {
            addView(mRemoteAppsButtonContainer, mIsRtl ? 0 : numStaticViews);
            numStaticViews++;
        }

        if (mActivityContext.getDeviceProfile().getHotseatProfile().isQsbInline()) {
            addView(mQsb, mIsRtl ? numStaticViews : 0);
            mQsb.setVisibility(View.INVISIBLE);
            numStaticViews++;
        }
        return numStaticViews;
    }

    @Override
    public void setAlpha(float alpha) {
        super.setAlpha(alpha);
    }

    @Override
    public void setVisibility(int visibility) {
        boolean changed = getVisibility() != visibility;
        super.setVisibility(visibility);
        if (changed && mControllerCallbacks != null) {
            mControllerCallbacks.notifyVisibilityChanged();
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        mActivityContext.addOnDeviceProfileChangeListener(this);
    }

    @Override
    protected void onDetachedFromWindow() {
        super.onDetachedFromWindow();
        mActivityContext.removeOnDeviceProfileChangeListener(this);
    }

    @Override
    public void onDeviceProfileChanged(DeviceProfile dp) {
        mShouldTryStartAlign = mActivityContext.shouldStartAlignTaskbar();
        ViewGroup.LayoutParams lp = mQsb.getLayoutParams();
        if (lp != null) {
            lp.width = dp.getHotseatProfile().getQsbWidth();
            lp.height = dp.getHotseatProfile().getQsbHeight();
        }
    }

    /**
     * Returns the icon touch size.
     */
    public int getIconTouchSize() {
        return mIconTouchSize;
    }

    protected void init(TaskbarViewCallbacks callbacks) {
        // set taskbar pane title so that accessibility service know it window and focuses.
        setAccessibilityPaneTitle(getContext().getString(R.string.taskbar_a11y_title));
        mControllerCallbacks = callbacks;
        if (enableDesktopTaskbarInFullscreenMode() && mActivityContext.isPinnedTaskbar()) {
            setOnHoverListener(mControllerCallbacks.getTaskbarHoverListener());
        }
        mIconClickListener = mControllerCallbacks.getIconOnClickListener();
        mIconLongClickListener = mControllerCallbacks.getIconOnLongClickListener();

        mAllAppsButtonContainer.setUpCallbacks(callbacks);
        setHoverListenerForIcon(mAllAppsButtonContainer);
        setFocusListenerForIcon(mAllAppsButtonContainer);
        if (mRemoteAppsButtonContainer != null) {
            mRemoteAppsButtonContainer.setUpCallbacks(callbacks);
            setHoverListenerForIcon(mRemoteAppsButtonContainer);
            setFocusListenerForIcon(mRemoteAppsButtonContainer);
        }
        setHoverListenerForIcon(mTaskbarDividerContainer);
        setHoverListenerForIcon(mTaskbarRecentsDividerContainer);

        if (mTaskbarRecentsOverflowView != null) {
            mTaskbarRecentsOverflowView.setOnClickListener(
                    mControllerCallbacks.getRecentsOverflowOnClickListener());
            mTaskbarRecentsOverflowView.setOnLongClickListener(
                    mControllerCallbacks.getRecentsOverflowOnLongClickListener());
            setHoverListenerForIcon(mTaskbarRecentsOverflowView);
            setFocusListenerForIcon(mTaskbarRecentsOverflowView);
        }

        if (mHotseatIconsContainer != null) {
            mHotseatIconsContainer.setUpCallbacks(callbacks);
        }

        if (mTaskbarHandoffSuggestionContainer != null) {
            mTaskbarHandoffSuggestionContainer.setUpCallbacks(callbacks);
        }

        if (mRecentsAppIconContainer != null) {
            mRecentsAppIconContainer.setUpCallbacks(callbacks);
        }

        if (mTaskbarPinnedOverflowView != null) {
            mTaskbarPinnedOverflowView.setOnClickListener(
                    mControllerCallbacks.getPinnedOverflowOnClickListener());
            mTaskbarPinnedOverflowView.setOnLongClickListener(
                    mControllerCallbacks.getPinnedOverflowOnLongClickListener());
            setHoverListenerForIcon(mTaskbarPinnedOverflowView);
            // Register focus listener to draw the focus ring when pinned overflow gets focused
            setFocusListenerForIcon(mTaskbarPinnedOverflowView);
        }

        mMaxNumIcons = calculateMaxNumIcons();

        mDragDelegate = new PinnedAppsDragHelper(getContext(), this,
                 new Size(mIconTouchSize, mIconTouchSize)) {
            @Nullable
            @Override
            public BubbleTextView createViewForItem(@NonNull ItemInfo item) {
                return createIconViewForItem(item, getChildCount());
            }

            @Override
            public int calculateGhostViewIndex(int onScreenLocationX) {
                getHitRectForPinRelativeToDragLayer(sTmpRect);
                // RTL in HotseatIconsContainer has different logic in TaskbarView.
                int direction = (mIsRtl && mHotseatIconsContainer != null) ? -1 : 1;
                int slotWidth = mIconTouchSize + (2 * mItemMarginLeftRight);

                // When the overflow icon is visible, it should not be a valid drop target for
                // reordering. Inset sTmpRect to exclude overflow view.
                if (isOverflowViewShowing()) {
                    if (direction == -1) {
                        sTmpRect.left += (slotWidth + mPinnedHitRectBuffer);
                    } else {
                        sTmpRect.right -= (slotWidth + mPinnedHitRectBuffer);
                    }
                }

                int iconAreaStartX = direction == -1 ? (sTmpRect.right - mPinnedHitRectBuffer)
                        : (sTmpRect.left + mPinnedHitRectBuffer);
                if (mHotseatIconsContainer == null) {
                    iconAreaStartX += mAllAppsButtonContainer.getSpaceNeeded() * direction;
                }
                int clampedX = Math.max(sTmpRect.left, Math.min(sTmpRect.right, onScreenLocationX));
                int relativeX = (clampedX - iconAreaStartX) * direction;

                return Math.max(0, relativeX / slotWidth);
            }

            @NonNull
            @Override
            public ViewGroup.LayoutParams createGhostViewLayoutParams(Size iconSize) {
                LayoutParams lp = new LayoutParams(iconSize.getWidth(),
                        iconSize.getHeight());
                lp.setMargins(mItemMarginLeftRight, 0, mItemMarginLeftRight, 0);
                return lp;
            }

            @Override
            public int calculateDropIndexInContainer(int dropIndex, int hiddenChildIndex) {
                int dropSpotOffset =
                        mActivityContext.getDeviceProfile().getHotseatProfile().isQsbInline()
                                ? 2 : 1;
                int dividerIndex = indexOfChild(mTaskbarDividerContainer);

                int maxIndex = indexOfChild(mTaskbarPinnedOverflowView);
                if (maxIndex < 0 && dividerIndex > dropSpotOffset) {
                    maxIndex = dividerIndex;
                } else if (maxIndex < 0) {
                    maxIndex = getChildCount();
                }

                if (dividerIndex == dropSpotOffset) {
                    dropSpotOffset++;
                }

                int targetIndex = Math.min(dropIndex, maxIndex - 1) + dropSpotOffset;
                if (hiddenChildIndex > -1 && hiddenChildIndex < targetIndex) {
                    targetIndex++;
                }
                return Math.min(targetIndex, mNextViewIndex);
            }

            @Override
            public void reserveDropSlotForDragLocation(int onScreenLocationX) {
                if (mHotseatIconsContainer != null) {
                    int index = calculateGhostViewIndex(onScreenLocationX);
                    mHotseatIconsContainer.reserveDropSlot(index);
                    setDropSpotIndex(index);
                    onDragStateChanged();
                    return;
                }
                super.reserveDropSlotForDragLocation(onScreenLocationX);
            }

            @Override
            public void onDragStateChanged() {
                rearrangeItemsForDrag();
            }

            @Override
            public boolean isPointOnOverflowIcon(@NonNull float[] point) {
                return false;
            }

            @Override
            public void getHitRectForPinRelativeToDragLayer(@Nullable Rect outRect) {
                TaskbarView.this.getHitRectForPinRelativeToDragLayer(outRect);
            }

            @Override
            public int getNumberOfVisibleHotseatItems() {
                return getNumOfVisibleIconsInPinnedSection();
            }
        };
    }

    private BubbleTextView createIconViewForItem(@NonNull ItemInfo item, int index) {
        View icon = mItemViewFactory.getView(item, index);
        if (icon instanceof BubbleTextView btv) {
            if (item instanceof WorkspaceItemInfo wii) {
                btv.applyFromWorkspaceItem(wii);
            }

            // Move the first icon in the overflow icon to the end of the pinned section.
            icon.setLayoutParams(new LayoutParams(mIconTouchSize, mIconTouchSize));
            icon.setPadding(mItemPadding.left, mItemPadding.top, mItemPadding.right,
                    mItemPadding.bottom);
            setClickAndLongClickListenersForIcon(icon);
            setHoverListenerForIcon(icon);
            return btv;
        }
        return null;
    }

    protected void rearrangeItemsForDrag() {
        if (mHotseatIconsContainer != null) {
            mHotseatIconsContainer.rearrangeItemsForDrag();
            return;
        }

        if (getNumOfVisibleIconsInPinnedSection()
                == mActivityContext.getTaskbarSpecsEvaluator().getNumShownHotseatIcons()) {
            return;
        }

        if (getNumOfVisibleIconsInPinnedSection()
                > mActivityContext.getTaskbarSpecsEvaluator().getNumShownHotseatIcons()) {
            TaskbarOverflowView overflowView = getTaskbarPinnedOverflowView();
            if (overflowView == null || !isOverflowViewShowing()) {
                // TODO: Group the extra icons to an overflow view.
                return;
            }

            int overflowIdx = indexOfChild(overflowView);
            View viewToMove = null;
            for (int i = overflowIdx - 1; i >= 0; i--) {
                View child = getChildAt(i);
                if (child.getVisibility() == View.VISIBLE
                        && !(child instanceof TaskbarDropTargetGhostView)) {
                    viewToMove = child;
                    break;
                }
            }

            if (viewToMove != null && viewToMove.getTag() instanceof ItemInfo itemToMove) {
                overflowView.prependItem(new ItemInfoWrapper(itemToMove, mActivityContext));
                removeAndRecycle(viewToMove);
            }
        } else {
            TaskbarOverflowView overflowView = getTaskbarPinnedOverflowView();
            if (overflowView == null || !isOverflowViewShowing()) {
                return;
            }
            TaskbarOverflowItem movedItemWrapper = overflowView.removeFirstVisibleItem();
            if (movedItemWrapper == null) {
                return;
            }

            ItemInfo movedItem = null;
            if (movedItemWrapper instanceof ItemInfoWrapper itemInfoWrapper) {
                movedItem = itemInfoWrapper.getItemInfo();
            }
            if (movedItem == null) {
                return;
            }

            // Create the view for the item to move.
            int index = indexOfChild(overflowView);
            View newView = createIconViewForItem(movedItem, getChildCount());
            if (newView != null) {
                addView(newView, index);
            }
        }
    }

    void updatePinningPopupEventHandlers() {
        boolean supportsPinningPopup =
                mActivityContext.getTaskbarFeatureEvaluator().getSupportsPinningPopup();

        TaskbarViewCallbacks taskbarViewCallbacks =
                supportsPinningPopup ? mControllerCallbacks : null;
        mTaskbarDividerContainer.setUpCallbacks(taskbarViewCallbacks);
        mTaskbarRecentsDividerContainer.setUpCallbacks(taskbarViewCallbacks);

        setOnTouchListener(
                supportsPinningPopup ? mControllerCallbacks.getTaskbarTouchListener() : null);
    }

    private void removeAndRecycle(View view) {
        removeAndRecycle(this, view);
    }

    private void removeAndRecycle(ViewGroup parent, View view) {
        parent.removeView(view);
        view.setOnClickListener(null);
        view.setOnLongClickListener(null);
        if (!(view.getTag() instanceof CollectionInfo)) {
            mActivityContext.getViewCache().recycleView(view.getSourceLayoutResId(), view);
        }
        view.setTag(null);
    }

    /**
     * Updates the items in the taskbar.
     */
    @VisibleForTesting
    public void updateItems(
            ItemInfo[] hotseatItemInfos,
            List<GroupTask> recentTasks,
            List<HandoffSuggestion> handoffSuggestions) {
        updateItems(hotseatItemInfos, recentTasks, handoffSuggestions, false);
    }

    private void updateItemsWithIconContainers(ItemInfo[] hotseatItemInfos,
            List<GroupTask> recentTasks, List<HandoffSuggestion> handoffSuggestions,
            boolean forceUpdateHotseat) {
        if (mHotseatIconsContainer != null) {
            mHotseatIconsContainer.prepareForOverflow(Arrays.asList(hotseatItemInfos));
        }
        if (mRecentsAppIconContainer != null) {
            mRecentsAppIconContainer.prepareForOverflow(recentTasks);
        }
        if (mTaskbarIconContainersCoordinator != null) {
            mTaskbarIconContainersCoordinator.coordinateOverflow(mNumbersOfTaskbarIconsOverflowing);
        }
        boolean hasRecentsOrHandoff = !recentTasks.isEmpty() || !handoffSuggestions.isEmpty();
        if (!mIsRtl) {
            addAllAppsButtonContainer();
            addRemoteAppsButtonContainer();
            addAllAppsDividerButtonContainer(hasRecentsOrHandoff);
            addHotseatContainer(hotseatItemInfos, forceUpdateHotseat);
            addRecentsDividerButtonContainer(hasRecentsOrHandoff);
            addRecentsContainer(recentTasks);
            addHandoffSuggestionsContainer(handoffSuggestions);
        } else {
            addHandoffSuggestionsContainer(handoffSuggestions);
            addRecentsContainer(recentTasks.reversed());
            addRecentsDividerButtonContainer(hasRecentsOrHandoff);
            addHotseatContainer(hotseatItemInfos, forceUpdateHotseat);
            addAllAppsDividerButtonContainer(hasRecentsOrHandoff);
            addRemoteAppsButtonContainer();
            addAllAppsButtonContainer();
        }

        if (!hasRecentsOrHandoff && hotseatItemInfos.length == 0) {
            mTaskbarDividerContainer.setVisibility(GONE);
        }
        mIdealNumIcons = mTaskbarIconContainersCoordinator.getNumberOfTaskbarItems();
    }

    private void addRemoteAppsButtonContainer() {
        if (mRemoteAppsButtonContainer != null && mRemoteAppsButtonContainer.getParent() == null) {
            addView(mRemoteAppsButtonContainer);
        }

        if (mRemoteAppsButtonContainer == null || !enableTaskbarRemoteApps()) {
            return;
        }

        mRemoteAppsButtonContainer.setVisibility(mShowRemoteAppsButton ? VISIBLE : GONE);
    }

    private void addHandoffSuggestionsContainer(List<HandoffSuggestion> handoffSuggestions) {
        if (mTaskbarHandoffSuggestionContainer.getParent() == null) {
            addView(mTaskbarHandoffSuggestionContainer);
        }
        mTaskbarHandoffSuggestionContainer.updateIcons(handoffSuggestions);
    }

    private void addRecentsContainer(List<GroupTask> recentTasks) {
        if (mRecentsAppIconContainer.getParent() == null) {
            addView(mRecentsAppIconContainer);
        }
        mRecentsAppIconContainer.updateIcons(recentTasks);
    }

    private void addRecentsDividerButtonContainer(boolean hasRecents) {
        if (mTaskbarRecentsDividerContainer.getParent() == null) {
            addView(mTaskbarRecentsDividerContainer);
        }

        mTaskbarRecentsDividerContainer.setVisibility(hasRecents ? VISIBLE : GONE);

    }

    private void addHotseatContainer(ItemInfo[] hotseatItemInfos, boolean forceUpdateHotseat) {
        if (mHotseatIconsContainer.getParent() == null) {
            addView(mHotseatIconsContainer);
        }

        mHotseatIconsContainer.updateIcons(Arrays.asList(hotseatItemInfos), forceUpdateHotseat);
    }

    private void addAllAppsDividerButtonContainer(boolean hasRecents) {
        if (mTaskbarDividerContainer.getParent() == null) {
            addView(mTaskbarDividerContainer);
        }

        mTaskbarDividerContainer.setVisibility(hasRecents ? GONE : VISIBLE);
    }

    private void addAllAppsButtonContainer() {
        if (mAllAppsButtonContainer.getParent() == null) {
            addView(mAllAppsButtonContainer);
        }
    }

    /**
     * Inflates/binds the hotseat items, recent tasks, and handoff suggestions to the view.
     *
     * @param forceUpdateHotseat Whether to force update every hotseat icon.
     */
    protected void updateItems(
            ItemInfo[] hotseatItemInfos,
            List<GroupTask> recentTasks,
            List<HandoffSuggestion> handoffSuggestions,
            boolean forceUpdateHotseat) {

        if (mActivityContext.isDestroyed()) return;

        Trace.beginSection("TaskbarView#updateItems");
        try {
            updateItemsTraced(hotseatItemInfos, recentTasks, handoffSuggestions,
                    forceUpdateHotseat);
        } finally {
            Trace.endSection();
        }
    }

    private void updateItemsTraced(
            ItemInfo[] hotseatItemInfos,
            List<GroupTask> recentTasks,
            List<HandoffSuggestion> handoffSuggestions,
            boolean forceUpdateHotseat) {
        // Filter out unsupported items.
        hotseatItemInfos = Arrays.stream(hotseatItemInfos)
                .filter(Objects::nonNull)
                .toArray(ItemInfo[]::new);
        recentTasks = recentTasks.stream()
                .filter(it -> it instanceof SingleTask
                        || it instanceof SplitTask
                        || it instanceof DesktopTask)
                .toList();

        mNumbersOfTaskbarIconsOverflowing =
            Math.max(0,
                hotseatItemInfos.length
                + recentTasks.size()
                + handoffSuggestions.size()
                + NUM_ALWAYS_VISIBLE_TASKBAR_ICONS
                + (mShowRemoteAppsButton ? 1 : 0)
                - mMaxNumIcons);

        mIgnoreTaskbarIconCount = getIgnoreCountForTaskbarIcons(
                recentTasks.size(),
                hotseatItemInfos.length,
                handoffSuggestions.size());

        if (enableTaskbarIconContainer()) {
            updateItemsWithIconContainers(hotseatItemInfos, recentTasks, handoffSuggestions,
                    forceUpdateHotseat);
            return;
        }

        if (mNumStaticViews == 0) {
            mNumStaticViews = addStaticViews();
        }

        // Skip static views and potential All Apps divider, if they are on the left.
        mNextViewIndex = mIsRtl ? 0 : mNumStaticViews;
        if (getChildAt(mNextViewIndex) == mTaskbarDividerContainer && !mAddedDividerForRecents) {
            mNextViewIndex++;
        }

        // If pinned apps overflows, the maximum length of hotseat is still the same where the
        // last item is replaced by the overflow icon.
        final int hotseatItemLength = TaskbarPopupController.canPinAppsOverflow() ? Math.min(
                hotseatItemInfos.length,
                mActivityContext.getTaskbarSpecsEvaluator().getNumShownHotseatIcons())
                : hotseatItemInfos.length;

        // Update left section.
        if (mIsRtl) {
            updateHandoffSuggestions(handoffSuggestions);
            updateRecents(recentTasks.reversed(), hotseatItemLength);
        } else {
            updateHotseatItems(hotseatItemInfos, forceUpdateHotseat);
        }


        // Now at theoretical position for recent apps divider.
        updateRecentsDivider(!recentTasks.isEmpty() || !handoffSuggestions.isEmpty());
        if (getChildAt(mNextViewIndex) == mTaskbarDividerContainer) {
            mNextViewIndex++;
        }

        // Update right section.
        if (mIsRtl && mHotseatIconsContainer == null) {
            updateHotseatItems(hotseatItemInfos, forceUpdateHotseat);
        } else {
            updateRecents(recentTasks, hotseatItemLength);
            updateHandoffSuggestions(handoffSuggestions);
        }

        // Recents divider always takes priority.
        if (!mAddedDividerForRecents) {
            updateAllAppsDivider();
        }

        mAllAppsButtonContainer.updateTaskbarMinimalState(isTaskbarInMinimalState());
    }

    public int getNumbersOfTaskbarIconsOverflowing() {
        return mNumbersOfTaskbarIconsOverflowing;
    }

    public boolean isTaskbarInMinimalState() {
        return getIconViews().length <= 1;
    }

    private void updateRecentsDivider(boolean hasRecents) {
        if (hasRecents && !mAddedDividerForRecents) {
            mAddedDividerForRecents = true;

            // Remove possible All Apps divider.
            if (getChildAt(mNumStaticViews) == mTaskbarDividerContainer) {
                mNextViewIndex--; // All Apps divider on the left. Need to account for removing it.
            }
            removeView(mTaskbarDividerContainer);

            addView(mTaskbarDividerContainer, mNextViewIndex);
        } else if (!hasRecents && mAddedDividerForRecents) {
            mAddedDividerForRecents = false;
            removeViewAt(mNextViewIndex);
        }
    }

    private void updateAllAppsDivider() {
        // Index where All Apps divider would be if it is already in Taskbar.
        final int expectedAllAppsDividerIndex = getExpectedAllAppsDividerIndex();
        if (getChildAt(expectedAllAppsDividerIndex) == mTaskbarDividerContainer) {
            // Already has divider.
            boolean isOnlyAllAppsAndDividerVisible = getTotalNumberOfIcons() == 2;
            if (isOnlyAllAppsAndDividerVisible) removeView(mTaskbarDividerContainer);
            return;
        }

        boolean hasAtLeastOneIcon = getChildCount() >= mNumStaticViews + 1;

        if (hasAtLeastOneIcon) {
            // Static views with at least one app icon so add divider. For RTL, add it after the
            // icon that is at the expected index.
            addView(
                    mTaskbarDividerContainer,
                    mIsRtl ? expectedAllAppsDividerIndex + 1 : expectedAllAppsDividerIndex);
        }
    }

    private int getExpectedAllAppsDividerIndex() {
        if (mHotseatIconsContainer == null) {
            return mIsRtl
                    ? getChildCount() - mNumStaticViews - 1
                    : mNumStaticViews;
        } else {
            return mIsRtl
                    ? getChildCount() - mNumStaticViews
                    : mNumStaticViews;
        }
    }

    /** Calculate how many icon we need to not show in Taskbar that are present in hotseat. */
    private int getIgnoreCountForTaskbarIcons(
            int recentsIcons, int hotseatIcons, int handoffSuggestionsIcons) {
        if (TaskbarPopupController.canPinAppsOverflow()) {
            return 0;
        }

        // Add icon for all apps and divider line.
        int icons = 2;

        if (mShowRemoteAppsButton) {
            icons += 1;
        }

        int effectiveRecentIconsCount =
                ENABLE_TASKBAR_OVERFLOW.isTrue() && mActivityContext.isTaskbarShowingDesktopTasks()
                        ? Math.min(recentsIcons, 1)
                        : recentsIcons;

        int effectiveIconsCount =
                icons + effectiveRecentIconsCount + hotseatIcons + handoffSuggestionsIcons;

        return Math.min(
                // Ensure at least one hotseat icon is left.
                Math.max(hotseatIcons, 1) - 1,
                Math.max(0, effectiveIconsCount - mMaxNumIcons));
    }

    private void updateHotseatItems(ItemInfo[] hotseatItemInfos, boolean forceUpdate) {
        traceBegin(TRACE_TAG_APP, "TaskbarView#updateHotseatItems");
        int numViewsAnimated = 0;
        final int numMaxIcons =
                mActivityContext.getTaskbarSpecsEvaluator().getNumShownHotseatIcons();
        final int hotseatLength = hotseatItemInfos.length;
        final boolean hasOverflow =
                mTaskbarPinnedOverflowView != null && hotseatLength > numMaxIcons;

        // The starting index of the pinned items on the taskbar.
        int onTaskbarStartIdx = 0;
        // The last index of the pinned items on the taskbar. This does not include the overflow
        // icon and the items inside the overflow icon if the pinned items overflow.
        int onTaskbarEndIdx = hotseatLength;

        boolean hasHotseatContainer = mHotseatIconsContainer != null;
        mNextHotseatIndex = hasHotseatContainer
                ? 0 // Start the count at 0 because the views are in a separate container
                : mNextViewIndex;

        if (hasOverflow) {
            final int itemsNotOverflown = numMaxIcons - 1;
            onTaskbarStartIdx = mIsRtl ? hotseatLength - itemsNotOverflown : 0;
            onTaskbarEndIdx = mIsRtl ? hotseatLength : itemsNotOverflown;

            final int overflownStartIndex = mIsRtl ? 0 : onTaskbarEndIdx;
            final int overflownEndIndex = mIsRtl ? onTaskbarStartIdx : hotseatLength;
            final List<ItemInfo> overflownItems = Arrays.asList(hotseatItemInfos).subList(
                    overflownStartIndex, overflownEndIndex);
            mTaskbarPinnedOverflowView.setItems(
                    overflownItems.stream().map(
                            iteminfo -> new ItemInfoWrapper(iteminfo, mActivityContext)).toList());
            if (mIsRtl) {
                maybeAddPinOverflowView();
            }
        } else if (isOverflowViewShowing()) {
            removeView(mTaskbarPinnedOverflowView);
            mTaskbarPinnedOverflowView.clearItems();
        }

        // if there are ignore icons and make sure we are not removing more icons than we have.
        // mainly problem for tests.
        if (onTaskbarEndIdx - mIgnoreTaskbarIconCount >= 0) {
            onTaskbarEndIdx -= mIgnoreTaskbarIconCount;
        }

        for (ItemInfo hotseatItemInfo : Arrays.asList(hotseatItemInfos).subList(onTaskbarStartIdx,
                onTaskbarEndIdx)) {
            // Replace any Hotseat views with the appropriate type if it's not already that type.
            final int expectedLayoutResId;
            boolean isCollection = false;
            if (hotseatItemInfo.isPredictedItem()) {
                expectedLayoutResId = R.layout.taskbar_predicted_app_icon;
            } else if (hotseatItemInfo instanceof CollectionInfo ci) {
                expectedLayoutResId = ci.itemType == ITEM_TYPE_APP_GROUP
                        ? R.layout.app_pair_icon
                        : R.layout.folder_icon;
                isCollection = true;
            } else {
                expectedLayoutResId = R.layout.taskbar_app_icon;
            }

            View hotseatView = null;
            while (isNextViewInSection(ItemInfo.class)) {
                hotseatView = getChildAt(mNextViewIndex);

                // see if the view can be reused
                if ((hotseatView.getSourceLayoutResId() != expectedLayoutResId)
                        || (isCollection && (hotseatView.getTag() != hotseatItemInfo))) {
                    // Unlike for BubbleTextView, we can't reapply a new FolderInfo after inflation,
                    // so if the info changes we need to reinflate. This should only happen if a new
                    // folder is dragged to the position that another folder previously existed.
                    removeAndRecycle(hotseatView);
                    hotseatView = null;
                } else {
                    // View found
                    break;
                }
            }

            if (!forceUpdate && hotseatView != null
                    && TaskItemInfo.isSameItem(hotseatItemInfo, hotseatView.getTag())) {
                // Might have been wrapped in TaskItemInfo by recents update.
                hotseatView.setTag(hotseatItemInfo);
                mNextHotseatIndex++;
                mNextViewIndex = mNextHotseatIndex;
                continue;
            }

            if (hotseatView == null) {
                if (isCollection) {
                    CollectionInfo collectionInfo = (CollectionInfo) hotseatItemInfo;
                    switch (hotseatItemInfo.itemType) {
                        case ITEM_TYPE_FOLDER:
                            hotseatView = FolderIcon.inflateFolderAndIcon(
                                    expectedLayoutResId, mActivityContext, this,
                                    (FolderInfo) collectionInfo);
                            ((FolderIcon) hotseatView).setTextVisible(false);
                            break;
                        case ITEM_TYPE_APP_GROUP:
                            hotseatView = AppPairIcon.inflateIcon(
                                    expectedLayoutResId, mActivityContext, this,
                                    (AppPairInfo) collectionInfo, DISPLAY_TASKBAR);
                            ((AppPairIcon) hotseatView).getTitleTextView()
                                    .setContainerTextVisibility(false);
                            break;
                        default:
                            traceEnd(TRACE_TAG_APP); // updateHotseatItems
                            throw new IllegalStateException(
                                    "Unexpected item type: " + hotseatItemInfo.itemType);
                    }
                } else {
                    hotseatView = inflate(expectedLayoutResId);
                }
                LayoutParams lp = new LayoutParams(mIconTouchSize, mIconTouchSize);
                hotseatView.setPadding(mItemPadding.left, mItemPadding.top, mItemPadding.right,
                        mItemPadding.bottom);
                addView(hotseatView, mNextViewIndex, lp);
            } else if (hotseatView instanceof FolderIcon fi) {
                fi.onItemsChanged(false);
                fi.getFolder().reapplyItemInfo();
            }

            // Apply the Hotseat ItemInfos, or hide the view if there is none for a given index.
            if (hotseatView instanceof BubbleTextView btv
                    && hotseatItemInfo instanceof WorkspaceItemInfo workspaceInfo) {
                if (btv instanceof PredictedAppIcon pai) {
                    if (pai.applyFromWorkspaceItemWithAnimation(workspaceInfo, numViewsAnimated)) {
                        numViewsAnimated++;
                    }
                } else {
                    btv.applyFromWorkspaceItem(workspaceInfo);
                }
            }
            setClickAndLongClickListenersForIcon(hotseatView);
            setHoverListenerForIcon(hotseatView);

            mNextHotseatIndex++;
            mNextViewIndex = mNextHotseatIndex;
        }

        while (isNextViewInSection(ItemInfo.class)) {
            removeAndRecycle(getChildAt(mNextViewIndex));
        }

        if (hasOverflow && !mIsRtl) {
            maybeAddPinOverflowView();
        }
        traceEnd(TRACE_TAG_APP);
    }

    @VisibleForTesting
    boolean isOverflowViewShowing() {
        if (mHotseatIconsContainer != null) {
            return mHotseatIconsContainer.isOverflowViewShowing();
        }
        return indexOfChild(mTaskbarPinnedOverflowView) != -1;
    }

    private void maybeAddPinOverflowView() {
        if (!TaskbarPopupController.canPinAppsOverflow()) {
            return;
        }
        if (!isOverflowViewShowing()) {
            addView(mTaskbarPinnedOverflowView, mNextViewIndex);
        }
        // [mNextViewIndex] follows the same index as [mNextHotseatIndex] so updates both
        // pointer here.
        mNextHotseatIndex++;
        mNextViewIndex++;
    }

    private void updateRecents(List<GroupTask> recentTasks, int hotseatSize) {
        traceBegin(TRACE_TAG_APP, "TaskbarView#updateRecents");
        boolean supportsOverflow = ENABLE_TASKBAR_OVERFLOW.isTrue()
                && mActivityContext.isTaskbarShowingDesktopTasks()
                && recentTasks.size() > 1;
        int overflowSize = 0;
        boolean hasOverflow = false;
        int indexOfIconInOverfow = 0;
        if (supportsOverflow && mTaskbarRecentsOverflowView != null) {
            // Need to account for All Apps and the divider. If we need to have an overflow, we will
            // have a divider for recents.
            final int nonTaskIconsToBeAdded = 2;
            mIdealNumIcons = hotseatSize + recentTasks.size() + nonTaskIconsToBeAdded;
            overflowSize = mIdealNumIcons - mMaxNumIcons;
            hasOverflow = overflowSize > 0;

            // RTL case is handled after we add the recent icons, because the button needs to
            // then be to the right of them.
            if (hasOverflow && !mIsRtl) {
                if (mPrevOverflowTasks.isEmpty()) {
                    // If the icon moving to overflow icon is the first one within the icon, it
                    // should be targeting index 1 instead of index 0.
                    // Same logic applies to the last icon moving out of the overflow icon.
                    indexOfIconInOverfow = 1;
                    addView(mTaskbarRecentsOverflowView, mNextViewIndex);
                }
                // NOTE: If overflow already existed, assume the overflow view is already
                // at the correct position.
                mNextViewIndex++;
            } else if (!hasOverflow && !mPrevOverflowTasks.isEmpty()) {
                removeView(mTaskbarRecentsOverflowView);
                indexOfIconInOverfow = 1;
                mTaskbarRecentsOverflowView.clearItems();
            }
        } else if (mTaskbarRecentsOverflowView != null && !mPrevOverflowTasks.isEmpty()) {
            // Handle the case when closing all the windows together such as "clear all"
            // from overview.
            removeView(mTaskbarRecentsOverflowView);
            mTaskbarRecentsOverflowView.clearItems();
        }

        // An extra item needs to be added to overflow button to account for the space taken up by
        // the overflow button.
        final int itemsToAddToOverflow =
                hasOverflow ? Math.min(overflowSize + 1, recentTasks.size()) : 0;
        final Set<GroupTask> overflownRecentsSet;
        if (hasOverflow && mTaskbarRecentsOverflowView != null) {
            final int startIndex = mIsRtl ? recentTasks.size() - itemsToAddToOverflow : 0;
            final int endIndex = mIsRtl ? recentTasks.size() : itemsToAddToOverflow;
            List<GroupTask> overflownRecents = new ArrayList<>(
                    recentTasks.subList(startIndex, endIndex));
            if (mIsRtl) Collections.reverse(overflownRecents);
            mTaskbarRecentsOverflowView.setItems(
                    overflownRecents.stream()
                            .filter(t -> t instanceof SingleTask)
                            .map(t -> new TaskWrapper(mActivityContext, (SingleTask) t))
                            .toList());
            overflownRecentsSet = new ArraySet<>(overflownRecents);
        } else {
            overflownRecentsSet = Collections.emptySet();
        }

        // Add Recent/Running icons.
        final Set<GroupTask> recentTasksSet = new ArraySet<>(recentTasks);
        final int startIndex = mIsRtl ? 0 : itemsToAddToOverflow;
        final int endIndex =
                mIsRtl ? recentTasks.size() - itemsToAddToOverflow : recentTasks.size();
        for (GroupTask task : recentTasks.subList(startIndex, endIndex)) {
            traceBegin(TRACE_TAG_APP, "TaskbarView#updateRecents.task");
            // Replace any Recent views with the appropriate type if it's not already that type.
            final int expectedLayoutResId;
            boolean isCollection = false;
            if (!(task instanceof SingleTask)) {
                if (task.taskViewType == TaskViewType.DESKTOP) {
                    expectedLayoutResId = R.layout.taskbar_app_icon;
                } else {
                    expectedLayoutResId = R.layout.app_pair_icon;
                }
                isCollection = true;
            } else {
                expectedLayoutResId = R.layout.taskbar_app_icon;
            }

            View recentIcon = null;
            // If a task is new, we should try to reuse a view so that it animates in when it is
            // added. This only works for LTR more right now, so we do not reuse views of previous
            // tasks for new icons in RTL mode.
            final boolean canReuseView = (!mIsRtl || mPrevRecentTasks.contains(task))
                    && !mPrevOverflowTasks.contains(task);
            while (canReuseView && isNextViewInSection(GroupTask.class)) {
                recentIcon = getChildAt(mNextViewIndex);
                GroupTask tag = (GroupTask) recentIcon.getTag();

                // see if the view can be reused
                if (recentIcon.getSourceLayoutResId() != expectedLayoutResId
                        || (isCollection && tag != task && !(tag instanceof SplitTask))
                        // Remove view corresponding to removed task so that it animates out.
                        || !recentTasksSet.contains(tag)
                        || overflownRecentsSet.contains(tag)) {
                    if (overflownRecentsSet.contains(tag)) {
                        animateToOverflowOnOverlay(recentIcon, indexOfIconInOverfow);
                        indexOfIconInOverfow = 0;
                    }
                    removeAndRecycle(recentIcon);
                    recentIcon = null;
                } else {
                    // View found
                    break;
                }
            }

            if (recentIcon != null && task.equals(recentIcon.getTag())) {
                recentIcon.setTag(task); // Reference may have changed.
                mNextViewIndex++;
                traceEnd(TRACE_TAG_APP); // updateRecents.task
                continue;
            }

            boolean isFromOverflow = false;
            if (recentIcon == null) {
                if (task instanceof SingleTask) {
                    recentIcon = inflate(expectedLayoutResId);
                } else if (task instanceof SplitTask st) {
                    recentIcon = AppPairIcon.inflateIcon(expectedLayoutResId, mActivityContext,
                            this, st.toAppPairInfo(), DISPLAY_TASKBAR);
                    ((AppPairIcon) recentIcon).getTitleTextView().setContainerTextVisibility(false);
                    recentIcon.setTag(task);
                } else if (task instanceof DesktopTask) {
                    recentIcon = inflate(expectedLayoutResId);
                }
                LayoutParams lp = new LayoutParams(mIconTouchSize, mIconTouchSize);
                recentIcon.setPadding(mItemPadding.left, mItemPadding.top, mItemPadding.right,
                        mItemPadding.bottom);
                addView(recentIcon, mNextViewIndex, lp);
                if (mPrevOverflowTasks.contains(task)) {
                    isFromOverflow = true;
                }
            } else if (recentIcon instanceof AppPairIcon api && task instanceof SplitTask st) {
                api.updateInfo(st.toAppPairInfo());
            }

            if (recentIcon instanceof BubbleTextView btv) {
                if (isFromOverflow) {
                    animateFromOverflowOnOverlay(
                            recentIcon, (SingleTask) task, indexOfIconInOverfow);
                    indexOfIconInOverfow = 0;
                }
                if (task instanceof SingleTask st) {
                    applySingleTaskToBubbleTextView(btv, st);
                } else if (task instanceof DesktopTask dt) {
                    applyDesktopTaskToBubbleTextView(btv, dt);
                }
            }
            setClickAndLongClickListenersForIcon(recentIcon);
            setHoverListenerForIcon(recentIcon);
            mNextViewIndex++;
            traceEnd(TRACE_TAG_APP);
        }

        while (isNextViewInSection(GroupTask.class)) {
            View recentIconToRemove = getChildAt(mNextViewIndex);
            GroupTask taskTag = (GroupTask) recentIconToRemove.getTag();
            if (mIsRtl && overflownRecentsSet.contains(taskTag)) {
                animateToOverflowOnOverlay(recentIconToRemove, indexOfIconInOverfow);
                indexOfIconInOverfow = mPrevOverflowTasks.isEmpty() ? 1 : 0;
            }
            removeAndRecycle(recentIconToRemove);
        }

        if (mIsRtl && hasOverflow) {
            if (mPrevOverflowTasks.isEmpty()) {
                addView(mTaskbarRecentsOverflowView, mNextViewIndex);
            }
            mNextViewIndex++;
        }

        mPrevRecentTasks = recentTasksSet;
        mPrevOverflowTasks = overflownRecentsSet;
        traceEnd(TRACE_TAG_APP);
    }

    private void updateHandoffSuggestions(List<HandoffSuggestion> handoffSuggestions) {
        if (enableTaskbarIconContainer() && mTaskbarHandoffSuggestionContainer != null) {
            if (!handoffSuggestions.isEmpty()) {
                // Only add container if we haven't before.
                if (mTaskbarHandoffSuggestionContainer.getParent() == null) {
                    addView(mTaskbarHandoffSuggestionContainer);
                }
                mTaskbarHandoffSuggestionContainer.updateIcons(handoffSuggestions);
            } else {
                // Suggestions are empty remove the container.
                removeView(mTaskbarHandoffSuggestionContainer);
            }
            return;
        }

        // Non-container based adding of handoff suggestions.
        Set<HandoffSuggestion> tasksToAdd = new HashSet<>(handoffSuggestions);
        while (isNextViewInSection(HandoffSuggestion.class)) {
            View view = getChildAt(mNextViewIndex);
            if (tasksToAdd.contains(view.getTag())) {
                tasksToAdd.remove(view.getTag());
                mNextViewIndex++;
            } else {
                removeAndRecycle(getChildAt(mNextViewIndex));
            }
        }

        for (HandoffSuggestion handoffSuggestion : tasksToAdd) {
            View recentIcon = inflate(R.layout.taskbar_predicted_app_icon);
            LayoutParams lp = new LayoutParams(mIconTouchSize, mIconTouchSize);
            recentIcon.setPadding(mItemPadding.left, mItemPadding.top, mItemPadding.right,
                    mItemPadding.bottom);
            addView(recentIcon, mNextViewIndex++, lp);
            applyHandoffSuggestionToPredictedAppIcon(
                (PredictedAppIcon) recentIcon, handoffSuggestion);
            setClickAndLongClickListenersForIcon(recentIcon);
        }
    }

    public void applyHandoffSuggestionToPredictedAppIcon(
        PredictedAppIcon predictedAppIcon,
        HandoffSuggestion handoffSuggestion) {

        ItemInfoWithIcon itemInfoWithIcon = handoffSuggestion.getItemInfoWithIcon();
        if (itemInfoWithIcon != null) {
            predictedAppIcon.applyFromItemInfoWithIcon(itemInfoWithIcon);
        }

        predictedAppIcon.setTag(handoffSuggestion);
    }

    void setRemoteAppsButtonShown(boolean show) {
        if (!enableTaskbarRemoteApps() || mRemoteAppsButtonContainer == null) {
            return;
        }

        if (mShowRemoteAppsButton == show) {
            return;
        }

        mShowRemoteAppsButton = show;

        if (mNumStaticViews == 0 && !enableTaskbarIconContainer()) {
            // Wait for initial layout to add the icon in addStaticViews().
            return;
        }

        if (enableTaskbarIconContainer()) {
            addRemoteAppsButtonContainer();
            return;
        }

        if (show) {
            int index = indexOfChild(mAllAppsButtonContainer);
            if (index != -1) {
                int indexToAdd = mIsRtl ? index : index + 1;
                addView(mRemoteAppsButtonContainer, indexToAdd);
                mNumStaticViews++;
            }
        } else {
            removeView(mRemoteAppsButtonContainer);
            mNumStaticViews--;
        }
    }

    private void animateToOverflowOnOverlay(View icon, int indexOfIconInOverfow) {
        if (mTaskbarRecentsOverflowView == null) {
            removeAndRecycle(icon);
            return;
        }

        if (mOngoingRecentIconAnimation != null && mOngoingRecentIconAnimation.isRunning()) {
            mOngoingRecentIconAnimation.end();
        }

        BubbleTextView ghostIcon = createGhostIcon(
                (SingleTask) icon.getTag(), icon.getX(), icon.getY(), 1.0f);

        // Add a PreDrawListener to the target view to ensure the animation will not run
        // until the overflow view layout is ready.
        mTaskbarRecentsOverflowView.getViewTreeObserver().addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        mTaskbarRecentsOverflowView.getViewTreeObserver()
                                .removeOnPreDrawListener(this);
                        mTaskbarRecentsOverflowView.setFirstItemHiddenForAnimation(true);

                        float endX = mTaskbarRecentsOverflowView.getX();
                        float endY = mTaskbarRecentsOverflowView.getY();
                        PointF overlayOffsets =
                                mTaskbarRecentsOverflowView.getOverlayOffsetsForFirstItem(
                                        /* isMovingAway= */ false, indexOfIconInOverfow);
                        Animator scaleAnim = ObjectAnimator.ofFloat(
                                ghostIcon, getScaleProperty(), 1f,
                                TaskbarOverflowView.TWO_ITEM_ICONS_BOX_ASPECT_RATIO);
                        Runnable onEnd = () ->
                                mTaskbarRecentsOverflowView.setFirstItemHiddenForAnimation(false);

                        startGhostIconAnimation(
                                ghostIcon, endX + overlayOffsets.x, endY + overlayOffsets.y,
                                scaleAnim, onEnd);

                        return true;
                    }
                });
    }

    @VisibleForTesting
    boolean isRecentsOverflowViewFirstItemHiddenForAnimation() {
        return mTaskbarRecentsOverflowView != null
                && mTaskbarRecentsOverflowView.isFirstItemHiddenForAnimation();
    }

    private void animateFromOverflowOnOverlay(View actualIcon, SingleTask task,
            int indexOfIconInOverfow) {
        if (mTaskbarRecentsOverflowView == null) {
            return;
        }

        if (mOngoingRecentIconAnimation != null && mOngoingRecentIconAnimation.isRunning()) {
            mOngoingRecentIconAnimation.end();
        }

        // Add the icon back to Taskbar, but make it invisible while the overlay animates.
        actualIcon.getViewTreeObserver().addOnPreDrawListener(
                new ViewTreeObserver.OnPreDrawListener() {
                    @Override
                    public boolean onPreDraw() {
                        actualIcon.getViewTreeObserver().removeOnPreDrawListener(this);
                        actualIcon.setAlpha(0f);

                        PointF overlayOffsets =
                                mTaskbarRecentsOverflowView.getOverlayOffsetsForFirstItem(
                                        /* isMovingAway= */ true, indexOfIconInOverfow);
                        float startX = mTaskbarRecentsOverflowView.getX() + overlayOffsets.x;
                        float startY = mTaskbarRecentsOverflowView.getY() + overlayOffsets.y;

                        BubbleTextView ghostIcon = createGhostIcon(
                                task, startX, startY,
                                TaskbarOverflowView.TWO_ITEM_ICONS_BOX_ASPECT_RATIO);

                        // Animate the overlay icon to the final position.
                        Animator scaleAnim = ObjectAnimator.ofFloat(ghostIcon, getScaleProperty(),
                                TaskbarOverflowView.TWO_ITEM_ICONS_BOX_ASPECT_RATIO, 1f);
                        Runnable onEnd = () -> actualIcon.setAlpha(1f);
                        startGhostIconAnimation(ghostIcon, actualIcon.getX(), actualIcon.getY(),
                                scaleAnim, onEnd);
                        return true;
                    }
                });
    }

    private BubbleTextView createGhostIcon(SingleTask task, float x, float y, float scale) {
        BubbleTextView ghostIcon = (BubbleTextView) inflate(R.layout.taskbar_app_icon);
        ghostIcon.setPadding(mItemPadding.left, mItemPadding.top, mItemPadding.right,
                mItemPadding.bottom);
        applySingleTaskToBubbleTextView(ghostIcon, task);
        ghostIcon.measure(
                MeasureSpec.makeMeasureSpec(mIconTouchSize, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(mIconTouchSize, MeasureSpec.EXACTLY));
        ghostIcon.layout(0, 0, mIconTouchSize, mIconTouchSize);
        ghostIcon.setX(x);
        ghostIcon.setY(y);
        ghostIcon.setScaleX(scale);
        ghostIcon.setScaleY(scale);

        getOverlay().add(ghostIcon);
        return ghostIcon;
    }

    private void startGhostIconAnimation(BubbleTextView ghostIcon, float endX, float endY,
            Animator scaleAnimator, Runnable onEndAction) {
        AnimatorSet anim = new AnimatorSet();
        anim.playTogether(
                ObjectAnimator.ofFloat(ghostIcon, View.X, endX),
                ObjectAnimator.ofFloat(ghostIcon, View.Y, endY),
                scaleAnimator);

        anim.setDuration(TaskbarOverflowView.ITEM_ICON_SIZE_ANIMATION_DURATION);
        anim.setInterpolator(Interpolators.EMPHASIZED);

        anim.addListener(AnimatorListeners.forEndCallback(() -> {
            getOverlay().remove(ghostIcon);
            if (onEndAction != null) {
                onEndAction.run();
            }
            mOngoingRecentIconAnimation = null;
        }));

        mOngoingRecentIconAnimation = anim;
        anim.start();
    }

    private boolean isNextViewInSection(Class<?> tagClass) {
        return mNextViewIndex < getChildCount()
                && tagClass.isInstance(getChildAt(mNextViewIndex).getTag());
    }

    protected View mapOverItems(ViewGroup parent, @NonNull ItemOperator op) {
        final int itemCount = parent.getChildCount();
        for (int itemIdx = 0; itemIdx < itemCount; itemIdx++) {
            View item = parent.getChildAt(itemIdx);
            if (item instanceof TaskbarContainer container && container.isGroupIconContainer()) {
                mapOverItems((ViewGroup) container, op);
            }
            if (item.getTag() instanceof ItemInfo itemInfo) {
                // Evaluate may compare the item info to the original item info associated with the
                // view (e.g. when item in model are updated, evaluate reapplies the new item state
                // to the view if item info is in the "updated" set) - for those comparisons to
                // pass in the original item for TaskItemInfos.
                ItemInfo toEvaluate = itemInfo instanceof TaskItemInfo taskInfo
                        ? taskInfo.getItemInfo() : itemInfo;
                if (op.evaluate(toEvaluate, item)) {
                    return item;
                }
            }
        }
        return null;
    }

    /** Binds the SingleTask to the BubbleTextView to be ready to present to the user. */
    public void applySingleTaskToBubbleTextView(BubbleTextView btv, SingleTask singleTask) {
        traceBegin(TRACE_TAG_APP, "TaskbarView#applySingleTaskToBubbleTextView");
        Task task = singleTask.getTask();
        // TODO(b/344038728): use FastBitmapDrawable instead of Drawable, to get disabled state
        //  while dragging.
        BitmapInfo bitmapInfo = singleTask.getBitmapInfos().get(0);
        ThemeManager themeManager = ThemeManager.INSTANCE.get(mActivityContext);
        @DrawableCreationFlags int creationFlags =
                themeManager.isIconThemeEnabled() ? FLAG_THEMED : 0;
        @Nullable IconShape iconShape =
                enableLauncherIconShapes() ? themeManager.getIconShapeData().getValue() : null;
        final Drawable taskIcon = Optional.ofNullable(bitmapInfo)
                .map(bi -> bi.newIcon(mActivityContext, creationFlags, iconShape))
                .orElse(null);

        if (taskIcon instanceof FastBitmapDrawable fbd) {
            fbd.setHoverScaleEnabledForDisplay(false);
        }
        btv.applyIconAndLabel(taskIcon, task.title, task.titleDescription);
        btv.setTag(singleTask);
        traceEnd(TRACE_TAG_APP);
    }

    /** Binds the DesktopTask to the BubbleTextView to be ready to present to the user. */
    public void applyDesktopTaskToBubbleTextView(BubbleTextView btv, DesktopTask desktopTask) {
        traceBegin(TRACE_TAG_APP, "TaskbarView#applyDesktopTaskToBubbleTextView");
        ThemeManager themeManager = ThemeManager.INSTANCE.get(mActivityContext);
        final Drawable taskIcon = Optional.ofNullable(desktopTask.getIcon())
                .map(bi -> bi.newIcon(
                        mActivityContext,
                        /* creationFlags= */ 0,
                        enableLauncherIconShapes()
                                ? themeManager.getIconShapeData().getValue()
                                : null))
                .orElse(null);

        String label = mActivityContext.getString(R.string.recent_task_desktop);
        if (taskIcon instanceof FastBitmapDrawable fbd) {
            fbd.setHoverScaleEnabledForDisplay(false);
        }
        btv.applyIconAndLabel(taskIcon, label, label);
        btv.setTag(desktopTask);
        traceEnd(TRACE_TAG_APP);
    }

    /**
     * Sets OnClickListener and OnLongClickListener for the given view.
     */
    public void setClickAndLongClickListenersForIcon(View icon) {
        icon.setOnClickListener(mIconClickListener);
        icon.setOnLongClickListener(mIconLongClickListener);
        setFocusListenerForIcon(icon);
        if (enableCursorDrivenWorkflows()) {
            if (icon instanceof CustomTouchDelegate customTouchDelegate) {
                customTouchDelegate.setCustomActionsListener(
                        mControllerCallbacks.getIconCustomActionsListener());
            }
        } else {
            // Add right-click support to btv icons.
            icon.setOnTouchListener((v, event) -> {
                if (event.isFromSource(InputDevice.SOURCE_MOUSE)
                        && (event.getButtonState() & BUTTON_SECONDARY) != 0
                        && (v instanceof BubbleTextView || v instanceof FolderIcon)
                        && !mActivityContext.getInteractionPolicyController()
                                .getDisallowRightClick()) {
                    mActivityContext.showPopupMenuForIcon(v);
                    return true;
                }
                return false;
            });
        }
    }

    /**
     * Sets OnHoverListener for the given view.
     */
    private void setHoverListenerForIcon(View icon) {
        if (Boolean.TRUE.equals(icon.getTag(R.id.taskbar_icon_has_hover_listener))) {
            // Creating hover listener is expensive due to view inflation, so reuse if possible.
            return;
        }
        icon.setOnHoverListener(mControllerCallbacks.getIconOnHoverListener(icon));
        icon.setTag(R.id.taskbar_icon_has_hover_listener, true);
    }

    private void setFocusListenerForIcon(View icon) {
        if (!enableFocusRings()) return;
        // Register focus listener to draw the focus ring when this icon gets focused.
        icon.setOnFocusChangeListener(mActivityContext.getDragLayer().getFocusIndicatorHelper());
    }

    /** Updates taskbar icons accordingly to the new bubble bar location. */
    public void onBubbleBarLocationUpdated(BubbleBarLocation location) {
        if (mBubbleBarLocation == location) return;
        mBubbleBarLocation = location;
        requestLayout();
    }

    /**
     * Returns translation X for the taskbar icons for provided {@link BubbleBarLocation}. If the
     * bubble bar is not enabled, or location of the bubble bar is the same, or taskbar is not start
     * aligned - returns 0.
     */
    public float getTranslationXForBubbleBarPosition(BubbleBarLocation location) {
        if (!mControllerCallbacks.isBubbleBarEnabled()
                || location == mBubbleBarLocation
                || !mActivityContext.shouldStartAlignTaskbar()
        ) {
            return 0;
        }
        Rect iconsBounds = getTransientTaskbarIconLayoutBoundsInParent();

        return getTaskBarIconsEndForBubbleBarLocation(location) - iconsBounds.right;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        int spaceNeeded = getIconLayoutWidth();
        boolean layoutRtl = isLayoutRtl();
        DeviceProfile deviceProfile = mActivityContext.getDeviceProfile();
        int navSpaceNeeded = deviceProfile.getHotseatProfile().getBarEndOffset();
        int centerAlignIconEnd = (right + left + spaceNeeded) / 2;
        int iconEnd = centerAlignIconEnd;
        if (mShouldTryStartAlign) {
            int startSpacingPx =
                    deviceProfile.getHotseatProfile().getInlineNavButtonsEndSpacingPx();
            if (mControllerCallbacks.isBubbleBarEnabled()
                    && mBubbleBarLocation != null
                    && mActivityContext.shouldStartAlignTaskbar()) {
                iconEnd = (int) getTaskBarIconsEndForBubbleBarLocation(mBubbleBarLocation);
            } else {
                if (layoutRtl) {
                    iconEnd = right - startSpacingPx;
                } else {
                    iconEnd = startSpacingPx + spaceNeeded;
                }
                boolean needMoreSpaceForNav = layoutRtl
                        ? navSpaceNeeded > (iconEnd - spaceNeeded)
                        : iconEnd > (right - navSpaceNeeded);
                if (needMoreSpaceForNav) {
                    // Add offset to account for nav bar when taskbar is centered
                    int offset = layoutRtl
                            ? navSpaceNeeded - (centerAlignIconEnd - spaceNeeded)
                            : (right - navSpaceNeeded) - centerAlignIconEnd;
                    iconEnd = centerAlignIconEnd + offset;
                }
            }
        }

        // Currently, we support only one device with display cutout and we only are concern about
        // it when the bottom rect is present and non empty
        DisplayCutout displayCutout = getDisplay().getCutout();
        if (displayCutout != null && !displayCutout.getBoundingRectBottom().isEmpty()) {
            Rect cutoutBottomRect = displayCutout.getBoundingRectBottom();
            // when cutout present at the bottom of screen align taskbar icons to cutout offset
            // if taskbar icon overlaps with cutout
            int taskbarIconLeftBound = iconEnd - spaceNeeded;
            int taskbarIconRightBound = iconEnd;

            boolean doesTaskbarIconsOverlapWithCutout =
                    taskbarIconLeftBound <= cutoutBottomRect.centerX()
                            && cutoutBottomRect.centerX() <= taskbarIconRightBound;

            if (doesTaskbarIconsOverlapWithCutout) {
                if (!layoutRtl) {
                    iconEnd = spaceNeeded + cutoutBottomRect.width();
                } else {
                    iconEnd = right - cutoutBottomRect.width();
                }
            }
        }

        sTmpRect.set(mIconLayoutBounds);

        // Layout the children
        mIconLayoutBounds.right = iconEnd;
        mIconLayoutBounds.top = (bottom - top - mIconTouchSize) / 2;
        mIconLayoutBounds.bottom = mIconLayoutBounds.top + mIconTouchSize;

        // With rtl layout, the all apps button will be translated by `allAppsButtonOffset` after
        // layout completion (by `TaskbarViewController`). Offset the icon end by the same amount
        // when laying out icons, so the taskbar content remains centered after all apps button
        // translation.
        if (layoutRtl) {
            iconEnd += mAllAppsButtonTranslationOffset;
        }

        mControllerCallbacks.onPreLayoutChildren();

        int count = getChildCount();
        for (int i = count; i > 0; i--) {
            View child = getChildAt(i - 1);
            if (child.getVisibility() == View.GONE) {
                continue;
            }
            if (child == mQsb) {
                int qsbStart;
                int qsbEnd;
                if (layoutRtl) {
                    qsbStart = iconEnd + mItemMarginLeftRight;
                    qsbEnd = qsbStart + deviceProfile.getHotseatProfile().getQsbWidth();
                } else {
                    qsbEnd = iconEnd - mItemMarginLeftRight;
                    qsbStart = qsbEnd - deviceProfile.getHotseatProfile().getQsbWidth();
                }
                int qsbTop = (bottom - top - deviceProfile.getHotseatProfile().getQsbHeight()) / 2;
                int qsbBottom = qsbTop + deviceProfile.getHotseatProfile().getQsbHeight();
                child.layout(qsbStart, qsbTop, qsbEnd, qsbBottom);
            } else if (child == mAllAppsButtonContainer) {
                iconEnd -= mItemMarginLeftRight;
                int iconStart = iconEnd - mAllAppsButtonContainer.getSpaceNeeded();
                child.layout(iconStart, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                iconEnd = iconStart - mItemMarginLeftRight;
            } else if (child == mRemoteAppsButtonContainer) {
                iconEnd -= mItemMarginLeftRight;
                int iconStart = iconEnd - mRemoteAppsButtonContainer.getSpaceNeeded();
                child.layout(iconStart, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                iconEnd = iconStart - mItemMarginLeftRight;
            } else if (child instanceof TaskbarDividerContainer tdc) {
                iconEnd += mItemMarginLeftRight;
                int iconStart = iconEnd - tdc.getSpaceNeeded();
                child.layout(iconStart, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                iconEnd = iconStart + mItemMarginLeftRight;
            } else if (child instanceof TaskbarContainer tic && tic.isGroupIconContainer()) {
                if (tic.getShownItemCount() > 0) {
                    iconEnd -= mItemMarginLeftRight;
                    int iconStart = iconEnd - tic.getSpaceNeeded();
                    child.layout(
                            iconStart, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                    iconEnd = iconStart - mItemMarginLeftRight;
                } else {
                    child.layout(iconEnd, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                }
            } else {
                iconEnd -= mItemMarginLeftRight;
                int iconStart = iconEnd - mIconTouchSize;
                child.layout(iconStart, mIconLayoutBounds.top, iconEnd, mIconLayoutBounds.bottom);
                iconEnd = iconStart - mItemMarginLeftRight;
            }
        }

        mIconLayoutBounds.left = iconEnd;

        // Adjust the icon layout bounds by the amount by which all apps button will be translated
        // post layout to maintain margin between all apps button and the edge of the transient
        // taskbar background. Done for ltr layout only - for rtl layout, the offset needs to be
        // adjusted on the right, which is done by offsetting `iconEnd` after setting
        // `mIconLayoutBounds.right`.
        if (!layoutRtl) {
            mIconLayoutBounds.left += mAllAppsButtonTranslationOffset;
        }

        if (mIconLayoutBounds.right - mIconLayoutBounds.left < mTransientTaskbarMinWidth) {
            int center = mIconLayoutBounds.centerX();
            int distanceFromCenter = (int) mTransientTaskbarMinWidth / 2;
            mIconLayoutBounds.right = center + distanceFromCenter;
            mIconLayoutBounds.left = center - distanceFromCenter;
        }

        mControllerCallbacks.onPostLayoutChildren();

        if (!sTmpRect.equals(mIconLayoutBounds)) {
            mControllerCallbacks.notifyIconLayoutBoundsChanged();
        }
    }

    /**
     * Returns whether the given MotionEvent, *in screen coordinates*, is within any Taskbar item's
     * touch bounds.
     */
    public boolean isEventOverAnyItem(MotionEvent ev) {
        int xInOurCoordinates = (int) ev.getRawX();
        int yInOurCoordinates = (int) ev.getRawY();
        return isShown() && getTaskbarIconsActualBounds().contains(xInOurCoordinates,
                yInOurCoordinates);
    }

    /**
     * Returns the current visual taskbar icons bounds (unlike `mIconLayoutBounds` which contains
     * bounds for transient mode only).
     */
    Rect getTaskbarIconsActualBounds() {
        View[] iconViews = getIconViews();
        if (iconViews.length == 0) {
            return new Rect();
        }
        iconViews[0].getLocationOnScreen(mFirstIconViewLocation);
        iconViews[iconViews.length - 1].getLocationOnScreen(mLastIconViewLocation);

        return new Rect(
                mFirstIconViewLocation[0],
                mFirstIconViewLocation[1],
                mLastIconViewLocation[0] + mIconTouchSize,
                mLastIconViewLocation[1] + mIconTouchSize);
    }

    @Override
    public void onVisibilityAggregated(boolean isVisible) {
        super.onVisibilityAggregated(isVisible);
        mTaskbarUiState.setIsTaskbarViewShown(isShown());
    }

    /**
     * Gets visual bounds of the taskbar view. The visual bounds correspond to the taskbar touch
     * area, rather than layout placement in the parent view.
     */
    public Rect getTransientTaskbarIconLayoutBounds() {
        return new Rect(mIconLayoutBounds);
    }

    /** Gets taskbar layout bounds in parent view. */
    public Rect getTransientTaskbarIconLayoutBoundsInParent() {
        Rect actualBounds = new Rect(mIconLayoutBounds);
        actualBounds.top = getTop();
        actualBounds.bottom = getBottom();
        return actualBounds;
    }

    /** Returns the total number of icons in the taskbar. **/
    public int getTotalNumberOfIcons() {
        int numContainers = 0;
        int numIconsInContainers = 0;
        int numInvisibleChild = 0;
        for (int i = getChildCount() - 1; i >= 0; --i) {
            if (getChildAt(i) instanceof TaskbarContainer container
                    && container.isGroupIconContainer()) {
                ViewGroup tic = (ViewGroup) getChildAt(i);
                numContainers++;
                numIconsInContainers += tic.getChildCount();
            }
            if (getChildAt(i).getVisibility() == GONE) {
                numInvisibleChild++;
            }
        }

        int count = getChildCount()
                - numContainers
                - numInvisibleChild
                + numIconsInContainers;
        if (indexOfChild(mQsb) >= 0) {
            count--; // Exclude QSB
        }
        // count can be negative if views aren't added
        return Math.max(0, count);
    }

    /**
     * Returns the space used by the icons.
     */
    private int getIconLayoutWidth() {
        // Determine total taskbar content width by summing the width and margins of all
        // visible icons. getNumberOfVisibleIcons() is guaranteed to return 0 or greater.
        final int visibleIconCount = getNumberOfVisibleIcons();
        int iconLayoutBoundsWidth =
                visibleIconCount * (mItemMarginLeftRight * 2 + mIconTouchSize);

        // Checking for != View.GONE is correct here as INVISIBLE views still impact layout size.
        // The All Apps button is likely always visible or gone, but this is a good defensive check.
        if (mAllAppsButtonContainer.getVisibility() != View.GONE) {
            // The All Apps button may have a different width/spacing than a standard icon.
            // We remove the generic icon size assumed in the initial calculation and add
            // the actual space required by the All Apps button container.
            iconLayoutBoundsWidth = iconLayoutBoundsWidth - mIconTouchSize
                    + mAllAppsButtonContainer.getSpaceNeeded();
        }

        if (visibleIconCount > 1) {
            // We are removing 4 * mItemMarginLeftRight as there should be no space between
            // All Apps icon, divider icon, and first app icon in taskbar
            iconLayoutBoundsWidth -= mItemMarginLeftRight * 4;
        }

        // The all apps button container gets offset horizontally, reducing the overall taskbar
        // view size.
        iconLayoutBoundsWidth -= mAllAppsButtonTranslationOffset;

        return iconLayoutBoundsWidth;
    }

    @VisibleForTesting
    int getItemMarginLeftRight() {
        return mItemMarginLeftRight;
    }

    /** Returns the number of visible icons in the taskbar. **/
    private int getNumberOfVisibleIcons() {
        // Subtract the number of icons by 1 if a child is hidden due to dragging process.
        // If mHotseatIconsContainer is not null, need to subtract the number of invisible icons
        // inside mHotseatIconsContainer.
        int count = getTotalNumberOfIcons()
                - (mDragDelegate.hasHiddenChild() ? 1 : 0)
                - ((mHotseatIconsContainer != null)
                        ? mHotseatIconsContainer.getChildCount()
                                - mHotseatIconsContainer.getVisibleChildCount()
                        : 0);
        // count can be negative if views aren't added
        return Math.max(0, count);
    }

    /**
     * Return all the container that taskbar hosts when taskbar icon container is enabled.
     */
    public List<TaskbarContainer> getTaskbarIconContainers() {
        final List<TaskbarContainer> containers = new ArrayList<>();
        if (!enableTaskbarIconContainer()) return containers;
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof TaskbarContainer container
                    && getChildAt(i).getVisibility() != GONE) {
                containers.add(container);
            }
        }
        return containers;
    }

    /**
     * Returns all group icon containers created by TaskbarView.
     */
    public List<TaskbarContainer> getGroupIconContainers() {
        final List<TaskbarContainer> containers = new ArrayList<>();
        if (!enableTaskbarIconContainer()) return containers;
        for (int i = 0; i < getChildCount(); i++) {
            View child = getChildAt(i);
            if (child instanceof TaskbarContainer container
                    && container.isGroupIconContainer()) {
                containers.add(container);
            }
        }
        return containers;
    }

    /**
     * Returns the app icons currently shown in the taskbar. The returned list does not include qsb,
     * but it includes all apps button and icon divider views.
     */
    public View[] getIconViews() {
        final int count = getChildCount();
        final int totalCount = getTotalNumberOfIcons();
        if (totalCount == 0) {
            return new View[0];
        }
        View[] icons = new View[totalCount];
        int insertionPoint = 0;
        for (int i = 0; i < count; i++) {
            if (getChildAt(i) == mQsb || getChildAt(i).getVisibility() == GONE) continue;
            if (getChildAt(i) instanceof TaskbarContainer container
                    && container.isGroupIconContainer()) {
                ViewGroup tic = (ViewGroup) getChildAt(i);
                int ticCount = tic.getChildCount();
                if (mIsRtl) {
                    for (int j = ticCount - 1; j >= 0; j--) {
                        icons[insertionPoint++] = tic.getChildAt(j);
                    }
                } else {
                    for (int j = 0; j < ticCount; j++) {
                        icons[insertionPoint++] = tic.getChildAt(j);
                    }
                }
                continue;
            }
            icons[insertionPoint++] = getChildAt(i);
        }
        return icons;
    }

    protected int getNumOfVisibleIconsInPinnedSection() {
        ViewGroup parent = this;
        if (mHotseatIconsContainer != null) {
            parent = mHotseatIconsContainer;
        }
        final int totalChild = parent.getChildCount();
        int count = 0;
        for (int i = 0; i < totalChild; i++) {
            View icon = parent.getChildAt(i);
            if (icon.getVisibility() == View.GONE) {
                continue;
            }
            if (icon instanceof TaskbarDropTargetGhostView || icon.getTag() instanceof ItemInfo
                    || icon instanceof TaskbarOverflowView) {
                count++;
            }
        }
        return count;
    }

    /**
     * The max number of icon views the taskbar can have when taskbar overflow is enabled.
     */
    int getMaxNumIconViews() {
        return mMaxNumIcons;
    }

    void limitMaxNumIconViewsForTest(int maxNumIconLimit) {
        mMaxNumIconsLimitForTest = maxNumIconLimit;
    }

    /**
     * Returns the all apps button in the taskbar.
     */
    public TaskbarAllAppsButtonContainer getAllAppsButtonContainer() {
        return mAllAppsButtonContainer;
    }

    /**
     * Returns the remote apps button in the taskbar.
     */
    @Nullable
    public TaskbarRemoteAppsButtonContainer getRemoteAppsButtonContainer() {
        return mRemoteAppsButtonContainer;
    }

    /**
     * Returns the taskbar divider in the taskbar.
     */
    public TaskbarDividerContainer getTaskbarDividerViewContainer() {
        return mTaskbarDividerContainer;
    }

    public TaskbarDividerContainer getTaskbarRecentsDividerViewContainer() {
        return mTaskbarRecentsDividerContainer;
    }

    public TaskbarDividerContainer getVisibleTaskbarDividerViewContainer() {
        return mTaskbarDividerContainer.getVisibility() == VISIBLE ? mTaskbarDividerContainer
                : mTaskbarRecentsDividerContainer;
    }

    /**
     * Returns the taskbar recent tasks overflow view in the taskbar.
     */
    @Nullable
    public TaskbarOverflowView getTaskbarRecentsOverflowView() {
        if (mRecentsAppIconContainer != null) {
            return mRecentsAppIconContainer.getOverflowView();
        }
        return mTaskbarRecentsOverflowView;
    }

    /**
     * Returns the taskbar overflow view for pinned apps in the taskbar.
     */
    @Nullable
    public TaskbarOverflowView getTaskbarPinnedOverflowView() {
        if (mHotseatIconsContainer != null) {
            return mHotseatIconsContainer.getOverflowView();
        }
        return mTaskbarPinnedOverflowView;
    }

    /**
     * Returns the taskbar overflow view for pinned apps in the taskbar.
     */
    @Nullable
    public TaskbarPinnedAppIconContainer getTaskbarHotseatIconsContainer() {
        return mHotseatIconsContainer;
    }

    /**
     * Returns the taskbar recents apps container view.
     */
    @Nullable
    public TaskbarRecentsAppsIconContainer getRecentsAppIconContainer() {
        return mRecentsAppIconContainer;
    }

    /**
     * Returns whether the divider is between Hotseat icons and Recents,
     * instead of between All Apps button and Hotseat.
     */
    public boolean isDividerForRecents() {
        return mAddedDividerForRecents;
    }

    /**
     * Returns the QSB in the taskbar.
     */
    public View getQsb() {
        return mQsb;
    }

    // FolderIconParent implemented methods.

    @Override
    public void drawFolderLeaveBehindForIcon(FolderIcon child) {
        mLeaveBehindFolderIcon = child;
        invalidate();
    }

    @Override
    public void clearFolderLeaveBehind(FolderIcon child) {
        mLeaveBehindFolderIcon = null;
        invalidate();
    }

    // End FolderIconParent implemented methods.

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        if (mLeaveBehindFolderIcon != null) {
            canvas.save();
            canvas.translate(
                    mLeaveBehindFolderIcon.getLeft() + mLeaveBehindFolderIcon.getTranslationX(),
                    mLeaveBehindFolderIcon.getTop());
            PreviewBackground previewBackground = mLeaveBehindFolderIcon.getFolderBackground();
            previewBackground.drawLeaveBehind(canvas, mFolderLeaveBehindColor);
            canvas.restore();
        }
    }

    @Override
    protected void dispatchDraw(Canvas canvas) {
        if (mActivityContext.isDestroyed()) return;
        super.dispatchDraw(canvas);
    }

    private View inflate(@LayoutRes int layoutResId) {
        return mActivityContext.getViewCache().getView(layoutResId, mActivityContext, this);
    }

    @Override
    public void setInsets(Rect insets) {
        // Ignore, we just implement Insettable to draw behind system insets.
    }

    public boolean areIconsVisible() {
        // Consider the overall visibility
        return getVisibility() == VISIBLE;
    }

    /**
     * @return The all apps button horizontal offset used to calculate the taskbar contents width
     * during layout.
     */
    public int getAllAppsButtonTranslationXOffsetUsedForLayout() {
        return mAllAppsButtonTranslationOffset;
    }

    /**
     * This method only works for bubble bar enabled in persistent task bar and the taskbar is start
     * aligned.
     */
    private float getTaskBarIconsEndForBubbleBarLocation(BubbleBarLocation location) {
        DeviceProfile deviceProfile = mActivityContext.getDeviceProfile();
        boolean navbarOnRight = location.isOnLeft(isLayoutRtl());
        int navSpaceNeeded = deviceProfile.getHotseatProfile().getBarEndOffset();
        if (navbarOnRight) {
            return getWidth() - navSpaceNeeded;
        } else {
            return navSpaceNeeded + getIconLayoutWidth();
        }
    }

    @Override
    public void reserveDropSlotForDragLocation(int x) {
        mDragDelegate.reserveDropSlotForDragLocation(x);
    }

    @Override
    public boolean updateItemViewVisibilityForDragState(View itemView, boolean isDragged) {
        if (mHotseatIconsContainer != null) {
            return mHotseatIconsContainer.updateItemViewVisibilityForDragState(itemView, isDragged);
        }
        boolean needsToRearrangeItems = !isDragged && mDragDelegate.hasHiddenChild();
        if (mDragDelegate.updateItemViewVisibilityForDragState(itemView, isDragged)) {
            if (needsToRearrangeItems) {
                rearrangeItemsForDrag();
            }
            return true;
        }

        return false;
    }

    @Override
    public void releaseDropSlot() {
        if (mHotseatIconsContainer != null) {
            mHotseatIconsContainer.releaseDropSlot();
            mDragDelegate.onDragStateChanged();
            return;
        }
        mDragDelegate.releaseDropSlot();
    }

    @Override
    public void removeDraggedView() {
        if (mHotseatIconsContainer != null) {
            mHotseatIconsContainer.removeDraggedView();
            return;
        }

        mDragDelegate.removeDraggedView();
    }

    @Override
    public int getPinIndex(int startingIndex) {
        return mDragDelegate.getPinIndex(startingIndex);
    }

    @Override
    public void getHitRectForPinRelativeToDragLayer(Rect outRect) {
        // If mHotseatIconsContainer is set, use its bounds directly.
        if (mHotseatIconsContainer != null) {
            mActivityContext.getDragLayer().getDescendantRectRelativeToSelf(
                    mHotseatIconsContainer, outRect);
            outRect.inset(-mPinnedHitRectBuffer, 0);
            return;
        }

        // Otherwise use the area between all apps button and divider.
        mActivityContext.getDragLayer().getDescendantRectRelativeToSelf(this, outRect);
        int taskbarLeftInDragLayer = outRect.left;
        View[] iconViews = getIconViews();

        if (mIsRtl) {
            // RTL: Pinned section is on the right.
            outRect.right = taskbarLeftInDragLayer + mAllAppsButtonContainer.getRight()
                    - mAllAppsButtonTranslationOffset;

            if (mAddedDividerForRecents && mTaskbarDividerContainer != null) {
                outRect.left += mTaskbarDividerContainer.getRight();
            } else {
                // If there's no divider, iconViews contains pinned apps only.
                outRect.left = iconViews.length > 0
                        ? taskbarLeftInDragLayer + iconViews[0].getLeft()
                        : outRect.right;
            }
        } else {
            outRect.left += mAllAppsButtonTranslationOffset + mAllAppsButtonContainer.getLeft();

            if (mAddedDividerForRecents && mTaskbarDividerContainer != null) {
                outRect.right = taskbarLeftInDragLayer + mTaskbarDividerContainer.getLeft();
            } else {
                outRect.right = iconViews.length > 0
                        ? taskbarLeftInDragLayer + iconViews[iconViews.length - 1].getRight()
                        : outRect.left;
            }
        }

        // Adding a padding to the left and right bound for dropping leftmost/rightmost to reorder.
        outRect.left -= mPinnedHitRectBuffer;
        outRect.right += mPinnedHitRectBuffer;
    }

    @Override
    public boolean isPointOnOverflowIcon(@NonNull float[] point) {
        TaskbarOverflowView overflowIcon = getTaskbarPinnedOverflowView();
        if (overflowIcon == null) {
            return false;
        }
        final Rect overflowIconRect = new Rect();
        mActivityContext.getDragLayer().getDescendantRectRelativeToSelf(overflowIcon,
                overflowIconRect);
        return overflowIconRect.contains(Math.round(point[0]), Math.round(point[1]));
    }

    /**
     * Cleans up the cached drag state in the overflow view.
     *
     * @param itemDropped True if the dragged object was successfully dropped.
     */
    public void cleanUpOverflowDragState(boolean itemDropped) {
        TaskbarOverflowView overflowIcon = getTaskbarPinnedOverflowView();
        if (overflowIcon == null) {
            return;
        }
        overflowIcon.onItemDragEnded(itemDropped);
    }

    @Override
    public boolean updateForDroppedItem(@NonNull ItemInfo item) {
        if (mHotseatIconsContainer != null) {
            return mHotseatIconsContainer.updateForDroppedItem(item);
        }
        return mDragDelegate.updateForDroppedItem(item);
    }
}
