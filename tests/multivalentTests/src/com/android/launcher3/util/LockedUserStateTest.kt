/*
 * Copyright (C) 2023 The Android Open Source Project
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

package com.android.launcher3.util

import android.content.Intent
import android.platform.test.annotations.DisableFlags
import android.platform.test.annotations.EnableFlags
import android.platform.test.flag.junit.SetFlagsRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.Flags.FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.provider.RestoreStateManager
import com.android.launcher3.util.Executors.MAIN_EXECUTOR
import com.android.launcher3.util.Executors.UI_HELPER_EXECUTOR
import com.android.launcher3.util.rule.MockUsersRule
import com.android.launcher3.util.rule.MockUsersRule.MockUser
import com.android.tools.dagger.mutation.annotations.BindValue
import com.android.tools.dagger.mutation.annotations.MutatedComponent
import com.android.users.UserType
import com.google.common.truth.Truth.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoMoreInteractions
import org.mockito.kotlin.whenever

/** Unit tests for [LockedUserState] */
@MutatedComponent(target = LauncherAppComponent::class)
@SmallTest
@RunWith(AndroidJUnit4::class)
class LockedUserStateTest {

    @get:Rule(order = 0) val setFlagsRule = SetFlagsRule()
    @get:Rule(order = 1) val context = SandboxApplication()
    @get:Rule(order = 2) val mockUser = MockUsersRule(context)
    @get:Rule(order = 3) val mockitoRule = MockitoJUnit.rule()

    @BindValue @Mock lateinit var restoreStateManager: RestoreStateManager

    @Before
    fun setUp() {
        context.initDaggerComponent(mutatedComponentBuilder())
    }

