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

import static com.android.launcher3.Flags.FLAG_DISMISS_WIDGET_PICKER_AS_SYSTEM_DIALOG;
import static com.android.launcher3.Flags.FLAG_ENABLE_MOUSE_INTERACTION_CHANGES;
import static com.android.launcher3.util.Executors.getTaskbarUiThread;
import static com.android.launcher3.util.rule.TestStabilityRule.LOCAL;
import static com.android.quickstep.InputConsumerUtils.newBaseConsumer;
import static com.android.quickstep.InputConsumerUtils.newConsumer;

import static com.google.common.truth.Truth.assertThat;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;
import static org.mockito.kotlin.StubberKt.doCallRealMethod;

import android.annotation.NonNull;
import android.content.Context;
import android.content.res.Resources;
import android.os.Looper;
import android.os.SystemClock;
import android.platform.test.annotations.EnableFlags;
import android.platform.test.flag.junit.SetFlagsRule;
import android.view.Choreographer;
import android.view.Display;
import android.view.InputDevice;
import android.view.MotionEvent;

import androidx.lifecycle.LifecycleRegistry;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SmallTest;
import androidx.test.platform.app.InstrumentationRegistry;
import androidx.test.uiautomator.Configurator;

import com.android.launcher3.DeviceProfile;
import com.android.launcher3.InvariantDeviceProfile;
import com.android.launcher3.R;
import com.android.launcher3.anim.AnimatedFloat;
import com.android.launcher3.dagger.LauncherAppComponent;
import com.android.launcher3.dagger.LauncherAppModule;
import com.android.launcher3.dagger.LauncherAppSingleton;
import com.android.launcher3.deviceprofile.DeviceProperties;
import com.android.launcher3.deviceprofile.TaskbarConfiguration;
import com.android.launcher3.taskbar.TaskbarActivityContext;
import com.android.launcher3.taskbar.TaskbarManager;
import com.android.launcher3.taskbar.TaskbarUiState;
import com.android.launcher3.taskbar.bubbles.BubbleBarController;
import com.android.launcher3.taskbar.bubbles.BubbleBarSwipeController;
import com.android.launcher3.taskbar.bubbles.BubbleBarViewController;
import com.android.launcher3.taskbar.bubbles.BubbleControllers;
import com.android.launcher3.taskbar.bubbles.BubbleCreator;
import com.android.launcher3.taskbar.bubbles.BubbleDismissController;
import com.android.launcher3.taskbar.bubbles.BubbleDragController;
import com.android.launcher3.taskbar.bubbles.BubbleStashedHandleViewController;
import com.android.launcher3.taskbar.bubbles.DragToBubbleController;
import com.android.launcher3.taskbar.bubbles.stashing.BubbleStashController;
import com.android.launcher3.taskbar.customization.TaskbarFeatureEvaluator;
import com.android.launcher3.util.LockedUserState;
import com.android.launcher3.util.SandboxApplication;
import com.android.launcher3.util.WindowBounds;
import com.android.launcher3.util.rule.TestStabilityRule;
import com.android.launcher3.util.rule.TestStabilityRule.DesktopStability;
import com.android.launcher3.views.BaseDragLayer;
import com.android.quickstep.inputconsumers.AccessibilityInputConsumer;
import com.android.quickstep.inputconsumers.BubbleBarInputConsumer;
import com.android.quickstep.inputconsumers.DeviceLockedInputConsumer;
import com.android.quickstep.inputconsumers.LauncherInputConsumer;
import com.android.quickstep.inputconsumers.LauncherWithoutFocusInputConsumer;
import com.android.quickstep.inputconsumers.NavHandleLongPressInputConsumer;
import com.android.quickstep.inputconsumers.OneHandedModeInputConsumer;
import com.android.quickstep.inputconsumers.OtherActivityInputConsumer;
import com.android.quickstep.inputconsumers.ProgressDelegateInputConsumer;
import com.android.quickstep.inputconsumers.ResetGestureInputConsumer;
import com.android.quickstep.inputconsumers.ScreenPinnedInputConsumer;
import com.android.quickstep.inputconsumers.SysUiOverlayInputConsumer;
import com.android.quickstep.inputconsumers.TrackpadStatusBarInputConsumer;
import com.android.quickstep.util.ActiveGestureLog;
import com.android.quickstep.util.NavBarPosition;
import com.android.quickstep.util.WidgetPickerTracker;
import com.android.quickstep.views.RecentsViewContainer;
import com.android.systemui.shared.system.InputChannelCompat;
import com.android.systemui.shared.system.InputMonitorCompat;
import com.android.wm.shell.shared.desktopmode.DesktopState;

