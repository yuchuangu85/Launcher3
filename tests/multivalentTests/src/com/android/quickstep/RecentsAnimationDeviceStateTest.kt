package com.android.quickstep

import android.graphics.Region
import android.hardware.display.DisplayManager
import android.view.Display.DEFAULT_DISPLAY
import androidx.test.annotation.UiThreadTest
import androidx.test.core.view.MotionEventBuilder
import androidx.test.filters.SmallTest
import com.android.launcher3.InvariantDeviceProfile
import com.android.launcher3.MotionEventsUtils.CLASSIFICATION_MULTI_FINGER_SWIPE
import com.android.launcher3.dagger.LauncherComponentProvider
import com.android.launcher3.dagger.PerDisplayComponent
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.display.LauncherDisplayInfo.Companion.CHANGE_DENSITY
import com.android.launcher3.display.LauncherDisplayInfo.Companion.CHANGE_NAVIGATION_MODE
import com.android.launcher3.display.LauncherDisplayInfo.Companion.CHANGE_ROTATION
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.LauncherMultivalentJUnit
import com.android.launcher3.util.NavigationMode
import com.android.launcher3.util.RoboApiWrapper.convertToSpy
import com.android.launcher3.util.SandboxApplication
import com.android.quickstep.util.GestureExclusionManager
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DEVICE_DREAMING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DISABLE_GESTURE_PIP_ANIMATING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_DISABLE_GESTURE_SPLIT_INVOCATION
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_HOME_DISABLED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_MAGNIFICATION_OVERLAP
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NAV_BAR_HIDDEN
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_OVERVIEW_DISABLED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_QUICK_SETTINGS_EXPANDED
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING
import com.android.systemui.shared.system.QuickStepContract.SYSUI_STATE_TOUCHPAD_GESTURES_DISABLED
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.Mockito.reset
import org.mockito.Mockito.verify
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

/** Unit test for [RecentsAnimationDeviceState]. */
@SmallTest
@UiThreadTest
@RunWith(LauncherMultivalentJUnit::class)
class RecentsAnimationDeviceStateTest {

    @get:Rule val context = SandboxApplication()

    @get:Rule var mockitoRule: MockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var exclusionManager: GestureExclusionManager
    @Mock private lateinit var info: LauncherDisplayInfo
    @Mock private lateinit var rotationTouchHelper: RotationTouchHelper

    private lateinit var perDisplayComponent: PerDisplayComponent
    private lateinit var underTest: RecentsAnimationDeviceState

    @Before
    fun setup() {
        val component = LauncherComponentProvider.get(context)
        perDisplayComponent =
            component.perDisplayComponentFactory.build(
                context.getSystemService(DisplayManager::class.java)!!.getDisplay(DEFAULT_DISPLAY)
            )
        underTest =
            RecentsAnimationDeviceState(
                context,
                DEFAULT_DISPLAY,
                rotationTouchHelper,
                exclusionManager,
                component.displayController,
                component.contextualSearchStateManager,
                component.settingsCache,
                perDisplayComponent.cleanupTasks,
            )
    }

    @After
    fun tearDown() {
        perDisplayComponent.cleanupTasks.close()
        UI_HELPER_EXECUTOR.submit {}.get()
        MAIN_EXECUTOR.submit {}.get()
    }

    @Test
    fun registerExclusionListener_success() {
        underTest.registerExclusionListener()

        verify(exclusionManager).addListener(underTest)
    }

    @Test
    fun registerExclusionListener_again_fail() {
        underTest.registerExclusionListener()
        reset(exclusionManager)

        underTest.registerExclusionListener()

        verifyNoMoreInteractions(exclusionManager)
    }

    @Test
    fun unregisterExclusionListener_success() {
        underTest.registerExclusionListener()
        reset(exclusionManager)

        underTest.unregisterExclusionListener()

        verify(exclusionManager).removeListener(underTest)
    }

    @Test
    fun unregisterExclusionListener_again_fail() {
        underTest.registerExclusionListener()
        underTest.unregisterExclusionListener()
        reset(exclusionManager)

        underTest.unregisterExclusionListener()

        verifyNoMoreInteractions(exclusionManager)
    }

