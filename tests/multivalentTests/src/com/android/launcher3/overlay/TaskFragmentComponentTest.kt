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

package com.android.launcher3.overlay

import android.app.Activity
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.SurfaceControl.Transaction
import android.window.IRemoteTransitionFinishedCallback
import android.window.TransitionInfo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import androidx.test.platform.app.InstrumentationRegistry
import com.android.launcher3.overlay.TaskFragmentComponent.Companion.TRANSACTION_TIMEOUT_MS
import com.google.common.truth.Truth
import java.io.PrintWriter
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnit
import org.mockito.junit.MockitoRule
import org.mockito.kotlin.any
import org.mockito.kotlin.eq
import org.mockito.kotlin.mock
import org.mockito.kotlin.spy
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskFragmentComponentTest {

    @get:Rule var mockitoRule: MockitoRule = MockitoJUnit.rule()

    @Mock private lateinit var activity: Activity
    @Mock private lateinit var overlayHost: OverlayHost
    @Mock private lateinit var onCreateCallback: FragmentInfoCallback
    @Mock private lateinit var onInfoChangedCallback: FragmentInfoCallback
    @Mock private lateinit var onFragmentVanishedCallback: () -> Unit

    @Mock private lateinit var iBinder: IBinder
    @Mock private lateinit var transitionInfo: TransitionInfo
    @Mock private lateinit var transaction: Transaction
    @Mock private lateinit var mergeTarget: IBinder
    @Mock private lateinit var finishCB: IRemoteTransitionFinishedCallback
    @Mock private lateinit var factory: (info: TransitionInfo, startT: Transaction) -> Transaction?

    @Before
    fun setup() {
        whenever(activity.activityToken).thenReturn(mergeTarget)
        whenever(overlayHost.asContext()).thenReturn(activity)
    }

    @Test
    fun getTaskSurface_returnsNull_afterDestroy() {
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                Handler(Looper.getMainLooper()),
            )
        component.destroy()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Truth.assertThat(component.taskSurface).isNull()
    }

    @Test
    fun makeFragmentTranslucent_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )
        component.makeFragmentTranslucent(true)
        verify(timeoutHandler).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun makeFragmentNonFocusable_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )

        component.makeFragmentNonFocusable()

        verify(timeoutHandler, times(2)).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun finishTransitionToLauncher_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )
        component.finishTransitionToLauncher()
        verify(timeoutHandler, times(2)).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun finishTransitionToFragment_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )
        component.finishTransitionToFragment()
        verify(timeoutHandler, times(2)).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun prepareForExitTransition_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )
        component.prepareForExitTransition()
        verify(timeoutHandler, times(2)).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun prepareForEntryTransition_enqueuesTransactionCorrectly() {
        val timeoutHandler = spy(Handler(Looper.getMainLooper()))
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                timeoutHandler,
            )
        component.prepareForEntryTransition(null)
        verify(timeoutHandler, times(2)).postDelayed(any<Runnable>(), eq(TRANSACTION_TIMEOUT_MS))
    }

    @Test
    fun InstantRemoteTransitions_mergeAnimation_endsCallback() {
        val transition = TaskFragmentComponent.InstantRemoteTransition(factory)
        transition.mergeAnimation(iBinder, transitionInfo, transaction, mergeTarget, finishCB)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Truth.assertThat(transition.onCompleteSignal.isDestroyed).isTrue()
    }

    @Test
    fun InstantRemoteTransitions_onTransitionConsumed_endsCallback() {
        val transition = TaskFragmentComponent.InstantRemoteTransition(factory)
        transition.onTransitionConsumed(iBinder, true)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Truth.assertThat(transition.onCompleteSignal.isDestroyed).isTrue()
    }

    @Test
    fun InstantRemoteTransitions_startAnimation_endsCallback() {
        val transition = TaskFragmentComponent.InstantRemoteTransition(factory)
        transition.startAnimation(iBinder, transitionInfo, transaction, finishCB)
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        Truth.assertThat(transition.onCompleteSignal.isDestroyed).isTrue()
    }

    @Test
    fun dump_doesntThrowErrors() {
        val component =
            TaskFragmentComponent(
                overlayHost,
                onCreateCallback,
                onInfoChangedCallback,
                onFragmentVanishedCallback,
                Handler(Looper.getMainLooper()),
            )
        component.dump("prefix", mock<PrintWriter>())
    }
}
