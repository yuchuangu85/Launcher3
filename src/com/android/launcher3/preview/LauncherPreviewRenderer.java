/*
 * Copyright (C) 2025 The Android Open Source Project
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
package com.android.launcher3.preview;

import static android.view.View.MeasureSpec.EXACTLY;
import static android.view.View.MeasureSpec.makeMeasureSpec;
import static android.view.View.VISIBLE;

import static com.android.launcher3.Hotseat.ALPHA_CHANNEL_PREVIEW_RENDERER;
import static com.android.launcher3.LauncherModel.useModelRepositoryBinding;
import static com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION;
import static com.android.launcher3.model.ModelUtils.currentScreenContentFilter;
import static com.android.launcher3.util.Executors.MAIN_EXECUTOR;

import static java.util.Comparator.comparingDouble;

import android.app.Fragment;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.TypedArray;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.AttributeSet;
import android.view.ContextThemeWrapper;
import android.view.Display;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextClock;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.LifecycleOwner;

import com.android.launcher3.BubbleTextView;
import com.android.launcher3.CellLayout;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Hotseat;
import com.android.launcher3.InsettableFrameLayout;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherModel;
import com.android.launcher3.LauncherPrefs;
import com.android.launcher3.LauncherSettings;
import com.android.launcher3.R;
import com.android.launcher3.Workspace;
import com.android.launcher3.WorkspaceLayoutManager;
import com.android.launcher3.celllayout.CellPosMapper;
import com.android.launcher3.dagger.LauncherComponentProvider;
import com.android.launcher3.deviceprofile.DeviceProfileBuilder;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.dragndrop.SimpleDragLayer;
import com.android.launcher3.folder.FolderIcon;
import com.android.launcher3.graphics.FragmentWithPreview;
import com.android.launcher3.model.BgDataModel;
import com.android.launcher3.model.data.ItemInfo;
import com.android.launcher3.model.data.WorkspaceChangeEvent.UpdateEvent;
import com.android.launcher3.model.data.WorkspaceData;
import com.android.launcher3.model.data.WorkspaceItemInfo;
import com.android.launcher3.util.BaseContext;
import com.android.launcher3.util.IntSet;
import com.android.launcher3.util.ItemInflater;
import com.android.launcher3.util.LauncherBindableItemsContainer;
import com.android.launcher3.util.window.WindowManagerProxy;
import com.android.launcher3.views.BaseDragLayer;
import com.android.launcher3.widget.ColorsOverride;
import com.android.launcher3.widget.LauncherWidgetHolder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Utility class for generating the preview of Launcher for a given InvariantDeviceProfile.
 * Steps:
 *   1) Create a dummy icon info with just white icon
 *   2) Inflate a strip down layout definition for Launcher
 *   3) Place appropriate elements like icons and first-page qsb
 *   4) Measure and draw the view on a canvas
 */