    @Test
    fun onDisplayInfoChanged_noButton_registerExclusionListener() {
        doReturn(NavigationMode.NO_BUTTON).whenever(info).navigationMode

        underTest.onDisplayInfoChanged(info, CHANGE_ROTATION or CHANGE_NAVIGATION_MODE)

        verify(exclusionManager).addListener(underTest)
    }

    @Test
    fun onDisplayInfoChanged_twoButton_unregisterExclusionListener() {
        underTest.registerExclusionListener()
        whenever(info.navigationMode).thenReturn(NavigationMode.TWO_BUTTONS)
        reset(exclusionManager)

        underTest.onDisplayInfoChanged(info, CHANGE_ROTATION or CHANGE_NAVIGATION_MODE)

        verify(exclusionManager).removeListener(underTest)
    }

    @Test
    fun onDisplayInfoChanged_changeDensity_noOp() {
        underTest.registerExclusionListener()
        whenever(info.navigationMode).thenReturn(NavigationMode.NO_BUTTON)
        reset(exclusionManager)

        underTest.onDisplayInfoChanged(info, CHANGE_DENSITY)

        verifyNoMoreInteractions(exclusionManager)
    }

    @Test
    fun trackpadGesturesNotAllowedForSelectedStates() {
        val disablingStates =
            getGestureDisablingSysUIStates() + SYSUI_STATE_TOUCHPAD_GESTURES_DISABLED

        allSysUiStates().forEach { state ->
            val canStartGesture = !disablingStates.contains(state)
            underTest.setSysUIStateFlags(state)
            assertThat(underTest.canStartTrackpadGesture()).isEqualTo(canStartGesture)
        }
    }

    @Test
    fun trackpadGesturesNotAllowedIfHomeAndOverviewIsDisabled() {
        val stateToExpectedResult =
            mapOf(
                SYSUI_STATE_HOME_DISABLED to true,
                SYSUI_STATE_OVERVIEW_DISABLED to true,
                DEFAULT_STATE.enable(SYSUI_STATE_OVERVIEW_DISABLED)
                    .enable(SYSUI_STATE_HOME_DISABLED) to false,
            )

        stateToExpectedResult.forEach { (state, allowed) ->
            underTest.setSysUIStateFlags(state)
            assertThat(underTest.canStartTrackpadGesture()).isEqualTo(allowed)
        }
    }

    @Test
    fun systemGesturesNotAllowedForSelectedStates() {
        val disablingStates = getGestureDisablingSysUIStates() + SYSUI_STATE_NAV_BAR_HIDDEN

        allSysUiStates().forEach { state ->
            val canStartGesture = !disablingStates.contains(state)
            underTest.setSysUIStateFlags(state)
            assertThat(underTest.canStartSystemGesture()).isEqualTo(canStartGesture)
        }
    }

    @Test
    fun systemGesturesNotAllowedWhenGestureStateDisabledAndNavBarVisible() {
        val stateToExpectedResult =
            mapOf(
                DEFAULT_STATE.enable(SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY)
                    .disable(SYSUI_STATE_NAV_BAR_HIDDEN) to true,
                DEFAULT_STATE.enable(SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY)
                    .enable(SYSUI_STATE_NAV_BAR_HIDDEN) to true,
                DEFAULT_STATE.disable(SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY)
                    .disable(SYSUI_STATE_NAV_BAR_HIDDEN) to true,
                DEFAULT_STATE.disable(SYSUI_STATE_ALLOW_GESTURE_IGNORING_BAR_VISIBILITY)
                    .enable(SYSUI_STATE_NAV_BAR_HIDDEN) to false,
            )

        stateToExpectedResult.forEach { (state, gestureAllowed) ->
            underTest.setSysUIStateFlags(state)
            assertThat(underTest.canStartSystemGesture()).isEqualTo(gestureAllowed)
        }
    }

    @Test
    fun startOverviewCommandForDisallowedSysUiState() {
        val disallowedStates = getGestureDisablingSysUIStates() + SYSUI_STATE_OVERVIEW_DISABLED

        allSysUiStates().forEach { state ->
            underTest.setSysUIStateFlags(state)

            val isAllowed = !disallowedStates.contains(state)
            assertThat(underTest.canStartOverviewCommand()).isEqualTo(isAllowed)
        }
    }

    @Test
    fun isNotificationPanelVisible_returnsTrueWhenFlagSet() {
        underTest.setSysUIStateFlags(SYSUI_STATE_NOTIFICATION_PANEL_VISIBLE)
        assertThat(underTest.isNotificationPanelVisible()).isTrue()
    }

