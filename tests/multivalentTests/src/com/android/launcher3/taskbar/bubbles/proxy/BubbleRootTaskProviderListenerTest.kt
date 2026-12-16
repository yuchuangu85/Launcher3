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

package com.android.launcher3.taskbar.bubbles.proxy

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.android.launcher3.util.SafeCloseable
import com.android.quickstep.SystemUiProxy
import com.android.quickstep.util.binder.OneWayBinderList
import com.android.wm.shell.bubbles.IBubbleRootTaskProvider
import java.util.concurrent.Executor
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.argumentCaptor
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@RunWith(AndroidJUnit4::class)
class BubbleRootTaskProviderListenerTest {

    private val systemUiProxy: SystemUiProxy = mock()
    private val binderList: OneWayBinderList<IBubbleRootTaskProvider> = mock()
    private val mainExecutor = Executor { it.run() }
    private val listenerCleanup: SafeCloseable = mock()

    private lateinit var listener: BubbleRootTaskProviderListener

    @Before
    fun setUp() {
        whenever(systemUiProxy.bubbleRootTaskProviderListener).thenReturn(binderList)
        whenever(binderList.register(any())).thenReturn(listenerCleanup)
        listener = BubbleRootTaskProviderListener(systemUiProxy, mainExecutor)
    }

    @Test
    fun initialize_sysuiProxyActive_registersListener() {
        whenever(systemUiProxy.isActive()).thenReturn(true)

        listener.initialize()

        verify(binderList).register(listener)
    }

    @Test
    fun initialize_sysuiProxyInactive_doesNotRegisterListener() {
        whenever(systemUiProxy.isActive()).thenReturn(false)

        listener.initialize()

        verify(binderList, never()).register(listener)
    }

    @Test
    fun initialize_sysuiProxyInactive_registersCallback_andRegistersListenerWhenActive() {
        whenever(systemUiProxy.isActive()).thenReturn(false)

        listener.initialize()

        verify(binderList, never()).register(listener)

        val stateChangeListenerCaptor = argumentCaptor<Runnable>()
        verify(systemUiProxy).addOnStateChangeListener(stateChangeListenerCaptor.capture())
        val stateChangeListener = stateChangeListenerCaptor.firstValue

        // simulate sysui proxy becoming active and triggering the state change listener
        whenever(systemUiProxy.isActive()).thenReturn(true)
        stateChangeListener.run()

        verify(binderList).register(listener)
        verify(systemUiProxy).removeOnStateChangeListener(stateChangeListener)
    }

    @Test
    fun onDestroy_unregistersListener() {
        whenever(systemUiProxy.isActive()).thenReturn(true)
        listener.initialize()

        listener.onDestroy()

        verify(listenerCleanup).close()
    }

    @Test
    fun onDestroy_unregistersCallback() {
        whenever(systemUiProxy.isActive()).thenReturn(false)
        listener.initialize()

        val stateChangeListenerCaptor = argumentCaptor<Runnable>()
        verify(systemUiProxy).addOnStateChangeListener(stateChangeListenerCaptor.capture())
        val stateChangeListener = stateChangeListenerCaptor.firstValue

        listener.onDestroy()

        verify(systemUiProxy).removeOnStateChangeListener(stateChangeListener)
    }
}
