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

package com.android.quickstep.split

import android.animation.AnimatorSet
import android.app.ActivityManager.RunningTaskInfo
import android.app.WindowConfiguration.WINDOWING_MODE_FREEFORM
import android.app.WindowConfiguration.WINDOWING_MODE_FULLSCREEN
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Rect
import android.os.Bundle
import android.os.Looper
import android.util.DisplayMetrics
import android.view.Display.DEFAULT_DISPLAY
import android.view.LayoutInflater
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.TextView
import android.window.IWindowContainerToken
import android.window.WindowContainerToken
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.DeviceProfile
import com.android.launcher3.InsettableFrameLayout
import com.android.launcher3.LauncherApplication
import com.android.launcher3.R
import com.android.launcher3.anim.PendingAnimation
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.deviceprofile.DeviceProperties
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_SPLIT_LEFT_TOP
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_KEYBOARD_SHORTCUT_SPLIT_LEFT_TOP
import com.android.launcher3.logging.StatsLogManager.LauncherEvent.LAUNCHER_KEYBOARD_SHORTCUT_SPLIT_RIGHT_BOTTOM
import com.android.launcher3.uioverrides.QuickstepLauncher
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_BOTTOM_OR_RIGHT
import com.android.launcher3.util.SplitConfigurationOptions.STAGE_POSITION_TOP_OR_LEFT
import com.android.launcher3.views.BaseDragLayer
import com.android.quickstep.OverviewComponentObserver
import com.android.quickstep.RecentsAnimationCallbacks
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.orientation.RecentsPagedOrientationHandler
import com.android.quickstep.split.SplitFromRunningTaskController.SplitSelectListenerImpl
import com.android.quickstep.util.binder.OneWayBinderList
import com.android.quickstep.views.FloatingTaskThumbnailView
import com.android.quickstep.views.FloatingTaskView
import com.android.quickstep.views.IconView
import com.android.quickstep.views.RecentsView
import com.android.quickstep.views.SplitInstructionsView
import com.android.quickstep.views.SplitPlaceholderView
import com.android.quickstep.window.RecentsSurfaceManager
import com.android.systemui.shared.system.RecentsAnimationControllerCompat
import com.android.wm.shell.recents.IRecentsAnimationController
import com.android.wm.shell.splitscreen.ISplitSelectListener
import dagger.Lazy
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Answers
import org.mockito.kotlin.any
import org.mockito.kotlin.anyOrNull
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever
import org.mockito.stubbing.Answer

@RunWith(AndroidJUnit4::class)
class SplitFromRunningTaskControllerTest {

    private val systemUiProxy: SystemUiProxy = mock()
    private val mockContext: Context = mock()
    private val mockApp: LauncherApplication = mock()
    private val mockAppComponent: LauncherAppComponent = mock()
    private val mockResources: Resources = mock()
    private val mockLayoutInflater: LayoutInflater = mock()
    private val mockPackageManager: PackageManager = mock()
    private val mOverviewComponentObserver: OverviewComponentObserver = mock()
    private val mockLazyObserver: Lazy<OverviewComponentObserver> = mock()

    private val splitSelectListeners = OneWayBinderList(ISplitSelectListener.Stub::asInterface)

    private val mockContextAnswer = Answer { invocation ->
        if (invocation.method.name == "asContext") {
            return@Answer invocation.mock
        }
        if (
            invocation.method.name == "getSystemService" &&
                invocation.arguments.firstOrNull() == Context.LAYOUT_INFLATER_SERVICE
        ) {
            return@Answer mockLayoutInflater
        }
        Answers.RETURNS_DEFAULTS.answer(invocation)
    }

