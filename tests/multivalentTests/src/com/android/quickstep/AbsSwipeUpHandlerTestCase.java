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

package com.android.quickstep;

import static android.view.Display.DEFAULT_DISPLAY;

import static com.android.launcher3.BaseActivity.EVENT_DESTROYED;
import static com.android.launcher3.PagedView.INVALID_PAGE;
import static com.android.launcher3.statehandlers.DesktopVisibilityController.INACTIVE_DESK_ID;
import static com.android.launcher3.util.rule.TestStabilityRule.LOCAL;
import static com.android.quickstep.AbsSwipeUpHandler.STATE_GESTURE_CANCELLED;
import static com.android.quickstep.AbsSwipeUpHandler.STATE_HANDLER_INVALIDATED;
import static com.android.quickstep.AbsSwipeUpHandler.STATE_LAUNCHER_PRESENT;
import static com.android.quickstep.GestureState.GestureEndTarget.NEW_TASK;
import static com.android.quickstep.GestureState.GestureEndTarget.RECENTS;
import static com.android.window.flags.Flags.FLAG_GESTURE_NAV_FLING_TO_RECENTS;
import static com.android.wm.shell.shared.ShellSharedConstants.KEY_EXTRA_SHELL_CAN_HAND_OFF_ANIMATION;
import static com.android.wm.shell.shared.split.SplitBounds.KEY_EXTRA_SPLIT_BOUNDS;
import static com.android.wm.shell.shared.split.SplitScreenConstants.SNAP_TO_2_50_50;

import static com.google.common.truth.Truth.assertThat;

import static junit.framework.Assert.assertNotNull;
import static junit.framework.TestCase.assertEquals;
import static junit.framework.TestCase.assertFalse;
import static junit.framework.TestCase.assertNull;
import static junit.framework.TestCase.assertTrue;

import static kotlin.collections.CollectionsKt.map;
import static kotlin.collections.CollectionsKt.toIntArray;
import static kotlin.collections.CollectionsKt.toSet;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import android.animation.AnimatorSet;
import android.animation.ValueAnimator;
import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.PointF;
import android.graphics.Rect;
import android.os.Bundle;
import android.platform.test.annotations.DisableFlags;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.RemoteAnimationTarget;
import android.view.SurfaceControl;
import android.view.ViewTreeObserver;
import android.widget.OverScroller;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.UiThread;

import com.android.app.displaylib.fakes.FakePerDisplayRepository;
import com.android.launcher3.DeviceProfile;
import com.android.launcher3.Flags;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.LauncherRootView;
import com.android.launcher3.anim.AnimationSuccessListener;
import com.android.launcher3.anim.AnimatorPlaybackController;
import com.android.launcher3.display.DisplayController;
import com.android.launcher3.dragndrop.DragLayer;
import com.android.launcher3.statemanager.BaseState;
import com.android.launcher3.statemanager.StateManager;
import com.android.launcher3.statemanager.StatefulContainer;
import com.android.launcher3.util.Executors;
import com.android.launcher3.util.ImmediateAnimator;
import com.android.launcher3.util.MSDLPlayerWrapper;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.SystemUiController;
import com.android.launcher3.util.TaskKeyUtil;
import com.android.launcher3.util.ThreadedAnimator;
import com.android.launcher3.util.WindowBounds;
import com.android.launcher3.util.rule.TestStabilityRule;
import com.android.launcher3.util.rule.TestStabilityRule.DesktopStability;
import com.android.quickstep.fallback.RecentsStateUtilsKt;
import com.android.quickstep.orientation.RecentsPagedOrientationHandler;
import com.android.quickstep.util.ActiveGestureLog;
import com.android.quickstep.util.ContextInitListener;
import com.android.quickstep.util.GroupTask;
import com.android.quickstep.util.MotionPauseDetector;
import com.android.quickstep.util.RecentsOrientedState;
import com.android.quickstep.util.SingleTask;
import com.android.quickstep.views.RecentsView;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.quickstep.views.RecentsViewUtils;
import com.android.quickstep.views.TaskView;
import com.android.systemui.shared.recents.model.Task;
import com.android.systemui.shared.system.InputConsumerController;
import com.android.wm.shell.shared.split.SplitBounds;

import com.google.android.msdl.data.model.MSDLToken;

import kotlin.Unit;
import kotlin.jvm.functions.Function1;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;