import dagger.BindsInstance;
import dagger.Component;

import org.junit.After;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnit;
import org.mockito.junit.MockitoRule;

import java.util.List;
import java.util.Optional;

import javax.inject.Provider;

@SmallTest
@RunWith(AndroidJUnit4.class)
public class InputConsumerUtilsTest {

    @Rule public final SandboxApplication mContext = new SandboxApplication();

    private final int mDisplayId = Display.DEFAULT_DISPLAY;
    @NonNull private final InputMonitorCompat mInputMonitorCompat =
            new InputMonitorCompat("InputConsumerUtilsTest", mDisplayId, mContext);

    private InputChannelCompat.InputEventReceiver mInputEventReceiver;
    private boolean mUserUnlocked = true;

    private boolean mIsInDesktopMode = false;
    private boolean mIsInDesktopModeAndNotInOverview = false;

    @NonNull @Mock private TaskbarActivityContext mTaskbarActivityContext;
    @NonNull @Mock private TaskbarFeatureEvaluator mTaskbarFeatureEvaluator;
    @NonNull @Mock private OverviewComponentObserver mOverviewComponentObserver;
    @NonNull @Mock private RecentsAnimationDeviceState mDeviceState;
    @NonNull @Mock private TaskbarUiState mTaskbarUiState;
    @NonNull @Mock private RotationTouchHelper mRotationTouchHelper;
    @NonNull @Mock private AbsSwipeUpHandler.Factory mSwipeUpHandlerFactory;
    @NonNull @Mock private TaskbarManager mTaskbarManager;
    @NonNull @Mock private OverviewCommandHelper mOverviewCommandHelper;
    @NonNull @Mock private GestureState mPreviousGestureState;
    @NonNull @Mock private GestureState mCurrentGestureState;
    @NonNull @Mock private LockedUserState mLockedUserState;
    @NonNull @Mock private TopTaskTracker.CachedTaskInfo mRunningTask;
    @NonNull @Mock private BaseContainerInterface<?, ?> mContainerInterface;
    @NonNull @Mock private BaseDragLayer<?> mBaseDragLayer;
    @NonNull @Mock private DesktopState mDesktopState;
    @NonNull @Mock private DeviceProfile mDeviceProfile;
    @NonNull @Mock private DeviceProperties mDeviceProperties;
    @NonNull @Mock private TaskbarConfiguration mTaskbarConfiguration;
    @NonNull @Mock private TaskAnimationManager mTaskAnimationManager;
    @NonNull @Mock private WidgetPickerTracker mWidgetPickerTracker;

    @Rule
    public final MockitoRule mMockitoRule = MockitoJUnit.rule();

    @Rule
    public final SetFlagsRule mSetFlagsRule = new SetFlagsRule();

    @Rule public TestStabilityRule mTestStabilityRule = new TestStabilityRule();

    @Before
    public void setupDaggerGraphOverrides() {
        mContext.initDaggerComponent(DaggerInputConsumerUtilsTest_TestComponent
                .builder()
                .bindLockedState(mLockedUserState)
        );
    }

    @Before
    public void setUpInputEventReceiver() {
        runOnMainSync(() ->
                mInputEventReceiver = mInputMonitorCompat.getInputReceiver(
                        Looper.getMainLooper(),
                        Choreographer.getInstance(),
                        event -> {}));
    }

    @Before
    public void setUpTaskbarActivityContext() {
        NavHandle navHandle = mock(NavHandle.class);
        LifecycleRegistry lifecycleRegistry =
                LifecycleRegistry.createUnsafe(mTaskbarActivityContext);
        lifecycleRegistry.setCurrentState(androidx.lifecycle.Lifecycle.State.INITIALIZED);

        when(navHandle.canNavHandleBeLongPressed()).thenReturn(true);

        when(mTaskbarActivityContext.getLifecycle()).thenReturn(lifecycleRegistry);

        WindowBounds testBounds = new WindowBounds(1, 1, 1, 1, -1);
        DeviceProfile dp = InvariantDeviceProfile.INSTANCE.get(mContext)
                .getBestMatch(1, 1, testBounds.rotationHint)
                .toBuilder()
                .setGestureMode(false)
                .setWindowBounds(testBounds)
                .build();
        when(mTaskbarActivityContext.getDeviceProfile()).thenReturn(dp);
        when(mTaskbarActivityContext.getNavHandle()).thenReturn(navHandle);
        when(mTaskbarActivityContext.getResources()).thenReturn(mContext.getResources());
        when(mTaskbarActivityContext.getUiExecutor()).thenReturn(getTaskbarUiThread());
        when(mTaskbarActivityContext.getDeviceProfile()).thenReturn(mDeviceProfile);
        when(mTaskbarActivityContext.getTaskbarFeatureEvaluator())
                .thenReturn(mTaskbarFeatureEvaluator);
        when(mTaskbarActivityContext.getTaskbarUiState()).thenReturn(mTaskbarUiState);
    }