    private fun createMockFloatingTaskView(): FloatingTaskView {
        val mockThumbnailView = mock<FloatingTaskThumbnailView>()
        val mockSplitPlaceholderView = mock<SplitPlaceholderView>()
        val mockIconView = mock<IconView>()
        whenever(mockSplitPlaceholderView.iconView).thenReturn(mockIconView)

        val mockView = mock<FloatingTaskView>(defaultAnswer = mockContextAnswer)
        val lp = InsettableFrameLayout.LayoutParams(100, 100)
        whenever(mockView.layoutParams).thenReturn(lp)
        val mockVto = mock<ViewTreeObserver>()
        whenever(mockView.viewTreeObserver).thenReturn(mockVto)

        val thumbnailField =
            FloatingTaskView::class.java.getDeclaredField("mThumbnailView").apply {
                isAccessible = true
            }
        thumbnailField.set(mockView, mockThumbnailView)
        val splitPlaceholderField =
            FloatingTaskView::class.java.getDeclaredField("mSplitPlaceholderView").apply {
                isAccessible = true
            }
        splitPlaceholderField.set(mockView, mockSplitPlaceholderView)

        return mockView
    }

    private fun createMockSplitInstructionsView(): SplitInstructionsView {
        val mockView = mock<SplitInstructionsView>(defaultAnswer = mockContextAnswer)
        val mockCancelText = mock<TextView>()
        val mockInstructionText = mock<TextView>()
        val mockVto = mock<ViewTreeObserver>()
        whenever(mockView.viewTreeObserver).thenReturn(mockVto)
        whenever(mockCancelText.viewTreeObserver).thenReturn(mockVto)
        whenever(mockInstructionText.viewTreeObserver).thenReturn(mockVto)
        whenever(mockView.findViewById<TextView>(R.id.split_instructions_text_cancel))
            .thenReturn(mockCancelText)
        whenever(mockView.findViewById<TextView>(R.id.split_instructions_text))
            .thenReturn(mockInstructionText)
        return mockView
    }

    @Before
    fun setup() {
        if (Looper.myLooper() == null) {
            Looper.prepare()
        }
        whenever(mockAppComponent.getSystemUiProxy()).thenReturn(systemUiProxy)
        whenever(mockAppComponent.getOverviewComponentObserver())
            .thenReturn(mOverviewComponentObserver)
        whenever(mockApp.appComponent).thenReturn(mockAppComponent)
        whenever(mockContext.applicationContext).thenReturn(mockApp)
        whenever(mockApp.applicationContext).thenReturn(mockApp)
        whenever(mockResources.getDimensionPixelSize(any())).thenReturn(100)
        val mockConfig = Configuration().apply { densityDpi = 320 }
        whenever(mockResources.configuration).thenReturn(mockConfig)
        val mockDisplayMetrics = DisplayMetrics().apply { densityDpi = 320 }
        whenever(mockResources.displayMetrics).thenReturn(mockDisplayMetrics)
        whenever(mockApp.resources).thenReturn(mockResources)
        whenever(mockApp.getSystemService(Context.LAYOUT_INFLATER_SERVICE))
            .thenReturn(mockLayoutInflater)
        whenever(mockLayoutInflater.cloneInContext(any())).thenReturn(mockLayoutInflater)
        whenever(mockLayoutInflater.inflate(any<Int>(), any(), any())).thenAnswer { invocation ->
            val resId = invocation.getArgument<Int>(0)
            if (resId == R.layout.split_instructions_view) {
                createMockSplitInstructionsView()
            } else {
                createMockFloatingTaskView()
            }
        }
        whenever(mockApp.packageManager).thenReturn(mockPackageManager)
        whenever(mockContext.packageManager).thenReturn(mockPackageManager)
        whenever(
                mockPackageManager.getActivityInfo(
                    any<ComponentName>(),
                    any<PackageManager.ComponentInfoFlags>(),
                )
            )
            .thenThrow(PackageManager.NameNotFoundException("Activity not found"))
        whenever(mOverviewComponentObserver.overviewIntent).thenReturn(Intent())
        whenever(mockLazyObserver.get()).thenReturn(mOverviewComponentObserver)

        doReturn(splitSelectListeners).whenever(systemUiProxy).splitSelectListeners
    }

    @After
    fun tearDown() {
        MAIN_EXECUTOR.submit {}.get()
        UI_HELPER_EXECUTOR.submit {}.get()
    }

