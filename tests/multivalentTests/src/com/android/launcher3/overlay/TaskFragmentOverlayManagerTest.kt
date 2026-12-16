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

import android.content.pm.ActivityInfo
import android.view.MotionEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SmallTest
import com.android.launcher3.allapps.AllAppsStore
import com.android.launcher3.dagger.ActivityContextComponent
import com.android.launcher3.dagger.LauncherAppComponent
import com.android.launcher3.dagger.LauncherAppSingleton
import com.android.launcher3.display.LauncherDisplayInfo
import com.android.launcher3.qsb.OSEManager
import com.android.launcher3.qsb.OSEManager.OSEInfo
import com.android.launcher3.util.AllModulesForTest
import com.android.launcher3.util.EventLogArray
import com.android.launcher3.util.LooperExecutor
import com.android.launcher3.util.MutableListenableRef
import com.android.launcher3.util.NavigationMode
import com.android.launcher3.util.RunnableList
import com.android.launcher3.util.SandboxApplication
import dagger.BindsInstance
import dagger.Component
import java.io.PrintWriter
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.ArgumentMatchers.eq
import org.mockito.kotlin.any
import org.mockito.kotlin.clearInvocations
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.never
import org.mockito.kotlin.verify
import org.mockito.kotlin.whenever

@SmallTest
@RunWith(AndroidJUnit4::class)
class TaskFragmentOverlayManagerTest {
    @get:Rule val appContext = SandboxApplication()

    private val appsStore: AllAppsStore = mock()
    private val oseManager: OSEManager = mock()
    private val overlayHost: OverlayHost = mock()

    private val targetActivity: ActivityInfo = mock()
    private val taskFragmentComponent =
        mock<TaskFragmentComponent>().also {
            whenever(it.finishTransitionToFragment()).thenReturn(RunnableList())
            whenever(it.finishTransitionToLauncher()).thenReturn(RunnableList())
        }
    private val inputMonitorManager: InputMonitorManager = mock()
    private val startingWindowView: StartingWindowView = mock()

    private lateinit var taskFragmentOverlayManager: TaskFragmentOverlayManager

    @Before
    fun setup() {
        doReturn(appContext).whenever(overlayHost).asContext()
        val component: ActivityContextComponent = mock()
        doReturn(component).whenever(overlayHost).activityComponent
        doReturn(appsStore).whenever(component).appsStore

        whenever(overlayHost.getLauncherRootViewGroup()).thenReturn(mock())
        whenever(overlayHost.getOverlayTransitionView()).thenReturn(mock())
        whenever(overlayHost.isOverlayAllowed()).thenReturn(true)
        val mockExecutor = mock<LooperExecutor>()
        whenever(mockExecutor.execute(any())).thenAnswer { (it.arguments[0] as Runnable).run() }
        whenever(overlayHost.uiExecutor).thenReturn(mockExecutor)

        appContext.initDaggerComponent(
            DaggerTaskFragmentOverlayManagerTestComponent.builder().bindOseManager(oseManager)
        )
        whenever(oseManager.oseInfo).thenReturn(MutableListenableRef(OSEInfo(pkg = "test")))

        taskFragmentOverlayManager =
            TaskFragmentOverlayManager(
                overlayHost,
                targetActivity,
                { _ -> taskFragmentComponent },
                { _ -> inputMonitorManager },
                startingWindowView,
                EventLogArray("test", 10),
            )
    }

    @Test
    fun onOverlayMotionEvent_shouldNotifyComponents_ofScrollInteractionBeginning() {
        val ev =
            mock<MotionEvent>().also { whenever(it.action).thenReturn(MotionEvent.ACTION_DOWN) }

        taskFragmentOverlayManager.onOverlayMotionEvent(ev, .5f)

        verify(inputMonitorManager).overlaySurface
    }

    @Test
    fun onFlingVelocity_doesNotThrowException() {
        taskFragmentOverlayManager.onFlingVelocity(.5f)
    }

    @Test
    fun onDisplayInfoChanged_shouldRecreateOverlay_whenNavigationModeIsDifferent() {
        val info =
            mock<LauncherDisplayInfo>().also {
                whenever(it.navigationMode).thenReturn(NavigationMode.TWO_BUTTONS)
            }

        taskFragmentOverlayManager.onDisplayInfoChanged(info)

        verify(overlayHost).recreateOverlay()
    }

    @Test
    fun onActivityDestroyed_shouldSetLauncherOverlay_toNull() {
        taskFragmentOverlayManager.onActivityDestroyed()

        verify(overlayHost).setLauncherOverlay(null)
    }

    @Test
    fun openOverlay_createsPanelOpenAnimation() {
        taskFragmentOverlayManager.openOverlay()

        verify(taskFragmentComponent).taskSurface
    }

    @Test
    fun dump_alsoDumpsInputManagerAndComponent() {
        val prefix = "prefix"
        val writer = mock<PrintWriter>()

        taskFragmentOverlayManager.dump(prefix, writer)

        verify(inputMonitorManager).dump("$prefix\t", writer)
        verify(taskFragmentComponent).dump("$prefix\t", writer)
    }

    @Test
    fun hideOverlay_finishesTransitionToLauncher() {
        taskFragmentOverlayManager.hideOverlay(false)

        verify(taskFragmentComponent).finishTransitionToLauncher()
    }

    @Test
    fun overlayProgress_delegates_to_overlayHost() {
        taskFragmentOverlayManager.onOverlayScrollChanged(.3f)
        verify(overlayHost).onOverlayScrollChanged(eq(.3f))

        taskFragmentOverlayManager.onOverlayScrollChanged(.6f)
        verify(overlayHost).onOverlayScrollChanged(eq(.6f))
    }

    @Test
    fun overlayProgress_does_not_delegates_to_overlayHost_if_destroyed() {
        taskFragmentOverlayManager.onOverlayScrollChanged(.3f)
        verify(overlayHost).onOverlayScrollChanged(eq(.3f))

        clearInvocations(overlayHost)
        val component: ActivityContextComponent = mock()
        whenever(component.appsStore).thenReturn(appsStore)
        whenever(overlayHost.activityComponent).thenReturn(component)
        taskFragmentOverlayManager.onActivityDestroyed()
        taskFragmentOverlayManager.onOverlayScrollChanged(.6f)
        verify(overlayHost, never()).onOverlayScrollChanged(any())
    }
}

@LauncherAppSingleton
@Component(modules = [AllModulesForTest::class])
interface TaskFragmentOverlayManagerTestComponent : LauncherAppComponent {
    @Component.Builder
    interface Builder : LauncherAppComponent.Builder {
        @BindsInstance fun bindOseManager(oseManager: OSEManager): Builder

        override fun build(): TaskFragmentOverlayManagerTestComponent
    }
}