    @Before
    public void setUpTaskbarManager() {
        when(mTaskbarManager.getTaskbarForDisplay(mDisplayId)).thenReturn(mTaskbarActivityContext);
    }

    @Before
    public void setupLockedUserState() {
        when(mLockedUserState.isUserUnlocked()).thenReturn(true);
    }

    @Before
    public void setupGestureStates() {
        when(mCurrentGestureState.getRunningTask()).thenReturn(mRunningTask);
        doReturn(mContainerInterface).when(mCurrentGestureState).getContainerInterface();
    }

    @Before
    public void setUpContainerInterface() {
        RecentsViewContainer recentsViewContainer = mock(RecentsViewContainer.class);

        when(recentsViewContainer.getDragLayer()).thenReturn(mBaseDragLayer);
        when(recentsViewContainer.getRootView()).thenReturn(mBaseDragLayer);
        when(recentsViewContainer.asContext()).thenReturn(mContext);

        doReturn(recentsViewContainer).when(mContainerInterface).getCreatedContainer();
    }

    @Before
    public void setupBaseDragLayer() {
        when(mBaseDragLayer.hasWindowFocus()).thenReturn(true);
    }

    @Before
    public void setupDeviceState() {
        when(mDeviceState.canStartTrackpadGesture()).thenReturn(true);
        when(mDeviceState.canStartSystemGesture()).thenReturn(true);
        when(mDeviceState.isFullyGesturalNavMode()).thenReturn(true);
        when(mDeviceState.getNavBarPosition()).thenReturn(mock(NavBarPosition.class));
    }

    @Before
    public void setupOverviewComponentObserver() {
        when(mOverviewComponentObserver.isHomeAndOverviewSame()).thenReturn(true);
    }

    @Before
    public void setUpTaskbarUiState() {
        when(mTaskbarUiState.getDeviceProperties()).thenReturn(mDeviceProperties);
    }

    @Before
    public void setUpDeviceProfile() {
        when(mDeviceProfile.getDeviceProperties()).thenReturn(mDeviceProperties);
    }

    @Before
    public void setUpDeviceProperties() {
        when(mDeviceProperties.getTaskbarConfiguration()).thenReturn(mTaskbarConfiguration);
    }

    @After
    public void cleanUp() {
        runOnMainSync(() -> {
            mInputMonitorCompat.dispose();
            mInputEventReceiver.dispose();
        });
    }

    @Test
    public void testNewBaseConsumer_onKeyguard_returnsDeviceLockedInputConsumer() {
        when(mDeviceState.isKeyguardShowingOccluded()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                DeviceLockedInputConsumer.class,
                InputConsumer.TYPE_DEVICE_LOCKED);
    }

    @Test
    public void testNewBaseConsumer_onLiveTileModeWithNoContainer_returnsDefaultInputConsumer() {
        when(mContainerInterface.isInLiveTileMode()).thenReturn(true);
        when(mContainerInterface.getCreatedContainer()).thenReturn(null);

        assertEqualsDefaultInputConsumer(this::createBaseInputConsumer);
    }