    private fun createMockLauncher(): QuickstepLauncher {
        val mockLauncher = mock<QuickstepLauncher>(defaultAnswer = mockContextAnswer)
        doReturn(mockLayoutInflater)
            .whenever(mockLauncher)
            .getSystemService(Context.LAYOUT_INFLATER_SERVICE)
        doReturn(mockLayoutInflater).whenever(mockLauncher).layoutInflater
        doReturn(mockApp).whenever(mockLauncher).applicationContext
        doReturn(mockPackageManager).whenever(mockLauncher).packageManager
        doReturn(mockResources).whenever(mockLauncher).resources
        return mockLauncher
    }

    private fun createMockRsm(displayId: Int): RecentsSurfaceManager {
        val mockRsm = mock<RecentsSurfaceManager>(defaultAnswer = mockContextAnswer)
        doReturn(displayId).whenever(mockRsm).displayId
        doReturn(mockApp).whenever(mockRsm).applicationContext
        doReturn(mockPackageManager).whenever(mockRsm).packageManager
        doReturn(mockResources).whenever(mockRsm).resources

        val mockDragLayer = mock<BaseDragLayer<*>>(defaultAnswer = mockContextAnswer)
        val mockParent = mock<ViewGroup>()
        whenever(mockDragLayer.parent).thenReturn(mockParent)
        doReturn(mockDragLayer).whenever(mockRsm).dragLayer

        val mockRecentsView = mock<RecentsView<*, *>>(defaultAnswer = mockContextAnswer)
        val mockOrientationHandler = mock<RecentsPagedOrientationHandler>()
        doReturn(mockOrientationHandler).whenever(mockRecentsView).pagedOrientationHandler
        val mockSssc = mock<SplitSelectStateController>()
        whenever(mockRecentsView.splitSelectController).thenReturn(mockSssc)
        whenever(mockRsm.getOverviewPanel<RecentsView<*, *>>()).thenReturn(mockRecentsView)

        val mockDeviceProfile = mock<DeviceProfile>()
        val mockDeviceProperties = mock<DeviceProperties>()
        whenever(mockDeviceProfile.deviceProperties).thenReturn(mockDeviceProperties)
        whenever(mockDeviceProperties.isLargeScreen).thenReturn(true)
        doReturn(mockDeviceProfile).whenever(mockRsm).deviceProfile

        return mockRsm
    }

    private fun createMockSplitSelectStateController(): SplitSelectStateController {
        val mockSssc = mock<SplitSelectStateController>()
        val mockSplitAnimController = mock<SplitAnimationController>()
        val mockPendingAnim = mock<PendingAnimation>()
        val mockAnimatorSet = mock<AnimatorSet>()
        whenever(mockSssc.splitAnimationController).thenReturn(mockSplitAnimController)
        whenever(mockSplitAnimController.getShowSplitInstructionsAnim(any()))
            .thenReturn(mockPendingAnim)
        whenever(mockPendingAnim.buildAnim()).thenReturn(mockAnimatorSet)
        return mockSssc
    }

    private fun flushMainExecutor() {
        MAIN_EXECUTOR.submit {}.get()
    }

    @Test
    fun ableToStartSplitSelectAnimation_launcherOnDefaultDisplay_taskOnDefaultDisplay_returnsTrue() {
        val mockLauncher = createMockLauncher()
        val controller = SplitFromRunningTaskController(mockLauncher, mockLazyObserver)

        val taskInfo = RunningTaskInfo()
        taskInfo.displayId = DEFAULT_DISPLAY

        assertTrue(controller.ableToStartSplitSelectAnimation(taskInfo))
    }

    @Test
    fun ableToStartSplitSelectAnimation_launcherOnDefaultDisplay_taskOnSecondaryDisplay_returnsFalse() {
        val mockLauncher = createMockLauncher()
        val controller = SplitFromRunningTaskController(mockLauncher, mockLazyObserver)

        val taskInfo = RunningTaskInfo()
        taskInfo.displayId = 2

        assertFalse(controller.ableToStartSplitSelectAnimation(taskInfo))
    }