public class LauncherPreviewRenderer extends BaseContext
        implements WorkspaceLayoutManager, LayoutInflater.Factory2,
        LauncherBindableItemsContainer, BgDataModel.Callbacks {

    public final CompletableFuture<View> initialRender = new CompletableFuture<>();

    private final Handler mUiHandler;
    private final InvariantDeviceProfile mIdp;
    private final DeviceProfile mDp;
    private final LayoutInflater mHomeElementInflater;
    private final LauncherPreviewLayout mRootView;
    private final Hotseat mHotseat;
    private final Map<Integer, CellLayout> mWorkspaceScreens = new HashMap<>();
    private final ItemInflater<LauncherPreviewRenderer> mItemInflater;
    private final LauncherWidgetHolder mWidgetHolder;
    private LinearLayout mFakeTaskbar;
    private LinearLayout mFakeHotseatContainer;

    public LauncherPreviewRenderer(Context context,
            int workspaceScreenId,
            ColorsOverride colorsOverride,
            LauncherModel model,
            int themeRes) {

        super(context, themeRes);
        mUiHandler = new Handler(Looper.getMainLooper());
        mIdp = InvariantDeviceProfile.INSTANCE.get(context);

        DeviceProfileBuilder dpBuilder = getDeviceProfileForPreview(context)
                .toBuilder();
        if (com.android.systemui.shared.Flags.workspaceItemsLabelHidden()) {
            dpBuilder.setIsWorkspaceItemsLabelHidden(
                    LauncherPrefs.WORKSPACE_ITEMS_LABEL_HIDDEN.get(context)
            );
        }
        mDp = dpBuilder
                .setViewScaleProvider(new PreviewScaleProvider(this))
                .build();
        Rect insets = getInsets(context);
        mDp.updateInsets(insets);
        mWidgetHolder =
                LauncherComponentProvider.get(this).getWidgetHolderFactory().newInstance(this);
        if (colorsOverride != null) {
            mWidgetHolder.setOnViewCreationCallback(colorsOverride::applyTo);
        }

        mHomeElementInflater = LayoutInflater.from(
                new ContextThemeWrapper(this, R.style.HomeScreenElementTheme));
        mHomeElementInflater.setFactory2(this);

        int layoutRes = mDp.getDeviceProperties().isTwoPanels()
                ? R.layout.launcher_preview_two_panel_layout
                : R.layout.launcher_preview_layout;
        mRootView = (LauncherPreviewLayout) mHomeElementInflater.inflate(
                layoutRes, null, false);
        mRootView.setInsets(insets);
        measureAndLayoutRootView();

        mHotseat = mRootView.findViewById(R.id.hotseat);
        mHotseat.resetLayout(false);

        if (mIdp.deviceType == InvariantDeviceProfile.TYPE_DESKTOP) {
            setupFakeTaskbar();
        }

        CellLayout firstScreen = mRootView.findViewById(R.id.workspace);
        firstScreen.setPadding(
                mDp.getWorkspaceProfile().getWorkspacePadding().left
                        + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().left,
                mDp.getWorkspaceProfile().getWorkspacePadding().top
                        + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().top,
                mDp.getDeviceProperties().isTwoPanels() ? (
                        mDp.getWorkspaceProfile().getCellLayoutBorderSpacePx().x / 2)
                        : (mDp.getWorkspaceProfile().getWorkspacePadding().right
                                + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().right),
                mDp.getWorkspaceProfile().getWorkspacePadding().bottom
                        + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().bottom
        );

        if (mDp.getDeviceProperties().isTwoPanels()) {
            CellLayout rightPanel = mRootView.findViewById(R.id.workspace_right);
            rightPanel.setPadding(
                    mDp.getWorkspaceProfile().getCellLayoutBorderSpacePx().x / 2,
                    mDp.getWorkspaceProfile().getWorkspacePadding().top
                            + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().top,
                    mDp.getWorkspaceProfile().getWorkspacePadding().right
                            + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().right,
                    mDp.getWorkspaceProfile().getWorkspacePadding().bottom
                            + mDp.getWorkspaceProfile().getCellLayoutPaddingPx().bottom
            );

            int closestEvenPageId = workspaceScreenId - (workspaceScreenId % 2);
            mWorkspaceScreens.put(closestEvenPageId, firstScreen);
            mWorkspaceScreens.put(closestEvenPageId + 1, rightPanel);
        } else {
            mWorkspaceScreens.put(workspaceScreenId, firstScreen);
        }

        mWidgetHolder.startListeningForSharedUpdate();
        mItemInflater = new ItemInflater<>(
                this,
                mWidgetHolder,
                view -> { },
                (view, b) -> { },
                mHotseat
        );
        onViewCreated();
        if (useModelRepositoryBinding()) {
            model.activate();
        } else {
            model.addCallbacksAndLoad(this);
        }
        getLifecycle().addObserver(new DefaultLifecycleObserver() {
            @Override
            public void onDestroy(@NonNull LifecycleOwner owner) {
                model.removeCallbacks(LauncherPreviewRenderer.this);
                mWidgetHolder.destroy();
            }
        });

        if (LauncherModel.useModelRepositoryBinding()) {
            var repo = LauncherComponentProvider.get(this).getHomeScreenRepository();
            var state = repo.getWorkspaceState();

            closeOnDestroy(state.getChanges().forEach(MAIN_EXECUTOR, ev -> {
                // Add and remove events are rare on preview screen. We handle update event to apply
                // only diff, and for everything else just redraw everything.
                if (ev instanceof UpdateEvent ue) {
                    updateContainerItems(ue.getItems(), this);
                } else {
                    bindCompleteUI(state.getValue());
                }
                return null;
            }));

            if (state.getValue().getVersion() > 0) {
                bindCompleteUI(state.getValue());
            }
        }
    }

    private void setupFakeTaskbar() {
        mFakeTaskbar = (LinearLayout) mHomeElementInflater.inflate(
                R.layout.preview_desktop_taskbar, mRootView, false);
        mFakeHotseatContainer = mFakeTaskbar.findViewById(R.id.preview_desktop_hotseat_container);

        BaseDragLayer.LayoutParams lp = new BaseDragLayer.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                mDp.getTaskbarProfile().getHeight());
        lp.gravity = Gravity.BOTTOM;
        mRootView.addView(mFakeTaskbar, mRootView.indexOfChild(mHotseat), lp);

        mHotseat.setVisibility(View.GONE);
        configureAllAppsIcon();
    }

    private void configureAllAppsIcon() {
        if (com.android.wm.shell.Flags.enableGsf()) {
            mFakeTaskbar.findViewById(R.id.preview_desktop_all_apps_button)
                    .setVisibility(View.GONE);
            mFakeTaskbar.findViewById(R.id.preview_desktop_all_apps_button_gsf)
                    .setVisibility(View.VISIBLE);
        }
    }

    @Override
    public void addInScreen(
            View child, int container, int screenId, int x, int y, int spanX, int spanY) {
        boolean isHotseatContainer = container == LauncherSettings.Favorites.CONTAINER_HOTSEAT;
        if (mFakeTaskbar == null || !isHotseatContainer) {
            WorkspaceLayoutManager.super.addInScreen(
                    child, container, screenId, x, y, spanX, spanY);
            return;
        }

        int taskbarIconSize = mDp.getTaskbarProfile().getIconSize();
        int workspaceIconSize = mDp.getWorkspaceProfile().getIconSizePx();
        float scale = (float) taskbarIconSize / workspaceIconSize;
        child.setScaleX(scale);
        child.setScaleY(scale);

        // Follow the actual desktop style taskbar margin calculation
        int extraPadding = (workspaceIconSize - taskbarIconSize) / 2;
        int spacing = child.getResources().getDimensionPixelSize(R.dimen.taskbar_icon_spacing);
        int adjustedSpacing = spacing - extraPadding;
        boolean isFirstIcon = mFakeHotseatContainer.getChildCount() == 0;
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                workspaceIconSize, workspaceIconSize);
        lp.setMarginStart(isFirstIcon ? -extraPadding : adjustedSpacing);
        lp.setMarginEnd(adjustedSpacing);
        child.setLayoutParams(lp);

        if (child instanceof BubbleTextView btv) {
            btv.setContainerTextVisibility(false);
        } else if (child instanceof FolderIcon fi) {
            fi.setTextVisible(false);
        }

        mFakeHotseatContainer.addView(child);
    }

    @Nullable
    @Override
    public LauncherWidgetHolder getAppWidgetHolder() {
        return mWidgetHolder;
    }

    @Override
    public InsettableFrameLayout getRootView() {
        return mRootView;
    }

    @NonNull
    @Override
    public LauncherBindableItemsContainer getContent() {
        return this;
    }

    @Override
    public BaseDragLayer getDragLayer() {
        return mRootView;
    }

    @Override
    public DeviceProfile getDeviceProfile() {
        return mDp;
    }

    @Override
    public Hotseat getHotseat() {
        return mHotseat;
    }

    /**
     * Returns the device profile based on resource configuration for previewing various display
     * sizes
     */
    private DeviceProfile getDeviceProfileForPreview(Context context) {
        float density = context.getResources().getDisplayMetrics().density;
        Configuration config = context.getResources().getConfiguration();

        return mIdp.getBestMatch(
                config.screenWidthDp * density,
                config.screenHeightDp * density,
                WindowManagerProxy.INSTANCE.get(context).getRotation(context)
        );
    }

    @Override
    public View onCreateView(View parent, String name, Context context, AttributeSet attrs) {
        if ("TextClock".equals(name)) {
            // Workaround for TextClock accessing handler for unregistering ticker.
            return new TextClock(context, attrs) {

                @Override
                public Handler getHandler() {
                    return mUiHandler;
                }
            };
        } else if (!"fragment".equals(name)) {
            return null;
        }

        TypedArray ta = context.obtainStyledAttributes(attrs, R.styleable.PreviewFragment);
        FragmentWithPreview f = (FragmentWithPreview) Fragment.instantiate(
                context, ta.getString(R.styleable.PreviewFragment_android_name));
        f.enterPreviewMode(context);
        f.onInit(null);

        View view = f.onCreateView(LayoutInflater.from(context), (ViewGroup) parent, null);
        view.setId(ta.getInt(R.styleable.PreviewFragment_android_id, View.NO_ID));
        ta.recycle();
        return view;
    }

    @Override
    public View onCreateView(String name, Context context, AttributeSet attrs) {
        return onCreateView(null, name, context, attrs);
    }

    /**
     * Hides the components in the bottom row.
     *
     * @param hide True to hide and false to show.
     */
    @UiThread
    public void hideBottomRow(boolean hide) {
        if (mFakeTaskbar != null) {
            mFakeTaskbar.setVisibility(hide ? View.GONE : View.VISIBLE);
        }
        if (mDp.getDeviceProperties().getTaskbarConfiguration().isTaskbarPresent()) {
            // hotseat icons on bottom
            mHotseat.setIconsAlpha(hide ? 0 : 1, ALPHA_CHANNEL_PREVIEW_RENDERER);
            if (mDp.getHotseatProfile().isQsbInline()) {
                mHotseat.setQsbAlpha(hide ? 0 : 1, ALPHA_CHANNEL_PREVIEW_RENDERER);
            }
        } else {
            mHotseat.setQsbAlpha(hide ? 0 : 1, ALPHA_CHANNEL_PREVIEW_RENDERER);
        }
    }

    @Override
    public CellLayout getScreenWithId(int screenId) {
        return mWorkspaceScreens.get(screenId);
    }

    @Override
    public CellPosMapper getCellPosMapper() {
        return CellPosMapper.DEFAULT;
    }

    private List<CellLayout> getAllLayouts() {
        List<CellLayout> screens = new ArrayList<>(mWorkspaceScreens.values());
        screens.add(getHotseat());
        return screens;
    }

    @Nullable
    @Override
    public View mapOverItems(@NonNull ItemOperator op) {
        View view = Workspace.mapOverCellLayouts(getAllLayouts().toArray(new CellLayout[0]), op);
        if (view != null) {
            return view;
        }
        if (mFakeHotseatContainer != null) {
            int count = mFakeHotseatContainer.getChildCount();
            for (int i = 0; i < count; i++) {
                View child = mFakeHotseatContainer.getChildAt(i);
                ItemInfo info = (ItemInfo) child.getTag();
                if (op.evaluate(info, child)) {
                    return child;
                }
            }
        }
        return null;
    }

    private void dispatchVisibilityAggregated(View view, boolean isVisible) {
        // Similar to View.dispatchVisibilityAggregated implementation.
        final boolean thisVisible = view.getVisibility() == VISIBLE;
        if (thisVisible || !isVisible) {
            view.onVisibilityAggregated(isVisible);
        }

        if (view instanceof ViewGroup vg) {
            isVisible = thisVisible && isVisible;
            int count = vg.getChildCount();

            for (int i = 0; i < count; i++) {
                dispatchVisibilityAggregated(vg.getChildAt(i), isVisible);
            }
        }
    }

    private void bindCompleteUI(@NonNull WorkspaceData itemIdMap) {
        getAllLayouts().forEach(CellLayout::removeAllViews);
        if (mFakeHotseatContainer != null) {
            mFakeHotseatContainer.removeAllViews();
        }

        // Separate the items that are on the current screen, and the other remaining items.
        itemIdMap.stream()
                .filter(currentScreenContentFilter(IntSet.wrap(mWorkspaceScreens.keySet())))
                .forEach(this::inflateAndAdd);
        populateHotseatPredictions(itemIdMap);

        measureAndLayoutRootView();
        dispatchVisibilityAggregated(mRootView, true);
        measureAndLayoutRootView();
        // Additional measure for views which use auto text size API
        measureAndLayoutRootView();
        initialRender.complete(mRootView);
    }


    @Override
    public void bindCompleteModel(@NonNull WorkspaceData itemIdMap, boolean isBindingSync) {
        if (LauncherModel.useModelRepositoryBinding()) return;
        bindCompleteUI(itemIdMap);
    }

    @Override
    public void bindItemsUpdated(@NonNull Set<ItemInfo> updates) {
        if (LauncherModel.useModelRepositoryBinding()) return;
        updateContainerItems(updates, this);
    }

    private void populateHotseatPredictions(WorkspaceData itemIdMap) {
        if (mIdp.deviceType == InvariantDeviceProfile.TYPE_DESKTOP) return;
        List<ItemInfo> predictions = itemIdMap.getPredictedContents(CONTAINER_HOTSEAT_PREDICTION);
        int predictionIndex = 0;
        for (int rank = 0; rank < mDp.getHotseatProfile().getNumShownIcons(); rank++) {
            if (predictions.size() <= predictionIndex) continue;

            int cellX = mHotseat.getCellXFromOrder(rank);
            int cellY = mHotseat.getCellYFromOrder(rank);
            if (mHotseat.isOccupied(cellX, cellY)) continue;

            WorkspaceItemInfo itemInfo =
                    new WorkspaceItemInfo((WorkspaceItemInfo) predictions.get(predictionIndex));
            predictionIndex++;
            itemInfo.rank = rank;
            itemInfo.cellX = cellX;
            itemInfo.cellY = cellY;
            itemInfo.screenId = rank;
            inflateAndAdd(itemInfo);
        }
    }

    private void inflateAndAdd(ItemInfo itemInfo) {
        View view = mItemInflater.inflateItem(itemInfo);
        if (view != null) {
            addInScreenFromBind(view, itemInfo);
        }
    }

    private void measureAndLayoutRootView() {
        int width = mDp.getDeviceProperties().getWidthPx();
        int height = mDp.getDeviceProperties().getHeightPx();
        mRootView.measure(makeMeasureSpec(width, EXACTLY), makeMeasureSpec(height, EXACTLY));
        mRootView.layout(0, 0, width, height);
    }

    /**
     * Returns the insets of the screen closest to the display given by the context
     */
    private static Rect getInsets(Context context) {
        Display display = context.getDisplay();
        return DisplayController.INSTANCE.get(context).getInfo().supportedBounds.stream()
                .filter(w -> w.rotationHint == display.getRotation())
                .min(comparingDouble(w ->
                        Math.pow(display.getWidth() - w.availableSize.x, 2)
                                + Math.pow(display.getHeight() - w.availableSize.y, 2)))
                .map(w -> new Rect(w.insets))
                .orElse(new Rect());
    }

    /** Root layout for launcher preview that intercepts all touch events. */
    public static class LauncherPreviewLayout extends SimpleDragLayer<LauncherPreviewRenderer> {
        public LauncherPreviewLayout(Context context, AttributeSet attrs) {
            super(context, attrs);
        }

        @Override
        public boolean onInterceptTouchEvent(MotionEvent ev) {
            return true;
        }
    }
}
