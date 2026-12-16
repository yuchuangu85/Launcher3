/*
 * Copyright (C) 2020 The Android Open Source Project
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

import static com.android.quickstep.util.TaskViewSimulatorTest_ModifiedComponentKt.mutatedComponentBuilder;
import static com.android.window.flags.Flags.FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.platform.test.annotations.EnableFlags;
import android.util.ArrayMap;
import android.util.DisplayMetrics;
import android.view.RemoteAnimationTarget;
import android.view.Surface;
import android.view.SurfaceControl;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.dagger.LauncherAppComponent;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.display.LauncherDisplayInfo;
import com.android.launcher3.util.NavigationMode;
import com.android.launcher3.util.RotationUtils;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.TaskKeyUtil;
import com.android.launcher3.util.WindowBounds;
import com.android.launcher3.util.window.CachedDisplayInfo;
import com.android.launcher3.util.window.WindowManagerProxy;
import com.android.quickstep.BaseContainerInterface;
import com.android.quickstep.DesktopFullscreenDrawParams;
import com.android.quickstep.FallbackActivityInterface;
import com.android.quickstep.util.SurfaceTransaction.MockProperties;
import com.android.systemui.shared.recents.model.Task;
import com.android.tools.dagger.mutation.annotations.BindValue;
import com.android.tools.dagger.mutation.annotations.MutatedComponent;
import com.android.wm.shell.shared.split.SplitBounds;

import org.hamcrest.Description;
import org.hamcrest.TypeSafeMatcher;
import org.junit.Assert;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@SmallTest
@RunWith(AndroidJUnit4.class)
@MutatedComponent(target = LauncherAppComponent.class)
public class TaskViewSimulatorTest {

    @Rule public final SandboxApplication app = new SandboxApplication();

    @BindValue public DisplayController mockController = mock(DisplayController.class);

    @Before
    public void setup() {
        app.initDaggerComponent(mutatedComponentBuilder(this));

        LauncherDisplayInfo mockInfo = mock(LauncherDisplayInfo.class);
        when(mockController.getInfo()).thenReturn(mockInfo);
        when(mockController.getInfoForDisplay(anyInt())).thenReturn(mockInfo);
        when(mockInfo.getDeviceType()).thenReturn(0);
    }

    @Test
    public void taskProperlyScaled_portrait_noRotation_sameInsets1() {
        new TaskMatrixVerifier()
                .withLauncherSize(1200, 2450)
                .withDensityDpi(420)
                .withInsets(new Rect(0, 80, 0, 120))
                .verifyNoTransforms();
    }

    @Test
    public void taskProperlyScaled_portrait_noRotation_sameInsets2() {
        new TaskMatrixVerifier()
                .withLauncherSize(1200, 2450)
                .withDensityDpi(420)
                .withInsets(new Rect(55, 80, 55, 120))
                .verifyNoTransforms();
    }

    @Test
    public void taskProperlyScaled_landscape_noRotation_sameInsets1() {
        new TaskMatrixVerifier()
                .withLauncherSize(2450, 1250)
                .withDensityDpi(420)
                .withInsets(new Rect(0, 80, 0, 40))
                .verifyNoTransforms();
    }

    @Test
    public void taskProperlyScaled_landscape_noRotation_sameInsets2() {
        new TaskMatrixVerifier()
                .withLauncherSize(2450, 1250)
                .withDensityDpi(420)
                .withInsets(new Rect(0, 80, 120, 0))
                .verifyNoTransforms();
    }

    @Test
    public void taskProperlyScaled_landscape_noRotation_sameInsets3() {
        new TaskMatrixVerifier()
                .withLauncherSize(2450, 1250)
                .withDensityDpi(420)
                .withInsets(new Rect(55, 80, 55, 120))
                .verifyNoTransforms();
    }

    @Test
    public void taskProperlyScaled_landscape_rotated() {
        new TaskMatrixVerifier()
                .withLauncherSize(1200, 2450)
                .withDensityDpi(420)
                .withInsets(new Rect(0, 80, 0, 120))
                .withAppBounds(
                        new Rect(0, 0, 2450, 1200),
                        new Rect(0, 80, 0, 120),
                        Surface.ROTATION_90)
                .verifyNoTransforms();
    }

    @Test
    public void testOnBuildTargetParams_splitCorners_leftRight_topLeft() {
        verifySplitCornerRadii(/* isLeftRightSplit= */ true, /* isTopLeft= */ true);
    }

    @Test
    public void testOnBuildTargetParams_splitCorners_leftRight_bottomRight() {
        verifySplitCornerRadii(/* isLeftRightSplit= */ true, /* isTopLeft= */ false);
    }

    @Test
    public void testOnBuildTargetParams_splitCorners_topBottom_topLeft() {
        verifySplitCornerRadii(/* isLeftRightSplit= */ false, /* isTopLeft= */ true);
    }

    @Test
    public void testOnBuildTargetParams_splitCorners_topBottom_bottomRight() {
        verifySplitCornerRadii(/* isLeftRightSplit= */ false, /* isTopLeft= */ false);
    }

    private void verifySplitCornerRadii(boolean isLeftRightSplit, boolean isTopLeft) {
        TaskViewSimulator tvs = new TaskViewSimulator(
                app,
                FallbackActivityInterface.INSTANCE.get(app),
                /* isFallback= */ false,
                /* taskId= */ 0);

        Rect topOrLeftBounds;
        Rect bottomOrRightBounds;

        if (isLeftRightSplit) {
            topOrLeftBounds = new Rect(0, 0, 100, 200);
            bottomOrRightBounds = new Rect(110, 0, 200, 200);
        } else {
            topOrLeftBounds = new Rect(0, 0, 200, 100);
            bottomOrRightBounds = new Rect(0, 110, 200, 200);
        }

        SplitBounds splitBounds = new SplitBounds(
                /* leftTopBounds= */ topOrLeftBounds,
                /* rightBottomBounds= */ bottomOrRightBounds,
                /* leftTopTaskId= */ 1,
                /* rightBottomTaskId= */ 2,
                /* snapPosition= */ 0);

        RemoteAnimationTarget target = new RemoteAnimationTarget(
                /* taskId= */ isTopLeft ? 1 : 2,
                /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
                /* leash= */ new SurfaceControl(),
                /* isTranslucent= */ false,
                /* clipRect= */ null,
                /* contentInsets= */ new Rect(),
                /* prefixOrderIndex= */ 0,
                /* position= */ null,
                /* localBounds= */ null,
                /* screenSpaceBounds= */ new Rect(),
                /* windowConfig= */ new android.content.res.Configuration().windowConfiguration,
                /* isNotInRecents= */ false,
                /* startLeash= */ null,
                /* startBounds= */ null,
                /* taskInfo= */ new android.app.ActivityManager.RunningTaskInfo(),
                /* allowEnterPip= */ false);

        tvs.setPreview(target, splitBounds, /* task= */ null);

        MockProperties properties = new SurfaceTransaction().new MockProperties();
        TransformParams params = new TransformParams();

        tvs.onBuildTargetParams(properties, target, params);

        float windowRadius = tvs.getCurrentCornerRadius();
        float dividerRadius = tvs.getCurrentDividerInnerCornerRadius();

        float expectedTl = isTopLeft ? windowRadius : dividerRadius;
        float expectedBr = isTopLeft ? dividerRadius : windowRadius;
        float expectedTr = isLeftRightSplit == isTopLeft ? dividerRadius : windowRadius;
        float expectedBl = isLeftRightSplit != isTopLeft ? dividerRadius : windowRadius;

        assertThat(properties.cornerRadiusTl).isWithin(0.01f).of(expectedTl);
        assertThat(properties.cornerRadiusTr).isWithin(0.01f).of(expectedTr);
        assertThat(properties.cornerRadiusBl).isWithin(0.01f).of(expectedBl);
        assertThat(properties.cornerRadiusBr).isWithin(0.01f).of(expectedBr);
    }

    @Test
    public void testOnBuildTargetParams_nonSplitCorners() {
        TaskViewSimulator tvs = new TaskViewSimulator(
                app,
                FallbackActivityInterface.INSTANCE.get(app),
                /* isFallback= */ false,
                /* taskId= */ 0);

        RemoteAnimationTarget target = new RemoteAnimationTarget(
                /* taskId= */ 1,
                /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
                /* leash= */ new SurfaceControl(),
                /* isTranslucent= */ false,
                /* clipRect= */ null,
                /* contentInsets= */ new Rect(),
                /* prefixOrderIndex= */ 0,
                /* position= */ null,
                /* localBounds= */ null,
                /* screenSpaceBounds= */ new Rect(),
                /* windowConfig= */ new android.content.res.Configuration().windowConfiguration,
                /* isNotInRecents= */ false,
                /* startLeash= */ null,
                /* startBounds= */ null,
                /* taskInfo= */ new android.app.ActivityManager.RunningTaskInfo(),
                /* allowEnterPip= */ false);

        MockProperties properties = new SurfaceTransaction().new MockProperties();
        TransformParams params = new TransformParams();

        tvs.onBuildTargetParams(properties, target, params);

        float windowRadius = tvs.getCurrentCornerRadius();

        assertThat(properties.cornerRadiusTl).isWithin(0.01f).of(windowRadius);
        assertThat(properties.cornerRadiusTr).isWithin(0.01f).of(windowRadius);
        assertThat(properties.cornerRadiusBl).isWithin(0.01f).of(windowRadius);
        assertThat(properties.cornerRadiusBr).isWithin(0.01f).of(windowRadius);
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void testDesktopTaskCornerRadius_fromTask() {
        final Point displaySize = new Point(1200, 2450);
        final Rect appBounds = new Rect(0, 0, displaySize.x, displaySize.y);
        final WindowBounds windowBounds = new WindowBounds(appBounds, new Rect());

        final BaseContainerInterface mockSizeStrategy = mock(BaseContainerInterface.class);
        doAnswer(invocation -> {
            Rect outRect = invocation.getArgument(2);
            outRect.set(0, 0, displaySize.x, displaySize.y);
            return null;
        }).when(mockSizeStrategy).calculateTaskSize(any(), any(), any(), any());

        final TaskViewSimulator tvs = new TaskViewSimulatorBuilder()
                .setDisplaySize(displaySize)
                .setDisplayBoundsCache(Collections.singletonList(windowBounds))
                .setSizeStrategy(mockSizeStrategy)
                .setIsDesktop(/* isDesktop = */ true)
                .build();

        final float windowCornerRadius = 50f;
        final Task task = new Task(TaskKeyUtil.createTaskKey(1));
        task.cornerRadius = windowCornerRadius;

        final RemoteAnimationTarget target = new RemoteAnimationTarget(
                /* taskId= */ 1,
                /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
                /* leash= */ new SurfaceControl(),
                /* isTranslucent= */ false,
                /* clipRect= */ null,
                /* contentInsets= */ new Rect(),
                /* prefixOrderIndex= */ 0,
                /* position= */ null,
                /* localBounds= */ null,
                /* screenSpaceBounds= */ new Rect(0, 0, 1200, 2450),
                /* windowConfig= */ new android.content.res.Configuration().windowConfiguration,
                /* isNotInRecents= */ false,
                /* startLeash= */ null,
                /* startBounds= */ null,
                /* taskInfo= */ new android.app.ActivityManager.RunningTaskInfo(),
                /* allowEnterPip= */ false);

        tvs.setPreview(target, /* splitInfo= */ null, task);

        // Verify corner radius when progress is 1
        tvs.fullScreenProgress.value = 1f;
        tvs.recentsViewScale.value = 1f;
        tvs.apply(new TransformParams());
        assertThat(tvs.getCurrentCornerRadius()).isWithin(0.01f).of(windowCornerRadius);

        // Verify corner radius when progress is 0
        tvs.fullScreenProgress.value = 0f;
        tvs.apply(new TransformParams());
        final float expectedDesktopRadius =
                DesktopFullscreenDrawParams.Companion.computeCornerRadius(app);
        assertThat(tvs.getCurrentCornerRadius()).isWithin(0.01f).of(expectedDesktopRadius);
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void testDesktopTaskCornerRadius_fromRemoteAnimationTarget() {
        final Point displaySize = new Point(1200, 2450);
        final Rect appBounds = new Rect(0, 0, displaySize.x, displaySize.y);
        final WindowBounds windowBounds = new WindowBounds(appBounds, new Rect());

        final BaseContainerInterface mockSizeStrategy = mock(BaseContainerInterface.class);
        doAnswer(invocation -> {
            Rect outRect = invocation.getArgument(2);
            outRect.set(0, 0, displaySize.x, displaySize.y);
            return null;
        }).when(mockSizeStrategy).calculateTaskSize(any(), any(), any(), any());

        final TaskViewSimulator tvs = new TaskViewSimulatorBuilder()
                .setDisplaySize(displaySize)
                .setDisplayBoundsCache(Collections.singletonList(windowBounds))
                .setSizeStrategy(mockSizeStrategy)
                .setIsDesktop(/* isDesktop = */ true)
                .build();

        final float windowCornerRadius = 50f;
        final RemoteAnimationTarget target = new RemoteAnimationTarget(
                /* taskId= */ 1,
                /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
                /* leash= */ new SurfaceControl(),
                /* isTranslucent= */ false,
                /* clipRect= */ null,
                /* contentInsets= */ new Rect(),
                /* prefixOrderIndex= */ 0,
                /* position= */ null,
                /* localBounds= */ null,
                /* screenSpaceBounds= */ new Rect(0, 0, 1200, 2450),
                /* windowConfig= */ new android.content.res.Configuration().windowConfiguration,
                /* isNotInRecents= */ false,
                /* startLeash= */ null,
                /* startBounds= */ null,
                /* taskInfo= */ new android.app.ActivityManager.RunningTaskInfo(),
                /* allowEnterPip= */ false);
        target.cornerRadius = windowCornerRadius;

        tvs.setPreview(target, /* splitInfo= */ null, /* task= */ null);

        // Verify corner radius when progress is 1
        tvs.fullScreenProgress.value = 1f;
        tvs.recentsViewScale.value = 1f;
        tvs.apply(new TransformParams());
        assertThat(tvs.getCurrentCornerRadius()).isWithin(0.01f).of(windowCornerRadius);

        // Verify corner radius when progress is 0
        tvs.fullScreenProgress.value = 0f;
        tvs.apply(new TransformParams());
        final float expectedDesktopRadius =
                DesktopFullscreenDrawParams.Companion.computeCornerRadius(app);
        assertThat(tvs.getCurrentCornerRadius()).isWithin(0.01f).of(expectedDesktopRadius);
    }

    private class TaskViewSimulatorBuilder {
        private final Point mDisplaySize = new Point();
        private @Surface.Rotation int mRotation = Surface.ROTATION_0;
        private final Rect mDisplayInsets = new Rect();
        private List<WindowBounds> mDisplayBoundsCache = Collections.emptyList();
        private int mDensityDpi = DisplayMetrics.DENSITY_DEFAULT;
        private BaseContainerInterface mSizeStrategy = FallbackActivityInterface.INSTANCE.get(app);
        private final Rect mAppBounds = new Rect();
        private boolean mIsDesktop;

        private TaskViewSimulatorBuilder() {}

        private TaskViewSimulatorBuilder setDisplaySize(Point displaySize) {
            mDisplaySize.set(displaySize);
            if (mAppBounds.isEmpty()) {
                mAppBounds.set(/* left= */ 0, /* top= */ 0, /* right= */ displaySize.x,
                        /* bottom= */ displaySize.y);
            }
            return this;
        }

        private TaskViewSimulatorBuilder setRotation(@Surface.Rotation int rotation) {
            mRotation = rotation;
            return this;
        }

        private TaskViewSimulatorBuilder setDisplayInsets(Rect displayInsets) {
            mDisplayInsets.set(displayInsets);
            return this;
        }

        private TaskViewSimulatorBuilder setDisplayBoundsCache(
                List<WindowBounds> displayBoundsCache) {
            mDisplayBoundsCache = displayBoundsCache;
            return this;
        }

        private TaskViewSimulatorBuilder setDensityDpi(int densityDpi) {
            mDensityDpi = densityDpi;
            return this;
        }

        private TaskViewSimulatorBuilder setSizeStrategy(BaseContainerInterface sizeStrategy) {
            mSizeStrategy = sizeStrategy;
            return this;
        }

        private TaskViewSimulatorBuilder setIsDesktop(boolean isDesktop) {
            mIsDesktop = isDesktop;
            return this;
        }

        private TaskViewSimulatorBuilder setAppBounds(Rect appBounds) {
            mAppBounds.set(appBounds);
            return this;
        }

        private TaskViewSimulator build() {
            final CachedDisplayInfo cdi = new CachedDisplayInfo(mDisplaySize, mRotation);
            final WindowBounds windowBounds = new WindowBounds(
                    new Rect(0, 0, mDisplaySize.x, mDisplaySize.y), mDisplayInsets);

            final WindowManagerProxy wmProxy = mock(WindowManagerProxy.class);
            doReturn(cdi).when(wmProxy).getDisplayInfo(any());
            doReturn(windowBounds).when(wmProxy).getRealBounds(any(), any());
            doReturn(NavigationMode.NO_BUTTON).when(wmProxy).getNavigationMode(any());

            final Configuration configuration = new Configuration();
            configuration.densityDpi = mDensityDpi;
            final Context configurationContext = app.createConfigurationContext(configuration);

            final ArrayMap<CachedDisplayInfo, List<WindowBounds>> perDisplayBoundsCache =
                    new ArrayMap<>();
            perDisplayBoundsCache.put(cdi.normalize(wmProxy), mDisplayBoundsCache);

            final LauncherDisplayInfo info = new LauncherDisplayInfo(configurationContext, wmProxy,
                    perDisplayBoundsCache, mDensityDpi);
            when(mockController.getInfo()).thenReturn(info);
            when(mockController.getInfoForDisplay(anyInt())).thenReturn(info);

            final TaskViewSimulator tvs = new TaskViewSimulator(
                    app,
                    mSizeStrategy,
                    mIsDesktop,
                    /* desktopTaskIndex= */ 0);

            final DeviceProfile dp = InvariantDeviceProfile.INSTANCE.get(app)
                    .getBestMatch(mAppBounds.width(), mAppBounds.height(), mRotation);
            tvs.setDp(dp);
            return tvs;
        }
    }

    private class TaskMatrixVerifier extends TransformParams {

        private Point mDisplaySize = new Point();
        private int mDensityDpi = DisplayMetrics.DENSITY_DEFAULT;
        private Rect mDisplayInsets = new Rect();
        private Rect mAppBounds = new Rect();
        private Rect mLauncherInsets = new Rect();

        private Rect mAppInsets;

        private int mAppRotation = -1;

        TaskMatrixVerifier withLauncherSize(int width, int height) {
            mDisplaySize.set(width, height);
            if (mAppBounds.isEmpty()) {
                mAppBounds.set(0, 0, width, height);
            }
            return this;
        }

        TaskMatrixVerifier withDensityDpi(int densityDpi) {
            mDensityDpi = densityDpi;
            return this;
        }

        TaskMatrixVerifier withInsets(Rect insets) {
            mDisplayInsets.set(insets);
            mLauncherInsets.set(insets);
            return this;
        }

        TaskMatrixVerifier withAppBounds(Rect bounds, Rect insets, int appRotation) {
            mAppBounds.set(bounds);
            mAppInsets = insets;
            mAppRotation = appRotation;
            return this;
        }

        void verifyNoTransforms() {
            int rotation = mDisplaySize.x > mDisplaySize.y
                    ? Surface.ROTATION_90 : Surface.ROTATION_0;
            WindowBounds wm = new WindowBounds(
                    new Rect(0, 0, mDisplaySize.x, mDisplaySize.y),
                    mDisplayInsets);
            List<WindowBounds> allBounds = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) {
                Rect boundsR = new Rect(wm.bounds);
                Rect insetsR = new Rect(wm.insets);

                RotationUtils.rotateRect(insetsR, RotationUtils.deltaRotation(rotation, i));
                RotationUtils.rotateRect(boundsR, RotationUtils.deltaRotation(rotation, i));
                boundsR.set(0, 0, Math.abs(boundsR.width()), Math.abs(boundsR.height()));
                allBounds.add(new WindowBounds(boundsR, insetsR));
            }

            final TaskViewSimulator tvs = new TaskViewSimulatorBuilder()
                    .setDisplaySize(mDisplaySize)
                    .setRotation(rotation)
                    .setDisplayInsets(mDisplayInsets)
                    .setDisplayBoundsCache(allBounds)
                    .setDensityDpi(mDensityDpi)
                    .setAppBounds(mAppBounds)
                    .build();

            if (mAppRotation < 0) {
                mAppRotation = rotation;
            }

            tvs.getOrientationState().update(rotation, mAppRotation);
            if (mAppInsets == null) {
                mAppInsets = new Rect(mLauncherInsets);
            }
            tvs.setPreviewBounds(mAppBounds, mAppInsets);

            tvs.fullScreenProgress.value = 1;
            tvs.recentsViewScale.value = tvs.getFullScreenScale();
            tvs.apply(this);
        }

        @Override
        public SurfaceTransaction createSurfaceParams(BuilderProxy proxy) {
            RecordingSurfaceTransaction transaction = new RecordingSurfaceTransaction();
            proxy.onBuildTargetParams(
                    transaction.mockProperties, mock(RemoteAnimationTarget.class), this);
            return transaction;
        }

        @Override
        public void applySurfaceParams(SurfaceTransaction params) {
            Assert.assertTrue(params instanceof RecordingSurfaceTransaction);
            MockProperties p = ((RecordingSurfaceTransaction) params).mockProperties;

            // Verify that the task position remains the same
            RectF newAppBounds = new RectF(mAppBounds);
            p.matrix.mapRect(newAppBounds);
            Assert.assertThat(newAppBounds, new AlmostSame(mAppBounds));

            System.err.println("Bounds mapped: " + mAppBounds + " => " + newAppBounds);
        }
    }

    private static class AlmostSame extends TypeSafeMatcher<RectF>  {

        // Allow .1% error margin to account for float to int conversions
        private final float mErrorFactor = .001f;
        private final Rect mExpected;

        AlmostSame(Rect expected) {
            mExpected = expected;
        }

        @Override
        protected boolean matchesSafely(RectF item) {
            float errorWidth = mErrorFactor * mExpected.width();
            float errorHeight = mErrorFactor * mExpected.height();
            return Math.abs(item.left - mExpected.left) < errorWidth
                    && Math.abs(item.top - mExpected.top) < errorHeight
                    && Math.abs(item.right - mExpected.right) < errorWidth
                    && Math.abs(item.bottom - mExpected.bottom) < errorHeight;
        }

        @Override
        public void describeTo(Description description) {
            description.appendValue(mExpected);
        }
    }
}