    @Test
    fun ableToStartSplitSelectAnimation_rsmOnSecondaryDisplay_taskOnSameDisplay_returnsTrue() {
        val secondaryDisplayId = 2
        val mockRsm = createMockRsm(secondaryDisplayId)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)

        val taskInfo = RunningTaskInfo()
        taskInfo.displayId = secondaryDisplayId

        assertTrue(controller.ableToStartSplitSelectAnimation(taskInfo))
    }

    @Test
    fun ableToStartSplitSelectAnimation_rsmOnSecondaryDisplay_taskOnDifferentDisplay_returnsFalse() {
        val secondaryDisplayId = 2
        val mockRsm = createMockRsm(secondaryDisplayId)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)

        val taskInfo = RunningTaskInfo()
        taskInfo.displayId = 3

        assertFalse(controller.ableToStartSplitSelectAnimation(taskInfo))
    }

    @Test
    fun ableToStartSplitSelectAnimation_rsmOnSecondaryDisplay_taskOnDefaultDisplay_returnsFalse() {
        val secondaryDisplayId = 2
        val mockRsm = createMockRsm(secondaryDisplayId)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)

        val taskInfo = RunningTaskInfo()
        taskInfo.displayId = DEFAULT_DISPLAY

        assertFalse(controller.ableToStartSplitSelectAnimation(taskInfo))
    }

    @Test
    fun splitSelectListener_onRequestSplitSelect_ableToStart_freeformTask_entersSplitSelectWithSkipHomeRevealTrue() {
        val mockController = mock<SplitFromRunningTaskController>()
        whenever(mockController.ableToStartSplitSelectAnimation(any())).thenReturn(true)
        val listener = SplitSelectListenerImpl(mockController)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 123
                displayId = DEFAULT_DISPLAY
                configuration.windowConfiguration.windowingMode = WINDOWING_MODE_FREEFORM
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }

        val taskBounds = Rect(0, 0, 500, 500)

        listener.onRequestSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            /* startRecents = */ true,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        verify(mockController)
            .enterSplitSelect(
                taskInfo,
                STAGE_POSITION_BOTTOM_OR_RIGHT,
                taskBounds,
                LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM,
                /* startRecents = */ true,
                /* withRecentsWct = */ null,
                /* skipHomeRevealAnimation = */ true,
            )
    }

    @Test
    fun splitSelectListener_onRequestSplitSelect_ableToStart_fullscreenTask_entersSplitSelectWithSkipHomeRevealFalse() {
        val mockController = mock<SplitFromRunningTaskController>()
        whenever(mockController.ableToStartSplitSelectAnimation(any())).thenReturn(true)
        val listener = SplitSelectListenerImpl(mockController)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 124
                displayId = DEFAULT_DISPLAY
                configuration.windowConfiguration.windowingMode = WINDOWING_MODE_FULLSCREEN
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }

        val taskBounds = Rect(0, 0, 500, 500)

        listener.onRequestSplitSelect(
            taskInfo,
            STAGE_POSITION_TOP_OR_LEFT,
            taskBounds,
            /* startRecents = */ false,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        verify(mockController)
            .enterSplitSelect(
                taskInfo,
                STAGE_POSITION_TOP_OR_LEFT,
                taskBounds,
                LAUNCHER_KEYBOARD_SHORTCUT_SPLIT_RIGHT_BOTTOM,
                /* startRecents = */ false,
                /* withRecentsWct = */ null,
                /* skipHomeRevealAnimation = */ false,
            )
    }

    @Test
    fun splitSelectListener_onRequestSplitSelect_notAbleToStart_doesNotEnterSplitSelect() {
        val mockController = mock<SplitFromRunningTaskController>()
        whenever(mockController.ableToStartSplitSelectAnimation(any())).thenReturn(false)
        val listener = SplitSelectListenerImpl(mockController)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 125
                displayId = 2
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }

        listener.onRequestSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            Rect(),
            /* startRecents = */ true,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        verify(mockController, never())
            .enterSplitSelect(any(), any(), any(), any(), any(), any(), any())
    }

    @Test
    fun onDestroy_unregistersListener() {
        val mockLauncher = createMockLauncher()
        val controller = SplitFromRunningTaskController(mockLauncher, mockLazyObserver)

        assertEquals(1, splitSelectListeners.listeners.size)
        controller.onDestroy()
        assertEquals(0, splitSelectListeners.listeners.size)
    }

    @Test
    fun enterSplitSelect_startRecents_triggersAnimationStartWithSkipHomeRevealFalse() {
        val mockRsm = createMockRsm(DEFAULT_DISPLAY)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)
        val mockSssc = createMockSplitSelectStateController()
        controller.init(mockSssc)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 123
                displayId = DEFAULT_DISPLAY
                realActivity = ComponentName("com.example", "MainActivity")
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }
        val taskBounds = Rect(0, 0, 500, 500)

        controller.enterSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM,
            /* startRecents = */ true,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ false,
        )

        UI_HELPER_EXECUTOR.submit {}.get()

        val callbacksCaptor = argumentCaptor<RecentsAnimationCallbacks>()
        verify(systemUiProxy)
            .startRecentsTransition(
                any(),
                any(),
                callbacksCaptor.capture(),
                eq(false),
                eq(null),
                eq(DEFAULT_DISPLAY),
            )

        val callbacks = callbacksCaptor.firstValue
        val mockIAnimationController = mock<IRecentsAnimationController>()
        val mockCompat = RecentsAnimationControllerCompat(mockIAnimationController)
        callbacks.onAnimationStart(mockCompat, emptyArray(), emptyArray(), Rect(), Bundle(), null)
        flushMainExecutor()
        UI_HELPER_EXECUTOR.submit {}.get()

        verify(mockSssc)
            .setInitialTaskSelect(
                eq(taskInfo),
                eq(STAGE_POSITION_BOTTOM_OR_RIGHT),
                anyOrNull(),
                eq(LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM),
            )
        verify(mockSssc).setStagingAnimationRunning(true)
    }

    @Test
    fun enterSplitSelect_startRecentsFalse_triggersAnimationStartWithSkipHomeRevealTrue() {
        if (Looper.myLooper() == null) {
            Looper.prepare()
        }
        val mockRsm = createMockRsm(DEFAULT_DISPLAY)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)
        val mockSssc = createMockSplitSelectStateController()
        controller.init(mockSssc)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 124
                displayId = DEFAULT_DISPLAY
                realActivity = ComponentName("com.example", "MainActivity")
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }
        val taskBounds = Rect(0, 0, 500, 500)

        controller.enterSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM,
            /* startRecents = */ false,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        verify(mockSssc)
            .setInitialTaskSelect(
                eq(taskInfo),
                eq(STAGE_POSITION_BOTTOM_OR_RIGHT),
                anyOrNull(),
                eq(LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM),
            )
        verify(mockSssc).setStagingAnimationRunning(true)
    }

    @Test
    fun enterSplitSelect_startRecents_triggersAnimationStartWithSkipHomeRevealTrue() {
        val mockRsm = createMockRsm(DEFAULT_DISPLAY)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)
        val mockSssc = createMockSplitSelectStateController()
        controller.init(mockSssc)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 125
                displayId = DEFAULT_DISPLAY
                realActivity = ComponentName("com.example", "MainActivity")
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }
        val taskBounds = Rect(0, 0, 500, 500)

        controller.enterSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM,
            /* startRecents = */ true,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ true,
        )

        UI_HELPER_EXECUTOR.submit {}.get()

        val callbacksCaptor = argumentCaptor<RecentsAnimationCallbacks>()
        verify(systemUiProxy)
            .startRecentsTransition(
                any(),
                any(),
                callbacksCaptor.capture(),
                eq(false),
                eq(null),
                eq(DEFAULT_DISPLAY),
            )

        val callbacks = callbacksCaptor.firstValue
        val mockIAnimationController = mock<IRecentsAnimationController>()
        val mockCompat = RecentsAnimationControllerCompat(mockIAnimationController)
        callbacks.onAnimationStart(mockCompat, emptyArray(), emptyArray(), Rect(), Bundle(), null)
        flushMainExecutor()
        UI_HELPER_EXECUTOR.submit {}.get()

        verify(mockSssc)
            .setInitialTaskSelect(
                eq(taskInfo),
                eq(STAGE_POSITION_BOTTOM_OR_RIGHT),
                anyOrNull(),
                eq(LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM),
            )
    }

    @Test
    fun enterSplitSelect_startRecentsFalse_triggersAnimationStartWithSkipHomeRevealFalse() {
        if (Looper.myLooper() == null) {
            Looper.prepare()
        }
        val mockRsm = createMockRsm(DEFAULT_DISPLAY)
        val controller = SplitFromRunningTaskController(mockRsm, mockLazyObserver)
        val mockSssc = createMockSplitSelectStateController()
        controller.init(mockSssc)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 126
                displayId = DEFAULT_DISPLAY
                realActivity = ComponentName("com.example", "MainActivity")
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }
        val taskBounds = Rect(0, 0, 500, 500)

        controller.enterSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM,
            /* startRecents = */ false,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        verify(mockSssc)
            .setInitialTaskSelect(
                eq(taskInfo),
                eq(STAGE_POSITION_BOTTOM_OR_RIGHT),
                anyOrNull(),
                eq(LAUNCHER_DESKTOP_MODE_SPLIT_RIGHT_BOTTOM),
            )
    }

    @Test
    fun splitSelectListener_onRequestSplitSelect_ableToStart_fullscreenTask_entersSplitSelectWithSplitPositionBottomOrRight() {
        val mockController = mock<SplitFromRunningTaskController>()
        whenever(mockController.ableToStartSplitSelectAnimation(any())).thenReturn(true)
        val listener = SplitSelectListenerImpl(mockController)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 127
                displayId = DEFAULT_DISPLAY
                configuration.windowConfiguration.windowingMode = WINDOWING_MODE_FULLSCREEN
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }

        val taskBounds = Rect(0, 0, 500, 500)

        listener.onRequestSplitSelect(
            taskInfo,
            STAGE_POSITION_BOTTOM_OR_RIGHT,
            taskBounds,
            /* startRecents = */ true,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ true,
        )
        flushMainExecutor()

        verify(mockController)
            .enterSplitSelect(
                taskInfo,
                STAGE_POSITION_BOTTOM_OR_RIGHT,
                taskBounds,
                LAUNCHER_KEYBOARD_SHORTCUT_SPLIT_LEFT_TOP,
                /* startRecents = */ true,
                /* withRecentsWct = */ null,
                /* skipHomeRevealAnimation = */ true,
            )
    }

    @Test
    fun splitSelectListener_onRequestSplitSelect_ableToStart_freeformTask_entersSplitSelectWithSkipHomeRevealFalse() {
        val mockController = mock<SplitFromRunningTaskController>()
        whenever(mockController.ableToStartSplitSelectAnimation(any())).thenReturn(true)
        val listener = SplitSelectListenerImpl(mockController)

        val taskInfo =
            RunningTaskInfo().apply {
                taskId = 128
                displayId = DEFAULT_DISPLAY
                configuration.windowConfiguration.windowingMode = WINDOWING_MODE_FREEFORM
                token = WindowContainerToken(mock<IWindowContainerToken>())
            }

        val taskBounds = Rect(0, 0, 500, 500)

        listener.onRequestSplitSelect(
            taskInfo,
            STAGE_POSITION_TOP_OR_LEFT,
            taskBounds,
            /* startRecents = */ false,
            /* withRecentsWct = */ null,
            /* skipHomeRevealAnimation = */ false,
        )
        flushMainExecutor()

        verify(mockController)
            .enterSplitSelect(
                taskInfo,
                STAGE_POSITION_TOP_OR_LEFT,
                taskBounds,
                LAUNCHER_DESKTOP_MODE_SPLIT_LEFT_TOP,
                /* startRecents = */ false,
                /* withRecentsWct = */ null,
                /* skipHomeRevealAnimation = */ false,
            )
    }
}