    @Test
    public void testNewBaseConsumer_onLiveTileMode_returnsLauncherInputConsumer() {
        when(mContainerInterface.isInLiveTileMode()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    public void testNewBaseConsumer_withNoRunningTask_returnsDefaultInputConsumer() {
        when(mCurrentGestureState.getRunningTask()).thenReturn(null);

        assertEqualsDefaultInputConsumer(this::createBaseInputConsumer);
    }

    @Test
    public void testNewBaseConsumer_prevGestureAnimatingToLauncher_returnsLauncherInputConsumer() {
        when(mPreviousGestureState.isRunningAnimationToLauncher()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    public void testNewBaseConsumer_predictiveBackToHomeInProgress_returnsLauncherInputConsumer() {
        when(mDeviceState.isPredictiveBackToHomeInProgress()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    public void testNewBaseConsumer_resumedThroughShellTransition_returnsLauncherInputConsumer() {
        when(mContainerInterface.isResumed()).thenReturn(true);
        when(mRunningTask.isHomeTask()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    public void testNewBaseConsumer_shellNoWindowFocus_returnsLauncherWithoutFocusInputConsumer() {
        when(mContainerInterface.isResumed()).thenReturn(true);
        when(mBaseDragLayer.hasWindowFocus()).thenReturn(false);
        when(mRunningTask.isHomeTask()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherWithoutFocusInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER_WITHOUT_FOCUS);
    }

    @Test
    public void testNewBaseConsumer_forceLauncherInputConsumer_returnsLauncherInputConsumer() {
        when(mContainerInterface.isResumed()).thenReturn(true);
        when(mRunningTask.isRootChooseActivity()).thenReturn(true);
        when(mRunningTask.isHomeTask()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    @EnableFlags(FLAG_DISMISS_WIDGET_PICKER_AS_SYSTEM_DIALOG)
    public void testNewBaseConsumer_widgetPickerIsOpen_returnsLauncherInputConsumer() {
        when(mContainerInterface.isStarted()).thenReturn(true);
        when(mWidgetPickerTracker.isWidgetPickerOpen()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    @EnableFlags(FLAG_DISMISS_WIDGET_PICKER_AS_SYSTEM_DIALOG)
    public void testNewBaseConsumer_widgetPickerOpen_gestureBlocked_returnsDefaultInputConsumer() {
        when(mContainerInterface.isStarted()).thenReturn(true);
        when(mWidgetPickerTracker.isWidgetPickerOpen()).thenReturn(true);
        when(mDeviceState.isGestureBlockedTask(mRunningTask)).thenReturn(true);

        assertEqualsDefaultInputConsumer(this::createBaseInputConsumer);
    }


    @Test
    public void testNewBaseConsumer_shellInDesktop_homeNotVisible_returnsLauncherInputConsumer() {
        when(mContainerInterface.isResumed()).thenReturn(true);
        mIsInDesktopModeAndNotInOverview = true;
        when(mDesktopState.shouldShowHomeBehindDesktop(anyInt())).thenReturn(false);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                LauncherInputConsumer.class,
                InputConsumer.TYPE_LAUNCHER);
    }

    @Test
    public void testNewBaseConsumer_shellInDesktop_homeVisible_returnsOtherActivityInputConsumer() {
        when(mContainerInterface.isResumed()).thenReturn(true);
        mIsInDesktopModeAndNotInOverview = true;
        when(mDesktopState.shouldShowHomeBehindDesktop(anyInt())).thenReturn(true);

        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY);
    }

    @Test
    public void testNewBaseConsumer_launcherChildActivityResumed_returnsDefaultInputConsumer() {
        when(mRunningTask.isHomeTask()).thenReturn(true);
        when(mOverviewComponentObserver.isHomeAndOverviewSame()).thenReturn(true);
        when(mContainerInterface.isLauncherOverlayShowing()).thenReturn(true);

        assertEqualsDefaultInputConsumer(this::createBaseInputConsumer);
    }

    @Test
    public void testNewBaseConsumer_onGestureBlockedTask_returnsDefaultInputConsumer() {
        when(mDeviceState.isGestureBlockedTask(any())).thenReturn(true);

        assertEqualsDefaultInputConsumer(this::createBaseInputConsumer);
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MOUSE_INTERACTION_CHANGES)
    public void testNewBaseConsumer_nonTrackpadMouseEvent_desktop_returnsDefaultInputConsumer() {
        Resources res = spy(mContext.getResources());
        doReturn(true).when(res).getBoolean(R.bool.desktop_form_factor);
        Context context = spy(mContext);
        when(context.getResources()).thenReturn(res);
        when(mCurrentGestureState.isTrackpadGesture()).thenReturn(false);
        MotionEvent mouseEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0, 0, 0);
        mouseEvent.setSource(InputDevice.SOURCE_MOUSE);

        assertEqualsDefaultInputConsumer(
                () ->
                        newBaseConsumer(
                                context,
                                mUserUnlocked,
                                mTaskbarManager,
                                mOverviewComponentObserver,
                                mDeviceState,
                                mPreviousGestureState,
                                mCurrentGestureState,
                                mTaskAnimationManager,
                                mInputMonitorCompat,
                                mSwipeUpHandlerFactory,
                                otherActivityInputConsumer -> {},
                                mInputEventReceiver,
                                mouseEvent,
                                ActiveGestureLog.CompoundString.NO_OP,
                                mRotationTouchHelper,
                                mDesktopState,
                                mIsInDesktopMode,
                                mIsInDesktopModeAndNotInOverview,
                                mWidgetPickerTracker));

        mouseEvent.recycle();
    }

    @Test
    @EnableFlags(FLAG_ENABLE_MOUSE_INTERACTION_CHANGES)
    @DesktopStability(flavors = LOCAL, bug = 486280960)
    public void testNewBaseConsumer_nonTrackpadMouseEvent_nonDesktop_returnsDefaultInputConsumer() {
        when(mCurrentGestureState.isTrackpadGesture()).thenReturn(false);
        MotionEvent mouseEvent = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0, 0, 0);
        mouseEvent.setSource(InputDevice.SOURCE_MOUSE);

        assertCorrectInputConsumer(
                () ->
                        newBaseConsumer(
                                mContext,
                                mUserUnlocked,
                                mTaskbarManager,
                                mOverviewComponentObserver,
                                mDeviceState,
                                mPreviousGestureState,
                                mCurrentGestureState,
                                mTaskAnimationManager,
                                mInputMonitorCompat,
                                mSwipeUpHandlerFactory,
                                otherActivityInputConsumer -> {},
                                mInputEventReceiver,
                                mouseEvent,
                                ActiveGestureLog.CompoundString.NO_OP,
                                mRotationTouchHelper,
                                mDesktopState,
                                mIsInDesktopMode,
                                mIsInDesktopModeAndNotInOverview,
                                mWidgetPickerTracker),
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY);

        mouseEvent.recycle();
    }

    @Test
    public void testNewBaseConsumer_noGestureBlockedTask_returnsOtherActivityInputConsumer() {
        doCallRealMethod().when(mDeviceState).setGestureBlockingTaskId(anyInt());
        mDeviceState.setGestureBlockingTaskId(-1);
        when(mDeviceState.isGestureBlockedTask(any())).thenCallRealMethod();

        assertCorrectInputConsumer(this::createBaseInputConsumer, OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY);
    }

    @Test
    public void testOtherActivityInputConsumer_shouldNotDeferDown() {
        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isFalse();
        });
    }

    @Test
    public void testOtherActivityInputConsumer_whenCueBarVisible_shouldDeferDown() {
        when(mTaskbarActivityContext.isCueBarVisible()).thenReturn(true);

        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isTrue();
        });
    }

    @Test
    public void testOtherActivityInputConsumer_for3PLauncher_shouldDeferDown() {
        when(mOverviewComponentObserver.isHomeAndOverviewSame()).thenReturn(false);

        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isTrue();
        });
    }

    @Test
    public void testOtherActivityInputConsumer_forDeferredActivityStart_shouldDeferDown() {
        when(mContainerInterface.deferStartingActivity(any(), any())).thenReturn(true);

        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isTrue();
        });
    }

