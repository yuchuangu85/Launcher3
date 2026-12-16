/*
 * Copyright (C) 2026 The Android Open Source Project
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

package com.android.quickstep.views;

import static com.android.quickstep.TaskViewTestDIHelpers.mockRecentsModel;
import static com.android.window.flags.Flags.FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS;

import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Rect;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.MotionEvent;

import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;

import com.android.launcher3.util.SandboxContext;
import com.android.quickstep.DaggerTaskViewTestComponent;
import com.android.quickstep.FullscreenDrawParams;
import com.android.quickstep.TaskOverlayFactory;
import com.android.quickstep.TaskViewUtils;
import com.android.quickstep.task.thumbnail.TaskContentView;
import com.android.quickstep.util.BorderAnimator;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.Collections;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class TaskViewTest {
    private static final float RECENTS_VIEW_SCALE = 0.5f;
    private static final float TASK_VIEW_SCALE = 0.75f;

    private final SandboxContext mApp =
            new SandboxContext(InstrumentationRegistry.getInstrumentation().getTargetContext());

    @Rule
    public MockitoRule mockitoRule = MockitoJUnit.rule();
    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Mock
    private BorderAnimator mHoverAnimator;
    @Mock
    private BorderAnimator mFocusAnimator;
    @Mock
    private TaskContainer mTaskContainer;
    @Mock
    private TaskContentView mTaskContentView;
    @Mock
    private RecentsView<?, ?> mRecentsView;
    @Mock
    private FullscreenDrawParams mThumbnailFullscreenParams;
    @Mock
    private TaskViewUtils mTaskViewUtils;

    private TestTaskView mTaskView;

    @Before
    public void setup() {
        mApp.initDaggerComponent(
                DaggerTaskViewTestComponent.builder().bindRecentsModel(mockRecentsModel()));
        mTaskView = new TestTaskView(mApp, mFocusAnimator, mHoverAnimator,
                mThumbnailFullscreenParams, mTaskViewUtils);
        doReturn(mTaskContentView).when(mTaskContainer).getTaskContentView();
        mTaskView.setTaskContainers(Collections.singletonList(mTaskContainer));
        mTaskView.setRecentsView(mRecentsView);

        doReturn(RECENTS_VIEW_SCALE).when(mRecentsView).getScaleX();
    }

    @Test
    public void notShowBorderOnBorderDisabled() {
        presetBorderStatus(/* enabled= */ true);
        mTaskView.setBorderEnabled(/* enabled= */ false);
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, 0.0f, 0.0f, 0);
        mTaskView.onHoverEvent(MotionEvent.obtain(event));
        verify(mHoverAnimator, never()).setBorderVisibility(/* visible= */ true, /* animated= */
                false);

        mTaskView.onFocusChanged(false, 0, new Rect());
        verify(mFocusAnimator, never()).setBorderVisibility(/* visible= */ true, /* animated= */
                false);

        verify(mTaskContentView).setBorderEnabled(eq(false));
    }

    @Test
    public void showBorderOnBorderEnabled() {
        presetBorderStatus(/* enabled= */ false);
        mTaskView.setBorderEnabled(/* enabled= */ true);
        verify(mHoverAnimator, times(1)).setBorderVisibility(/* visible= */ true, /* animated= */
                false);
        verify(mFocusAnimator, times(1)).setBorderVisibility(/* visible= */ true, /* animated= */
                false);

        verify(mTaskContentView).setBorderEnabled(eq(true));
    }

    @Test
    public void hideBorderOnBorderDisabled() {
        presetBorderStatus(/* enabled= */ true);
        mTaskView.setBorderEnabled(/* enabled= */ false);
        verify(mHoverAnimator, times(1)).setBorderVisibility(/* visible= */ false, /* animated= */
                false);
        verify(mFocusAnimator, times(1)).setBorderVisibility(/* visible= */ false, /* animated= */
                false);
    }

    @Test
    public void notTriggerAnimatorWhenEnableStatusUnchanged() {
        presetBorderStatus(/* enabled= */ false);
        // Border is disabled by default, no animator is triggered after it is disabled again
        mTaskView.setBorderEnabled(/* enabled= */ false);
        verify(mHoverAnimator, never()).setBorderVisibility(/* visible= */
                anyBoolean(), /* animated= */ anyBoolean());
        verify(mFocusAnimator, never()).setBorderVisibility(/* visible= */
                anyBoolean(), /* animated= */ anyBoolean());
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void setFullscreenProgress_updatesTaskContainers() {
        final FullscreenDrawParams fullscreenDrawParams = mock(FullscreenDrawParams.class);

        final float cornerRadius = 22f;
        doReturn(cornerRadius).when(fullscreenDrawParams).getCurrentCornerRadius();

        doReturn(fullscreenDrawParams).when(mTaskContainer).getFullscreenDrawParams();

        final TaskOverlayFactory.TaskOverlay<?> overlay =
                mock(TaskOverlayFactory.TaskOverlay.class);
        doReturn(overlay).when(mTaskContainer).getOverlay();

        final IconAppChipView icon = mock(IconAppChipView.class);
        doReturn(icon).when(mTaskContainer).getIconView();

        final float fullscreenProgress = 0.25f;
        mTaskView.setFullscreenProgress(fullscreenProgress);

        verify(fullscreenDrawParams)
                .setProgress(fullscreenProgress, RECENTS_VIEW_SCALE, TASK_VIEW_SCALE);
        verify(mTaskContentView).setCornerRadius(cornerRadius);
        verify(overlay).setFullscreenParams(fullscreenDrawParams);
    }

    @Test
    @DisableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void setFullscreenProgress_updatesThumbnailFullscreenParams_rectMaximizedWindowsOff() {
        final float cornerRadius = 22f;
        doReturn(cornerRadius).when(mThumbnailFullscreenParams).getCurrentCornerRadius();

        final TaskOverlayFactory.TaskOverlay<?> overlay =
                mock(TaskOverlayFactory.TaskOverlay.class);
        doReturn(overlay).when(mTaskContainer).getOverlay();

        final IconAppChipView icon = mock(IconAppChipView.class);
        doReturn(icon).when(mTaskContainer).getIconView();

        final float fullscreenProgress = 0.25f;
        mTaskView.setFullscreenProgress(fullscreenProgress);

        verify(mThumbnailFullscreenParams)
                .setProgress(fullscreenProgress, RECENTS_VIEW_SCALE, TASK_VIEW_SCALE);
        verify(mTaskContentView).setCornerRadius(cornerRadius);
        verify(overlay).setFullscreenParams(mThumbnailFullscreenParams);
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void onConfigurationChanged_updatesTaskContainers() {
        final FullscreenDrawParams fullscreenDrawParams = mock(FullscreenDrawParams.class);

        doReturn(fullscreenDrawParams).when(mTaskContainer).getFullscreenDrawParams();

        mTaskView.dispatchConfigurationChanged(new Configuration());

        verify(fullscreenDrawParams).updateCornerRadius(mApp);
    }

    @Test
    @DisableFlags(FLAG_ENABLE_RECT_MAXIMIZED_WINDOWS)
    public void onConfigurationChanged_updatesThumbnailFullscreenParams_rectMaximizedWindowsOff() {
        mTaskView.dispatchConfigurationChanged(new Configuration());

        verify(mThumbnailFullscreenParams).updateCornerRadius(mApp);
    }

    private void presetBorderStatus(boolean enabled) {
        // Make the task view focused and hovered
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, 0.0f, 0.0f, 0);
        mTaskView.onHoverEvent(MotionEvent.obtain(event));
        mTaskView.setFocusableInTouchMode(true);
        mTaskView.requestFocus();
        mTaskView.setBorderEnabled(/* enabled= */ enabled);
        InstrumentationRegistry.getInstrumentation().waitForIdleSync();
        // Reset invocation count after presetting status
        reset(mHoverAnimator);
        reset(mFocusAnimator);
    }

    @Test
    public void notShowBorderByDefault() {
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_HOVER_ENTER, 0.0f, 0.0f, 0);
        mTaskView.onHoverEvent(MotionEvent.obtain(event));
        verify(mHoverAnimator, never()).setBorderVisibility(/* visible= */
                anyBoolean(), /* animated= */ anyBoolean());
        mTaskView.onFocusChanged(true, 0, new Rect());
        verify(mHoverAnimator, never()).setBorderVisibility(/* visible= */
                anyBoolean(), /* animated= */ anyBoolean());
    }

    private static class TestTaskView extends TaskView {
        private TestTaskView(Context context, BorderAnimator focusAnimator,
                BorderAnimator hoverAnimator, FullscreenDrawParams thumbnailParams,
                TaskViewUtils taskViewUtils) {
            super(context, /* attrs= */ null, /* defStyleAtt= */ 0, /* defStyleRes= */ 0,
                    focusAnimator, hoverAnimator, TaskViewType.SINGLE, thumbnailParams);
            this.taskViewUtils = taskViewUtils;
        }

        private void setRecentsView(RecentsView<?, ?> recentsView) {
            mParent = recentsView;
        }

        @Override
        public float getScaleX() {
            return TASK_VIEW_SCALE;
        }
    }
}