    @After
    fun tearDown() {
        TestUtil.runOnExecutorSync(UI_HELPER_EXECUTOR) {}
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun runOnUserUnlocked_runs_action_immediately_if_already_unlocked() {
        val action: Runnable = mock()
        LockedUserState.get(context).runOnUserUnlocked(action = action)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(action).run()
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun runOnUserUnlocked_waits_to_run_action_until_user_is_unlocked() {
        val action: Runnable = mock()
        LockedUserState.get(context).runOnUserUnlocked(action = action)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verifyNoMoreInteractions(action)

        LockedUserState.get(context)
            .userUnlockedReceiver
            .onReceive(context, Intent(Intent.ACTION_USER_UNLOCKED))
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verify(action).run()
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun isUserUnlocked_returns_true_when_user_is_unlocked() {
        assertThat(LockedUserState.get(context).isUserUnlocked).isTrue()
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun isUserUnlocked_returns_false_when_user_is_locked() {
        assertThat(LockedUserState.get(context).isUserUnlocked).isFalse()
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun taskExecutorOnProvidedExecutor_when_user_already_unlocked() {
        val action: Runnable = mock()
        val taskQueue = mutableListOf<Runnable>()
        LockedUserState.get(context).runOnUserUnlocked(executor = taskQueue::add, action = action)

        assertThat(taskQueue).containsExactly(action)
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun taskExecutorOnProvidedExecutor_after_user_is_unlocked() {
        val action: Runnable = mock()
        val taskQueue = mutableListOf<Runnable>()
        LockedUserState.get(context).runOnUserUnlocked(executor = taskQueue::add, action = action)

        assertThat(taskQueue).isEmpty()

        LockedUserState.get(context)
            .userUnlockedReceiver
            .onReceive(context, Intent(Intent.ACTION_USER_UNLOCKED))
        assertThat(taskQueue).containsExactly(action)
    }

    @Test
    @MockUser(userType = UserType.MAIN, isUserUnlocked = false)
    fun removed_task_does_not_execute() {
        val action1: Runnable = mock()
        val action2: Runnable = mock()
        val taskQueue = mutableListOf<Runnable>()
        LockedUserState.get(context).runOnUserUnlocked(executor = taskQueue::add, action = action1)
        LockedUserState.get(context).runOnUserUnlocked(executor = taskQueue::add, action = action2)
        assertThat(taskQueue).isEmpty()

        LockedUserState.get(context).removeOnUserUnlockedRunnable(action1)
        LockedUserState.get(context)
            .userUnlockedReceiver
            .onReceive(context, Intent(Intent.ACTION_USER_UNLOCKED))
        assertThat(taskQueue).containsExactly(action2)
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingDeferred_trumpsUnlockedState_andUnlocksAfterAppWidgetsRestored() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        val closeable: SafeCloseable = mock()
        whenever(restoreStateManager.addOnAppWidgetIdMappingCallback(any())).thenReturn(closeable)

        val lockedUserState = LockedUserState.get(context)
        assertThat(lockedUserState.isUserUnlocked).isFalse()
        assertThat(lockedUserState.isUserUnlockedAtLauncherStartup).isTrue()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isTrue()

        val callbackCaptor = argumentCaptor<Runnable>()
        verify(restoreStateManager).addOnAppWidgetIdMappingCallback(callbackCaptor.capture())

        val action: Runnable = mock()
        lockedUserState.runOnUserUnlocked(action = action)
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        verifyNoMoreInteractions(action)

        // If callback fires before mapping is complete, it should not finish waiting
        whenever(restoreStateManager.hasPendingAppWidgetIdMapping()).thenReturn(false)
        callbackCaptor.firstValue.run()
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}
        assertThat(lockedUserState.isUserUnlocked).isFalse()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isTrue()
        verifyNoMoreInteractions(action)

        // When mapping is complete, callback finishes waiting and unlocks
        whenever(restoreStateManager.hasPendingAppWidgetIdMapping()).thenReturn(true)
        callbackCaptor.firstValue.run()
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}

        assertThat(lockedUserState.isUserUnlocked).isTrue()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isFalse()
        verify(action).run()
        verify(closeable).close()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingDeferred_timesOut_andUnlocksIfUserUnlocked() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        val closeable: SafeCloseable = mock()
        whenever(restoreStateManager.addOnAppWidgetIdMappingCallback(any())).thenReturn(closeable)

        val lockedUserState = LockedUserState.get(context)
        val action: Runnable = mock()
        lockedUserState.runOnUserUnlocked(action = action)

        assertThat(lockedUserState.isUserUnlocked).isFalse()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isTrue()
        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isTrue()
        verifyNoMoreInteractions(action)

        lockedUserState.timeoutRunnable.run()
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}

        assertThat(lockedUserState.isUserUnlocked).isTrue()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isFalse()
        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isFalse()
        verify(action).run()
        verify(closeable).close()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingDeferred_onAppWidgetsRestored_removesTimeout() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        val closeable: SafeCloseable = mock()
        whenever(restoreStateManager.addOnAppWidgetIdMappingCallback(any())).thenReturn(closeable)

        val lockedUserState = LockedUserState.get(context)
        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isTrue()

        val callbackCaptor = argumentCaptor<Runnable>()
        verify(restoreStateManager).addOnAppWidgetIdMappingCallback(callbackCaptor.capture())

        whenever(restoreStateManager.hasPendingAppWidgetIdMapping()).thenReturn(true)
        callbackCaptor.firstValue.run()
        TestUtil.runOnExecutorSync(MAIN_EXECUTOR) {}

        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isFalse()
        verify(closeable).close()
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingNormal_doesNotTrumpUnlockedState() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(false)
        val lockedUserState = LockedUserState.get(context)

        assertThat(lockedUserState.isUserUnlocked).isTrue()
        assertThat(lockedUserState.isUserUnlockedAtLauncherStartup).isTrue()
        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isFalse()
        verify(restoreStateManager, never()).addOnAppWidgetIdMappingCallback(any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingNormal_doesNotScheduleTimeout() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(false)
        val lockedUserState = LockedUserState.get(context)

        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isFalse()
        verify(restoreStateManager, never()).addOnAppWidgetIdMappingCallback(any())
    }

    @Test
    @DisableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingDeferred_flagDisabled_doesNotTrumpUnlockedState() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        val lockedUserState = LockedUserState.get(context)

        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isFalse()
        assertThat(lockedUserState.isUserUnlocked).isTrue()
        assertThat(lockedUserState.isUserUnlockedAtLauncherStartup).isTrue()
        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isFalse()
        verify(restoreStateManager, never()).addOnAppWidgetIdMappingCallback(any())
    }

    @Test
    @EnableFlags(FLAG_ENABLE_RESTORE_WAIT_FOR_WIDGET_ID_REMAPPING)
    @MockUser(userType = UserType.MAIN, isUserUnlocked = true)
    fun restorePendingDeferred_hasPendingAppWidgetIdMapping_doesNotTrumpUnlockedState() {
        whenever(restoreStateManager.isPending()).thenReturn(true)
        whenever(restoreStateManager.isDeferred()).thenReturn(true)
        whenever(restoreStateManager.hasPendingAppWidgetIdMapping()).thenReturn(true)
        val lockedUserState = LockedUserState.get(context)

        assertThat(lockedUserState.isWaitingForWidgetIdMapping).isFalse()
        assertThat(lockedUserState.isUserUnlocked).isTrue()
        assertThat(lockedUserState.isUserUnlockedAtLauncherStartup).isTrue()
        assertThat(MAIN_EXECUTOR.handler.hasCallbacks(lockedUserState.timeoutRunnable)).isFalse()
        verify(restoreStateManager, never()).addOnAppWidgetIdMappingCallback(any())
    }
}