    @Test
    public void testOtherActivityInputConsumer_InDesktopMode_shouldDeferDown() {
        mIsInDesktopMode = true;

        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isTrue();
        });
    }

    @Test
    public void testOtherActivityInputConsumer_forQuickSwitch_shouldNotDeferDown() {
        when(mTaskAnimationManager.isRecentsAnimationRunning()).thenReturn(true);
        // Use any of the above states that cause us to defer down to check that quick switch
        // overrides it
        mIsInDesktopMode = true;

        runOnMainSync(() -> {
            InputConsumer consumer = createBaseInputConsumer();
            assertThat(consumer).isInstanceOf(OtherActivityInputConsumer.class);
            assertThat(((OtherActivityInputConsumer) consumer).shouldDeferDown()).isFalse();
        });
    }

    @Test
    public void testNewBaseConsumer_containsOtherActivityInputConsumer() {
        assertCorrectInputConsumer(
                this::createBaseInputConsumer,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_containsOtherActivityInputConsumer() {
        assertCorrectInputConsumer(
                this::createInputConsumer,
                NavHandleLongPressInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS);
    }

    @Test
    public void testNewConsumer_eventCanTriggerAssistantAction_containsAssistantInputConsumer() {
        when(mDeviceState.canTriggerAssistantAction(any())).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                NavHandleLongPressInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY
                        | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS
                        | InputConsumer.TYPE_ASSISTANT);
    }

    @Test
    public void testNewConsumer_taskbarIsPresent_containsTaskbarUnstashInputConsumer() {
        when(mTaskbarConfiguration.isTaskbarPresent()).thenReturn(true);
        when(mTaskbarFeatureEvaluator.isTransient()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                NavHandleLongPressInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY
                        | InputConsumer.TYPE_TASKBAR_STASH
                        | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS
                        | InputConsumer.TYPE_CURSOR_HOVER);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_whileSystemUiDialogShowing_returnsSysUiOverlayInputConsumer() {
        when(mDeviceState.isSystemUiDialogShowing()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                SysUiOverlayInputConsumer.class,
                InputConsumer.TYPE_SYSUI_OVERLAY);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_onTrackpadGesture_returnsTrackpadStatusBarInputConsumer() {
        when(mCurrentGestureState.isTrackpadGesture()).thenReturn(true);
        when(mCurrentGestureState.isThreeFingerTrackpadGesture()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                TrackpadStatusBarInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY
                        | InputConsumer.TYPE_STATUS_BAR);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_whileScreenPinningActive_returnsScreenPinnedInputConsumer() {
        when(mDeviceState.isScreenPinningActive()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                ScreenPinnedInputConsumer.class,
                InputConsumer.TYPE_SCREEN_PINNED);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_canTriggerOneHandedAction_returnsOneHandedModeInputConsumer() {
        when(mDeviceState.canTriggerOneHandedAction(any())).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                OneHandedModeInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY
                        | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS
                        | InputConsumer.TYPE_ONE_HANDED);
    }

    @Test
    @DesktopStability(flavors = LOCAL, bug = 502380316)
    public void testNewConsumer_accessibilityMenuAvailable_returnsAccessibilityInputConsumer() {
        when(mDeviceState.isAccessibilityMenuAvailable()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                AccessibilityInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY
                        | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS
                        | InputConsumer.TYPE_ACCESSIBILITY);
    }

    @Test
    public void testNewConsumer_onStashedBubbleBar_returnsBubbleBarInputConsumer() {
        BubbleControllers bubbleControllers = createBubbleControllers(/* isStashed= */ true);

        when(mTaskbarActivityContext.isBubbleBarEnabled()).thenReturn(true);
        when(mTaskbarActivityContext.getBubbleControllers()).thenReturn(bubbleControllers);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                BubbleBarInputConsumer.class,
                InputConsumer.TYPE_BUBBLE_BAR);
    }

    @Test
    public void testNewConsumer_onVisibleBubbleBar_returnsBubbleBarInputConsumer() {
        BubbleControllers bubbleControllers = createBubbleControllers(/* isStashed= */ false);

        when(mTaskbarActivityContext.isBubbleBarEnabled()).thenReturn(true);
        when(mTaskbarActivityContext.getBubbleControllers()).thenReturn(bubbleControllers);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                BubbleBarInputConsumer.class,
                InputConsumer.TYPE_BUBBLE_BAR);
    }

    @Test
    public void testNewConsumer_bubblesExpanded_pinningDisabled_returnsDefaultInputConsumer() {
        when(mDeviceState.isBubblesExpanded()).thenReturn(true);
        when(mTaskbarActivityContext.isBubblePinningEnabled()).thenReturn(false);

        // ResetGestureInputConsumer is used when the bubble is not in the pinned state.
        assertCorrectInputConsumer(
                this::createInputConsumer,
                NavHandleLongPressInputConsumer.class,
                ResetGestureInputConsumer.class,
                InputConsumer.TYPE_RESET_GESTURE | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS);
    }

    @Test
    public void testNewConsumer_bubblesExpanded_pinningEnabled_returnsOtherActivityInputConsumer() {
        when(mDeviceState.isBubblesExpanded()).thenReturn(true);
        when(mTaskbarActivityContext.isBubblePinningEnabled()).thenReturn(true);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                NavHandleLongPressInputConsumer.class,
                OtherActivityInputConsumer.class,
                InputConsumer.TYPE_OTHER_ACTIVITY | InputConsumer.TYPE_NAV_HANDLE_LONG_PRESS);
    }

    @Test
    public void testNewConsumer_withSwipeUpProxyProvider_returnsProgressDelegateInputConsumer() {
        doReturn(new AnimatedFloat()).when(mDeviceState).getSwipeUpProxy(any());

        assertCorrectInputConsumer(
                this::createInputConsumer,
                ProgressDelegateInputConsumer.class,
                InputConsumer.TYPE_PROGRESS_DELEGATE);
    }

    @Test
    public void testNewConsumer_onLockedState_returnsDeviceLockedInputConsumer() {
        when(mLockedUserState.isUserUnlocked()).thenReturn(false);

        assertCorrectInputConsumer(
                this::createInputConsumer,
                DeviceLockedInputConsumer.class,
                InputConsumer.TYPE_DEVICE_LOCKED);
    }

    @Test
    public void testNewConsumer_cannotStartSysGestureOnLockedState_returnsDefaultInputConsumer() {
        when(mLockedUserState.isUserUnlocked()).thenReturn(false);
        when(mDeviceState.canStartSystemGesture()).thenReturn(false);

        assertEqualsDefaultInputConsumer(this::createInputConsumer);
    }

    @Test
    public void testNewConsumer_cannotStartTrackGestureOnLockedState_returnsDefaultInputConsumer() {
        when(mLockedUserState.isUserUnlocked()).thenReturn(false);
        when(mCurrentGestureState.isTrackpadGesture()).thenReturn(true);
        when(mDeviceState.canStartTrackpadGesture()).thenReturn(false);

        assertEqualsDefaultInputConsumer(this::createInputConsumer);
    }

    private InputConsumer createInputConsumer() {
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0, 0, 0);
        event.setDisplayId(mDisplayId);
        InputConsumer inputConsumer = newConsumer(
                mContext,
                mUserUnlocked,
                mOverviewComponentObserver,
                mDeviceState,
                mPreviousGestureState,
                mCurrentGestureState,
                mTaskAnimationManager,
                mInputMonitorCompat,
                mSwipeUpHandlerFactory,
                otherActivityInputConsumer -> {},
                mInputEventReceiver,
                mTaskbarManager,
                mOverviewCommandHelper,
                event,
                mRotationTouchHelper,
                mDesktopState,
                mIsInDesktopMode,
                mIsInDesktopModeAndNotInOverview,
                mWidgetPickerTracker);

        event.recycle();

        return inputConsumer;
    }

    private InputConsumer createBaseInputConsumer() {
        MotionEvent event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 0, 0, 0);
        InputConsumer inputConsumer = newBaseConsumer(
                mContext,
                mUserUnlocked,
                mTaskbarManager,
                mOverviewComponentObserver,
                mDeviceState,
                mPreviousGestureState,
                mCurrentGestureState,
                mTaskAnimationManager,
                mInputMonitorCompat,
                mSwipeUpHandlerFactory,
                otherActivityInputConsumer -> {},
                mInputEventReceiver,
                event,
                ActiveGestureLog.CompoundString.NO_OP,
                mRotationTouchHelper,
                mDesktopState,
                mIsInDesktopMode,
                mIsInDesktopModeAndNotInOverview,
                mWidgetPickerTracker);

        event.recycle();

        return inputConsumer;
    }

    private void assertEqualsDefaultInputConsumer(
            @NonNull Provider<InputConsumer> inputConsumerProvider) {
        assertCorrectInputConsumer(
                inputConsumerProvider,
                ResetGestureInputConsumer.class,
                InputConsumer.TYPE_RESET_GESTURE);

        mUserUnlocked = false;

        assertCorrectInputConsumer(
                inputConsumerProvider,
                InputConsumer.class,
                InputConsumer.TYPE_NO_OP);
    }

    private void assertCorrectInputConsumer(
            @NonNull Provider<InputConsumer> inputConsumerProvider,
            @NonNull Class<? extends InputConsumer> expectedOutputConsumer,
            int expectedType) {
        assertCorrectInputConsumer(
                inputConsumerProvider,
                expectedOutputConsumer,
                expectedOutputConsumer,
                expectedType);
    }

    private void assertCorrectInputConsumer(
            @NonNull Provider<InputConsumer> inputConsumerProvider,
            @NonNull Class<? extends InputConsumer> expectedOutputConsumer,
            @NonNull Class<? extends InputConsumer> expectedActiveConsumer,
            int expectedType) {
        when(mCurrentGestureState.getDisplayId()).thenReturn(mDisplayId);

        runOnMainSync(() -> {
            InputConsumer inputConsumer = inputConsumerProvider.get();

            assertThat(inputConsumer).isInstanceOf(expectedOutputConsumer);
            assertThat(inputConsumer.getActiveConsumerInHierarchy())
                    .isInstanceOf(expectedActiveConsumer);
            assertThat(inputConsumer.getType()).isEqualTo(expectedType);
            assertThat(inputConsumer.getDisplayId()).isEqualTo(mDisplayId);

            // Check that motion events don't cause crashes
            for (int action : List.of(
                    MotionEvent.ACTION_DOWN,
                    MotionEvent.ACTION_MOVE,
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL)) {
                long eventTime = SystemClock.uptimeMillis();
                MotionEvent event = createMotionEvent(action, eventTime, eventTime);

                try {
                    inputConsumer.onInputEvent(event);
                } finally {
                    event.recycle();
                }
            }
        });
        int expectedDisplayId = mDisplayId + 1;

        when(mCurrentGestureState.getDisplayId()).thenReturn(expectedDisplayId);

        runOnMainSync(() -> assertThat(inputConsumerProvider.get().getDisplayId())
                .isEqualTo(expectedDisplayId));
    }

    private static void runOnMainSync(@NonNull Runnable runnable) {
        InstrumentationRegistry.getInstrumentation().runOnMainSync(runnable);
    }

    private static BubbleControllers createBubbleControllers(boolean isStashed) {
        BubbleBarController bubbleBarController = mock(BubbleBarController.class);
        BubbleBarViewController bubbleBarViewController = mock(BubbleBarViewController.class);
        BubbleStashController bubbleStashController = mock(BubbleStashController.class);
        BubbleStashedHandleViewController bubbleStashedHandleViewController =
                mock(BubbleStashedHandleViewController.class);
        BubbleDragController bubbleDragController = mock(BubbleDragController.class);
        BubbleDismissController bubbleDismissController = mock(BubbleDismissController.class);
        BubbleBarSwipeController bubbleBarSwipeController = mock(BubbleBarSwipeController.class);
        DragToBubbleController dragToBubbleController = mock(DragToBubbleController.class);
        BubbleCreator bubbleCreator = mock(BubbleCreator.class);
        BubbleControllers bubbleControllers = new BubbleControllers(
                bubbleBarController,
                bubbleBarViewController,
                bubbleStashController,
                Optional.of(bubbleStashedHandleViewController),
                bubbleDragController,
                bubbleDismissController,
                Optional.of(bubbleBarSwipeController),
                dragToBubbleController,
                bubbleCreator);

        when(bubbleBarViewController.hasBubbles()).thenReturn(true);
        when(bubbleStashController.isStashed()).thenReturn(isStashed);
        when(bubbleStashedHandleViewController.isEventOverHandle(any())).thenReturn(true);
        when(bubbleBarViewController.isBubbleBarVisible()).thenReturn(!isStashed);
        when(bubbleBarViewController.isEventOverBubbleBar(any())).thenReturn(true);

        return bubbleControllers;
    }

    private static MotionEvent createMotionEvent(int action, long downTime, long eventTime) {
        MotionEvent.PointerProperties properties = new MotionEvent.PointerProperties();
        properties.id = 0;
        properties.toolType = Configurator.getInstance().getToolType();

        MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
        coords.pressure = 1;
        coords.size = 1;
        coords.x = 0;
        coords.y = 0;

        return MotionEvent.obtain(
                downTime,
                eventTime,
                action,
                /* pointerCount= */ 1,
                new MotionEvent.PointerProperties[]{ properties },
                new MotionEvent.PointerCoords[]{ coords },
                /* metaState= */ 0,
                /* buttonState= */ 0,
                /* xPrecision= */ 1.0f,
                /* yPrecision= */ 1.0f,
                /* deviceId= */ 0,
                /* edgeFlags= */ 0,
                InputDevice.SOURCE_TOUCHSCREEN,
                /* flags= */ 0);
    }

    @LauncherAppSingleton
    @Component(modules = {LauncherAppModule.class})
    interface TestComponent extends LauncherAppComponent {
        @Component.Builder
        interface Builder extends LauncherAppComponent.Builder {
            @BindsInstance Builder bindLockedState(LockedUserState state);

            @Override
            TestComponent build();
        }
    }
}