public abstract class AbsSwipeUpHandlerTestCase<
        STATE_TYPE extends BaseState<STATE_TYPE>,
        RECENTS_CONTAINER extends Context & RecentsViewContainer & StatefulContainer<STATE_TYPE>,
        RECENTS_VIEW extends RecentsView<RECENTS_CONTAINER, STATE_TYPE>,
        SWIPE_HANDLER extends AbsSwipeUpHandler<RECENTS_CONTAINER, RECENTS_VIEW, STATE_TYPE>,
        CONTAINER_INTERFACE extends BaseContainerInterface<STATE_TYPE, RECENTS_CONTAINER>> {

    @Rule
    public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule
    public final TestStabilityRule mTestStabilityRule = new TestStabilityRule();

    @Rule
    public final SandboxApplication mContext = new SandboxApplication();

    protected int mDisplayId = DEFAULT_DISPLAY;

    protected final InputConsumerController mInputConsumerController =
            InputConsumerController.getRecentsAnimationInputConsumer();
    protected final ActivityManager.RunningTaskInfo mRunningTaskInfo =
            new ActivityManager.RunningTaskInfo();

    protected final RemoteAnimationTarget mRemoteAnimationTarget = new RemoteAnimationTarget(
            /* taskId= */ 0,
            /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
            /* leash= */ new SurfaceControl(),
            /* isTranslucent= */ false,
            /* clipRect= */ null,
            /* contentInsets= */ null,
            /* prefixOrderIndex= */ 0,
            /* position= */ null,
            /* localBounds= */ null,
            /* screenSpaceBounds= */ null,
            new Configuration().windowConfiguration,
            /* isNotInRecents= */ false,
            /* startLeash= */ null,
            /* startBounds= */ null,
            /* taskInfo= */ mRunningTaskInfo,
            /* allowEnterPip= */ false);

    protected final RemoteAnimationTarget mRemoteAnimationLeftTop = new RemoteAnimationTarget(
            /* taskId= */ 1,
            /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
            /* leash= */ new SurfaceControl(),
            /* isTranslucent= */ false,
            /* clipRect= */ null,
            /* contentInsets= */ null,
            /* prefixOrderIndex= */ 0,
            /* position= */ null,
            /* localBounds= */ null,
            /* screenSpaceBounds= */ null,
            new Configuration().windowConfiguration,
            /* isNotInRecents= */ false,
            /* startLeash= */ null,
            /* startBounds= */ null,
            /* taskInfo= */ mRunningTaskInfo,
            /* allowEnterPip= */ false);

    protected final RemoteAnimationTarget mRemoteAnimationRightBottom = new RemoteAnimationTarget(
            /* taskId= */ 2,
            /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
            /* leash= */ new SurfaceControl(),
            /* isTranslucent= */ false,
            /* clipRect= */ null,
            /* contentInsets= */ null,
            /* prefixOrderIndex= */ 0,
            /* position= */ null,
            /* localBounds= */ null,
            /* screenSpaceBounds= */ null,
            new Configuration().windowConfiguration,
            /* isNotInRecents= */ false,
            /* startLeash= */ null,
            /* startBounds= */ null,
            /* taskInfo= */ mRunningTaskInfo,
            /* allowEnterPip= */ false);

    protected RecentsAnimationTargets mRecentsAnimationTargets;
    protected TaskAnimationManager mTaskAnimationManager;
    protected StateManager<STATE_TYPE, RECENTS_CONTAINER> mStateManager;
    protected GroupTask mCurrentPageTasks = new SingleTask(new Task(TaskKeyUtil.createTaskKey(0)));
    protected GroupTask mNextPageTasks = new SingleTask(new Task(TaskKeyUtil.createTaskKey(1)));

    @Mock protected CONTAINER_INTERFACE mActivityInterface;
    @Mock protected ContextInitListener<?> mContextInitListener;
    @Mock protected RecentsAnimationController mRecentsAnimationController;
    @Mock protected STATE_TYPE mState;
    @Mock protected ViewTreeObserver mViewTreeObserver;
    @Mock protected DragLayer mDragLayer;
    @Mock protected LauncherRootView mRootView;
    @Mock protected SystemUiController mSystemUiController;
    @Mock protected GestureState mGestureState;
    @Mock protected MSDLPlayerWrapper mMSDLPlayerWrapper;
    @Mock protected RecentsAnimationDeviceState mDeviceState;
    @Mock protected RotationTouchHelper mRotationTouchHelper;
    @Mock protected StateManager.AtomicAnimationFactory<STATE_TYPE> mAtomicAnimationFactory;
    @Mock protected TaskView mCurrentPageTaskView;
    @Mock protected TaskView mNextPageTaskView;
    @Mock protected BaseContainerInterface.AnimationFactory mAnimationFactory;
    @Mock protected TaskViewUtils mTaskViewUtils;

    @Before
    public void setUpAnimationTargets() {
        Bundle extras = new Bundle();
        extras.putBoolean(KEY_EXTRA_SHELL_CAN_HAND_OFF_ANIMATION, true);
        extras.putParcelable(KEY_EXTRA_SPLIT_BOUNDS, new SplitBounds(
                /* leftTopBounds = */ new Rect(),
                /* rightBottomBounds = */ new Rect(),
                /* leftTopTaskId = */ mRemoteAnimationLeftTop.taskId,
                /* rightBottomTaskId = */ mRemoteAnimationRightBottom.taskId,
                /* snapPosition = */ SNAP_TO_2_50_50));
        mRecentsAnimationTargets = new RecentsAnimationTargets(
                new RemoteAnimationTarget[] {mRemoteAnimationLeftTop},
                new RemoteAnimationTarget[] {mRemoteAnimationRightBottom},
                new RemoteAnimationTarget[] {mRemoteAnimationTarget},
                /* homeContentInsets= */ new Rect(),
                extras);
    }

    @Before
    public void setUpRunningTaskInfo() {
        mRunningTaskInfo.baseIntent = new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        mRunningTaskInfo.baseIntent.setComponent(new ComponentName("test.package", "test.class"));
    }

    @Before
    public void setUpGestureState() {
        when(mGestureState.getRunningTask()).thenReturn(getTaskInfo());
        when(mGestureState.getLastAppearedTaskIds()).thenReturn(new int[0]);
        when(mGestureState.getLastStartedTasks()).thenReturn(mNextPageTasks);
        when(mGestureState.getRunningTaskIds(anyBoolean())).thenReturn(
                toTaskIdArray(mCurrentPageTasks));
        when(mGestureState.getHomeIntent()).thenReturn(new Intent(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_HOME)
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .setComponent(new ComponentName("test.home", "test.home.Class")));
        doReturn(mActivityInterface).when(mGestureState).getContainerInterface();
        when(mGestureState.getDisplayId()).thenAnswer(invocation -> mDisplayId);
        when(mGestureState.getPreviouslyAppearedTaskIds()).thenReturn(Set.of(0));
        when(mGestureState.isTargetLastStarted(any())).then(
                invocation -> invocation.getArgument(0, RemoteAnimationTarget.class).taskId
                        == mRemoteAnimationTarget.taskId);
        doAnswer(invocation -> {
            GestureState.GestureEndTarget target = invocation.getArgument(0);
            when(mGestureState.getEndTarget()).thenReturn(target);
            return null;
        }).when(mGestureState).setEndTarget(any(), anyBoolean());
    }

    @Before
    public void setupTaskViews() {
        when(mCurrentPageTaskView.getTaskIds()).thenReturn(toTaskIdArray(mCurrentPageTasks));
        when(mCurrentPageTaskView.getTaskIdSet()).thenReturn(toTaskIdSet(mCurrentPageTasks));
        when(mCurrentPageTaskView.getTaskViewId()).thenReturn(0);
        when(mNextPageTaskView.getTaskIds()).thenReturn(toTaskIdArray(mNextPageTasks));
        when(mNextPageTaskView.getTaskIdSet()).thenReturn(toTaskIdSet(mNextPageTasks));
        when(mNextPageTaskView.getTaskViewId()).thenReturn(1);
        when(mTaskViewUtils.extractTargetsAndStates(any(), anyLong(), any())).thenCallRealMethod();
        when(mTaskViewUtils.isLaunchingHome(any())).thenReturn(false);
    }

    @Before
    public void setUpRecentsView() {
        RECENTS_VIEW recentsView = getRecentsView();
        when(recentsView.getViewTreeObserver()).thenReturn(mViewTreeObserver);
        doAnswer(answer -> {
            runOnMainSync(() -> answer.<Runnable>getArgument(0).run());
            return this;
        }).when(recentsView).runOnPageScrollsInitialized(any());
        when(recentsView.getCurrentPage()).thenReturn(0);
        when(recentsView.getNextPage()).thenReturn(1);
        when(recentsView.getRunningTaskView()).thenReturn(mCurrentPageTaskView);
        when(recentsView.getCurrentPageTaskView()).thenReturn(mCurrentPageTaskView);
        when(recentsView.getNextPageTaskView()).thenReturn(mNextPageTaskView);
        when(recentsView.getTaskViewAt(anyInt())).thenAnswer(
                invocation -> switch ((int) invocation.getArgument(0)) {
                    case 0 -> mCurrentPageTaskView;
                    case 1 -> mNextPageTaskView;
                    default -> null;
                });

        RecentsViewUtils.TaskViewsIterable taskViews = mock(
                RecentsViewUtils.TaskViewsIterable.class);
        when(taskViews.iterator()).thenReturn(
                List.of(mCurrentPageTaskView, mNextPageTaskView).iterator());
        when(recentsView.getTaskViews()).thenReturn(taskViews);

        when(recentsView.getLastComputedTaskSize()).thenReturn(new Rect(0, 0, 1000, 1000));
        when(recentsView.getPagedOrientationHandler()).thenReturn(
                RecentsPagedOrientationHandler.PORTRAIT);
        OverScroller scroller = mock(OverScroller.class);
        when(recentsView.getScroller()).thenReturn(scroller);
    }

    @Before
    public void setUpRecentsContainer() {
        DisplayController displayController = DisplayController.INSTANCE.get(mContext);
        FakePerDisplayRepository<TaskAnimationManager> fakePerDisplayRepository =
                new FakePerDisplayRepository<>();
        TaskAnimationManager taskAnimationManager = new TaskAnimationManager(mContext, mDisplayId,
                displayController, fakePerDisplayRepository);
        fakePerDisplayRepository.add(mDisplayId, taskAnimationManager);
        mTaskAnimationManager = spy(taskAnimationManager);
        RECENTS_CONTAINER recentsContainer = getRecentsContainer();
        RECENTS_VIEW recentsView = getRecentsView();

        // Disabling gestureMode to disable logging during tests
        WindowBounds testBounds = new WindowBounds(1, 1, 1, 1, -1);
        DeviceProfile dp = InvariantDeviceProfile.INSTANCE.get(mContext)
                .getBestMatch(1, 1, testBounds.rotationHint)
                .toBuilder()
                .setGestureMode(false)
                .setWindowBounds(testBounds)
                .build();
        when(recentsContainer.getDeviceProfile()).thenReturn(dp);
        when(recentsContainer.getOverviewPanel()).thenReturn(recentsView);
        when(recentsContainer.getDragLayer()).thenReturn(mDragLayer);
        when(recentsContainer.getRootView()).thenReturn(mRootView);
        when(recentsContainer.getSystemUiController()).thenReturn(mSystemUiController);
        when(recentsContainer.createAtomicAnimationFactory()).thenReturn(mAtomicAnimationFactory);
        when(mActivityInterface.createActivityInitListener(any()))
                .thenReturn(mContextInitListener);
        when(mActivityInterface.prepareRecentsUI(any(), anyBoolean(), any()))
                .thenReturn(mAnimationFactory);
        doReturn(recentsContainer).when(mActivityInterface).getCreatedContainer();

        mStateManager = spy(new StateManager<>(recentsContainer, getBaseState()));

        doReturn(mStateManager).when(recentsContainer).getStateManager();
    }

    @Test
    public void testInitWhenReady_registersActivityInitListener() {
        String reasonString = "because i said so";

        createSwipeHandler().initWhenReady(reasonString);
        verify(mContextInitListener).register(eq(reasonString));
    }

    @Test
    public void testOnRecentsAnimationCanceled_unregistersActivityInitListener() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onRecentsAnimationCanceled(new HashMap<>());

        runOnMainSync(() -> {
            verify(mContextInitListener)
                    .unregister(eq("AbsSwipeUpHandler.onRecentsAnimationCanceled"));
            assertTrue(swipeHandler.mStateCallback.hasStates(
                    STATE_GESTURE_CANCELLED | STATE_HANDLER_INVALIDATED));
        });
    }

    @Test
    public void testOnRecentsAnimationStartTimedOut_unregistersActivityInitListener() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onRecentsAnimationStartTimedOut();

        runOnMainSync(() -> {
            verify(mContextInitListener)
                    .unregister(eq("AbsSwipeUpHandler.onRecentsAnimationStartTimedOut"));
            assertTrue(swipeHandler.mStateCallback.hasStates(
                    STATE_GESTURE_CANCELLED | STATE_HANDLER_INVALIDATED));
        });
    }

    @Test
    public void testOnConsumerAboutToBeSwitched_unregistersActivityInitListener() {
        createSwipeHandler().onConsumerAboutToBeSwitched();

        runOnMainSync(() -> verify(mContextInitListener)
                .unregister("AbsSwipeUpHandler.invalidateHandler"));
    }

    @Test
    public void testOnConsumerAboutToBeSwitched_midQuickSwitch_unregistersActivityInitListener() {
        createSwipeUpHandlerForGesture(NEW_TASK)
                .onConsumerAboutToBeSwitched();

        runOnMainSync(() -> verify(mContextInitListener)
                .unregister(eq("AbsSwipeUpHandler.cancelCurrentAnimation")));
    }

    @Test
    public void testStartNewTask_withNullTask_finishesRecentsAnimationController() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        onRecentsAnimationStart(swipeHandler);

        runOnMainSync(() -> {
            swipeHandler.startNewTask(null, null, unused -> {});
            verifyRecentsAnimationFinishedAndCallCallback();
        });
    }

    @Test
    public void testOnTasksAppeared_withUnexpectedTaskAppeared_launchesCorrectTask() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RemoteAnimationTarget unexpectedRemoteAnimationTarget = new RemoteAnimationTarget(
                /* taskId= */ 2, // unexpected task id
                /* mode= */ RemoteAnimationTarget.MODE_CLOSING,
                /* leash= */ new SurfaceControl(),
                /* isTranslucent= */ false,
                /* clipRect= */ null,
                /* contentInsets= */ null,
                /* prefixOrderIndex= */ 0,
                /* position= */ null,
                /* localBounds= */ null,
                /* screenSpaceBounds= */ null,
                new Configuration().windowConfiguration,
                /* isNotInRecents= */ false,
                /* startLeash= */ null,
                /* startBounds= */ null,
                /* taskInfo= */ mRunningTaskInfo,
                /* allowEnterPip= */ false);

        when(mGestureState.getEndTarget()).thenReturn(NEW_TASK);

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        onTasksAppeared(
                swipeHandler, new RemoteAnimationTarget[] { unexpectedRemoteAnimationTarget });

        runOnMainSync(() -> {
            verifyRecentsAnimationFinishedAndCallCallback();
            verify(mCurrentPageTaskView, never()).launchWithoutAnimation(anyBoolean(), any());
            verify(mNextPageTaskView).launchWithoutAnimation(anyBoolean(), any());
        });
    }

    @Test
    public void testOnRecentsAnimationCanceled_midQuickSwitch_launchesCorrectTask() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        when(mGestureState.getEndTarget()).thenReturn(NEW_TASK);

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        swipeHandler.onRecentsAnimationCanceled(new HashMap<>());

        runOnMainSync(() -> {
            verify(mCurrentPageTaskView, never()).launchWithoutAnimation(anyBoolean(), any());
            verify(mNextPageTaskView).launchWithoutAnimation(anyBoolean(), any());
        });
    }

    @Test
    public void testOnRecentsAnimationStartTimedOut_midQuickSwitch_launchesCorrectTask() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        when(mGestureState.getEndTarget()).thenReturn(NEW_TASK);

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        swipeHandler.onRecentsAnimationStartTimedOut();

        runOnMainSync(() -> {
            verify(mCurrentPageTaskView, never()).launchWithoutAnimation(anyBoolean(), any());
            verify(mNextPageTaskView).launchWithoutAnimation(anyBoolean(), any());
        });
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502379408)
    public void testHomeGesture_finishesRecentsAnimationController() {
        createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);

        runOnMainSync(() -> {
            verify(mRecentsAnimationController).detachNavigationBarFromApp(true);
            verifyRecentsAnimationFinishedAndCallCallback();
        });
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502379408)
    public void testRejectHomeGesture_finishesCorrectly() {
        // Simulate a secondary display so getHomeTarget() returns REJECT_HOME
        mDisplayId = DEFAULT_DISPLAY + 1;
        createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.REJECT_HOME);

        runOnMainSync(() -> {
            verify(mRecentsAnimationController, never()).detachNavigationBarFromApp(anyBoolean());
            verify(mRecentsAnimationController, never()).handOffAnimation(any(), any());
            verifyRecentsAnimationFinishedAndCallCallback();
            assertEquals("Scroll offset should be 0 after animation to REJECT_HOME is done",
                    0, getRecentsView().getScrollOffset());
        });
    }

    @Test
    public void getHomeTarget_onSecondaryDisplay() {
        mDisplayId = DEFAULT_DISPLAY + 1; // Simulate a secondary display
        SWIPE_HANDLER handler = createSwipeHandler();

        GestureState.GestureEndTarget target = handler.getHomeTarget();
        assertEquals("Expected REJECT_HOME on secondary display",
                GestureState.GestureEndTarget.REJECT_HOME, target);
    }

    @Test
    public void getHomeTarget_onDefaultDisplay() {
        mDisplayId = DEFAULT_DISPLAY;
        SWIPE_HANDLER handler = createSwipeHandler();

        GestureState.GestureEndTarget target = handler.getHomeTarget();
        assertEquals("Expected HOME on default display",
                GestureState.GestureEndTarget.HOME, target);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502379408)
    public void testHomeGesture_handsOffAnimation() {
        createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);

        runOnMainSync(() -> {
            verify(mRecentsAnimationController).handOffAnimation(any(), any());
            verifyRecentsAnimationFinishedAndCallCallback();
        });
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502379408)
    public void testHomeGesture_invalidatesHandlerAfterParallelAnim() {
        ValueAnimator parallelAnim = new ValueAnimator();
        ThreadedAnimator threadedAnimator = new ImmediateAnimator(parallelAnim);
        parallelAnim.setRepeatCount(ValueAnimator.INFINITE);
        when(mActivityInterface.getParallelAnimationToGestureEndTarget(any(), anyLong(), any()))
                .thenReturn(threadedAnimator);
        SWIPE_HANDLER handler = createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);
        runOnMainSync(() -> {
            parallelAnim.start();
            verifyRecentsAnimationFinishedAndCallCallback();
            assertFalse(handler.mStateCallback.hasStates(STATE_HANDLER_INVALIDATED));
            parallelAnim.end();
            assertTrue(handler.mStateCallback.hasStates(STATE_HANDLER_INVALIDATED));
        });
    }

    @Test
    @DisableFlags(Flags.FLAG_GESTURE_PAPERCUTS_PART1)
    public void testParallelAnimationDuration_flagsDisabled_notClamped() {
        ValueAnimator parallelAnim = new ValueAnimator();
        ArgumentCaptor<Long> durationCaptor = ArgumentCaptor.forClass(Long.class);

        createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);
        verify(mActivityInterface).getParallelAnimationToGestureEndTarget(
                any(), durationCaptor.capture(), any());

        runOnMainSync(() -> {
            parallelAnim.start();
            verifyRecentsAnimationFinishedAndCallCallback();
            parallelAnim.end();
        });

        assertThat(durationCaptor.getValue()).isAtLeast(0L);
    }

    @Test
    @EnableFlags(Flags.FLAG_GESTURE_PAPERCUTS_PART1)
    public void testParallelAnimationDuration_flagsEnabled_clamped() {
        ValueAnimator parallelAnim = new ValueAnimator();
        ArgumentCaptor<Long> durationCaptor = ArgumentCaptor.forClass(Long.class);

        createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);
        verify(mActivityInterface).getParallelAnimationToGestureEndTarget(
                any(), durationCaptor.capture(), any());

        runOnMainSync(() -> {
            parallelAnim.start();
            verifyRecentsAnimationFinishedAndCallCallback();
            parallelAnim.end();
        });

        assertThat(durationCaptor.getValue()).isAtLeast(250L);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502379408)
    public void testHomeGesture_invalidatesHandlerIfNoParallelAnim() {
        when(mActivityInterface.getParallelAnimationToGestureEndTarget(any(), anyLong(), any()))
                .thenReturn(null);
        SWIPE_HANDLER handler = createSwipeUpHandlerForGesture(GestureState.GestureEndTarget.HOME);
        runOnMainSync(() -> {
            verifyRecentsAnimationFinishedAndCallCallback();
            assertTrue(handler.mStateCallback.hasStates(STATE_HANDLER_INVALIDATED));
        });
    }

    @Test
    public void invalidateHandlerWithLauncher_runsGestureAnimationEndCallback() {
        SWIPE_HANDLER handler = createSwipeHandler();
        Runnable onGestureAnimationEndCallback = mock(Runnable.class);
        handler.setGestureAnimationEndCallback(onGestureAnimationEndCallback);

        handler.mStateCallback.setState(STATE_HANDLER_INVALIDATED | STATE_LAUNCHER_PRESENT);

        verify(onGestureAnimationEndCallback).run();
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_SWIPE_UP_MAGNETIC_DETACH)
    public void onMotionPauseDetected_playsSwipeThresholdToken() {
        SWIPE_HANDLER handler = createSwipeHandler();
        MotionPauseDetector.OnMotionPauseListener listener = handler.getMotionPauseListener();
        listener.onMotionPauseDetected();

        verify(mMSDLPlayerWrapper, times(1)).playToken(eq(MSDLToken.SWIPE_THRESHOLD_INDICATOR));
        verifyNoMoreInteractions(mMSDLPlayerWrapper);
    }

    @Test
    public void testOnContainerDestroy_cleansUpSwipeHandler() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onActivityInit(true);

        RECENTS_CONTAINER container = getRecentsContainer();
        ArgumentCaptor<Runnable> onContainerDestroyCallbackCaptor =
                ArgumentCaptor.forClass(Runnable.class);

        verify(container)
                .addEventCallback(eq(EVENT_DESTROYED), onContainerDestroyCallbackCaptor.capture());

        runOnMainSync(() -> {
            assertNotNull(swipeHandler.mRecentsView);
            assertNotNull(swipeHandler.mContainer);

            onContainerDestroyCallbackCaptor.getValue().run();

            assertNull(swipeHandler.mRecentsView);
            assertNull(swipeHandler.mContainer);
            verify(mTaskAnimationManager).onLauncherDestroyed();
            verify(mContextInitListener).unregister(any());
            assertTrue(
                    "Swipe handler wasn't invalidated on container destroyed",
                    swipeHandler.mStateCallback.hasStates(STATE_HANDLER_INVALIDATED));
        });
    }

    @Test
    public void test_noActivityInit_doesNotThrowException() {
        // Do not trigger onActivityInit to ensure AbsSwipeUpHandler.mRecentsView and
        // AbsSwipeUpHandler.mContainer are null
        SWIPE_HANDLER swipeHandler = createSwipeUpHandlerForGesture(
                GestureState.GestureEndTarget.HOME, /* triggerOnActivityInit= */ false);
        // Forcefully invalidate the handler to stop RectFSpringAnim from generating infinite
        // fChoreographer rames which prevents Robolectric's tearDownApplication from hanging
        // indefinitely.
        runOnMainSync(() -> swipeHandler.mStateCallback.setState(STATE_HANDLER_INVALIDATED));
    }

    @Test
    public void testWindowAnimationToHome_afterContainerDestroyed_doesNotThrowException() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        ArgumentCaptor<Runnable> callbackCaptor = ArgumentCaptor.forClass(Runnable.class);

        // Call onActivityInit to set RecentsView
        swipeHandler.onActivityInit(/* isHomeStarted= */ false);

        AnimationSuccessListener listener = swipeHandler.getWindowAnimationToHomeListener();

        runOnMainSync(() -> {
            listener.onAnimationStart(new AnimatorSet());
            listener.onAnimationEnd(new AnimatorSet());

            verify(getRecentsView()).post(callbackCaptor.capture());

            // onContainerDestroyed to set RecentsView to null
            onContainerDestroyed();

            callbackCaptor.getValue().run();
        });
    }

    @Test
    public void test3ButtonMode_shouldUpdateBackgroundAlphaForRunningTask_UpdatesBackgroundAlpha() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        when(mDeviceState.isFullyGesturalNavMode()).thenReturn(false);
        when(mGestureState.isTrackpadGesture()).thenReturn(false);
        when(getRecentsView().getPagedViewOrientedState()).thenReturn(
                new RecentsOrientedState(mContext, swipeHandler.mContainerInterface));
        when(getRecentsView().shouldUpdateRunningTaskAlpha()).thenReturn(true);
        swipeHandler.onActivityInit(/*isHomeStarted= */ true);
        swipeHandler.onGestureStarted(/*isLikelyToStartNewTask =*/ true);

        onRecentsAnimationStart(swipeHandler);

        verify(mAnimationFactory).setRecentsAttachedToAppWindow(
                /* attached= */ true,
                /* isTrackpadGesture= */ false,
                /* updateBackgroundAlpha= */ true);
        verify(getRecentsView(), never()).moveRunningTaskToExpectedPosition();
    }

    @Test
    public void test3ButtonMode_runningTask_doesNotUpdateBackgroundAlpha() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        when(mDeviceState.isFullyGesturalNavMode()).thenReturn(false);
        when(mGestureState.isTrackpadGesture()).thenReturn(false);
        when(getRecentsView().getPagedViewOrientedState()).thenReturn(
                new RecentsOrientedState(mContext, swipeHandler.mContainerInterface));
        when(getRecentsView().shouldUpdateRunningTaskAlpha()).thenReturn(false);
        swipeHandler.onActivityInit(/*isHomeStarted= */ true);
        swipeHandler.onGestureStarted(/*isLikelyToStartNewTask =*/ true);

        onRecentsAnimationStart(swipeHandler);

        verify(mAnimationFactory, never()).setRecentsAttachedToAppWindow(
                /* attached= */ true,
                /* isTrackpadGesture= */ false,
                /* updateBackgroundAlpha= */ true);
        verify(getRecentsView(), never()).moveRunningTaskToExpectedPosition();
    }

    @Test
    public void testDeferLifecycleOnDestroyFlags_cleanedUp_OnSwipeHandlerInvalidated() {
        SWIPE_HANDLER handler = createSwipeHandler();

        assertEquals(
                /* message= */ "AbsSwipeUpHandler.mDeferLifecycleOnDestroyFlags was not initialized"
                        + " properly",
                /* expected= */ AbsSwipeUpHandler.HANDLER_VALID,
                /* actual= */ handler.mDeferLifecycleOnDestroyFlags);

        runOnMainSync(() -> handler.mStateCallback.setState(STATE_HANDLER_INVALIDATED));

        assertEquals(
                /* message= */ "State flag NOT_INVALIDATED was not cleaned up from "
                        + "AbsSwipeUpHandler.mDeferLifecycleOnDestroyFlags on invalidate",
                /* expected= */ 0,
                /* actual= */ handler.mDeferLifecycleOnDestroyFlags);
    }

    @Test
    public void testDeferLifecycleOnDestroyFlags_cleanedUp_afterLaunchWithoutAnimationCallback() {
        SWIPE_HANDLER handler = createSwipeHandler();
        ArgumentCaptor<Function1<Boolean, Unit>> callbackCaptor =
                ArgumentCaptor.forClass(Function1.class);

        handler.startNewTask(mNextPageTaskView, mCurrentPageTaskView, unused -> {});
        verify(mNextPageTaskView).launchWithoutAnimation(anyBoolean(), callbackCaptor.capture());

        assertEquals(
                /* message= */ "AbsSwipeUpHandler.mDeferLifecycleOnDestroyFlags not initialized "
                        + "properly",
                /* expected= */ AbsSwipeUpHandler.HANDLER_VALID
                        | AbsSwipeUpHandler.LAUNCH_WITHOUT_ANIMATION_CALLBACK_PENDING,
                /* actual= */ handler.mDeferLifecycleOnDestroyFlags);

        runOnMainSync(() -> handler.mStateCallback.setState(STATE_HANDLER_INVALIDATED));

        assertEquals(
                /* message= */ "State flag NOT_INVALIDATED was not cleaned up from "
                        + "AbsSwipeUpHandler.mDeferLifecycleOnDestroyFlags on invalidate",
                /* expected= */ AbsSwipeUpHandler.LAUNCH_WITHOUT_ANIMATION_CALLBACK_PENDING,
                /* actual= */ handler.mDeferLifecycleOnDestroyFlags);

        callbackCaptor.getValue().invoke(true);

        assertEquals(
                /* message= */ "State flag LAUNCH_WITHOUT_ANIMATION_CALLBACK_PENDING was not "
                        + "cleaned up from AbsSwipeUpHandler.mDeferLifecycleOnDestroyFlags on "
                        + "launchWithoutAnimation callback",
                /* expected= */ 0,
                /* actual= */ handler.mDeferLifecycleOnDestroyFlags);
    }

    @Test
    public void testContainerDestroyed_stillCallsInvalidateHandlerWithLauncher() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        // Call onActivityInit to set RecentsView and set STATE_LAUNCHER_PRESENT
        swipeHandler.onActivityInit(/* isHomeStarted= */ false);

        runOnMainSync(() -> {
            onContainerDestroyed();

            verify(recentsView).onGestureAnimationEnd(any(), any(), anyBoolean());
            verify(recentsView).removeOnScrollChangedListener(any());
        });
    }

    @Test
    public void testTaskViewOnlyInteractiveInOverviewState() {
        for (STATE_TYPE state : getAllStates()) {
            if (state == getOverviewState()) {
                assertTrue("Overview state does not allow interactive TaskViews: state=" + state,
                        state.isTaskViewInteractive());
            } else {
                assertFalse("Non-overview state allows interactive TaskViews: state=" + state,
                        state.isTaskViewInteractive());
            }
        }
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_SWIPE_HANDLER_STATE_MANAGER_TRANSITION_HANDLING)
    public void testDisallowedStates_cleansGestures() {
        ArgumentCaptor<StateManager.StateListener<STATE_TYPE>> stateListenerCaptor =
                ArgumentCaptor.forClass(StateManager.StateListener.class);

        for (GestureState.GestureEndTarget endTarget : GestureState.GestureEndTarget.values()) {
            when(mGestureState.getEndTarget()).thenReturn(endTarget);

            for (STATE_TYPE state : getAllStates()) {
                // Use new temporary mocks and spies in each loop so we get the correct count of
                // method invocations
                ContextInitListener<?> contextInitListener = mock(ContextInitListener.class);
                RECENTS_CONTAINER recentsContainer = getRecentsContainer();
                StateManager<STATE_TYPE, RECENTS_CONTAINER> stateManager =
                        spy(new StateManager<>(recentsContainer, getBaseState()));

                doReturn(stateManager).when(recentsContainer).getStateManager();
                when(mActivityInterface.createActivityInitListener(any()))
                        .thenReturn(contextInitListener);

                // Create a new swipe handler in each loop since we potentially invalidate it at the
                // end of the loop
                SWIPE_HANDLER swipeHandler = createSwipeHandler();

                swipeHandler.onActivityInit(/* alreadyOnHome= */ false);

                verify(stateManager).addStateListener(stateListenerCaptor.capture());

                StateManager.StateListener<STATE_TYPE> stateListener =
                        stateListenerCaptor.getValue();

                assertNotNull("StateListener was never set", stateListener);

                runOnMainSync(() -> {
                    stateListener.onStateTransitionComplete(state);

                    if (!endTarget.allowedStates.contains(
                            RecentsStateUtilsKt.toRecentsState(state))) {
                        assertTrue("Swipe handler was not invalidated: end target=" + endTarget
                                        + ", state=" + state,
                                swipeHandler.mStateCallback.hasStates(STATE_HANDLER_INVALIDATED));
                        verify(contextInitListener)
                                .unregister("AbsSwipeUpHandler.invalidateHandler");
                        verify(stateManager).removeStateListener(eq(stateListener));
                    }
                });
            }
        }
    }

    @Test
    @DisableFlags(Flags.FLAG_DELAY_HANDOFF_RECENTS_TARGETS)
    public void testGestureStart_withFlagDisabled_setsRecentsAnimationTargets() {
        boolean isQuickSwitch = false;
        SWIPE_HANDLER swipeHandler = createSwipeHandler(isQuickSwitch);
        swipeHandler.onActivityInit(false);
        swipeHandler.onGestureStarted(isQuickSwitch);
        onRecentsAnimationStart(swipeHandler);

        verify(getRecentsView()).setRecentsAnimationTargets(any(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_DELAY_HANDOFF_RECENTS_TARGETS)
    public void testGestureStart_withFlagEnabled_doesNotSetRecentsAnimationTargets() {
        boolean isQuickSwitch = false;
        SWIPE_HANDLER swipeHandler = createSwipeHandler(isQuickSwitch);
        swipeHandler.onActivityInit(false);
        swipeHandler.onGestureStarted(isQuickSwitch);
        onRecentsAnimationStart(swipeHandler);

        verify(getRecentsView(), never()).setRecentsAnimationTargets(any(), any());
    }

    @Test
    @EnableFlags(Flags.FLAG_DELAY_HANDOFF_RECENTS_TARGETS)
    public void testGestureEnd_realTransition_passesRecentsAnimationTargetsToRecentsView() {
        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(false);
        boolean isQuickSwitch = false;
        SWIPE_HANDLER swipeHandler = createSwipeHandler(isQuickSwitch);
        swipeHandler.onActivityInit(false);
        swipeHandler.onGestureStarted(isQuickSwitch);
        onRecentsAnimationStart(swipeHandler);

        swipeHandler.mStateCallback.setState(STATE_HANDLER_INVALIDATED | STATE_LAUNCHER_PRESENT);

        verify(getRecentsView()).onGestureAnimationEnd(mRecentsAnimationController,
                mRecentsAnimationTargets, /* isSyntheticTransition=*/false);
    }

    @Test
    @EnableFlags(Flags.FLAG_DELAY_HANDOFF_RECENTS_TARGETS)
    public void testGestureEnd_syntheticTransition_passesRecentsAnimationTargetsToRecentsView() {
        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(true);
        boolean isQuickSwitch = false;
        SWIPE_HANDLER swipeHandler = createSwipeHandler(isQuickSwitch);
        swipeHandler.onActivityInit(false);
        swipeHandler.onGestureStarted(isQuickSwitch);
        onRecentsAnimationStart(swipeHandler);

        swipeHandler.mStateCallback.setState(STATE_HANDLER_INVALIDATED | STATE_LAUNCHER_PRESENT);

        verify(getRecentsView()).onGestureAnimationEnd(mRecentsAnimationController,
                mRecentsAnimationTargets, /* isSyntheticTransition=*/true);
    }

    @Test
    public void testFailedStartNewTask_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, mCurrentPageTaskView, /* launchResult= */ false);

        runOnMainSync(this::verifyRecentsAnimationFinishedAndCallCallback);
    }

    @Test
    public void testSuccessfulStartNewTask_withSyntheticTransition_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(true);
        when(mTaskViewUtils.isLaunchingHome(mNextPageTaskView)).thenReturn(false);

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, /* runningTaskView= */ null, /* launchResult= */ true);

        runOnMainSync(() -> verifyRecentsAnimationFinishedAndCallCallback(/* toHome= */ false));
    }

    @Test
    public void testSuccessfulStartNewTask_withSyntheticTransition_canceledAnimation_doesNothing() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(true);
        when(mGestureState.isRecentsAnimationRunning()).thenReturn(true);
        when(mGestureState.getEndTarget()).thenReturn(NEW_TASK);

        startNewTaskWithLaunchResult(
                handler,
                mNextPageTaskView, /* runningTaskView= */ null,
                /* launchResult= */ true,
                unused -> handler.onConsumerAboutToBeSwitched());

        runOnMainSync(() ->
                verify(mRecentsAnimationController, never()).finish(anyBoolean(), any(), any()));
    }

    @Test
    public void testSuccessfulStartNewTask_emptyDeskLaunch_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(false);
        when(mTaskViewUtils.isLaunchingHome(mNextPageTaskView)).thenReturn(true);

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, /* runningTaskView= */ null, /* launchResult= */ true);

        runOnMainSync(() -> verifyRecentsAnimationFinishedAndCallCallback(/* toHome= */ true));
    }

    @Test
    public void testSuccessfulStartNewTask_emptyDeskLaunch_canceledAnimation_doesNothing() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(false);
        when(mTaskViewUtils.isLaunchingHome(mNextPageTaskView)).thenReturn(true);
        when(mGestureState.isRecentsAnimationRunning()).thenReturn(true);
        when(mGestureState.getEndTarget()).thenReturn(NEW_TASK);

        startNewTaskWithLaunchResult(
                handler,
                mNextPageTaskView, /* runningTaskView= */ null,
                /* launchResult= */ true,
                unused -> handler.onConsumerAboutToBeSwitched());

        runOnMainSync(() ->
                verify(mRecentsAnimationController, never()).finish(anyBoolean(), any(), any()));
    }

    @Test
    public void testSuccessfulStartNewTask_syntheticAndEmptyDesk_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mGestureState.useSyntheticRecentsTransition()).thenReturn(true);
        when(mTaskViewUtils.isLaunchingHome(mNextPageTaskView)).thenReturn(true);

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, /* runningTaskView= */ null, /* launchResult= */ true);

        runOnMainSync(() -> verifyRecentsAnimationFinishedAndCallCallback(/* toHome= */ true));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_PREVIOUSLY_APPEARED_TASK_VIEW_CHECK)
    public void testSuccessfulStartNewTask_withNoRunningTaskViewTaskIds_doesNothing() {
        SWIPE_HANDLER handler = createSwipeHandler();

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, /* runningTaskView= */ null, /* launchResult= */ true);

        runOnMainSync(() -> verifyNoMoreInteractions(mRecentsAnimationController));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_PREVIOUSLY_APPEARED_TASK_VIEW_CHECK)
    public void testSuccessfulStartNewTask_withDifferentTaskViewTaskIds_doesNothing() {
        SWIPE_HANDLER handler = createSwipeHandler();

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, mCurrentPageTaskView, /* launchResult= */ true);

        runOnMainSync(() -> verifyNoMoreInteractions(mRecentsAnimationController));
    }

    @Test
    @EnableFlags(Flags.FLAG_ENABLE_PREVIOUSLY_APPEARED_TASK_VIEW_CHECK)
    public void testSuccessfulStartNewTask_withMatchingTaskViewTaskIds_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mNextPageTaskView.getTaskIdSet()).thenReturn(toTaskIdSet(mCurrentPageTasks));

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, mCurrentPageTaskView, /* launchResult= */ true);

        runOnMainSync(this::verifyRecentsAnimationFinishedAndCallCallback);
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_PREVIOUSLY_APPEARED_TASK_VIEW_CHECK)
    public void testSuccessfulStartNewTask_withDifferentTaskIds_doesNothing() {
        SWIPE_HANDLER handler = createSwipeHandler();

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, mCurrentPageTaskView, /* launchResult= */ true);

        runOnMainSync(() -> verifyNoMoreInteractions(mRecentsAnimationController));
    }

    @Test
    @DisableFlags(Flags.FLAG_ENABLE_PREVIOUSLY_APPEARED_TASK_VIEW_CHECK)
    public void testSuccessfulStartNewTask_withMatchingTaskIds_finishesRecentsAnimation() {
        SWIPE_HANDLER handler = createSwipeHandler();

        when(mNextPageTaskView.getTaskIdSet()).thenReturn(toTaskIdSet(mCurrentPageTasks));

        startNewTaskWithLaunchResult(
                handler, mNextPageTaskView, mCurrentPageTaskView, /* launchResult= */ true);

        runOnMainSync(this::verifyRecentsAnimationFinishedAndCallCallback);
    }

    @Test
    @EnableFlags({Flags.FLAG_GESTURE_PAPERCUTS_PART1, FLAG_GESTURE_NAV_FLING_TO_RECENTS})
    public void testCalculateEndTarget_diagonalFlingReleasingDownwards_fallsBackToRecents() {
        // Diagonal displacement (displacementAngle = 35.0°) but downwards release
        // (isSwipeUp = false)
        // velocityX = 5.0 px/ms, velocityY = 3.5 px/ms (velocityAngle = 35.0°)
        verifyCalculateEndTarget(
                /* endVelocityPxPerMs= */ 3.5f,
                /* velocityPxPerMs= */ new PointF(5.0f, 3.5f),
                /* displacement= */ new PointF(500.0f, -350.1f),
                GestureState.GestureEndTarget.RECENTS,
                "Expected diagonal downwards release to fallback to RECENTS"
        );
    }

    @Test
    @DisableFlags({Flags.FLAG_GESTURE_PAPERCUTS_PART1, FLAG_GESTURE_NAV_FLING_TO_RECENTS})
    public void testCalculateEndTarget_diagonalFlingReleasingDownwards_commitsNewTask_disabled() {
        // Diagonal displacement and velocity (absVelocityX > absVelocityY) with
        // downwards release
        // velocityX = 5.0 px/ms, velocityY = 3.5 px/ms
        verifyCalculateEndTarget(
                /* endVelocityPxPerMs= */ 3.5f,
                /* velocityPxPerMs= */ new PointF(5.0f, 3.5f),
                /* displacement= */ new PointF(500.0f, -350.1f),
                GestureState.GestureEndTarget.NEW_TASK,
                "Expected diagonal downwards release to commit to NEW_TASK when flag is disabled");
    }

    @Test
    @EnableFlags({Flags.FLAG_GESTURE_PAPERCUTS_PART1, FLAG_GESTURE_NAV_FLING_TO_RECENTS})
    public void testCalculateEndTarget_horizontalFlingWithVerticalReleaseFlick_commitsNewTask() {
        // Flat displacement (displacementAngle = 5.0° <= 30.0°) but with upward vertical release
        // flick
        // velocityX = 5.0 px/ms, velocityY = -5.96 px/ms (velocityAngle = 50.0° > 45.0°)
        verifyCalculateEndTarget(
                /* endVelocityPxPerMs= */ -5.96f,
                /* velocityPxPerMs= */ new PointF(5.0f, -5.96f),
                /* displacement= */ new PointF(500.0f, -43.7f),
                GestureState.GestureEndTarget.NEW_TASK,
                "Expected horizontal swipe with vertical flick to commit to NEW_TASK"
        );
    }

    private void verifyCalculateEndTarget(
            float endVelocityPxPerMs,
            PointF velocityPxPerMs,
            PointF displacement,
            GestureState.GestureEndTarget expectedTarget,
            String errorMessage) {
        SWIPE_HANDLER handler = createSwipeHandler();

        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        when(getRecentsView().getRunningTaskIndex()).thenReturn(0);
        when(getRecentsView().getNextPage()).thenReturn(1);
        when(getRecentsView().getHomeTaskIndex()).thenReturn(-1);
        when(getRecentsView().getPageNearestToCenterOfScreen()).thenReturn(0);

        handler.onActivityInit(/* alreadyOnHome= */ false);
        handler.onGestureStarted(/* isLikelyToStartNewTask= */ true);
        onRecentsAnimationStart(handler);

        runOnMainSync(() -> handler.onGestureEnded(endVelocityPxPerMs,
                velocityPxPerMs, /* horizontalTouchSlopPassed= */ true, displacement));

        ArgumentCaptor<GestureState.GestureEndTarget> targetCaptor = ArgumentCaptor.forClass(
                GestureState.GestureEndTarget.class);
        verify(mGestureState).setEndTarget(targetCaptor.capture(), eq(false));
        assertEquals(errorMessage, expectedTarget, targetCaptor.getValue());
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    public void testOnGestureEnded_3FingerTrackpadFling_flagEnabled_handlingAtomicEventSet() {
        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        SWIPE_HANDLER handler = createSwipeHandler();
        when(mGestureState.isThreeFingerTrackpadGesture()).thenReturn(true);
        handler.onGestureStarted(/* isQuickSwitch= */ false);

        runOnMainSync(() -> handler.onGestureEnded(
                /* endVelocityPxPerMs= */ -100f,
                new PointF(0, -100f),
                /* horizontalTouchSlopPassed= */ false));

        verify(mGestureState).setHandlingAtomicEvent(RECENTS);
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    public void testOnGestureEnded_3FingerTrackpadNonFling_flagEnabled_handlingAtomicEventNotSet() {
        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        SWIPE_HANDLER handler = createSwipeHandler();
        when(mGestureState.isThreeFingerTrackpadGesture()).thenReturn(true);
        handler.onGestureStarted(/* isQuickSwitch= */ false);

        runOnMainSync(() -> handler.onGestureEnded(
                /* endVelocityPxPerMs= */ 0f,
                new PointF(0, 0),
                /* horizontalTouchSlopPassed= */ false));

        verify(mGestureState, never()).setHandlingAtomicEvent(any());
    }

    @Test
    @EnableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    public void testOnGestureEnded_touchGestureFling_flagEnabled_handlingAtomicEventNotSet() {
        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        SWIPE_HANDLER handler = createSwipeHandler();
        when(mGestureState.isThreeFingerTrackpadGesture()).thenReturn(false);
        handler.onGestureStarted(/* isQuickSwitch= */ false);

        runOnMainSync(() -> handler.onGestureEnded(
                /* endVelocityPxPerMs= */ -100f,
                new PointF(0, -100f),
                /* horizontalTouchSlopPassed= */ false));

        verify(mGestureState, never()).setHandlingAtomicEvent(any());
    }

    @Test
    @DisableFlags(Flags.FLAG_UPDATE_TRACKPAD_GESTURE_OVERVIEW_TRANSITION)
    public void testOnGestureEnded_3FingerTrackpadFling_flagDisabled_handlingAtomicEventNotSet() {
        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        SWIPE_HANDLER handler = createSwipeHandler();
        when(mGestureState.isThreeFingerTrackpadGesture()).thenReturn(true);
        handler.onGestureStarted(/* isQuickSwitch= */ false);

        runOnMainSync(() -> handler.onGestureEnded(
                /* endVelocityPxPerMs= */ -100f,
                new PointF(0, -100f),
                /* horizontalTouchSlopPassed= */ false));

        verify(mGestureState, never()).setHandlingAtomicEvent(any());
    }

    @Test
    public void testIsScrollingToNewTask_withoutRecentsView_returnsFalse() {
        assertThat(createSwipeHandler().isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isFalse();
    }

    @Test
    public void testIsScrollingToNewTask_withoutRecentsAnimationTargets_returnsTrue() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);

        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isTrue();
    }

    @Test
    public void testIsScrollingToNewTask_withoutRunningTaskIndex_returnsFalse() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        when(recentsView.getRunningTaskIndex()).thenReturn(INVALID_PAGE);
        when(recentsView.getNextPage()).thenReturn(1);
        when(recentsView.getHomeTaskIndex()).thenReturn(INVALID_PAGE);

        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isFalse();
    }

    @Test
    public void testIsScrollingToNewTask_withMatchingNextPageIndex_returnsFalse() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        when(recentsView.getRunningTaskIndex()).thenReturn(0);
        when(recentsView.getNextPage()).thenReturn(0);
        when(recentsView.getHomeTaskIndex()).thenReturn(INVALID_PAGE);

        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isFalse();
    }

    @Test
    public void testIsScrollingToNewTask_withoutHomeTaskIndex_returnsTrue() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        when(recentsView.getRunningTaskIndex()).thenReturn(0);
        when(recentsView.getNextPage()).thenReturn(1);
        when(recentsView.getHomeTaskIndex()).thenReturn(INVALID_PAGE);

        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isTrue();
    }

    @Test
    public void testIsScrollingToNewTask_withHomeTaskCentered_validSwipe_returnsTrue() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        when(recentsView.getRunningTaskIndex()).thenReturn(0);
        when(recentsView.getNextPage()).thenReturn(1);
        when(recentsView.getHomeTaskIndex()).thenReturn(0);
        when(recentsView.getPageNearestToCenterOfScreen()).thenReturn(0);

        // Right and left-ward swipes while RecentsView is RTL
        when(recentsView.isRtl()).thenReturn(true);
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(100f, 0f), ActiveGestureLog.CompoundString.NO_OP)).isTrue();
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(-100f, 0f), ActiveGestureLog.CompoundString.NO_OP)).isFalse();

        // Right and left-ward swipes while RecentsView is LTR
        when(recentsView.isRtl()).thenReturn(false);
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(100f, 0f), ActiveGestureLog.CompoundString.NO_OP)).isFalse();
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(-100f, 0f), ActiveGestureLog.CompoundString.NO_OP)).isTrue();
    }

    @Test
    public void testIsScrollingToNewTask_withHomeTaskIndex_nextPageCentered_returnsTrue() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();
        RECENTS_VIEW recentsView = getRecentsView();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        onRecentsAnimationStart(swipeHandler);
        when(recentsView.getRunningTaskIndex()).thenReturn(0);
        when(recentsView.getNextPage()).thenReturn(1);
        when(recentsView.getHomeTaskIndex()).thenReturn(0);

        // Next page centered
        when(recentsView.getPageNearestToCenterOfScreen()).thenReturn(1);
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isTrue();

        // Home task centered
        when(recentsView.getPageNearestToCenterOfScreen()).thenReturn(0);
        assertThat(swipeHandler.isScrollingToNewTask(
                new PointF(), ActiveGestureLog.CompoundString.NO_OP)).isFalse();
    }

    @Test
    public void testHomeAnimationFactoryToPip() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);

        runOnMainSync(() -> {
            SwipeUpAnimationLogic.HomeAnimationFactory animationFactory =
                    swipeHandler.createHomeAnimationFactory(
                            /* launchCookies= */ new ArrayList<>(),
                            /* duration= */ 100,
                            /* isTargetTranslucent= */ false,
                            /* appCanEnterPip= */ true,
                            mRemoteAnimationTarget,
                            /* targetTaskView= */ null);

            animationFactory.playAtomicAnimation(0);

            AnimatorPlaybackController animator = animationFactory.createActivityAnimationToHome();

            animator.dispatchOnStart();
            animator.getAnimationPlayer().end();
        });
    }

    @Test
    public void testHomeAnimationFactoryToIcon() {
        SWIPE_HANDLER swipeHandler = createSwipeHandler();

        swipeHandler.onActivityInit(/* alreadyOnHome= */ false);

        runOnMainSync(() -> {
            SwipeUpAnimationLogic.HomeAnimationFactory animationFactory =
                    swipeHandler.createHomeAnimationFactory(
                            /* launchCookies= */ new ArrayList<>(),
                            /* duration= */ 100,
                            /* isTargetTranslucent= */ false,
                            /* appCanEnterPip= */ false,
                            mRemoteAnimationTarget,
                            /* targetTaskView= */ null);

            animationFactory.playAtomicAnimation(0);

            AnimatorPlaybackController animator = animationFactory.createActivityAnimationToHome();

            animator.dispatchOnStart();
            animator.getAnimationPlayer().end();
        });
    }

    private void startNewTaskWithLaunchResult(
            SWIPE_HANDLER handler,
            @Nullable TaskView taskToLaunch,
            @Nullable TaskView runningTaskView,
            boolean launchResult) {
        startNewTaskWithLaunchResult(
                handler, taskToLaunch, runningTaskView, launchResult, unused -> {});
    }

    private void startNewTaskWithLaunchResult(
            SWIPE_HANDLER handler,
            @Nullable TaskView taskToLaunch,
            @Nullable TaskView runningTaskView,
            boolean launchResult,
            @NonNull Consumer<Boolean> resultCallback) {
        ArgumentCaptor<Function1<Boolean, Unit>> callbackCaptor =
                ArgumentCaptor.forClass(Function1.class);

        onRecentsAnimationStart(handler);

        runOnMainSync(() -> {
            handler.startNewTask(taskToLaunch, runningTaskView, resultCallback);

            if (taskToLaunch != null) {
                verify(taskToLaunch).launchWithoutAnimation(anyBoolean(), callbackCaptor.capture());

                Function1<Boolean, Unit> callback = callbackCaptor.getValue();
                assertNotNull(
                        "TaskView.launchWithoutAnimation was called without a callback", callback);

                callback.invoke(launchResult);
            }
        });
    }

    @UiThread
    private void verifyRecentsAnimationFinishedAndCallCallback() {
        verifyRecentsAnimationFinishedAndCallCallback(null);
    }

    /**
     * Verifies that RecentsAnimationController#finish() is called, and captures and runs any
     * callback that was passed to it. This ensures that STATE_CURRENT_TASK_FINISHED is correctly
     * set for example.
     */
    @UiThread
    private void verifyRecentsAnimationFinishedAndCallCallback(@Nullable Boolean toHome) {
        ArgumentCaptor<Runnable> finishCallback = ArgumentCaptor.forClass(Runnable.class);
        // Check if the 2 parameter method is called.
        verify(mRecentsAnimationController, atLeast(0)).finish(
                toHome != null ? eq(toHome) : anyBoolean(),
                finishCallback.capture(),
                any(ActiveGestureLog.CompoundString.class));
        if (finishCallback.getAllValues().isEmpty()) {
            // Check if the 3 parameter method is called.
            verify(mRecentsAnimationController).finish(
                    toHome != null ? eq(toHome) : anyBoolean(),
                    finishCallback.capture(),
                    anyBoolean(), // sendUserLeaveHint
                    any(ActiveGestureLog.CompoundString.class));
        }
        if (finishCallback.getValue() != null) {
            finishCallback.getValue().run();
        }
    }

    private SWIPE_HANDLER createSwipeUpHandlerForGesture(GestureState.GestureEndTarget endTarget) {
        return createSwipeUpHandlerForGesture(endTarget, true);
    }

    private SWIPE_HANDLER createSwipeUpHandlerForGesture(
            GestureState.GestureEndTarget endTarget, boolean triggerOnActivityInit) {
        boolean isQuickSwitch = endTarget == NEW_TASK;

        doReturn(mState).when(mActivityInterface).stateFromGestureEndTarget(any());
        when(mGestureState.getEndTarget()).thenReturn(endTarget);
        when(mGestureState.isRecentsAnimationRunning()).thenReturn(isQuickSwitch);

        SWIPE_HANDLER swipeHandler = createSwipeHandler(isQuickSwitch);

        if (triggerOnActivityInit) {
            swipeHandler.onActivityInit(/* alreadyOnHome= */ false);
        }
        swipeHandler.onGestureStarted(isQuickSwitch);
        onRecentsAnimationStart(swipeHandler);

        runOnMainSync(swipeHandler::switchToScreenshot);

        float xVelocityPxPerMs = isQuickSwitch ? 100 : 0;
        float yVelocityPxPerMs = isQuickSwitch ? 0 : -100;
        runOnMainSync(() -> swipeHandler.onGestureEnded(
                yVelocityPxPerMs, new PointF(xVelocityPxPerMs, yVelocityPxPerMs), isQuickSwitch));
        swipeHandler.onCalculateEndTarget();
        runOnMainSync(swipeHandler::onSettledOnEndTarget);

        return swipeHandler;
    }

    private void onRecentsAnimationStart(@NonNull SWIPE_HANDLER absSwipeUpHandler) {
        runOnMainSync(() -> absSwipeUpHandler.onRecentsAnimationStart(
                mRecentsAnimationController, mRecentsAnimationTargets, /* transitionInfo= */ null));
    }

    private void onTasksAppeared(
            @NonNull SWIPE_HANDLER absSwipeUpHandler,
            @NonNull RemoteAnimationTarget[] remoteAnimationTargets) {
        runOnMainSync(() -> absSwipeUpHandler.onTasksAppeared(
                remoteAnimationTargets, /* transitionInfo= */ null));
    }

    @UiThread
    private void onContainerDestroyed() {
        RECENTS_CONTAINER container = getRecentsContainer();
        ArgumentCaptor<Runnable> onContainerDestroyCallbackCaptor =
                ArgumentCaptor.forClass(Runnable.class);

        verify(container)
                .addEventCallback(eq(EVENT_DESTROYED), onContainerDestroyCallbackCaptor.capture());

        onContainerDestroyCallbackCaptor.getValue().run();
    }


    protected static void runOnMainSync(Runnable runnable) {
        try {
            Executors.MAIN_EXECUTOR.submit(runnable).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }


    @NonNull
    private SWIPE_HANDLER createSwipeHandler() {
        return createSwipeHandler(false);
    }

    @NonNull
    private SWIPE_HANDLER createSwipeHandler(boolean continuingLastGesture) {
        try {
            return Executors.MAIN_EXECUTOR.submit(
                    () -> createSwipeHandlerInternal(continuingLastGesture)).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(e);
        }
    }
    @NonNull
    protected abstract SWIPE_HANDLER createSwipeHandlerInternal(boolean continuingLastGesture);

    @NonNull
    protected abstract RECENTS_CONTAINER getRecentsContainer();

    @NonNull
    protected abstract RECENTS_VIEW getRecentsView();

    @NonNull
    protected abstract STATE_TYPE getBaseState();

    @NonNull
    protected abstract STATE_TYPE[] getAllStates();

    @NonNull
    protected abstract STATE_TYPE getOverviewState();

    private int[] toTaskIdArray(GroupTask groupTask) {
        return toIntArray(map(groupTask.getTasks(), task -> task.key.id));
    }

    private Set<Integer> toTaskIdSet(GroupTask groupTask) {
        return toSet(map(groupTask.getTasks(), task -> task.key.id));
    }

    protected TopTaskTracker.CachedTaskInfo getTaskInfo() {
        return new TopTaskTracker.CachedTaskInfo(
                Collections.singletonList(mRunningTaskInfo),
                mContext,
                mDisplayId,
                INACTIVE_DESK_ID);
    }
}