    @Test
    fun isNotificationPanelVisible_returnsFalseWhenFlagNotSet() {
        underTest.setSysUIStateFlags(0L)
        assertThat(underTest.isNotificationPanelVisible()).isFalse()
    }

    @Test
    fun isInExclusionRegion_outsideExclusionRegionNotExcluded() {
        underTest.onGestureExclusionChanged(Region(0, 1060, 1920, 1080), unrestrictedOrNull = null)

        doReturn(NavigationMode.NO_BUTTON).whenever(info).navigationMode
        underTest.onDisplayInfoChanged(info, CHANGE_NAVIGATION_MODE)

        val motionEvent = MotionEventBuilder.newBuilder().setPointer(960f, 777f).build()
        assertThat(underTest.isInExclusionRegion(motionEvent)).isFalse()
    }

    @Test
    fun isInExclusionRegion_3ButtonModeNotExcluded() {
        underTest.onGestureExclusionChanged(Region(0, 1060, 1920, 1080), unrestrictedOrNull = null)

        doReturn(NavigationMode.THREE_BUTTONS).whenever(info).navigationMode
        underTest.onDisplayInfoChanged(info, CHANGE_NAVIGATION_MODE)

        val motionEvent = MotionEventBuilder.newBuilder().setPointer(960f, 1070f).build()
        assertThat(underTest.isInExclusionRegion(motionEvent)).isFalse()
    }

    @Test
    fun isInExclusionRegion_trackpadGestureExcluded() {
        underTest.onGestureExclusionChanged(Region(0, 1060, 1920, 1080), unrestrictedOrNull = null)

        doReturn(NavigationMode.NO_BUTTON).whenever(info).navigationMode
        underTest.onDisplayInfoChanged(info, CHANGE_NAVIGATION_MODE)

        val motionEvent =
            MotionEventBuilder.newBuilder().setPointer(960f, 1070f).build().apply {
                convertToSpy()
                whenever(classification).thenReturn(CLASSIFICATION_MULTI_FINGER_SWIPE)
            }
        assertThat(underTest.isInExclusionRegion(motionEvent)).isFalse()
    }

    @Test
    fun isInExclusionRegion_insideExclusionRegionExcluded() {
        underTest.onGestureExclusionChanged(Region(0, 1060, 1920, 1080), unrestrictedOrNull = null)

        doReturn(NavigationMode.NO_BUTTON).whenever(info).navigationMode
        underTest.onDisplayInfoChanged(info, CHANGE_NAVIGATION_MODE)

        val motionEvent = MotionEventBuilder.newBuilder().setPointer(960f, 1070f).build()
        assertThat(underTest.isInExclusionRegion(motionEvent)).isTrue()
    }

    private fun getGestureDisablingSysUIStates(): List<Long> {
        val displayInfo =
            LauncherComponentProvider.get(context)
                .displayController
                .getInfoForDisplay(DEFAULT_DISPLAY)
        if (displayInfo?.deviceType != InvariantDeviceProfile.TYPE_DESKTOP) {
            return GESTURE_DISABLING_SYSUI_STATES +
                    SYSUI_STATE_NOTIFICATION_PANEL_EXPANDED +
                    SYSUI_STATE_QUICK_SETTINGS_EXPANDED
        }
        return GESTURE_DISABLING_SYSUI_STATES
    }

    private fun allSysUiStates(): List<Long> {
        // SYSUI_STATES_* are binary flags
        return (0..SYSUI_STATES_COUNT).map { 1L shl it }
    }

    companion object {
        private val GESTURE_DISABLING_SYSUI_STATES =
            listOf(
                SYSUI_STATE_STATUS_BAR_KEYGUARD_SHOWING,
                SYSUI_STATE_MAGNIFICATION_OVERLAP,
                SYSUI_STATE_DEVICE_DREAMING,
                SYSUI_STATE_DISABLE_GESTURE_SPLIT_INVOCATION,
                SYSUI_STATE_DISABLE_GESTURE_PIP_ANIMATING,
            )
        private const val SYSUI_STATES_COUNT = 33
        private const val DEFAULT_STATE = 0L
    }

    private fun Long.enable(state: Long) = this or state

    private fun Long.disable(state: Long) = this and state.inv()
}
